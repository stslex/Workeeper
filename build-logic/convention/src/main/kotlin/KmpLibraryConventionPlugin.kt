import AppExt.APP_PREFIX
import AppExt.findPluginId
import AppExt.findVersionInt
import AppExt.libs
import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension
import io.github.stslex.workeeper.CiVerificationConventionPlugin
import io.github.stslex.workeeper.ProveIosInstallEpochRelaunchTask
import io.github.stslex.workeeper.VerifyJUnitIdentitiesTask
import io.github.stslex.workeeper.ciInvocationClock
import io.github.stslex.workeeper.configureLintOptions
import io.github.stslex.workeeper.iosSimulatorSerial
import io.github.stslex.workeeper.isCiVerification
import io.github.stslex.workeeper.neverReuseOutputs
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

/**
 * Kotlin Multiplatform library convention: targets, CI task aliases, JUnit 5, detekt sources
 * and Android Lint. See documentation/feature-specs/kmp-phase-2-probes.md.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply {
                apply(libs.findPluginId("kotlinMultiplatform"))
                apply(libs.findPluginId("androidKmpLibrary"))
                // GUARD: AGP creates lint tasks on a KMP module only when the standalone
                // com.android.lint is co-applied; without it the module has no lint task.
                apply(libs.findPluginId("androidLint"))
                apply(libs.findPluginId("convention.lint"))
            }

            val kmpExtension = extensions.getByType(KotlinMultiplatformExtension::class.java)

            configureTargets(kmpExtension)
            configureCompilerOptions()
            configureHostTests()
            registerCiAliases()
            configureDetektSources(kmpExtension)
            configureAndroidFactoryLookupGate(kmpExtension)
            if (path == ":core:ui:mvi") {
                configureMviDetektScope(kmpExtension)
                registerMviIdentityTasks()
            }
            configureKmpContractScope(kmpExtension)
            registerSourceOwnership(kmpExtension)
            registerKmpDependencyEdges()
            registerVerificationExport()
            configureNativeCiExecution()
            rootProject.pluginManager.apply(CiVerificationConventionPlugin::class.java)
            if (path == ":app:common") {
                rootProject.pluginManager.apply(KmpVerificationConventionPlugin::class.java)
            }
        }
    }

    private fun Project.registerMviIdentityTasks() {
        tasks.register("verifyMviHostIdentities", VerifyJUnitIdentitiesTask::class.java) {
            group = "verification"
            description = "Verifies exact MVI Android-host test identities."
            gateName.set("MVI Android-host gate")
            rosterFile.set(rootProject.layout.projectDirectory.file("gradle/verification/mvi-host-identities.json"))
            rosterModule.set("core:ui:mvi")
            resultDirectories.from(layout.buildDirectory.dir("test-results/testAndroidHostTest"))
            dependsOn("testAndroidHostTest")
        }
        tasks.register("verifyMviDeviceIdentities", VerifyJUnitIdentitiesTask::class.java) {
            group = "verification"
            description = "Verifies exact MVI Android-device test identities."
            gateName.set("MVI Android-device gate")
            rosterFile.set(rootProject.layout.projectDirectory.file("gradle/verification/mvi-device-identities.json"))
            rosterModule.set("core:ui:mvi")
            resultDirectories.from(layout.buildDirectory.dir("outputs/androidTest-results/connected/androidMain"))
            freshnessMarker.set(rootProject.layout.projectDirectory.file("build/kmp-verification/mvi-device-test-start"))
            mustRunAfter("connectedAndroidDeviceTest")
        }
    }

    private fun Project.registerVerificationExport() {
        val module = path
        if (module.removePrefix(":") !in readKmpManifest(KMP_NATIVE_IDENTITIES) ||
            providers.systemProperty("os.name").get() != "Mac OS X"
        ) return
        val root = rootProject.layout.projectDirectory.asFile
        tasks.register("exportKmpProjectVerificationModel", ExportKmpProjectVerificationModel::class.java) {
            group = "verification"
            dependsOn("verifyKmpNativeTargets")
            val simulator = tasks.named("iosSimulatorArm64Test", KotlinNativeSimulatorTest::class.java).get()
            val link = tasks.named("linkDebugTestIosArm64", KotlinNativeLink::class.java).get()
            check(simulator.enabled && simulator.reports.junitXml.required.get() && link.enabled) {
                "$module: simulator test, JUnit results and device-link coverage must be enabled"
            }
            check(simulator.targetName == "iosSimulatorArm64" && link.processTests &&
                link.binary.target.name == "iosArm64"
            ) {
                "$module: expected a simulator execution and an IOS device test link"
            }
            moduleBuildDirectory.set(layout.buildDirectory.get().asFile.relativeTo(root).invariantSeparatorsPath)
            modulePath.set(module)
            simulatorTask.set(simulator.path)
            simulatorResults.set(simulator.reports.junitXml.outputLocation.get().asFile.relativeTo(root).invariantSeparatorsPath)
            simulatorBinary.set(simulator.executable.relativeTo(root).invariantSeparatorsPath)
            deviceLinkTask.set(link.path)
            deviceBinary.set(link.outputFile.get().relativeTo(root).invariantSeparatorsPath)
            output.set(layout.buildDirectory.file("kmp-verification/module.json"))
        }
        val simulator = tasks.named("iosSimulatorArm64Test", KotlinNativeSimulatorTest::class.java).get()
        val rosterKey = module.removePrefix(":")
        tasks.register("verifyIosSimulatorTestIdentities", VerifyJUnitIdentitiesTask::class.java) {
            group = "verification"
            description = "Verifies exact KMP iOS simulator test identities."
            gateName.set("native gate ($rosterKey)")
            rosterFile.set(rootProject.layout.projectDirectory.file(KMP_NATIVE_IDENTITIES))
            rosterModule.set(rosterKey)
            classnamePrefix.set("iosSimulatorArm64Test.")
            nameSuffix.set("[iosSimulatorArm64]")
            resultDirectories.from(simulator.reports.junitXml.outputLocation.get().asFile)
            dependsOn("iosSimulatorArm64Test")
        }
        if (module == ":app:ios") {
            val serial = rootProject.iosSimulatorSerial()
            tasks.register("proveIosInstallEpochRelaunch", ProveIosInstallEpochRelaunchTask::class.java) {
                group = "verification"
                description = "Proves installation epoch persists across two sequential simulator processes."
                binaryFile.set(simulator.executable)
                outputDirectory.set(layout.buildDirectory.dir("install-epoch-relaunch"))
                simulatorUdid.set(providers.environmentVariable("WORKEEPER_DATABASE_TEST_SIMULATOR"))
                installNonce.set(providers.environmentVariable("WORKEEPER_INSTALL_EPOCH_NONCE"))
                usesService(serial)
                dependsOn("linkDebugTestIosSimulatorArm64")
                mustRunAfter("iosSimulatorArm64Test")
            }
        }
    }

    private fun Project.configureNativeCiExecution() {
        val serial = rootProject.iosSimulatorSerial()
        val ci = rootProject.isCiVerification()
        val ownedDevice = if (ci) providers.environmentVariable("WORKEEPER_DATABASE_TEST_SIMULATOR").orNull else null
        tasks.withType<KotlinNativeSimulatorTest>().configureEach {
            usesService(serial)
            if (ownedDevice != null) {
                require(ownedDevice.isNotBlank()) { "Empty WORKEEPER_DATABASE_TEST_SIMULATOR" }
                device.set(ownedDevice)
                standalone.set(false)
                environment("SIMCTL_CHILD_WORKEEPER_DATABASE_TEST_SIMULATOR", ownedDevice)
            }
        }
        if (ci) {
            val clock = rootProject.ciInvocationClock()
            tasks.withType<KotlinNativeLink>().matching { it.name == "linkDebugTestIosArm64" }.configureEach {
                neverReuseOutputs()
                usesService(clock)
                doFirst { clock.get() }
            }
        }
    }

    private fun Project.configureTargets(kmpExtension: KotlinMultiplatformExtension) {
        // The AGP KMP plugin registers its DSL under the name "android" with no public
        // extension type, so it is reached by name and cast rather than by configure<T>().
        val androidDsl = (kmpExtension as ExtensionAware).extensions
            .getByName("android") as KotlinMultiplatformAndroidLibraryExtension

        // Same namespace rule as KotlinAndroid.configureKotlinAndroid's library branch.
        val moduleName = path.split(":")
            .drop(1)
            .joinToString(".")
            .replace("-", "_")

        androidDsl.apply {
            namespace = if (moduleName.isNotEmpty()) "$APP_PREFIX.$moduleName" else APP_PREFIX
            compileSdk = libs.findVersionInt("compileSdk")
            minSdk = libs.findVersionInt("minSdk")
            // Host (JVM) unit-test source set: src/androidHostTest. GUARD: withHostTest is
            // single-call, so every host-test option a module needs must be set here.
            withHostTest {
                isIncludeAndroidResources = true
            }
            // Device (instrumented) test source set: src/androidDeviceTest/kotlin. Also
            // single-call, and created unconditionally so a first test cannot land uncompiled.
            withDeviceTest {
                instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            // Parity with the Android convention; consumers' AAR metadata demands desugaring.
            enableCoreLibraryDesugaring = true
            configureLintOptions(lint)
        }

        val requiredNativeTargets = providers.fileContents(
            rootProject.layout.projectDirectory.file("gradle/kmp-native-targets.txt"),
        ).asText.get().lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        require(requiredNativeTargets.isNotEmpty() &&
            requiredNativeTargets.size == requiredNativeTargets.toSet().size
        ) {
            "gradle/kmp-native-targets.txt must contain a nonempty, unique target list"
        }
        for (name in requiredNativeTargets) {
            when (name) {
                "iosArm64" -> kmpExtension.iosArm64()
                "iosSimulatorArm64" -> kmpExtension.iosSimulatorArm64()
                else -> error("Unsupported Native target $name in gradle/kmp-native-targets.txt")
            }
        }
        tasks.register("verifyKmpNativeTargets", VerifyKmpNativeTargets::class.java) {
            group = "verification"
            requiredTargets.set(requiredNativeTargets)
            configuredTargets.set(kmpExtension.targets.withType<KotlinNativeTarget>().names)
        }
    }

    private fun Project.configureCompilerOptions() {
        tasks.withType<KotlinCompilationTask<*>>().configureEach {
            compilerOptions.freeCompilerArgs.addAll(
                "-Xexpect-actual-classes",
                // Repo-standard opt-ins, mirroring KotlinAndroid.configureKotlinAndroid.
                "-opt-in=kotlin.RequiresOptIn",
                "-opt-in=kotlin.uuid.ExperimentalUuidApi",
                "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
                "-opt-in=kotlin.time.ExperimentalTime",
            )
        }
        tasks.withType<KotlinJvmCompile>().configureEach {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
            // GUARD: the classic convention's -Xjvm-default=all ABI — `$default` helpers stay on
            // the interface and no DefaultImpls holder is emitted. Kotlin 2.4's default ENABLE
            // adds those holders without failing a compile. Proof that it reaches the module:
            // MviJvmAbiTest (core:ui:mvi) and ScreenSerializationTest (core:ui:navigation).
            compilerOptions.jvmDefault.set(JvmDefaultMode.NO_COMPATIBILITY)
        }
    }

    private fun Project.configureHostTests() {
        dependencies {
            // The desugared-runtime half of enableCoreLibraryDesugaring (configureTargets).
            add("coreLibraryDesugaring", libs.findLibrary("android-desugarJdkLibs").get())

            add("androidHostTestImplementation", platform(libs.findLibrary("junit-bom").get()))
            add("androidHostTestImplementation", libs.findLibrary("junit-jupiter").get())
            add("androidHostTestImplementation", libs.findLibrary("coroutine-test").get())
            add("androidHostTestRuntimeOnly", libs.findLibrary("junit-launcher").get())
        }

        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            systemProperty("junit.jupiter.extensions.autodetection.enabled", true)
            testLogging {
                events("passed", "skipped", "failed")
            }
        }
    }

    private fun Project.registerCiAliases() {
        tasks.register("testDebugUnitTest") {
            group = "verification"
            description =
                "Alias: runs this KMP module's host (JVM) tests under the repo-wide task name."
            dependsOn(tasks.withType<Test>())
        }
        // Without this alias the iOS target is absent from every CI task graph, so a broken
        // iosMain actual merges green; `assemble` builds klibs without linking binaries.
        tasks.register("assembleDebug") {
            group = "build"
            description =
                "Alias: builds every target of this KMP module (incl. iOS klibs) under the repo-wide task name."
            dependsOn("assemble")
        }
        // CI runs `./gradlew lintDebug`; the KMP module's lint reporting task is `lint`.
        tasks.register("lintDebug") {
            group = "verification"
            description =
                "Alias: runs this KMP module's lint reporting under the repo-wide task name."
            dependsOn("lint")
        }
        // The instrumented pair: CI invokes the Android-library spellings, while the AGP-KMP
        // tasks are assembleAndroidDeviceTest / connectedAndroidDeviceTest.
        tasks.register("assembleDebugAndroidTest") {
            group = "build"
            description =
                "Alias: assembles this KMP module's device-test APK under the repo-wide task name."
            dependsOn("assembleAndroidDeviceTest")
        }
        tasks.register("connectedDebugAndroidTest") {
            group = "verification"
            description =
                "Alias: runs this KMP module's device tests under the repo-wide task name."
            dependsOn("connectedAndroidDeviceTest")
        }
    }

    private fun Project.configureDetektSources(kmpExtension: KotlinMultiplatformExtension) {
        extensions.configure(DetektExtension::class.java) {
            val buildDirectory = layout.buildDirectory
            source.setFrom(
                provider {
                    kmpExtension.sourceSets
                        .flatMap { sourceSet -> sourceSet.kotlin.srcDirs }
                        .filterNot { dir -> dir.startsWith(buildDirectory.get().asFile) }
                },
            )
        }
    }
}
