// Scope the standard lifecycle tasks to this game's projects.
apply(plugin = "base")

tasks.named("check") {
    dependsOn("shared-core:jvmTest", "server:test")
}

tasks.named("assemble") {
    dependsOn("shared-core:jsBrowserProductionLibraryDistribution", "composeApp:wasmJsBrowserDistribution")
}

tasks.register<Exec>("syncCloudflareAssets") {
    group = "distribution"
    description = "Stage this game's files locally without deploying."
    dependsOn("build")
    workingDir(rootDir)
    commandLine("python3", "tools/build.py", project.name, "--skip-gradle")
    if (System.getenv("SHARED_ASSETS_ORIGIN").isNullOrBlank()) args("--standalone")
}
