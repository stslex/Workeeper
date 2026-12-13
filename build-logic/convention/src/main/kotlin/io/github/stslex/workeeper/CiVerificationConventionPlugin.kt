package io.github.stslex.workeeper

import io.gitlab.arturbosch.detekt.Detekt
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.api.tasks.testing.Test

/**
 * Enforces non-cached, non-up-to-date execution for all test and verification tasks when
 * `-PciVerification=true` is active, cleans stale JUnit XML before each test run, and
 * registers the root host unit-test floor gate when configured.
 */
class CiVerificationConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        with(target) {
            require(this == rootProject) { "Apply workeeper.ci.verification to the root project only" }
            if (extensions.extraProperties.has(APPLIED_MARKER)) return
            extensions.extraProperties.set(APPLIED_MARKER, true)
            val clock = ciInvocationClock()
            val ciActive = isCiVerification()

            registerHostFloorTask()

            if (!ciActive) return

            allprojects {
                tasks.withType(AbstractTestTask::class.java).configureEach {
                    neverReuseOutputs()
                    usesService(clock)
                    val xmlDir = reports.junitXml.outputLocation
                    // GUARD: delete stale TEST-*.xml before execution so an unexpected empty run fails closed.
                    doFirst {
                        clock.get()
                        xmlDir.get().asFile
                            .listFiles { file -> file.isFile && file.name.endsWith(".xml") }
                            ?.forEach { it.delete() }
                    }
                }
                tasks.matching { it.name == "verifyEmulatorAcceptanceRunner" }.configureEach {
                    neverReuseOutputs()
                    usesService(clock)
                    doFirst { clock.get() }
                }
                tasks.withType(Test::class.java).configureEach {
                    // GUARD: repo1.maven.org rate-limits shared GitHub runner IPs with HTTP 429; default forked
                    // test workers to Google's Maven Central mirror so any unseeded Robolectric SDK still resolves.
                    val robolectricRepoUrl = providers.gradleProperty("robolectricRepoUrl")
                        .getOrElse(GCS_MAVEN_CENTRAL_MIRROR)
                    systemProperty(ROBOLECTRIC_REPO_URL_PROPERTY, robolectricRepoUrl)
                }
                tasks.withType(VerifyJUnitIdentitiesTask::class.java).configureEach {
                    this.clock.set(clock)
                    usesService(clock)
                }
                tasks.withType(VerifyKmpIosDeviceLinksTask::class.java).configureEach {
                    this.clock.set(clock)
                    usesService(clock)
                }
                tasks.configureEach {
                    if (this is CiVerificationTask) {
                        neverReuseOutputs()
                    }
                }
                try {
                    tasks.withType(Detekt::class.java).configureEach {
                        neverReuseOutputs()
                    }
                } catch (_: LinkageError) {
                    tasks.matching { it.name == "detekt" || it.name == "detektAndroidFactoryLookup" }.configureEach {
                        neverReuseOutputs()
                    }
                }
            }
        }
    }

    private fun Project.registerHostFloorTask() {
        val floorFile = layout.projectDirectory.file(HOST_FLOOR_PATH)
        if (!floorFile.asFile.isFile) return

        val floorText = providers.fileContents(floorFile).asText
        tasks.register("verifyHostUnitTestFloor", VerifyJUnitIdentitiesTask::class.java) {
            group = "verification"
            description = "Verifies repository-wide host unit-test suite and testcase floors."
            val floor = StrictJson.readHostFloorText(floorText.get(), HOST_FLOOR_PATH)
            gateName.set("Host unit-test floor")
            minimumSuites.set(floor.minimumSuites)
            minimumTestcases.set(floor.minimumTestcases)
            allowedSkipped.set(floor.allowedSkipped)
            ignoreStale.set(true)
            resultSubdirPattern.set(HOST_FLOOR_DIR_PATTERN)
            resultDirectories.from(subprojects.map { it.layout.buildDirectory.dir("test-results") })
            mustRunAfter(
                subprojects.map { subproject ->
                    subproject.tasks.matching { task ->
                        task is Test || task.name == "verifyEmulatorAcceptanceRunner"
                    }
                },
            )
        }
    }

    private companion object {
        const val APPLIED_MARKER = "workeeper.ci.verification.applied"
        const val HOST_FLOOR_PATH = "gradle/verification/host-unit-test-floor.json"
        const val HOST_FLOOR_DIR_PATTERN =
            "^(test|test(Dev|Store)?DebugUnitTest|testAndroidHostTest|verifyEmulatorAcceptanceRunner)$"
        const val ROBOLECTRIC_REPO_URL_PROPERTY = "robolectric.dependency.repo.url"
        const val GCS_MAVEN_CENTRAL_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2"
    }
}
