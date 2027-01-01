import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Firebase is switched on by adding app/google-services.json for this package name.
// Without it the app builds and runs normally, with analytics inactive.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.glassprint.scanner.app"
    compileSdk = 37
    // NDK r27c — first release with 16 KB-aligned libc++_shared.so
    ndkVersion = "27.2.12479018"

    // Read from local.properties (never commit it) or the OPENAI_API_KEY environment variable.
    val localProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val openAiKey = localProps.getProperty("OPENAI_API_KEY") ?: System.getenv("OPENAI_API_KEY") ?: ""
    if (openAiKey.isBlank()) logger.warn("OPENAI_API_KEY is not set: AI features will not work.")

    defaultConfig {
        applicationId = "com.glassprint.scanner.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += setOf("arm64-v8a")
            // ./gradlew assembleDebug -PemulatorAbi  -> also runs on x86_64 emulators
            if (project.hasProperty("emulatorAbi")) abiFilters += "x86_64"
        }

        externalNativeBuild {
            cmake {
                // Use shared C++ STL so NDK r27c packages its 16 KB-aligned libc++_shared.so
                arguments += "-DANDROID_STL=c++_shared"
                arguments += "-DOPENAI_API_KEY=$openAiKey"
            }
        }
    }

    packaging {
        jniLibs {
            // OpenCV 5.0.0 AAR bundles an unaligned libc++_shared.so.
            // pickFirsts keeps only one copy; the local CMake build output (NDK r27c, 16 KB aligned)
            // is merged before AAR deps, so the aligned version wins.
            pickFirsts += "**/libc++_shared.so"
        }
        resources {
            // BouncyCastle post-quantum crypto — not used by PdfBox PDF generation
            excludes += listOf(
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/**",
                "org/bouncycastle/jcajce/**",
                "org/bouncycastle/jce/**"
            )
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
    // TFLite assets must be stored uncompressed for memory-mapped access
    aaptOptions {
        noCompress += "tflite"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.material)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.glide)
    implementation(project(":pdfBox"))
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.google.code.gson:gson:2.10.1")

    // CameraX
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")

    implementation("org.opencv:opencv:5.0.0")

    // TFLite — document segmentation model inference
    // Only the core runtime is needed; tensorflow-lite-support is intentionally omitted.
    // Model loading and input preprocessing are done manually (FileInputStream + pixel loop)
    // to avoid the -api namespace collision bug that affects support ≥ 0.4.3 on AGP 8.x.
    implementation("org.tensorflow:tensorflow-lite:2.17.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // GMS-based OCR: model downloaded via Play Services, not bundled in APK (~18 MB saving)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // GMS-based Document Scanner: covers edge detection, crop, rotate, enhance, multipage, merge to PDF
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    // In-app review prompt (shown after a successful print, rarely)
    implementation("com.google.android.play:review-ktx:2.0.2")
}
