import io.github.stslex.workeeper.JUnitIdentityVerifier
import io.github.stslex.workeeper.JUnitIdentityVerifier.ModuleSpec
import io.github.stslex.workeeper.JUnitIdentityVerifier.VerificationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime

class JUnitIdentityVerifierTest {

    private val freshAfterMillis = 1_700_000_000_900L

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

    @ParameterizedTest
    @ValueSource(longs = [-1_000L, -900L, -800L, -1L])
    fun rejectsStaleXmlInRosterMode(offsetMillis: Long) {
        val spec = timedRoster(offsetMillis)
        assertFailsWith("stale XML") {
            JUnitIdentityVerifier.verifyModule(spec)
        }
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, 1L])
    fun acceptsFreshXmlInRosterAndFloorModes(offsetMillis: Long) {
        val spec = timedRoster(offsetMillis)
        assertEquals(1, JUnitIdentityVerifier.verifyModule(spec).testcases)
        val floor = spec.copy(
            expectedIdentities = emptyList(),
            ignoreStale = true,
            minimumSuites = 1,
            minimumTestcases = 1,
        )
        assertEquals(1, JUnitIdentityVerifier.verifyModule(floor).testcases)
    }

    @ParameterizedTest
    @ValueSource(longs = [-1_000L, -900L, -800L, -1L])
    fun floorModeIgnoresStaleFilesAndEnforcesFloorOnFreshOnly(offsetMillis: Long) {
        val staleDir = timedRoster(offsetMillis).resultsDirs.single()
        val freshDir = writeXml(
            "TEST-fresh.xml",
            """
            <testsuite name="Fresh" tests="2" skipped="0" failures="0" errors="0">
              <testcase name="one" classname="pkg.FreshTest" time="0.01"/>
              <testcase name="two" classname="pkg.FreshTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            subDir = "floor-fresh",
            mtimeMillis = freshAfterMillis,
        )

        val floor = ModuleSpec(
            module = "host-floor",
            resultsDirs = listOf(staleDir, freshDir),
            freshAfterMillis = freshAfterMillis,
            ignoreStale = true,
            minimumSuites = 1,
            minimumTestcases = 2,
        )
        val passingVerdict = JUnitIdentityVerifier.verifyModule(floor)
        assertEquals(1, passingVerdict.suites)
        assertEquals(2, passingVerdict.testcases)
        assertEquals(1, passingVerdict.ignoredStaleFiles)

        assertFailsWith("below minimumTestcases=3") {
            JUnitIdentityVerifier.verifyModule(floor.copy(minimumTestcases = 3))
        }
        assertFailsWith("no fresh TEST-*.xml parsed") {
            JUnitIdentityVerifier.verifyModule(floor.copy(resultsDirs = listOf(staleDir)))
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

    private fun timedRoster(offsetMillis: Long): ModuleSpec {
        val dir = writeXml(
            "TEST-sample.xml",
            """
            <testsuite name="Sample" tests="1" skipped="0" failures="0" errors="0">
              <testcase name="a" classname="pkg.SampleTest" time="0.01"/>
            </testsuite>
            """.trimIndent(),
            mtimeMillis = freshAfterMillis + offsetMillis,
        )
        return ModuleSpec(
            module = "m:a",
            resultsDirs = listOf(dir),
            expectedIdentities = listOf("pkg.SampleTest" to "a"),
            freshAfterMillis = freshAfterMillis,
        )
    }

    private fun writeXml(filename: String, content: String, subDir: String = "xml", mtimeMillis: Long? = null): File {
        val dir = tempDir.resolve(subDir).apply { mkdirs() }
        val xml = dir.resolve(filename)
        xml.writeText(content)
        if (mtimeMillis != null) {
            Files.setLastModifiedTime(xml.toPath(), FileTime.fromMillis(mtimeMillis))
            assertEquals(mtimeMillis, Files.getLastModifiedTime(xml.toPath()).toMillis())
        }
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
