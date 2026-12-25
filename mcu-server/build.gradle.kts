plugins {
    alias(libs.plugins.android.library)
    id("maven-publish")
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

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}


afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                groupId = rootProject.group.toString()
                version = rootProject.version.toString()
                artifactId = project.name
                from(components["release"])
            }
        }
    }
}

dependencies {
    api(project(":mcu-core"))
    api(project(":mcu-annotations"))
    api(project(":mcu-protocol"))
    api(project(":mcu-runtime"))
    api(project(":mcu-device"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
    testImplementation(project(":mcu-transport")) // 测试用 TcpTransport 作为客户端
}
