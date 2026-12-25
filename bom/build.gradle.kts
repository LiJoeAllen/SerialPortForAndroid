plugins {
    id("java-platform")
    id("maven-publish")
}

dependencies {
    constraints {
        api(project(":mcu-core"))
        api(project(":mcu-annotations"))
        api(project(":mcu-protocol"))
        api(project(":mcu-transport"))
        api(project(":mcu-device"))
        api(project(":mcu-runtime"))
        api(project(":mcu-server"))
        api(project(":sp"))
    }
}

publishing {
    publications {
        create<MavenPublication>("bom") {
            groupId = rootProject.group.toString()
            version = rootProject.version.toString()
            artifactId = "bom"
            from(components["javaPlatform"])
        }
    }
}
