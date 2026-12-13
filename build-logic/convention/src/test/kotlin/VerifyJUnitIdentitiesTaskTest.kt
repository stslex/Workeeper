import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime

class VerifyJUnitIdentitiesTaskTest {

    @TempDir
    lateinit var fixture: File

    @Test
    fun passesFreshXmlAndFailsStaleXmlAgainstMarker() {
        setupFixture()
        val marker = fixture.resolve("start.marker")
        val xml = fixture.resolve("results/TEST-sample.xml")

        Files.setLastModifiedTime(marker.toPath(), FileTime.fromMillis(1_700_000_000_000L))
        Files.setLastModifiedTime(xml.toPath(), FileTime.fromMillis(1_700_000_005_000L))

        val passResult = runner("verifySampleIdentities").build()
        assertEquals(TaskOutcome.SUCCESS, passResult.task(":verifySampleIdentities")?.outcome, passResult.output)
        assertTrue(passResult.output.contains("Sample gate live:"), passResult.output)

        Files.setLastModifiedTime(marker.toPath(), FileTime.fromMillis(1_700_000_010_000L))
        val failResult = runner("verifySampleIdentities").buildAndFail()
        assertEquals(TaskOutcome.FAILED, failResult.task(":verifySampleIdentities")?.outcome, failResult.output)
        assertTrue(failResult.output.contains("stale XML"), failResult.output)
    }

    private fun setupFixture() {
        fixture.resolve("settings.gradle.kts").writeText("""rootProject.name = "verify-junit-fixture"""")
        fixture.resolve("roster.json").writeText(
            """
            {
              "sample:module": {
                "pkg.SampleTest": ["passes()"]
              }
            }
            """.trimIndent(),
        )
        val resultsDir = fixture.resolve("results").apply { mkdirs() }
        resultsDir.resolve("TEST-sample.xml").writeText(
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="passes()" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        fixture.resolve("start.marker").writeText("marker")

        fixture.resolve("build.gradle.kts").writeText(
            """
            import io.github.stslex.workeeper.VerifyJUnitIdentitiesTask

            plugins {
                id("workeeper.ci.verification")
            }

            tasks.register("verifySampleIdentities", VerifyJUnitIdentitiesTask::class.java) {
                gateName.set("Sample gate")
                rosterFile.set(layout.projectDirectory.file("roster.json"))
                rosterModule.set("sample:module")
                resultDirectories.from(layout.projectDirectory.dir("results"))
                freshnessMarker.set(layout.projectDirectory.file("start.marker"))
            }
            """.trimIndent(),
        )
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(fixture)
            .withGradleInstallation(File(System.getProperty("workeeper.gradleInstallation")))
            .withPluginClasspath()
            .withArguments(*arguments, "--no-configuration-cache", "--full-stacktrace", "--console=plain")
}
