plugins {
    id("com.android.application")
}

android {
    namespace = "com.booxstickies.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.booxstickies.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/NOTICE.md",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/LICENSE"
            )
        }
    }
}

dependencies {
    // Lightweight AndroidX UI (no heavy animations, ideal for e-ink)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    // Coroutines & Google Play Services Tasks bridge
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Reliable background queueing for offline/Wi-Fi-off e-ink workflows
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Encrypted local credential storage for SMTP password
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Free, 100% on-device handwriting OCR (uses vector strokes directly)
    implementation("com.google.mlkit:digital-ink-recognition:18.1.0")

    // Direct SMTP email delivery with attachment support
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")

    // Optional: Native Onyx BOOX Pen SDK for ultra-low-latency hardware EPD drawing.
    // The app automatically detects this at runtime via BooxReflectionPenBridge and
    // falls back cleanly to StandardCanvasPenBridge when not included.
    // implementation("com.onyx.android.sdk:onyxsdk-pen:1.4.11")
    // implementation("com.onyx.android.sdk:onyxsdk-device:1.2.28")

    // Unit tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20240303")
}
