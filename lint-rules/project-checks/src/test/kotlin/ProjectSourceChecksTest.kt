// SPDX-License-Identifier: GPL-3.0-only

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectSourceChecksTest {
    @Test
    fun javaIsForbiddenEvenWhereKotlinRulesAreDefined() {
        for (path in listOf("Feature.java", "lint-rules/Helper.java")) {
            assertTrue(WearTransportGate.violations(path, "").single().contains("tracked Java source"))
        }
        val call = "import com.google.android.gms.wearable.Wearable"
        assertTrue(WearTransportGate.violations("lint-rules/Fixture.kt", call).isEmpty())
        assertEquals(1, WearTransportGate.violations("lint-rules-copy/Fixture.kts", call).size)
    }

    @Test
    fun suppressionsAreRejectedEvenOnTheFourTransportPaths() {
        val targets = listOf("WearDataLayerApiRule", "ForbiddenImport", "mvi-architecture", "style", "ALL", "all")
        for (prefix in listOf("", "detekt.", "detekt:")) {
            for (target in targets) {
                val annotation = "@file:Suppress(\"Other\", \"$prefix$target\")"
                for (file in WearTransportGate.allowlist) {
                    val hit = WearTransportGate.violations(file, annotation).single()
                    assertTrue(hit.contains("silences the Wear transport gate"), "$file $annotation")
                }
            }
        }
    }

    @Test
    fun reservedDomainsApplyToOneAddressAtATime() {
        val real = "fixture" + "@" + "company.dev"
        val reserved = listOf(
            "user@example.com", "user@EXAMPLE.ORG", "user@example.net",
            "user@host.invalid", "user@host.test", "user@host.example",
        )
        for (placeholder in reserved) {
            for (line in listOf("$real $placeholder", "$placeholder $real")) {
                val result = PersonalDataGate.Report()
                PersonalDataGate.scanText("sample.txt", "this@Receiver.member\r\n$line", result)
                assertEquals(listOf("    sample.txt:2  email: $real"), result.failures)
                assertTrue(result.excused.isEmpty())
            }
        }
    }

    @Test
    fun ownLiteralIsExcusedOnlyForItsExactFileAndValue() {
        val path = "lint-rules/project-checks/src/main/kotlin/PersonalDataGate.kt"
        val detector = Files.readString(Path.of("src/main/kotlin/PersonalDataGate.kt"))
        val report = PersonalDataGate.Report()
        PersonalDataGate.scanText(path, detector, report)
        assertTrue(report.failures.isEmpty())
        assertEquals(1, report.excused.size)
        PersonalDataGate.scanText(path, "unexpected" + "@" + "company.dev", report)
        PersonalDataGate.scanText("vendor/$path", detector, report)
        assertEquals(2, report.failures.size)
        assertTrue(report.failures[0].contains("email:"))
        assertTrue(report.failures[1].contains("name:"))
    }

    @Test
    fun unknownTextKindsAreScannedAndMalformedUtf8IsSkipped() {
        val root = Files.createTempDirectory("personal-data-check")
        try {
            val probe = "one" + "@" + "company.dev"
            val paths = listOf("odd name\nπ.unlisted", "photo.PNG", "build/generated.kt", "malformed")
            for (name in paths) {
                val file = root.resolve(name)
                Files.createDirectories(file.parent)
                val bytes = probe.encodeToByteArray()
                Files.write(file, if (name == "malformed") bytes + 0xff.toByte() else bytes)
            }
            val result = PersonalDataGate.scan(root, paths)
            assertEquals(listOf("    ${paths.first()}:1  email: $probe"), result.failures)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
