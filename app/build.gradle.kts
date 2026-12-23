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
        versionCode = 21
        versionName = "0.21.0"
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
    implementation("net.sf.kxml:kxml2:2.3.0")
    testImplementation("junit:junit:4.13.2")
}
