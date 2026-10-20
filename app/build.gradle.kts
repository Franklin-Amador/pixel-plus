plugins {
    id("com.android.application")
}

android {
    namespace = "dev.pixelplus"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.pixelplus"
        // Solo para el Pixel 8 Pro con Android reciente: sin código de compatibilidad.
        minSdk = 35
        targetSdk = 37
        versionCode = 10
        versionName = "1.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // App de uso personal: se firma con la clave de debug para instalarla directamente.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = false
        buildConfig = false
        shaders = false
    }
}

// Sin dependencias: solo el framework de Android, para que la app sea mínima.
