plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "tessera.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "tessera.launcher"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-dev"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi"
    }

    buildTypes {
        release {
            // Signed with the debug key for now, so a release build installs over a debug one
            // for testing speed; real release signing comes with publishing.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.outputs.dir(layout.buildDirectory.dir("tessera-renders"))
            }
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":tessera-core"))
    implementation(project(":tessera-controls"))
    implementation(project(":tessera-tiles"))
    implementation(project(":tessera-contacts"))
    implementation(project(":tessera-weather"))

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation(project(":tessera-testing"))
    testImplementation("org.robolectric:robolectric:4.13")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Renders only: the coroutines BOM asks for a coroutines-test the offline build doesn't have.
configurations.matching { it.name.contains("UnitTest") }.configureEach {
    resolutionStrategy.force(
        "org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.1",
        "org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm:1.7.1",
    )
}
