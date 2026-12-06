plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ibraprogram.carlink"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ibraprogram.carlink"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"
    }

    signingConfigs {
        create("ibra") {
            storeFile = file("carlink.jks")
            storePassword = "ibraprogram"
            keyAlias = "carlink"
            keyPassword = "ibraprogram"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("ibra")
        }
        debug {
            signingConfig = signingConfigs.getByName("ibra")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
