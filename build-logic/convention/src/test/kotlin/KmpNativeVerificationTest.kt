import io.github.stslex.workeeper.IosInstallEpochReceipts
import io.github.stslex.workeeper.IosInstallEpochReceipts.LaunchEvidence
import io.github.stslex.workeeper.KmpNativeVerification
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class KmpNativeVerificationTest {

    @TempDir
    lateinit var fixture: File

    @Test
    fun rosterCheckPassesAndRejectsMissingOrExtraModules() {
        val pass = KmpNativeVerification.checkNativeRoster(
            roster = setOf("core:ui:kit", "app:ios"),
            evaluatedKmpModules = mapOf("core:ui:kit" to true, "app:ios" to true, "core:core" to false),
        )
        assertEquals("verified 2 Native roster modules", pass)

        val missingError = assertThrows(IllegalStateException::class.java) {
            KmpNativeVerification.checkNativeRoster(
                roster = setOf("core:ui:kit"),
                evaluatedKmpModules = mapOf("core:ui:kit" to true, "feature:extra" to true),
            )
        }
        assertTrue(missingError.message?.contains("feature:extra") == true, missingError.message)

        val extraError = assertThrows(IllegalStateException::class.java) {
            KmpNativeVerification.checkNativeRoster(
                roster = setOf("core:ui:kit", "core:core"),
                evaluatedKmpModules = mapOf("core:ui:kit" to true, "core:core" to false),
            )
        }
        assertTrue(extraError.message?.contains("core:core") == true, extraError.message)
    }

    @Test
    fun vtoolParserDistinguishesIosDeviceFromSimulator() {
        val deviceOutput = """
            Load command 8
                  cmd LC_BUILD_VERSION
              cmdsize 24
             platform IOS
               minos 16.0
                  sdk 26.5
        """.trimIndent()
        assertEquals(listOf("IOS"), KmpNativeVerification.parseVtoolPlatforms(deviceOutput))

        val simOutput = """
            Load command 8
                  cmd LC_BUILD_VERSION
              cmdsize 24
             platform IOSSIMULATOR
               minos 16.0
                  sdk 26.5
        """.trimIndent()
        assertEquals(listOf("IOSSIMULATOR"), KmpNativeVerification.parseVtoolPlatforms(simOutput))
    }

    @Test
    fun oneDeviceFileCannotStandInForAnEntireRoster() {
        fixture.resolve("settings.gradle.kts").writeText("rootProject.name = \"duplicate-device-output\"")
        fixture.resolve("build.gradle.kts").writeText(
            """
            import io.github.stslex.workeeper.VerifyKmpIosDeviceLinksTask
            plugins { id("workeeper.kmp.library") apply false }
            tasks.register<VerifyKmpIosDeviceLinksTask>("verifyLinks") {
                repositoryRoot.set(layout.projectDirectory)
                requiredModules.set(listOf(":first", ":second"))
                modelFile.set(layout.projectDirectory.file("model.json"))
            }
            """.trimIndent(),
        )
        fixture.resolve("model.json").writeText(
            """[{"module":":first","deviceBinary":"only.kexe"},{"module":":second","deviceBinary":"only.kexe"}]""",
        )
        fixture.resolve("only.kexe").writeText("must fail before invoking vtool")
        val result = runner(":verifyLinks").buildAndFail()
        assertEquals(TaskOutcome.FAILED, result.task(":verifyLinks")?.outcome, result.output)
        assertTrue(result.output.contains("same file as :first"), result.output)
        assertTrue(result.output.contains(":second: device binary only.kexe"), result.output)
        assertTrue("fresh IOS device binaries" !in result.output, result.output)
        assertTrue("/usr/bin/vtool" !in result.output, result.output)
    }

    @Test
    fun epochReceiptsPassAndRejectInvalidControls() {
        val udid = "11111111-2222-3333-4444-555555555555"
        val nonce = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val launch1 = "12345678-1234-4234-8234-1234567890ab"
        val launch2 = "87654321-4321-4321-8321-ba0987654321"
        val binHash = "a".repeat(64)
        val fileHash = "b".repeat(64)

        val valid1 = LaunchEvidence(
            launchId = launch1,
            startedNs = 100L,
            endedNs = 200L,
            exitCode = 0,
            binarySha256 = binHash,
            logText = sampleLog(udid, nonce, launch1, pid = 101, fileHash = fileHash),
        )
        val valid2 = LaunchEvidence(
            launchId = launch2,
            startedNs = 201L,
            endedNs = 300L,
            exitCode = 0,
            binarySha256 = binHash,
            logText = sampleLog(udid, nonce, launch2, pid = 202, fileHash = fileHash),
        )

        val summary = IosInstallEpochReceipts.validateRelaunch(udid, nonce, binHash, listOf(valid1, valid2))
        assertTrue(summary.contains("two exited Native processes"), summary)

        assertThrows(IllegalArgumentException::class.java) {
            IosInstallEpochReceipts.validateRelaunch(
                udid,
                nonce,
                binHash,
                listOf(valid1, valid2.copy(logText = sampleLog(udid, nonce, launch2, pid = 101, fileHash = fileHash))),
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            IosInstallEpochReceipts.validateRelaunch(
                udid,
                nonce,
                binHash,
                listOf(valid1, valid2.copy(binarySha256 = "c".repeat(64))),
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            IosInstallEpochReceipts.validateRelaunch(
                udid,
                nonce,
                binHash,
                listOf(
                    valid1,
                    valid2.copy(
                        logText = sampleLog(
                            udid,
                            nonce,
                            launch2,
                            pid = 202,
                            fileHash = fileHash,
                            deviceInPath = "99999999-9999-9999-9999-999999999999",
                        ),
                    ),
                ),
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            val doubledRun = valid1.logText + "\n[ RUN      ] ${IosInstallEpochReceipts.IDENTITY}\n"
            IosInstallEpochReceipts.validateRelaunch(udid, nonce, binHash, listOf(valid1.copy(logText = doubledRun), valid2))
        }
    }

    @Test
    fun verifyKmpNativeRosterFailsWhenModuleWithCommonTestIsMissingFromRoster() {
        setupRosterFixture()
        val task = ":verifyKmpNativeRoster"
        val roster = fixture.resolve("gradle/kmp-native-identities.json")
        val complete = roster.readBytes()
        assertEquals(TaskOutcome.SUCCESS, runner(task).build().task(task)?.outcome)
        try {
            roster.writeText("""{"app:common":{"pkg.CommonTest":["passes"]}}""")
            val result = runner(task).buildAndFail()
            assertEquals(TaskOutcome.FAILED, result.task(task)?.outcome, result.output)
            assertTrue(result.output.contains("app:missing"), result.output)
        } finally {
            roster.writeBytes(complete)
        }
        assertEquals(TaskOutcome.SUCCESS, runner(task).build().task(task)?.outcome)
    }

    @Test
    fun iosPrGraphRejectsMissingCompilesAndTransitiveRuntimeDependencies() {
        setupGraphFixture()
        val pr = ":compileKmpIosPrChecks"
        val full = ":verifyKmpIosSimulatorTests"
        val device = ":compileKmpIosDeviceTargets"
        val modules = listOf(":app:ios", ":kit")
        val commonTasks = setOf(":verifyKmpNativeRoster", ":exportKmpVerificationModel", device) +
            modules.flatMap { listOf("$it:compileKotlinIosArm64", "$it:exportKmpProjectVerificationModel") }
        val compiles = modules.map { "$it:compileTestKotlinIosSimulatorArm64" }
        val runtime = modules.flatMap {
            listOf("$it:linkDebugTestIosSimulatorArm64", "$it:iosSimulatorArm64Test", "$it:verifyIosSimulatorTestIdentities")
        }
        fun graph(vararg tasks: String): Set<String> {
            val output = runner(*tasks, "--dry-run").build().output
            return output.lineSequence().filter { it.startsWith(':') && it.endsWith(" SKIPPED") }
                .map { it.substringBefore(' ') }.toSet()
        }

        assertEquals(commonTasks + compiles + pr, graph(pr))
        assertEquals(commonTasks + compiles + runtime + ":app:ios:proveIosInstallEpochRelaunch" + full, graph(full, device))
        val missing = runner(pr, "--dry-run", "-x", ":kit:compileTestKotlinIosSimulatorArm64").buildAndFail()
        assertTrue(missing.output.contains("Missing or disabled iOS PR tasks: [:kit:compileTestKotlinIosSimulatorArm64]"))

        val kit = fixture.resolve("kit/build.gradle.kts")
        val original = kit.readBytes()
        try {
            kit.appendText("\ntasks.named(\"compileKotlinIosArm64\") { dependsOn(\"iosSimulatorArm64Test\") }\n")
            val unexpected = runner(pr, "--dry-run").buildAndFail()
            assertTrue(unexpected.output.contains("Unexpected iOS PR runtime tasks:"), unexpected.output)
            assertTrue(unexpected.output.contains(":kit:iosSimulatorArm64Test"), unexpected.output)
        } finally {
            kit.writeBytes(original)
        }
        assertEquals(commonTasks + compiles + pr, graph(pr))
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(fixture)
            .withGradleInstallation(File(System.getProperty("workeeper.gradleInstallation")))
            .withPluginClasspath()
            .withArguments(
                *arguments, "-PciVerification=true", "--rerun-tasks", "--no-build-cache",
                "--no-configuration-cache", "--full-stacktrace", "--console=plain",
            )

    private fun setupGraphFixture() {
        fixture.resolve("settings.gradle.kts").writeText("""include(":app:ios", ":kit")""")
        fixture.resolve("build.gradle.kts").writeText(
            """
            plugins { id("workeeper.kmp.library") apply false }
            apply<KmpVerificationConventionPlugin>()
            """.trimIndent(),
        )
        fixture.resolve("gradle").apply { mkdir() }.resolve("kmp-native-identities.json").writeText(
            """{"app:ios":{"pkg.AppTest":["passes"]},"kit":{"pkg.KitTest":["passes"]}}""",
        )
        // Stand in for Apple-only terminal tasks on Linux. Test the production aggregate and its resolved edges.
        for (module in listOf("app/ios", "kit")) {
            fixture.resolve(module).apply { mkdirs() }.resolve("build.gradle.kts").writeText(
                """
                tasks.register("exportKmpProjectVerificationModel")
                tasks.register("compileKotlinIosArm64")
                tasks.register("compileTestKotlinIosSimulatorArm64")
                tasks.register("linkDebugTestIosSimulatorArm64") { dependsOn("compileTestKotlinIosSimulatorArm64") }
                tasks.register("iosSimulatorArm64Test") { dependsOn("linkDebugTestIosSimulatorArm64") }
                tasks.register("verifyIosSimulatorTestIdentities") { dependsOn("iosSimulatorArm64Test") }
                if (path == ":app:ios") {
                    tasks.register("proveIosInstallEpochRelaunch") { dependsOn("linkDebugTestIosSimulatorArm64") }
                }
                """.trimIndent(),
            )
        }
    }

    private fun setupRosterFixture() {
        val repository = File(System.getProperty("workeeper.repository"))
        val gradleDir = fixture.resolve("gradle").apply { mkdir() }
        for (filename in listOf("libs.versions.toml", "kmp-native-targets.txt")) {
            repository.resolve("gradle/$filename").copyTo(gradleDir.resolve(filename))
        }
        gradleDir.resolve("kmp-native-identities.json").writeText(
            """
            {
              "app:common": {
                "pkg.CommonTest": ["passes"]
              },
              "app:missing": {
                "pkg.OtherTest": ["passes"]
              }
            }
            """.trimIndent(),
        )
        gradleDir.resolve("kmp-migration-source-sets.json").writeText("""{"app:common": ["commonMain"]}""")
        gradleDir.resolve("kmp-declaration-contracts.json").writeText("""{"app:common": []}""")
        gradleDir.resolve("kmp-preview-subjects.json").writeText("""{"app:common": []}""")
        gradleDir.resolve("kmp-migration-edges.json").writeText(
            """{"app:common": {"required": {"commonMainApi": ["org.example:dep"]}, "forbidden": {}}}""",
        )
        gradleDir.resolve("kmp-resource-contracts.json").writeText(
            """{"modules": {}, "removedKeys": [], "assetGroups": []}""",
        )

        fixture.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "roster-fixture"
            include(":lint-rules")
            include(":app:common")
            include(":app:missing")
            """.trimIndent(),
        )
        fixture.resolve("lint-rules").mkdir()
        fixture.resolve("build.gradle.kts").writeText("""plugins { id("workeeper.kmp.library") apply false }""")

        for (modulePath in listOf("app/common", "app/missing")) {
            val moduleDir = fixture.resolve(modulePath).apply { mkdirs() }
            moduleDir.resolve("build.gradle.kts").writeText("""plugins { id("workeeper.kmp.library") }""")
            moduleDir.resolve("src/commonMain/kotlin/Main.kt").apply {
                parentFile.mkdirs()
                writeText("package fixture\n")
            }
            moduleDir.resolve("src/commonTest/kotlin/SampleTest.kt").apply {
                parentFile.mkdirs()
                writeText("package fixture\n")
            }
        }
    }

    private fun sampleLog(
        udid: String,
        nonce: String,
        launchId: String,
        pid: Int,
        fileHash: String,
        deviceInPath: String = udid,
    ): String {
        val receipt =
            """{"nonce":"$nonce","launch":"$launchId","expected_udid":"$udid","actual_udid":"$udid","pid":$pid,"io_main":false,"path":"/Users/runner/Library/Developer/CoreSimulator/Devices/$deviceInPath/data/Containers/Data/Application/1234/Library/Application Support/WorkeeperInstallation/install_epoch","sha256":"$fileHash"}"""
        return """
            [==========] Running 1 test from 1 test case.
            [ RUN      ] ${IosInstallEpochReceipts.IDENTITY}
            ${IosInstallEpochReceipts.RECEIPT_PREFIX}$receipt
            [       OK ] ${IosInstallEpochReceipts.IDENTITY} (12 ms)
            [==========] 1 test from 1 test case ran.
            [  PASSED  ] 1 test.
        """.trimIndent()
    }
}
