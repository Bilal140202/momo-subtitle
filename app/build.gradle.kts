import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.momosubtitle.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    // Persistent release signing: the key is kept OUTSIDE the repo and copied into
    // keystore/ locally to sign (docs/RELEASE_CHECKLIST.md "Signing"). Same key for
    // debug and release so updates always install over previous versions. Without the
    // files the build falls back to the debug key and will not install over a signed build.
    val momoKeystoreProps = Properties().apply {
        val f = rootProject.file("keystore/momo.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }

    signingConfigs {
        create("momo") {
            if (momoKeystoreProps.isNotEmpty()) {
                storeFile = rootProject.file(momoKeystoreProps.getProperty("storeFile"))
                storePassword = momoKeystoreProps.getProperty("storePassword")
                keyAlias = momoKeystoreProps.getProperty("keyAlias")
                keyPassword = momoKeystoreProps.getProperty("keyPassword")
                // v1 alongside v2 and v3: some OEM installers reject a package
                // that has no JAR signature at all and report "package appears to
                // be invalid", which is what one phone did with 0.9.0.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    // One download per phone instead of one APK carrying four architectures.
    // The universal build is kept so a sideload of a single file is still
    // possible for anyone who wants it.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    defaultConfig {
        applicationId = "com.momosubtitle.app"
        minSdk = libs.versions.minSdk.get().toInt()
        // Overridable only so a diagnostic build can be cut at a lower target
        // without touching the catalog. Normal releases leave it unset.
        targetSdk = (findProperty("momoTargetSdk") as String?)?.toInt()
            ?: libs.versions.targetSdk.get().toInt()
        versionCode = 18
        versionName = "0.9.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Moto G85 5G (arm64-v8a), the x86_64 emulator, and armeabi-v7a.
            // v7a was left out of this filter while the split still shipped, so the
            // 0.8.0 armeabi-v7a APK went out without libmomo_whisper_jni.so and
            // could not transcribe on a 32-bit phone.
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64")
        }

        externalNativeBuild {
            cmake {
                // Release codegen even for debug APKs: unoptimized ggml is ~5-10x slower.
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release")
            }
        }
    }

    buildTypes {
        release {
            // R8 with resource shrinking. It was off since Milestone 0.1, which left
            // every unused class and resource in the download. The keep rules in
            // proguard-rules.pro cover the JNI entry point by exact name; the emulator
            // legs are what prove the shrink did not break transcription or
            // translation at runtime.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (momoKeystoreProps.isNotEmpty()) {
                signingConfigs.getByName("momo")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            // Same key for debug builds so a debug install never conflicts with
            // the release signature — every update installs over the last one.
            signingConfig = if (momoKeystoreProps.isNotEmpty()) {
                signingConfigs.getByName("momo")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    externalNativeBuild {
        cmake {
            path = file("../native/whisper/CMakeLists.txt")
            version = libs.versions.cmake.get()
        }
    }

    ndkVersion = libs.versions.ndk.get()

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Compress the native libraries inside the APK instead of storing them
            // raw and page-aligned. They are 36.2 MB of the 49.7 MB download and
            // about 13.9 MB compressed; the cost is that they are extracted once at
            // install instead of mapped from the APK. For a 50 MB app that trade is
            // the right way round: the download is what every user pays for.
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:media"))
    implementation(project(":core:models"))
    implementation(project(":core:processing"))
    implementation(project(":core:render"))
    implementation(project(":core:storage"))
    implementation(project(":core:subtitles"))
    implementation(project(":core:translation"))
    implementation(project(":core:ui"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:export"))
    implementation(project(":feature:home"))
    implementation(project(":feature:import"))
    implementation(project(":feature:models"))
    implementation(project(":feature:processing"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(project(":feature:export"))
    androidTestImplementation(project(":feature:settings"))
    androidTestImplementation(libs.androidx.test.runner)
    // Test-only: lets the cold-pair test delete the downloaded ML Kit model so it
    // can assert what a first run with a new language actually shows.
    androidTestImplementation(libs.mlkit.translate)
    androidTestImplementation(project(":core:translation"))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.junit)
}
