plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "mcu.server"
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
    implementation(project(":mcu-runtime"))
    implementation(project(":mcu-device"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
}
