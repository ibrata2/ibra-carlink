plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.ibraprogram.carlink"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ibraprogram.carlink"
        minSdk = 24
        targetSdk = 34
        versionCode = 8
        versionName = "1.3.0"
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

    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // car + TV editions also receive iPhones (AirPlay)
    "carImplementation"(project(":airplay"))
    "tvImplementation"(project(":airplay"))
}
