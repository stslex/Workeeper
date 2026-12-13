package io.github.stslex.workeeper

import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject

/**
 * Runs `:app:ios`'s `IosInstallEpochSourceTest` across two sequential simulator processes on the
 * CI-owned simulator and verifies distinct PIDs, launch IDs, owned sandbox path, and matching digest.
 */
@DisableCachingByDefault(because = "Executes two live simulator processes on the owned simulator")
abstract class ProveIosInstallEpochRelaunchTask : DefaultTask(), CiVerificationTask {

    init {
        outputs.upToDateWhen { false }
    }

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val binaryFile: RegularFileProperty

    @get:Input
    @get:Optional
    abstract val simulatorUdid: Property<String>

    @get:Input
    @get:Optional
    abstract val installNonce: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun prove() {
        val simulator = simulatorUdid.orNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException("$path: WORKEEPER_DATABASE_TEST_SIMULATOR is required")
        val nonce = installNonce.orNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException("$path: WORKEEPER_INSTALL_EPOCH_NONCE is required")
        val binary = binaryFile.get().asFile
        if (!binary.isFile || binary.length() == 0L) {
            throw GradleException("$path: simulator executable is missing or empty: $binary")
        }

        val outDir = outputDirectory.get().asFile
        outDir.deleteRecursively()
        outDir.mkdirs()

        val startedNs = System.nanoTime()
        outDir.resolve("run.json").writeText(
            JsonOutput.prettyPrint(
                JsonOutput.toJson(
                    linkedMapOf(
                        "started_ns" to startedNs,
                        "simulator" to simulator,
                        "nonce" to nonce,
                    ),
                ),
            ) + "\n",
        )

        val binaryDigest = sha256(binary)
        val launches = (1..2).map { index ->
            runSingleLaunch(index, simulator, nonce, binary, binaryDigest, outDir)
        }

        val summary = try {
            IosInstallEpochReceipts.validateRelaunch(
                simulator = simulator,
                nonce = nonce,
                expectedBinarySha256 = binaryDigest,
                launches = launches,
            )
        } catch (error: IllegalArgumentException) {
            throw GradleException(error.message ?: "installation epoch relaunch failed", error)
        }
        logger.lifecycle(summary)
    }

    private fun runSingleLaunch(
        index: Int,
        simulator: String,
        nonce: String,
        binary: File,
        binaryDigest: String,
        outDir: File,
    ): IosInstallEpochReceipts.LaunchEvidence {
        val launchId = UUID.randomUUID().toString()
        val cmd = listOf(
            "xcrun",
            "simctl",
            "spawn",
            simulator,
            binary.absolutePath,
            "--ktest_filter=${IosInstallEpochReceipts.IDENTITY}",
            "--ktest_logger=GTEST",
        )
        val stdout = ByteArrayOutputStream()
        val launchStart = System.nanoTime()
        val result = execOperations.exec {
            commandLine(cmd)
            environment("SIMCTL_CHILD_WORKEEPER_DATABASE_TEST_SIMULATOR", simulator)
            environment("SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_NONCE", nonce)
            environment("SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_LAUNCH", launchId)
            standardOutput = stdout
            errorOutput = stdout
            isIgnoreExitValue = true
        }
        val launchEnd = System.nanoTime()

        val logText = stdout.toString(Charsets.UTF_8)
        val logFile = outDir.resolve("launch-$index.log")
        logFile.writeText(logText)
        val logDigest = sha256(logFile)

        val row = linkedMapOf<String, Any?>(
            "launch" to launchId,
            "started_ns" to launchStart,
            "ended_ns" to launchEnd,
            "exit_code" to result.exitValue,
            "binary_sha256" to binaryDigest,
            "log_sha256" to logDigest,
            "identity" to IosInstallEpochReceipts.IDENTITY,
            "command" to cmd,
        )
        if (result.exitValue == 0) {
            row["storage"] = IosInstallEpochReceipts.parseSingleCaseReceipt(logText)
        }
        outDir.resolve("launch-$index.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(row)) + "\n")

        if (result.exitValue != 0) {
            throw GradleException("installation epoch relaunch: launch $index failed (${result.exitValue}); see $logFile")
        }
        return IosInstallEpochReceipts.LaunchEvidence(
            launchId = launchId,
            startedNs = launchStart,
            endedNs = launchEnd,
            exitCode = result.exitValue,
            binarySha256 = binaryDigest,
            logText = logText,
        )
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
}
