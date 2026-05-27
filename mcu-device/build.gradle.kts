plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "mcu.device"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 21
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":mcu-core"))
    implementation(project(":mcu-annotations"))
    implementation(project(":mcu-protocol"))
    implementation(project(":mcu-transport"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
