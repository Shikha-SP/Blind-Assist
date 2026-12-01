package io.github.shikhasp.netra.feature.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TAG = "CameraPreview"

/**
 * Hook for the object-detection model that will be added later.
 *
 * [analyze] is called on a background executor for (at most) one frame at a time —
 * CameraX drops frames while an analysis is still running, so a slow detector
 * degrades the frame rate instead of queueing up and running out of memory.
 *
 * The implementation MUST NOT close the [ImageProxy]; [CameraPreview] closes it.
 */
fun interface FrameAnalyzer {
    fun analyze(image: ImageProxy)
}

/**
 * Live camera feed.
 *
 * Binding happens once inside a [DisposableEffect] keyed on the things that
 * actually require a rebind. Doing it in `AndroidView(update = ...)` — as the
 * first version did — re-ran `unbindAll()` + `bindToLifecycle()` on every single
 * recomposition, which makes the preview flicker and can leave the camera in a
 * bad state while navigation is updating the HUD several times a second.
 *
 * @param analyzer when non-null an [ImageAnalysis] use case is bound as well, so
 *        obstacle detection can be dropped in without touching the UI layer.
 * @param showPicture false binds only the analysis: the camera still works for
 *        [analyzer], but nothing is drawn, which saves some battery.
 * @param torchOn the camera's light, on phones that have one.
 * @param rgbaFrames asks for RGBA frames, which [ImageProxy.toBitmap] converts
 *        cheaply, instead of the default YUV.
 * @param onCameraReady called once bound, with whether the camera has a light.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    analyzer: FrameAnalyzer? = null,
    onCameraError: (String) -> Unit = {},
    showPicture: Boolean = true,
    torchOn: Boolean = false,
    rgbaFrames: Boolean = false,
    onCameraReady: (hasLight: Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Keep the newest lambdas without forcing a rebind when they change identity.
    val currentAnalyzer by rememberUpdatedState(analyzer)
    val currentOnError by rememberUpdatedState(onCameraError)
    val currentOnReady by rememberUpdatedState(onCameraReady)
    var camera by remember { mutableStateOf<Camera?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    val wantsAnalysis = analyzer != null

    DisposableEffect(lifecycleOwner, wantsAnalysis, showPicture, rgbaFrames) {
        var provider: ProcessCameraProvider? = null
        // One executor per binding, shut down with it. The effect runs again
        // whenever a key changes, such as the analyzer arriving once a model
        // has loaded, and a shared executor would already be shut down by then.
        val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

        if (!hasCameraPermission(context)) {
            currentOnError("Camera permission not granted")
            return@DisposableEffect onDispose { analysisExecutor.shutdown() }
        }
        if (!showPicture && !wantsAnalysis) return@DisposableEffect onDispose { analysisExecutor.shutdown() }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get().also { provider = it }

                val useCases = mutableListOf<androidx.camera.core.UseCase>()
                if (showPicture) {
                    useCases += Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                }

                if (wantsAnalysis) {
                    val builder = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    if (rgbaFrames) builder.setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    val analysis = builder.build()
                    analysis.setAnalyzer(analysisExecutor) { image ->
                        try {
                            currentAnalyzer?.analyze(image)
                        } catch (e: Exception) {
                            Log.e(TAG, "Frame analyzer threw", e)
                        } finally {
                            image.close()
                        }
                    }
                    useCases.add(analysis)
                }

                cameraProvider.unbindAll()
                val bound = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    *useCases.toTypedArray()
                )
                camera = bound
                currentOnReady(bound.cameraInfo.hasFlashUnit())
                Log.d(TAG, "Camera bound (picture=$showPicture, analysis=$wantsAnalysis)")
            } catch (e: Exception) {
                Log.e(TAG, "Camera binding failed", e)
                currentOnError(e.message ?: "Camera unavailable")
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            camera = null
            try {
                provider?.unbindAll()
            } catch (e: Exception) {
                Log.w(TAG, "unbindAll on dispose failed", e)
            }
            analysisExecutor.shutdown()
        }
    }

    // Unbinding turns the light off by itself, so only switching needs doing here.
    LaunchedEffect(camera, torchOn) {
        val bound = camera ?: return@LaunchedEffect
        if (bound.cameraInfo.hasFlashUnit()) bound.cameraControl.enableTorch(torchOn)
    }

    if (showPicture) {
        AndroidView(modifier = modifier, factory = { previewView })
    } else {
        Box(modifier)
    }
}

fun hasCameraPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
    PackageManager.PERMISSION_GRANTED
