rootProject.name = "nana"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
    repositories {
        google()
        mavenCentral()
    }
}

include(":shared-core")
include(":shared-protocol")
include(":server")
include(":composeApp")
