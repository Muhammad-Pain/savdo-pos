plugins { id("com.android.application") }

val runNo = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "tj.atlas.tv"
    compileSdk = 34
    defaultConfig {
        applicationId = "tj.atlas.tv"
        minSdk = 21
        targetSdk = 33
        versionCode = 100 + runNo
        versionName = "1.0.$runNo"
        resourceConfigurations += listOf("en")
    }
    buildTypes { release { isMinifyEnabled = false } } // бе имзо; имзо баъд бо apksigner
    compileOptions { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
    buildFeatures { buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
