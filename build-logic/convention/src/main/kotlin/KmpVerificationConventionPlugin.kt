import io.github.stslex.workeeper.KmpNativeVerification
import io.github.stslex.workeeper.VerifyKmpIosDeviceLinksTask
import io.github.stslex.workeeper.VerifyKmpNativeRosterTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

internal const val KMP_NATIVE_IDENTITIES = "gradle/kmp-native-identities.json"

class KmpVerificationConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        with(target) {
            require(this == rootProject) { "Apply KMP verification to the root project" }
            pluginManager.apply(KmpResourceVerificationPlugin::class.java)
            val iosHostBoundary = registerIosHostDependencyBoundary()
            val modulesList = nativeModules().toList()

            tasks.register("verifyKmpMigrationContracts") {
                dependsOn(iosHostBoundary)
                dependsOn("verifyKmpResourceContracts")
                group = "verification"
                val sourceOwners = nativeModules() + "feature:app-dialogs:api"
                val dependencyOwners = sourceOwners + "app:app"
                checkCoverage(KMP_SOURCE_OWNERSHIP, sourceOwners)
                checkCoverage(KMP_DECLARATION_CONTRACTS, sourceOwners)
                checkCoverage(KMP_PREVIEW_SUBJECTS, sourceOwners)
                checkCoverage(KMP_DEPENDENCY_EDGES, dependencyOwners)
                for (name in sourceOwners) {
                    val module = ":$name"
                    check(findProject(module) != null) { "Required KMP module $module is missing" }
                    dependsOn("$module:verifyKmpSourceOwnership")
                }
                for (name in dependencyOwners) {
                    val module = ":$name"
                    check(findProject(module) != null) { "Required dependency owner $module is missing" }
                    dependsOn("$module:verifyKmpDependencyEdges")
                }
            }
            val exportModelTask = tasks.register("exportKmpVerificationModel", ExportKmpVerificationModel::class.java) {
                group = "verification"
                val modules = modulesList.map { name -> ":$name" }
                requiredModules.set(modules)
                for (module in modules) {
                    val required = findProject(module)
                        ?: error("Required Native module $module is missing from the evaluated build")
                    dependsOn("$module:exportKmpProjectVerificationModel")
                    moduleModels.from(required.layout.buildDirectory.file("kmp-verification/module.json"))
                }
                output.set(layout.buildDirectory.file("kmp-verification/model.json"))
            }

            val rosterTask = tasks.register("verifyKmpNativeRoster", VerifyKmpNativeRosterTask::class.java) {
                group = "verification"
                description =
                    "Verifies that every KMP module with Native tests is declared in $KMP_NATIVE_IDENTITIES."
                rosterFile.set(layout.projectDirectory.file(KMP_NATIVE_IDENTITIES))
            }
            gradle.projectsEvaluated {
                rosterTask.configure {
                    evaluatedKmpModules.set(
                        subprojects
                            .filter { it.pluginManager.hasPlugin("org.jetbrains.kotlin.multiplatform") }
                            .associate { subproject ->
                                subproject.path.removePrefix(":") to
                                    KmpNativeVerification.hasNativeTests(subproject.projectDir)
                            },
                    )
                }
            }

            val deviceCompiles = modulesList.map { ":$it:compileKotlinIosArm64" }
            val deviceTargets = tasks.register("compileKmpIosDeviceTargets") {
                group = "verification"
                description = "Compiles iosArm64 targets across all KMP Native roster modules."
                dependsOn(deviceCompiles)
            }

            val simulatorCompiles = modulesList.map { ":$it:compileTestKotlinIosSimulatorArm64" }
            tasks.register("compileKmpIosPrChecks") {
                group = "verification"
                description = "Compiles device targets and simulator test sources without linking or running tests."
                dependsOn(rosterTask, exportModelTask, deviceTargets)
                dependsOn(simulatorCompiles)
            }
            // Reject transitive test dependencies before any task can launch a simulator.
            gradle.taskGraph.whenReady {
                if (!hasTask(":compileKmpIosPrChecks")) return@whenReady
                val required = listOf(":verifyKmpNativeRoster", ":exportKmpVerificationModel", ":compileKmpIosDeviceTargets") +
                    deviceCompiles + simulatorCompiles
                val missing = required - allTasks.filter { it.enabled }.map { it.path }.toSet()
                check(missing.isEmpty()) { "Missing or disabled iOS PR tasks: $missing" }
                val runtime = allTasks.filter {
                    it is AbstractTestTask || it is KotlinNativeLink && it.processTests ||
                        it.name in setOf(
                            "linkDebugTestIosArm64", "linkDebugTestIosSimulatorArm64", "iosSimulatorArm64Test",
                            "verifyIosSimulatorTestIdentities", "proveIosInstallEpochRelaunch", "verifyKmpIosSimulatorTests",
                        )
                }
                check(runtime.isEmpty()) { "Unexpected iOS PR runtime tasks: ${runtime.map { it.path }}" }
                logger.lifecycle("Verified iOS PR graph for ${modulesList.size} modules without test links or execution")
            }

            tasks.register("verifyKmpIosSimulatorTests") {
                group = "verification"
                description = "Runs all KMP iOS simulator suites, identity checks, and 2-process epoch proof."
                dependsOn(rosterTask, exportModelTask)
                dependsOn(modulesList.map { name -> ":$name:verifyIosSimulatorTestIdentities" })
                dependsOn(":app:ios:proveIosInstallEpochRelaunch")
            }

            tasks.register("verifyKmpIosDeviceLinks", VerifyKmpIosDeviceLinksTask::class.java) {
                group = "verification"
                description = "Links and verifies all KMP iosArm64 test binaries with vtool."
                dependsOn(exportModelTask)
                dependsOn(modulesList.map { name -> ":$name:linkDebugTestIosArm64" })
                modelFile.set(exportModelTask.flatMap { it.output })
                requiredModules.set(exportModelTask.flatMap { it.requiredModules })
                repositoryRoot.set(layout.projectDirectory)
            }
        }
    }

    private fun Project.nativeModules(): Set<String> {
        val modules = readKmpManifest(KMP_NATIVE_IDENTITIES).keys.map { it as String }.toSet()
        check(modules.isNotEmpty()) { "Expected a nonempty Native module roster" }
        return modules
    }

    private fun Project.checkCoverage(manifest: String, required: Set<String>) {
        val actual = readKmpManifest(manifest).keys.map { it as String }.toSet()
        val missing = (required - actual).sorted()
        val extra = (actual - required).sorted()
        check(missing.isEmpty() && extra.isEmpty()) {
            "$manifest covers ${actual.size} of ${required.size} expected modules, " +
                "missing=$missing (${missing.size}), extra=$extra (${extra.size})"
        }
    }
}
