package io.github.stslex.workeeper

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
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

    @get:Input
    abstract val requiredModules: ListProperty<String>

    @get:Internal
    abstract val repositoryRoot: DirectoryProperty

    @get:Internal
    abstract val clock: Property<CiInvocationClock>

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun verify() {
        val rowsRaw = StrictJson.parse(modelFile.get().asFile.readText(Charsets.UTF_8)) as? List<*>
            ?: throw GradleException("$path: expected JSON array in ${modelFile.get().asFile}")
        val binaries = KmpNativeVerification.deviceBinaries(
            repositoryRoot.get().asFile.toPath(),
            rowsRaw,
            requiredModules.get(),
            clock.orNull?.startedAtMillis,
        )

        val failures = mutableListOf<String>()
        for ((module, binary) in binaries) {
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val result = execOperations.exec {
                executable = "/usr/bin/vtool"
                args("-show-build", binary.toString())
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

        val total = binaries.size
        val passed = total - failures.size
        logger.lifecycle("$passed/$total fresh IOS device binaries")
        if (failures.isNotEmpty()) {
            throw GradleException("iOS device binary verification failed:\n${failures.joinToString("\n")}")
        }
    }
}
