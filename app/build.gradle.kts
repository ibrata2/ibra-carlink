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
        versionCode = 6
        versionName = "1.2.3"
    }

    buildFeatures { buildConfig = true }

    flavorDimensions += "device"
    productFlavors {
        create("car") {
            dimension = "device"
            buildConfigField("String", "EDITION", "\"car\"")
        }
        create("tv") {
            dimension = "device"
            applicationIdSuffix = ".tv"
            buildConfigField("String", "EDITION", "\"tv\"")
        }
        create("phone") {
            dimension = "device"
            applicationIdSuffix = ".phone"
            buildConfigField("String", "EDITION", "\"phone\"")
        }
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
