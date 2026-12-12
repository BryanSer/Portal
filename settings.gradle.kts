import java.util.Properties

rootProject.name = "portal"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Load optional git-ignored local.properties early so local proxy/mirror settings apply to dependency resolution
val localPropsFile = file("games/dream/local.properties")
if (localPropsFile.isFile) {
    val localProps = Properties().apply {
        localPropsFile.inputStream().use { load(it) }
    }
    listOf(
        "http.proxyHost",
        "http.proxyPort",
        "https.proxyHost",
        "https.proxyPort",
        "http.nonProxyHosts",
    ).forEach { key ->
        val value = localProps.getProperty(key)?.trim()
        if (!value.isNullOrEmpty() && System.getProperty(key).isNullOrBlank()) {
            System.setProperty(key, value)
        }
    }
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":platform:browser", ":platform:networking")

for (game in listOf("dream", "nana")) {
    include(":games:$game:shared-core", ":games:$game:shared-protocol")
    include(":games:$game:composeApp", ":games:$game:server")
}
