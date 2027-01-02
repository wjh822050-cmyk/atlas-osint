plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.atlasosint.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.atlasosint.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 60
        versionName = "0.56.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {}
