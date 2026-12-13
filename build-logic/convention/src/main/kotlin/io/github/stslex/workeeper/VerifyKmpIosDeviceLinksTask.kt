package io.github.stslex.workeeper

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.inject.Inject

/**
 * Inspects every linked `iosArm64` test executable from the evaluated verification model using
 * `/usr/bin/vtool -show-build` and ensures every binary is fresh, non-empty, and targets `IOS`.
 */
@DisableCachingByDefault(because = "Verifies fresh iosArm64 Mach-O test binaries on macOS")
abstract class VerifyKmpIosDeviceLinksTask : DefaultTask(), CiVerificationTask {

    init {
        outputs.upToDateWhen { false }
    }

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val modelFile: RegularFileProperty

    @get:Internal
    abstract val repositoryRoot: DirectoryProperty

    @get:Internal
    abstract val clock: Property<CiInvocationClock>

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun verify() {
        val root = repositoryRoot.get().asFile
        val rowsRaw = StrictJson.parse(modelFile.get().asFile.readText(Charsets.UTF_8)) as? List<*>
            ?: throw GradleException("$path: expected JSON array in ${modelFile.get().asFile}")
        require(rowsRaw.isNotEmpty()) { "$path: model contains no Native modules" }

        val freshThreshold = if (clock.isPresent) {
            (clock.get().startedAtMillis / 1_000L) * 1_000L
        } else {
            null
        }

        val failures = mutableListOf<String>()
        for (rawRow in rowsRaw) {
            val row = rawRow as? Map<*, *>
                ?: throw GradleException("$path: expected JSON object entry in ${modelFile.get().asFile}")
            val module = row["module"] as? String ?: "<unknown>"
            val relPath = row["deviceBinary"] as? String
            if (relPath.isNullOrBlank()) {
                failures += "$module: missing deviceBinary path"
                continue
            }
            val binary = root.resolve(relPath)
            if (!binary.isFile || binary.length() == 0L) {
                failures += "$module: missing or empty device binary $relPath"
                continue
            }
            val mtime = Files.getLastModifiedTime(binary.toPath()).toMillis()
            if (freshThreshold != null && mtime < freshThreshold) {
                failures += "$module: stale device binary $relPath (mtime=$mtime < freshAfter=$freshThreshold)"
                continue
            }
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val result = execOperations.exec {
                executable = "/usr/bin/vtool"
                args("-show-build", binary.absolutePath)
                standardOutput = stdout
                errorOutput = stderr
                isIgnoreExitValue = true
            }
            if (result.exitValue != 0) {
                failures += "$module: vtool failed (${result.exitValue}): ${stderr.toString(Charsets.UTF_8).trim()}"
                continue
            }
            val platforms = KmpNativeVerification.parseVtoolPlatforms(stdout.toString(Charsets.UTF_8))
            if (platforms != listOf("IOS")) {
                failures += "$module: expected IOS device binary, inspected $platforms"
            }
        }

        val total = rowsRaw.size
        val passed = total - failures.size
        logger.lifecycle("$passed/$total fresh IOS device binaries")
        if (failures.isNotEmpty()) {
            throw GradleException("iOS device binary verification failed:\n${failures.joinToString("\n")}")
        }
    }
}
