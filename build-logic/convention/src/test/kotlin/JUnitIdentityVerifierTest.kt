import io.github.stslex.workeeper.JUnitIdentityVerifier
import io.github.stslex.workeeper.JUnitIdentityVerifier.ModuleSpec
import io.github.stslex.workeeper.JUnitIdentityVerifier.VerificationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime

class JUnitIdentityVerifierTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun passesValidRosterAndAllowsExtraSuccessfulCases() {
        val dir = writeXml(
            "TEST-sample.xml",
            """
            <testsuite name="Sample" tests="2" skipped="0" failures="0" errors="0">
              <testcase name="expectedOne[iosSimulatorArm64]" classname="iosSimulatorArm64Test.pkg.SampleTest" time="0.01"/>
              <testcase name="extraCase[iosSimulatorArm64]" classname="iosSimulatorArm64Test.pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )

        val report = JUnitIdentityVerifier.verifyGate(
            "native gate",
            listOf(
                ModuleSpec(
                    module = "core:ui:kit",
                    resultsDirs = listOf(dir),
                    expectedIdentities = listOf("pkg.SampleTest" to "expectedOne[iosSimulatorArm64]"),
                    classnamePrefix = "iosSimulatorArm64Test.",
                ),
            ),
        )
        assertTrue(report.summary.contains("1 suites / 2 testcases"), report.summary)
    }

    @Test
    fun rejectsZeroTestcaseXml() {
        val dir = writeXml("TEST-empty.xml", """<testsuite name="Empty" tests="0" skipped="0" failures="0" errors="0"/>""")
        assertFailsWith("no <testcase>") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(dir), expectedIdentities = listOf("A" to "b")),
            )
        }
    }

    @Test
    fun rejectsMissingExpectedIdentity() {
        val dir = writeXml(
            "TEST-sample.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="other" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        assertFailsWith("expected exactly one testcase") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(dir), expectedIdentities = listOf("pkg.SampleTest" to "needed")),
            )
        }
    }

    @Test
    fun rejectsDuplicateIdentityWithinDirectory() {
        val dir = writeXml(
            "TEST-dup.xml",
            """
            <testsuite name="Sample" tests="2" skipped="0" failures="0" errors="0">
              <testcase name="dup" classname="pkg.SampleTest" time="0.01"/>
              <testcase name="dup" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        assertFailsWith("duplicate testcase identities") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(dir), expectedIdentities = listOf("pkg.SampleTest" to "dup")),
            )
        }
    }

    @Test
    fun rejectsCompensatingSuiteCounts() {
        val dir = tempDir.resolve("comp").apply { mkdirs() }
        dir.resolve("TEST-one.xml").writeText(
            """
            <testsuite name="One" tests="2" skipped="0" failures="0" errors="0">
              <testcase name="a" classname="pkg.One" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        dir.resolve("TEST-two.xml").writeText(
            """
            <testsuite name="Two" tests="0" skipped="0" failures="0" errors="0">
              <testcase name="b" classname="pkg.Two" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        assertFailsWith("inconsistent XML") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(
                    module = "m:a",
                    resultsDirs = listOf(dir),
                    expectedIdentities = listOf("pkg.One" to "a", "pkg.Two" to "b"),
                ),
            )
        }
    }

    @Test
    fun rejectsNegativeCount() {
        val dir = writeXml(
            "TEST-neg.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="-1" errors="0">
              <testcase name="a" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        assertFailsWith("negative failures=-1") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(dir), expectedIdentities = listOf("pkg.SampleTest" to "a")),
            )
        }
    }

    @Test
    fun rejectsUnexpectedSkipButAllowsAllowlistedSkip() {
        val dir = writeXml(
            "TEST-skip.xml",
            """
            <testsuite name="Sample" tests="2" skipped="1" failures="0" errors="0">
              <testcase name="passes" classname="pkg.SampleTest" time="0.01"/>
              <testcase name="skippedCase" classname="pkg.SampleTest" time="0.0">
                <skipped/>
              </testcase>
            </testsuite>
            """.trimIndent(),
        )
        assertFailsWith("unexpected skipped testcase") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(dir), expectedIdentities = listOf("pkg.SampleTest" to "passes")),
            )
        }

        val verdict = JUnitIdentityVerifier.verifyModule(
            ModuleSpec(
                module = "m:a",
                resultsDirs = listOf(dir),
                expectedIdentities = listOf("pkg.SampleTest" to "passes"),
                allowedSkipped = setOf("pkg.SampleTest#skippedCase"),
            ),
        )
        assertEquals(1, verdict.skipped)
    }

    @Test
    fun rejectsFailureChildAndErrorAttribute() {
        val failureDir = writeXml(
            "TEST-fail.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="a" classname="pkg.SampleTest" time="0.01">
                <failure message="boom"/>
              </testcase>
            </testsuite>
            """.trimIndent(),
            subDir = "fail",
        )
        assertFailsWith("carries a <failure> element") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(failureDir), expectedIdentities = listOf("pkg.SampleTest" to "a")),
            )
        }

        val errorDir = writeXml(
            "TEST-err.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="1">
              <testcase name="a" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "err",
        )
        assertFailsWith("errors=1, expected 0") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(errorDir), expectedIdentities = listOf("pkg.SampleTest" to "a")),
            )
        }
    }

    @Test
    fun rejectsStaleXmlInRosterMode() {
        val dir = writeXml(
            "TEST-stale.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="a" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
        )
        val xml = dir.resolve("TEST-stale.xml")
        Files.setLastModifiedTime(xml.toPath(), FileTime.fromMillis(1_700_000_000_000L))
        assertFailsWith("stale XML") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(
                    module = "m:a",
                    resultsDirs = listOf(dir),
                    expectedIdentities = listOf("pkg.SampleTest" to "a"),
                    freshAfterMillis = 1_700_000_010_000L,
                ),
            )
        }
    }

    @Test
    fun floorModeIgnoresStaleFilesAndEnforcesFloorOnFreshOnly() {
        val staleDir = writeXml(
            "TEST-stale.xml",
            """
            <testsuite name="Stale" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="old" classname="pkg.OldTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "floor-stale",
        )
        Files.setLastModifiedTime(staleDir.resolve("TEST-stale.xml").toPath(), FileTime.fromMillis(1_700_000_000_000L))

        val freshDir = writeXml(
            "TEST-fresh.xml",
            """
            <testsuite name="Fresh" tests="2" skipped="0" failures="0" errors="0">
              <testcase name="one" classname="pkg.FreshTest" time="0.01"/>
              <testcase name="two" classname="pkg.FreshTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "floor-fresh",
        )
        Files.setLastModifiedTime(freshDir.resolve("TEST-fresh.xml").toPath(), FileTime.fromMillis(1_700_000_020_000L))

        val passingVerdict = JUnitIdentityVerifier.verifyModule(
            ModuleSpec(
                module = "host-floor",
                resultsDirs = listOf(staleDir, freshDir),
                freshAfterMillis = 1_700_000_010_000L,
                ignoreStale = true,
                minimumSuites = 1,
                minimumTestcases = 2,
            ),
        )
        assertEquals(1, passingVerdict.suites)
        assertEquals(2, passingVerdict.testcases)
        assertEquals(1, passingVerdict.ignoredStaleFiles)

        assertFailsWith("below minimumTestcases=3") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(
                    module = "host-floor",
                    resultsDirs = listOf(staleDir, freshDir),
                    freshAfterMillis = 1_700_000_010_000L,
                    ignoreStale = true,
                    minimumSuites = 1,
                    minimumTestcases = 3,
                ),
            )
        }
    }

    @Test
    fun rejectsNestedTestsuiteUnparseableXmlAndDoubledPrefix() {
        val nestedDir = writeXml(
            "TEST-nested.xml",
            """
            <testsuite name="Outer" tests="1" skipped="0" failures="0" errors="0">
              <testsuite name="Inner" tests="1"/>
              <testcase name="a" classname="pkg.A" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "nested",
        )
        assertFailsWith("nests <testsuite>") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(nestedDir), expectedIdentities = listOf("pkg.A" to "a")),
            )
        }

        val badDir = writeXml("TEST-bad.xml", "<testsuite>", subDir = "bad")
        assertFailsWith("not parseable XML") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(module = "m:a", resultsDirs = listOf(badDir), expectedIdentities = listOf("pkg.A" to "a")),
            )
        }

        val doubledDir = writeXml(
            "TEST-doubled.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="a" classname="iosSimulatorArm64Test.iosSimulatorArm64Test.pkg.A" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "doubled",
        )
        assertFailsWith("expected exactly one testcase") {
            JUnitIdentityVerifier.verifyModule(
                ModuleSpec(
                    module = "m:a",
                    resultsDirs = listOf(doubledDir),
                    expectedIdentities = listOf("pkg.A" to "a"),
                    classnamePrefix = "iosSimulatorArm64Test.",
                ),
            )
        }
    }

    private fun writeXml(filename: String, content: String, subDir: String = "xml"): File {
        val dir = tempDir.resolve(subDir).apply { mkdirs() }
        dir.resolve(filename).writeText(content)
        return dir
    }

    private fun assertFailsWith(expectedSubstring: String, block: () -> Unit) {
        val error = assertThrows(VerificationException::class.java, block)
        assertTrue(
            error.message?.contains(expectedSubstring) == true,
            "Expected '$expectedSubstring' in:\n${error.message}",
        )
    }
}
