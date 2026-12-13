package io.github.stslex.workeeper

import java.io.File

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
