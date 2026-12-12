plugins {
    base
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
}

val games = project(":games").childProjects.values

tasks.named("assemble") {
    dependsOn(games.map { "${it.path}:assemble" })
}

tasks.named("check") {
    dependsOn(games.map { "${it.path}:check" })
}
