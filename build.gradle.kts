plugins {
    id("com.android.application") version "8.5.1" apply false
    id("com.android.library") version "8.5.1" apply false
    id("org.jetbrains.kotlin.android") version "2.0.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.0" apply false
}

// Every Android module with unit tests has renders (see tessera-testing).
val renderModules = subprojects.filter { it.name != "tessera-check" && File(it.projectDir, "src/test").isDirectory }

tasks.register("render") {
    group = "tessera"
    description = "Renders Tessera screens and animation filmstrips to PNGs on this computer (no device needed)."
    dependsOn(renderModules.map { "${it.path}:testDebugUnitTest" })
    doLast {
        val images = renderModules
            .flatMap { module -> File(module.projectDir, "build/tessera-renders").listFiles().orEmpty().toList() }
            .filter { it.extension == "png" }
            .sortedBy { it.path }
        println("\nTessera renders (${images.size}):")
        images.forEach { println("  ${it.relativeTo(rootDir)}") }
    }
}

// The style checker: AGENTS.md rules (theme colours, square corners, Selawik, title case, no
// Material look-alikes) checked on every module's sources. Prints file:line findings with a fix.
tasks.register<JavaExec>("tesseraCheck") {
    group = "tessera"
    description = "Checks every module's Kotlin sources against the Tessera style rules."
    val checker = project(":tessera-check")
    dependsOn(":tessera-check:test")
    classpath = checker.extensions.getByType<SourceSetContainer>()["main"].runtimeClasspath
    mainClass.set("tessera.check.MainKt")
    workingDir = rootDir
    args = subprojects.filter { it != checker }.map { it.projectDir.relativeTo(rootDir).path }
}
