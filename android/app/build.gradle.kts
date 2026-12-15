plugins {
    id("com.android.application")
}

// one version for the whole project: the VERSION file at the top ("0.6.0" → code 600)
val appVersion = rootProject.file("../VERSION").readText().trim()
val appVersionCode = appVersion.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }

android {
    namespace = "app.revivedeck"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.revivedeck"
        // Android 4.1 Jelly Bean: the whole point of the app is to give old tablets a second life.
        minSdk = 16
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersion
    }

    // One signing key for every release, kept in android/signing (never on GitHub). Android installs an update only
    // when it is signed with the same key as the installed app, so wireless updates need it to stay the same.
    // build-apk.bat creates it once from this PC's own key, so tablets that already have the app keep working.
    val deckKey = rootProject.file("signing/revivedeck.keystore")
    signingConfigs {
        if (deckKey.exists()) create("deck") {
            storeFile = deckKey
            storePassword = System.getenv("RD_KEY_PASS") ?: "android"
            keyAlias = System.getenv("RD_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("RD_KEY_PASS") ?: "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (deckKey.exists()) signingConfigs.getByName("deck") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        abortOnError = false
        // Old-device app on purpose: newer APIs are always behind a version check.
        disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi")
    }
}

dependencies {
    // OkHttp 3.12.x is the last line that runs on Android 4.x (TLS 1.2 + WebSocket).
    implementation("com.squareup.okhttp3:okhttp:3.12.13")
}
