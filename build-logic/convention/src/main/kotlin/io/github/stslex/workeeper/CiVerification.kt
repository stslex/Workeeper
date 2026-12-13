package io.github.stslex.workeeper

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

internal fun Project.isCiVerification(): Boolean =
    providers.gradleProperty("ciVerification").map(String::toBoolean).getOrElse(false)

/** Marker interface for verification tasks that must never be skipped or cached under `-PciVerification=true`. */
interface CiVerificationTask

abstract class CiInvocationClock : BuildService<BuildServiceParameters.None> {
    val startedAtMillis: Long = System.currentTimeMillis()
}

internal fun Project.ciInvocationClock(): Provider<CiInvocationClock> =
    gradle.sharedServices.registerIfAbsent("workeeperCiInvocationClock", CiInvocationClock::class.java) {}

abstract class IosSimulatorSerial : BuildService<BuildServiceParameters.None>

internal fun Project.iosSimulatorSerial(): Provider<IosSimulatorSerial> =
    gradle.sharedServices.registerIfAbsent("workeeperIosSimulatorSerial", IosSimulatorSerial::class.java) {
        maxParallelUsages.set(1)
    }

internal fun Task.neverReuseOutputs() {
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("CI test execution is never cached") { true }
}
