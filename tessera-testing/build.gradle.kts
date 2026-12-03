plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Helpers for rendering Tessera UI to images on the computer (no device), used from unit tests.
android {
    namespace = "tessera.testing"
    compileSdk = 34

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    api(project(":tessera-core"))

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    api(composeBom)
    api("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    api("androidx.activity:activity-compose:1.9.0")
    api("androidx.compose.ui:ui-test-junit4")
    api("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.13.1")
}
