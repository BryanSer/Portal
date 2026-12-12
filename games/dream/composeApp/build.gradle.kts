import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

val localProps = parent!!.extra["localProperties"] as Properties
val defaultServerUrlProp: String =
    providers.gradleProperty("samedream.defaultServerUrl").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("SAMEDREAM_DEFAULT_SERVER_URL")?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProps.getProperty("samedream.defaultServerUrl")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "http://localhost:8080"

val generatedConfigDir = layout.buildDirectory.dir("generated/samedreamConfig/commonMain/kotlin")

val generateLocalAppConfig by tasks.registering {
    val outDir = generatedConfigDir
    val serverUrl = defaultServerUrlProp
    inputs.property("defaultServerUrl", serverUrl)
    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("app/samedream/ui/platform")
        pkgDir.mkdirs()
        val escapedUrl = serverUrl.replace("\\", "\\\\").replace("\"", "\\\"")
        pkgDir.resolve("AppBuildConfig.kt").writeText(
            """
            package app.samedream.ui.platform

            internal object AppBuildConfig {
                const val DEFAULT_SERVER_URL: String = "$escapedUrl"
            }
            """.trimIndent() + "\n"
        )
    }
}

compose.resources {
    packageOfResClass = "samedream.composeapp.generated.resources"
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("samedreamWeb")
        browser {
            val gameDirPath = project.projectDir.parentFile.path
            val projectDirPath = project.projectDir.path
            commonWebpackConfig {
                configDirectory = rootProject.file("tooling/webpack")
                outputFileName = "samedreamWeb.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                    static = (static ?: mutableListOf()).apply {
                        add(gameDirPath)
                        add(projectDirPath)
                    }
                }
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generatedConfigDir)
            dependencies {
                implementation(projects.platform.browser)
                implementation(projects.platform.networking)
                implementation(projects.games.dream.sharedCore)
                implementation(projects.games.dream.sharedProtocol)
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.websockets)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
            }
        }
        wasmJsMain.dependencies {
            implementation(libs.kotlinx.browser)
            implementation(libs.ktor.client.js)
        }
    }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateLocalAppConfig)
}

// A different assets host must also invalidate the generated webpack bundle.
tasks.withType<org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack>().configureEach {
    inputs.property("sharedAssetsOrigin", providers.environmentVariable("SHARED_ASSETS_ORIGIN").orElse(""))
    inputs.dir(rootProject.file("tooling/webpack"))
}
