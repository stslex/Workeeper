package io.github.stslex.workeeper

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Pure verification helpers for the KMP Native module roster and `vtool` binary inspection. */
object KmpNativeVerification {

    val nativeTestSourceDirs: List<String> = listOf(
        "commonTest",
        "iosTest",
        "iosSimulatorArm64Test",
        "appleTest",
        "nativeTest",
    )

    /** Returns true when [projectDir] contains at least one regular file in a Native-executed test source set. */
    fun hasNativeTests(projectDir: File): Boolean =
        nativeTestSourceDirs.any { sourceSet ->
            val dir = File(projectDir, "src/$sourceSet")
            dir.isDirectory && dir.walkTopDown().any { it.isFile }
        }

    /**
     * Ensures [roster] matches the evaluated KMP modules that declare Native-executed tests.
     * Fails if any KMP module with Native tests is missing from [roster], or if any [roster] entry
     * is missing, non-KMP, or contains no Native test files.
     */
    fun checkNativeRoster(roster: Set<String>, evaluatedKmpModules: Map<String, Boolean>): String {
        require(roster.isNotEmpty()) { "Expected a nonempty Native roster" }
        val extraWithTests = evaluatedKmpModules
            .filter { (module, hasTests) -> hasTests && module !in roster }
            .keys
            .sorted()
        val missingOrNonKmp = (roster - evaluatedKmpModules.keys).sorted()
        val missingTests = roster
            .filter { evaluatedKmpModules[it] == false }
            .sorted()

        val failures = buildList {
            if (extraWithTests.isNotEmpty()) {
                add("KMP modules with Native tests missing from roster: $extraWithTests")
            }
            if (missingOrNonKmp.isNotEmpty()) {
                add("Roster modules missing or not applying KMP: $missingOrNonKmp")
            }
            if (missingTests.isNotEmpty()) {
                add("Roster modules with no Native test sources: $missingTests")
            }
        }
        check(failures.isEmpty()) { failures.joinToString("\n") }
        return "verified ${roster.size} Native roster modules"
    }

    fun deviceBinaries(
        repositoryRoot: Path,
        rows: List<*>,
        requiredModules: List<String>,
        freshAfterMillis: Long?,
    ): Map<String, Path> {
        val models = rows.map { it as? Map<*, *> ?: throw IllegalArgumentException("Expected a Native module object") }
        val modules = models.map { it["module"] }
        require(requiredModules.isNotEmpty() && modules == requiredModules) {
            "Expected Native modules $requiredModules, got $modules"
        }
        val root = repositoryRoot.toRealPath()
        return buildMap {
            for ((index, module) in requiredModules.withIndex()) {
                val raw = models[index]["deviceBinary"] as? String
                require(!raw.isNullOrBlank() && raw.none { it < ' ' }) { "$module: invalid deviceBinary path" }
                val relative = Path.of(raw)
                require(!relative.isAbsolute && relative.none { it.toString() == ".." }) {
                    "$module: expected a checkout-relative device binary, got $raw"
                }
                val binary = try {
                    root.resolve(relative).toRealPath()
                } catch (error: IOException) {
                    throw IllegalArgumentException("$module: cannot resolve device binary $raw", error)
                }
                require(binary.startsWith(root)) { "$module: device binary $raw leaves the checkout ($binary)" }
                require(Files.isRegularFile(binary) && Files.size(binary) > 0) {
                    "$module: missing or empty device binary $raw"
                }
                // Distinct real paths may still name the same hard-linked executable.
                for ((owner, output) in this) {
                    require(!Files.isSameFile(output, binary)) {
                        "$module: device binary $raw ($binary) is the same file as $owner ($output)"
                    }
                }
                val mtime = Files.getLastModifiedTime(binary).toMillis()
                require(freshAfterMillis == null || mtime >= freshAfterMillis) {
                    "$module: stale device binary $raw (mtime=$mtime < freshAfter=$freshAfterMillis)"
                }
                put(module, binary)
            }
        }
    }

    /** Extracts Mach-O platform tokens (e.g. `IOS`, `IOSSIMULATOR`) from `/usr/bin/vtool -show-build` output. */
    fun parseVtoolPlatforms(vtoolOutput: String): List<String> =
        vtoolOutput.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size == 2 && parts[0] == "platform") parts[1] else null
            }
            .toList()
}
