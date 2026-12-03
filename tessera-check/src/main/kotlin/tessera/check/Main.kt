package tessera.check

import java.io.File
import kotlin.system.exitProcess

/**
 * Checks Kotlin sources against the Tessera style rules.
 *
 * Usage: `tessera-check <dir>...`. Each directory is searched for `src/main` Kotlin files
 * (build output is skipped). Prints one line per finding and exits with 1 if there are any.
 */
fun main(args: Array<String>) {
    val roots = args.map(::File).ifEmpty { listOf(File(".")) }
    val base = File(".").canonicalFile
    val files = roots.flatMap { root ->
        root.walkTopDown()
            .onEnter { it.name != "build" && !it.name.startsWith(".") }
            .filter { it.isFile && it.extension == "kt" && "${File.separator}src${File.separator}main${File.separator}" in it.path }
            .toList()
    }.distinct().sorted()

    val findings = files.flatMap { file ->
        val path = file.canonicalFile.relativeToOrSelf(base).path
        Rules.check(path, file.readText())
    }

    findings.forEach(::println)
    if (findings.isEmpty()) {
        println("Tessera check: ${files.size} files follow the style rules.")
    } else {
        val byRule = findings.groupingBy { it.rule }.eachCount().entries.joinToString { "${it.value} ${it.key}" }
        println("\nTessera check: ${findings.size} problems in ${files.size} files ($byRule).")
        println("Rules are explained in AGENTS.md. Allow an intentional one with `// tessera-check: allow <rule>`.")
        exitProcess(1)
    }
}
