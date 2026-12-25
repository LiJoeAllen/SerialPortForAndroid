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
    api(project(":mcu-device"))
    api(libs.kotlinx.coroutines.core)
    implementation(kotlin("reflect"))
    testImplementation(libs.junit)
    testImplementation(kotlin("reflect"))
}
