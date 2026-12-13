package io.github.stslex.workeeper

import io.gitlab.arturbosch.detekt.Detekt
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.AbstractTestTask

/**
 * Enforces non-cached, non-up-to-date execution for all test and verification tasks when
 * `-PciVerification=true` is active, and cleans stale JUnit XML before each test run.
 */
class CiVerificationConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        with(target) {
            require(this == rootProject) { "Apply workeeper.ci.verification to the root project only" }
            val clock = ciInvocationClock()
            if (!isCiVerification()) return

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
}
