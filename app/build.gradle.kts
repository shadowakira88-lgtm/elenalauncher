plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Nombor build datang dari GitHub Actions (run_number) supaya setiap build lebih tinggi daripada yang lama.
val buildNo: Int = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.elena.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.elena.launcher"
        minSdk = 26
        // targetSdk 28 supaya Android masih benarkan apl on/off Wi-Fi terus (disekat untuk target 29+).
        targetSdk = 28
        versionCode = buildNo
        versionName = "1.0.$buildNo"
    }

    signingConfigs {
        create("elena") {
            storeFile = file("elena.keystore")
            storePassword = "elenalauncher"
            keyAlias = "elena"
            keyPassword = "elenalauncher"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("elena")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
