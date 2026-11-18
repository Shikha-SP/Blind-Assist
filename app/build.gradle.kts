plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.shikhasp.netra"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.shikhasp.netra"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Do not compress on-device model weights so they can be mmap'ed by the runtimes.
    androidResources {
        noCompress += listOf("litertlm", "onnx")
    }

    // The LiteRT-LM and sherpa-onnx AARs each ship native libraries for every
    // ABI, which made a single debug APK 180 MB -- 163 MB of it .so files, of
    // which any given phone uses a quarter. That is enough to fail to install
    // on a device that is low on space. One APK per ABI instead.
    splits {
        abi {
            isEnable = true
            reset()
            // x86 is dropped entirely: 32-bit emulators are long obsolete and
            // no shipping device uses it.
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Networking: geocoding and routing (Gemini REST removed — fully offline)
    implementation(libs.okhttp)

    // On-device FunctionGemma 270M for command understanding (replaces Gemini REST)
    implementation(libs.litertlm.android)

    // Piper TTS via sherpa-onnx (replaces the system TextToSpeech engine)
    implementation(libs.sherpa.onnx)

    // OpenStreetMap & Location
    implementation(libs.osmdroid)
    implementation(libs.play.services.location)

    // CameraX — preview strip (object detection hooks in later)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
