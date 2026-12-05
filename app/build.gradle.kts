plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "dev.khushal.sift"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.khushal.sift"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "0.6.0"
        // Crash reporting is off unless a DSN is provided at build time (env SENTRY_DSN or local.properties).
        fun local(key: String) = rootProject.file("local.properties").takeIf { it.exists() }
            ?.readLines()?.firstOrNull { it.startsWith("$key=") }?.substringAfter("=")
        val dsn = System.getenv("SENTRY_DSN") ?: local("sentry.dsn") ?: ""
        buildConfigField("String", "SENTRY_DSN", "\"$dsn\"")
        // logo.dev publishable key (meant to be public; it only fetches logo images).
        val logoKey = System.getenv("LOGO_DEV_PK") ?: local("logodev.pk") ?: ""
        buildConfigField("String", "LOGO_DEV_KEY", "\"$logoKey\"")
    }

    // Release signing comes from the environment, so no keystore or password ever lives in the repo.
    // Without SIFT_KEYSTORE, release builds fall back to the local debug key (fine for trying a build).
    val releaseKeystore = System.getenv("SIFT_KEYSTORE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = file(releaseKeystore)
            storePassword = System.getenv("SIFT_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SIFT_KEY_ALIAS")
            keyPassword = System.getenv("SIFT_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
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
    // One APK per CPU type keeps SQLCipher's native library from quadrupling the size.
    // Phones want arm64-v8a; x86_64 is for emulators.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    // Material 3 supplies native platform controls (switch, menus, progress, snackbar, ripple),
    // always themed from Sift's palette in ui/Theme.kt. Layout, type and the rest stay custom.
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("net.zetetic:sqlcipher-android:4.21.0@aar")
    implementation("androidx.sqlite:sqlite-ktx:2.4.0")

    implementation("androidx.work:work-runtime-ktx:2.12.0")
    // Installs the Compose/AndroidX startup profiles on sideloaded installs (no Play Store to do it).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Core SDK only (no NDK) to keep the APK small.
    implementation("io.sentry:sentry-android-core:7.18.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
}
