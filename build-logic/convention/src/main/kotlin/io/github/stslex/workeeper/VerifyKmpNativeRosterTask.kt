package io.github.stslex.workeeper

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Verifies that every KMP subproject containing Native-executed tests is listed in
 * `gradle/kmp-native-identities.json` and every listed module still has Native tests.
 */
@DisableCachingByDefault(because = "Verifies evaluated project roster against tracked test source sets")
abstract class VerifyKmpNativeRosterTask : DefaultTask(), CiVerificationTask {

    init {
        outputs.upToDateWhen { false }
    }

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val rosterFile: RegularFileProperty

    @get:Input
    abstract val evaluatedKmpModules: MapProperty<String, Boolean>

    @TaskAction
    fun verify() {
        val roster = StrictJson.readRoster(rosterFile.get().asFile).keys
        val message = try {
            KmpNativeVerification.checkNativeRoster(roster, evaluatedKmpModules.get())
        } catch (error: IllegalStateException) {
            throw GradleException("Native roster verification failed: ${error.message}", error)
        } catch (error: IllegalArgumentException) {
            throw GradleException("Native roster verification failed: ${error.message}", error)
        }
        logger.lifecycle(message)
    }
}
