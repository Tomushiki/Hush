/*
 * Hush - a modern companion for the MT6789 Core Governor.
 */

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.margycode.hush"
    compileSdk { version = release(36) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.margycode.hush"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "2.0L"
    }

    // The UI is English-only; stripping the AndroidX/Material translations
    // removes a few hundred KB of unused resources from the APK.
    androidResources {
        localeFilters += listOf("en")
    }

    // A release APK must be signed to install. Use HUSH_KEYSTORE (plus
    // HUSH_STORE_PASSWORD / HUSH_KEY_ALIAS / HUSH_KEY_PASSWORD) if you have one;
    // otherwise fall back to the debug key so `assembleRelease` still produces
    // an installable, shrink-wrapped APK.
    signingConfigs {
        create("release") {
            val keystoreFile = file(System.getenv("HUSH_KEYSTORE") ?: "${rootDir}/hush-release.jks")
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = System.getenv("HUSH_STORE_PASSWORD")
                keyAlias = System.getenv("HUSH_KEY_ALIAS") ?: "hush"
                keyPassword = System.getenv("HUSH_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // 2.0L: R8 shrinks, optimises and obfuscates the UI, while
            // proguard-rules.pro keeps the out-of-process daemon loadable.
            // Safety switch: build with -PnoR8=true (or put `noR8=true` in
            // gradle.properties) to get an unshrunk release build.
            val r8Enabled = providers.gradleProperty("noR8").orNull != "true"
            isMinifyEnabled = r8Enabled
            isShrinkResources = r8Enabled
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 2.0L: no PNG crunching (the app ships vectors only) and no
            // dependency metadata block in the APK.
            isCrunchPngs = false
            signingConfig = if (file(System.getenv("HUSH_KEYSTORE") ?: "${rootDir}/hush-release.jks").exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // 2.0L: keep the APK free of the dependency metadata section.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/*.kotlin_module",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "DebugProbesKt.bin",
            )
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
}
