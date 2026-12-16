import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class CiVerificationAntiVacuityTest {

    @TempDir
    lateinit var fixture: File

    @Test
    fun ciVerificationForcesTestExecutionWhileKeepingCompilationCached() {
        setupJvmFixture()

        val ciRun1 = runner("test", "-PciVerification=true", "--build-cache", "--no-configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, ciRun1.task(":compileJava")?.outcome, ciRun1.output)
        assertEquals(TaskOutcome.SUCCESS, ciRun1.task(":test")?.outcome, ciRun1.output)

        val xmlFile = fixture.resolve("build/test-results/test/TEST-fixture.SampleTest.xml")
        assertTrue(xmlFile.isFile, "Expected JUnit XML at $xmlFile")
        val firstMtime = Files.getLastModifiedTime(xmlFile.toPath()).toMillis()

        // Ensure a measurable filesystem timestamp delta even on coarse-granularity filesystems.
        Thread.sleep(1_100)

        val ciRun2 = runner("test", "-PciVerification=true", "--build-cache", "--no-configuration-cache").build()
        val compileOutcome = ciRun2.task(":compileJava")?.outcome
        assertTrue(
            compileOutcome == TaskOutcome.UP_TO_DATE || compileOutcome == TaskOutcome.FROM_CACHE,
            "Expected :compileJava UP-TO-DATE or FROM-CACHE, got $compileOutcome\n${ciRun2.output}",
        )
        assertEquals(TaskOutcome.SUCCESS, ciRun2.task(":test")?.outcome, ciRun2.output)
        val secondMtime = Files.getLastModifiedTime(xmlFile.toPath()).toMillis()
        assertTrue(
            secondMtime > firstMtime,
            "Expected refreshed JUnit XML timestamp ($secondMtime > $firstMtime)",
        )

        val localRun1 = runner("test", "--build-cache", "--no-configuration-cache").build()
        assertEquals(TaskOutcome.SUCCESS, localRun1.task(":test")?.outcome, localRun1.output)

        val localRun2 = runner("test", "--build-cache", "--no-configuration-cache").build()
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            localRun2.task(":test")?.outcome,
            "Local run without -PciVerification should stay incremental\n${localRun2.output}",
        )
    }

    @Test
    fun ciVerificationConfiguresRobolectricMirrorInTestWorkersOnly() {
        setupJvmFixture()

        val localRun = runner(
            "test",
            "-PexpectedRobolectricRepoUrl=UNSET",
            "--build-cache",
            "--no-configuration-cache",
        ).build()
        assertEquals(TaskOutcome.SUCCESS, localRun.task(":test")?.outcome, localRun.output)

        val defaultMirrorRun = runner(
            "test",
            "-PciVerification=true",
            "-PexpectedRobolectricRepoUrl=https://maven-central.storage-download.googleapis.com/maven2",
            "--build-cache",
            "--no-configuration-cache",
        ).build()
        assertEquals(TaskOutcome.SUCCESS, defaultMirrorRun.task(":test")?.outcome, defaultMirrorRun.output)

        val overrideMirrorRun = runner(
            "test",
            "-PciVerification=true",
            "-ProbolectricRepoUrl=https://example.invalid/maven2",
            "-PexpectedRobolectricRepoUrl=https://example.invalid/maven2",
            "--build-cache",
            "--no-configuration-cache",
        ).build()
        assertEquals(TaskOutcome.SUCCESS, overrideMirrorRun.task(":test")?.outcome, overrideMirrorRun.output)
    }

    private fun setupJvmFixture() {
        val classpathEntries = System.getProperty("workeeper.junitClasspath")
            .split(File.pathSeparator)
            .filter(String::isNotBlank)
        fixture.resolve("junit-classpath.txt").writeText(classpathEntries.joinToString("\n"))

        fixture.resolve("settings.gradle.kts").writeText(
            """
            rootProject.name = "ci-verification-fixture"
            buildCache {
                local {
                    directory = file("local-build-cache")
                }
            }
            """.trimIndent(),
        )

        fixture.resolve("build.gradle.kts").writeText(
            """
            plugins {
                java
                id("workeeper.ci.verification")
            }

            val junitClasspath = files(file("junit-classpath.txt").readLines().filter(String::isNotBlank))
            dependencies {
                testImplementation(junitClasspath)
                testRuntimeOnly(junitClasspath)
            }

            tasks.test {
                useJUnitPlatform()
                systemProperty(
                    "expected.robolectric.repo.url",
                    providers.gradleProperty("expectedRobolectricRepoUrl").orElse("").get(),
                )
            }
            """.trimIndent(),
        )

        val mainFile = fixture.resolve("src/main/java/fixture/Sample.java")
        mainFile.parentFile.mkdirs()
        mainFile.writeText(
            """
            package fixture;

            public final class Sample {
                public static int add(int a, int b) {
                    return a + b;
                }
            }
            """.trimIndent(),
        )

        val testFile = fixture.resolve("src/test/java/fixture/SampleTest.java")
        testFile.parentFile.mkdirs()
        testFile.writeText(
            """
            package fixture;

            import org.junit.jupiter.api.Test;
            import static org.junit.jupiter.api.Assertions.assertEquals;

            class SampleTest {
                @Test
                void passes() {
                    assertEquals(2, Sample.add(1, 1));
                    String expected = System.getProperty("expected.robolectric.repo.url", "");
                    if (!expected.isEmpty()) {
                        String actual = System.getProperty("robolectric.dependency.repo.url");
                        assertEquals("UNSET".equals(expected) ? null : expected, actual);
                    }
                }
            }
            """.trimIndent(),
        )
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(fixture)
            .withGradleInstallation(File(System.getProperty("workeeper.gradleInstallation")))
            .withPluginClasspath()
            .withArguments(*arguments, "--full-stacktrace", "--console=plain")
}
