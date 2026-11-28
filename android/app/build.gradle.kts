// «Атлас» — касса барои Android: WebView бо пулҳо ба микрофон, овоз, принтери Bluetooth ва скан
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNo = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val ks = System.getenv("ATLAS_KEYSTORE_FILE")

android {
    namespace = "tj.atlas.kassa"
    compileSdk = 34

    defaultConfig {
        applicationId = "tj.atlas.kassa"
        minSdk = 24
        targetSdk = 34
        versionCode = 100 + runNo
        versionName = "1.0.$runNo"
    }

    signingConfigs {
        if (ks != null && file(ks).exists()) {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("ATLAS_KEYSTORE_PASS")
                keyAlias = System.getenv("ATLAS_KEY_ALIAS")
                keyPassword = System.getenv("ATLAS_KEY_PASS")
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // калид нест → APK-и бе имзо (баъд бо apksigner имзо мешавад)
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
