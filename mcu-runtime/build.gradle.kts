plugins {
    alias(libs.plugins.android.library)
    id("maven-publish")
}

android {
    namespace = "mcu.runtime"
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

// Android Library 发布需在 gradle.properties 配置 android.libraryVariants 后才可用
// 临时版本请使用本地 aar 或直接依赖源码
dependencies {
    implementation(project(":mcu-core"))
    implementation(project(":mcu-annotations"))
    implementation(project(":mcu-protocol"))
    implementation(project(":mcu-device"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(kotlin("reflect"))
    testImplementation(libs.junit)
    testImplementation(kotlin("reflect"))
}
