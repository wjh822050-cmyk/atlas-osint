import org.jetbrains.kotlin.gradle.dsl.JvmTarget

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
        versionCode = 22
        versionName = "0.21.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Pairs with the Qwen3-0.6B INT4 artifact revision supported by LiteRT-LM 0.17.1.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.17.1")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jsoup:jsoup:1.23.2")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
    testImplementation("junit:junit:4.13.2")
}
