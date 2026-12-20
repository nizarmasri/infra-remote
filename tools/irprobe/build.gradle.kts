import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Development-only probe: measures what a phone's ConsumerIr stack accepts. Never shipped.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.infra.irprobe"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.infra.irprobe"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
