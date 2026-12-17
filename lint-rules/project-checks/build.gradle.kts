plugins {
    kotlin("jvm") version libs.versions.kotlin.get()
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test { useJUnitPlatform() }

val repository = layout.projectDirectory.dir("../..").asFile.canonicalFile
val verbose = providers.gradleProperty("verbose").isPresent

fun registerCheck(name: String, entryPoint: String) = tasks.register<JavaExec>(name) {
    group = "verification"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set(entryPoint)
    workingDir = repository
    args(repository.absolutePath)
}

val wearSelfTest = registerCheck("wearTransportSelfTest", "WearTransportSelfTestKt")
val wearScan = registerCheck("wearTransportGate", "WearTransportGateKt")
wearScan.configure { mustRunAfter(wearSelfTest) }
val privacyScan = registerCheck("personalDataGate", "PersonalDataGateKt")
privacyScan.configure {
    if (verbose) args("--verbose")
}
val telemetry = registerCheck("verifyIosTelemetry", "IosTelemetryKt")
registerCheck("verifyAndroidApks", "AndroidApksKt")
tasks.check { dependsOn(wearSelfTest, wearScan, privacyScan, telemetry) }
