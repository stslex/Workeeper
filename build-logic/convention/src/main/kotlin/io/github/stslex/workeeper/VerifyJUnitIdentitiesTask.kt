package io.github.stslex.workeeper

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.Files

/**
 * Typed Gradle task that verifies JUnit XML execution results against expected identities,
 * structural XML integrity, freshness timestamps, and optional suite/testcase floors.
 */
@DisableCachingByDefault(because = "JUnit XML identity and freshness verification never reuses prior runs")
abstract class VerifyJUnitIdentitiesTask : DefaultTask(), CiVerificationTask {

    init {
        outputs.upToDateWhen { false }
        classnamePrefix.convention("")
        nameSuffix.convention("")
        allowedSkipped.convention(emptySet())
        ignoreStale.convention(false)
    }

    @get:Input
    abstract val gateName: Property<String>

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val rosterFile: RegularFileProperty

    @get:Input
    @get:Optional
    abstract val rosterModule: Property<String>

    @get:Input
    abstract val classnamePrefix: Property<String>

    @get:Input
    abstract val nameSuffix: Property<String>

    @get:Input
    abstract val allowedSkipped: SetProperty<String>

    @get:Input
    @get:Optional
    abstract val minimumSuites: Property<Int>

    @get:Input
    @get:Optional
    abstract val minimumTestcases: Property<Int>

    @get:Input
    abstract val ignoreStale: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val resultSubdirPattern: Property<String>

    @get:Internal
    abstract val resultDirectories: ConfigurableFileCollection

    @get:Internal
    abstract val freshnessMarker: RegularFileProperty

    @get:Internal
    abstract val clock: Property<CiInvocationClock>

    @TaskAction
    fun verify() {
        val gate = gateName.get()
        val hasRoster = rosterFile.isPresent
        val hasFloor = minimumSuites.isPresent || minimumTestcases.isPresent
        require(hasRoster || hasFloor) {
            "$path: configure rosterFile or minimumSuites/minimumTestcases"
        }

        val freshAfterMillis = resolveFreshAfterMillis(gate)
        val suffix = nameSuffix.getOrElse("")
        val prefix = classnamePrefix.getOrElse("")
        val skipped = allowedSkipped.getOrElse(emptySet())
        val dirs = resolveResultDirectories()

        val expectedIdentities = if (hasRoster) {
            val module = rosterModule.orNull?.takeIf { it.isNotBlank() }
                ?: throw GradleException("$path: rosterModule must be set when rosterFile is provided")
            val roster = StrictJson.readRoster(rosterFile.get().asFile)
            val classMap = roster[module]
                ?: throw GradleException("$path: module '$module' not found in ${rosterFile.get().asFile}")
            classMap.flatMap { (classname, names) ->
                names.map { name -> classname to "$name$suffix" }
            }
        } else {
            emptyList()
        }

        val moduleLabel = rosterModule.orNull ?: gate
        val spec = JUnitIdentityVerifier.ModuleSpec(
            module = moduleLabel,
            resultsDirs = dirs,
            expectedIdentities = expectedIdentities,
            classnamePrefix = prefix,
            freshAfterMillis = freshAfterMillis,
            ignoreStale = ignoreStale.getOrElse(false),
            minimumSuites = minimumSuites.orNull,
            minimumTestcases = minimumTestcases.orNull,
            allowedSkipped = skipped,
        )

        try {
            val report = JUnitIdentityVerifier.verifyGate(gate, listOf(spec))
            logger.lifecycle(report.summary)
        } catch (error: JUnitIdentityVerifier.VerificationException) {
            throw GradleException(error.message ?: "$gate FAILED", error)
        }
    }

    private fun resolveFreshAfterMillis(gate: String): Long? {
        if (freshnessMarker.isPresent) {
            val marker = freshnessMarker.get().asFile
            if (!marker.isFile) {
                throw GradleException("$gate FAILED: execution-start marker $marker is missing")
            }
            return Files.getLastModifiedTime(marker.toPath()).toMillis()
        }
        return if (clock.isPresent) clock.get().startedAtMillis else null
    }

    private fun resolveResultDirectories(): List<File> {
        val pattern = resultSubdirPattern.orNull?.let(::Regex)
        val rawDirs = resultDirectories.files.sortedBy { it.path }
        if (pattern == null) return rawDirs
        return rawDirs.flatMap { parent ->
            parent.listFiles { child ->
                child.isDirectory && pattern.matches(child.name)
            }?.sortedBy { it.name }.orEmpty()
        }
    }
}
