package io.github.shikhasp.netra.feature.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    analyzer: FrameAnalyzer? = null,
    onCameraError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Keep the newest lambdas without forcing a rebind when they change identity.
    val currentAnalyzer by rememberUpdatedState(analyzer)
    val currentOnError by rememberUpdatedState(onCameraError)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    // One executor per preview instance, shut down with it.
    val analysisExecutor: ExecutorService = remember { Executors.newSingleThreadExecutor() }

    val wantsAnalysis = analyzer != null

    DisposableEffect(lifecycleOwner, wantsAnalysis) {
        var provider: ProcessCameraProvider? = null

        if (!hasCameraPermission(context)) {
            currentOnError("Camera permission not granted")
            return@DisposableEffect onDispose { analysisExecutor.shutdown() }
        }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get().also { provider = it }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val useCases = mutableListOf<androidx.camera.core.UseCase>(preview)

                if (wantsAnalysis) {
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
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
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    *useCases.toTypedArray()
                )
                Log.d(TAG, "Camera bound (analysis=$wantsAnalysis)")
            } catch (e: Exception) {
                Log.e(TAG, "Camera binding failed", e)
                currentOnError(e.message ?: "Camera unavailable")
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            try {
                provider?.unbindAll()
            } catch (e: Exception) {
                Log.w(TAG, "unbindAll on dispose failed", e)
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(modifier = modifier, factory = { previewView })
}

fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
