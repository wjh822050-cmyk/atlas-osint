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
        versionCode = 31
        versionName = "0.31.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("org.jsoup:jsoup:1.21.1")
    testImplementation("junit:junit:4.13.2")
}
