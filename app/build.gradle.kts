plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.kerohazem.kerodownload"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.kerohazem.kerodownload"
        minSdk = 24
        targetSdk = 34
        versionCode = 24
        versionName = "3.3"
        buildConfigField("String", "COBALT_URL", "\"https://kero-cobalt-production.up.railway.app\"")
        buildConfigField("String", "COBALT_KEY", "\"" + (System.getenv("COBALT_KEY") ?: "") + "\"")
    }
    buildFeatures { buildConfig = true }
    buildTypes { release { isMinifyEnabled = false; isDebuggable = false } }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module")
    }
}

dependencies {
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}
