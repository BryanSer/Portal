import java.util.Properties

apply(from = rootProject.file("gradle/game.gradle.kts"))

val localProperties = Properties().apply {
    val config = project.file("local.properties")
    if (config.isFile) config.inputStream().use { load(it) }
}
extra["localProperties"] = localProperties
