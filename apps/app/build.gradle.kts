// «Атлас Бозор» (мизоҷон) ва «Атлас Админ»: Trusted Web Activity — сайт дар Chrome пурра экран, бе сатри суроға.
// Навигариҳои сайт худ аз худ меоянд, APK-ро аз нав насб кардан лозим нест.
plugins { id("com.android.application") }

val runNo = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "tj.atlas.apps"
    compileSdk = 34
    defaultConfig {
        minSdk = 23
        targetSdk = 34
        versionCode = 100 + runNo
        versionName = "1.0.$runNo"
        resourceConfigurations += listOf("en")
    }
    flavorDimensions += "app"
    productFlavors {
        create("bozor") {
            dimension = "app"; applicationId = "tj.atlas.bozor"
            manifestPlaceholders += mapOf("page" to "/market.html")
        }
        create("admin") {
            dimension = "app"; applicationId = "tj.atlas.admin"
            manifestPlaceholders += mapOf("page" to "/admin.html")
        }
    }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } } // бе имзо; имзо баъд бо apksigner
    compileOptions { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies { implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.5.0") }
