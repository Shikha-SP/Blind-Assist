import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Secrets live in local.properties, which Git ignores, so they never reach
// GitHub. CI builds without a key and Netra simply stays offline.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun secret(name: String, default: String = ""): String = localProperties.getProperty(name) ?: System.getenv(name) ?: default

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

        // Online answers, see docs/setup.md.
        buildConfigField("String", "GEMINI_API_KEY", "\"${secret("GEMINI_API_KEY")}\"")
        buildConfigField("String", "GEMINI_MODEL", "\"${secret("GEMINI_MODEL", "gemini-3.5-flash-lite")}\"")
        // Khalti, for paying for Netra Plus. Leave the key out and Plus stays a free demo.
        buildConfigField("String", "KHALTI_SECRET_KEY", "\"${secret("KHALTI_SECRET_KEY")}\"")
        buildConfigField("String", "KHALTI_BASE_URL", "\"${secret("KHALTI_BASE_URL", "https://dev.khalti.com/api/v2/")}\"")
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
        noCompress += listOf("litertlm", "tflite", "onnx")
    }

    // Native libraries for every ABI (LiteRT-LM in particular) made a single
    // debug APK 180 MB, mostly .so files of which any given phone uses a
    // quarter. That is enough to fail to install on a device that is low on
    // space. One APK per ABI instead.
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
    // sherpa-onnx 2.0.4 (k2-fsa, Apache 2.0), for the speaker model behind
    // "only answer my voice". The release AAR with the x86 libraries removed,
    // since x86 isn't built (see splits).
    implementation(files("libs/sherpa-onnx-2.0.4-no-x86.aar"))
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

    // Banknote recogniser (a small image classifier trained in ml/currency)
    implementation(libs.litert)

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
