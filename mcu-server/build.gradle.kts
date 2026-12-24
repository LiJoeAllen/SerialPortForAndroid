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

    testOptions {
        unitTests {
            // TcpDeviceServer 使用 android.util.Log，单元测试中返回默认值而非抛异常
            isReturnDefaultValues = true
        }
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
    testImplementation(libs.junit)
    testImplementation(project(":mcu-transport")) // 测试用 TcpTransport 作为客户端
}
