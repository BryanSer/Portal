import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

extra["localProperties"] = localProps

fun localProperty(key: String, default: String = ""): String {
    val cli = providers.gradleProperty(key).orNull?.trim()
    if (!cli.isNullOrEmpty()) return cli
    val envKey = key.uppercase().replace('.', '_')
    val env = System.getenv(envKey)?.trim()
    if (!env.isNullOrEmpty()) return env
    return localProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default
}

extra["localProperty"] = ::localProperty

// Preserve the original Gradle entry point and use the same verification and
// packaging as the root build. A plain Gradle distribution is self-contained.
tasks.register<Exec>("syncCloudflareAssets") {
    group = "deployment"
    description = "Package the game and JS engine without deploying"
    dependsOn(":shared-core:jsBrowserProductionLibraryDistribution", ":composeApp:wasmJsBrowserDistribution")
    commandLine("python3", "../../tools/build.py", "dream", "--skip-gradle")
    if (System.getenv("SHARED_ASSETS_ORIGIN").isNullOrBlank()) args("--standalone")
}
