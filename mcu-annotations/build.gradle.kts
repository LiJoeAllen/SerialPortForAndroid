plugins {
    alias(libs.plugins.kotlin.jvm)
    id("java-library")
    id("maven-publish")
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    jvmToolchain(11)
}

publishing {
    publications {
        create<MavenPublication>("release") {
            groupId = rootProject.group.toString()
            version = rootProject.version.toString()
            artifactId = project.name
            from(components["java"])
        }
    }
}

dependencies {
    api(project(":mcu-core"))
    testImplementation(libs.junit)
    testImplementation(kotlin("reflect"))
}
