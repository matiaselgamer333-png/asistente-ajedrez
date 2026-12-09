plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ajedrezia.asistente"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ajedrezia.asistente"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "0.5"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
