// SPDX-License-Identifier: GPL-3.0-only

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

internal object PersonalDataGate {
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val reservedDomains = setOf("example.com", "example.org", "example.net")
    private val reservedTlds = listOf(".invalid", ".test", ".example")
    private val names = listOf("Ilya Alexandrovich")
    private val lineBreak = Regex("""\r\n|[\n\r\u000b\u000c\u001c-\u001e\u0085\u2028\u2029]""")
    private val skippedDirectories = setOf(".git", "build", ".gradle", ".idea", "__pycache__", ".kotlin")
    private val binaryExtensions = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "ico", "pdf", "ttf", "otf", "woff", "woff2",
        "jar", "aar", "zip", "apk", "aab", "keystore", "jks", "so", "bin", "db",
    )

    // An exception applies only to the exact path and SHA-256 of the UTF-8 bytes of one hit.
    private const val policyContact = "fad486d71013d1ab2ac71a5db614949f2f81706c06dcbf36e38b4fda7e703f5f"
    private const val conductContact = "c3b8a3f96959251b3a93767be7751cf083aff510fd5167e4306cb2285dd2275f"
    private const val detectorLiteral = "22124678c5287a6e7a73a12d63b2fb38f147f8c57f9eb468050fd6020e5469f1"
    private val exceptions = mapOf(
        ("CODE_OF_CONDUCT.md" to conductContact) to "The project publishes this contact in its code of conduct.",
        ("docs/index.md" to policyContact) to "The Play Console privacy policy identifies the data controller.",
        ("documentation/feature-specs/wear-paired-transport.md" to policyContact) to
            "Appendix A reproduces the approved privacy policy and pins its digest.",
        ("lint-rules/project-checks/src/main/kotlin/PersonalDataGate.kt" to detectorLiteral) to
            "The detector needs the exact name in its list of prohibited literals.",
    )

    internal data class Report(
        val failures: MutableList<String> = mutableListOf(),
        val excused: MutableList<String> = mutableListOf(),
    ) {
        fun record(path: String, number: Int, kind: String, value: String) {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()).toHexString()
            val reason = exceptions[path to digest]
            if (reason == null) {
                failures += "    $path:$number  $kind: $value"
            } else {
                excused += "    (excused) $path:$number $kind — $reason"
            }
        }
    }

    private fun reserved(address: String): Boolean {
        val domain = address.substringAfterLast('@').lowercase().trimEnd('.')
        return domain in reservedDomains || reservedTlds.any { domain.endsWith(it) }
    }

    fun scanText(path: String, text: String, report: Report) {
        text.splitToSequence(lineBreak).forEachIndexed { index, line ->
            // Consider each address independently. A later placeholder must not excuse its neighbour.
            if ('@' in line) {
                for (match in email.findAll(line)) {
                    val value = match.value
                    if (!value.startsWith("this@") && !reserved(value)) {
                        report.record(path, index + 1, "email", value)
                    }
                }
            }
            for (name in names) {
                if (name in line) report.record(path, index + 1, "name", name)
            }
        }
    }

    fun scan(root: Path, paths: List<String>): Report {
        val report = Report()
        for (path in paths) {
            if (path.split('/').any { it in skippedDirectories }) continue
            val file = path.substringAfterLast('/')
            val dot = file.lastIndexOf('.')
            if (dot > 0 && file.substring(dot + 1).lowercase() in binaryExtensions) continue
            val text = try {
                Files.readString(root.resolve(path), Charsets.UTF_8)
            } catch (_: IOException) {
                // readString also rejects malformed UTF-8. Never scan a lossy binary decode.
                continue
            }
            scanText(path, text, report)
        }
        return report
    }

    fun run(root: Path, verbose: Boolean) {
        val report = scan(root, trackedFiles(root))
        if (report.failures.isNotEmpty()) {
            println("  [FAIL] personal data in tracked files")
            report.failures.forEach(::println)
            error(
                "Use reserved placeholders such as user@example.com and User. " +
                    "Re-record any affected golden images. Published exceptions need an exact path and digest.",
            )
        }
        if (verbose) {
            println("  [PASS] no personal data in tracked files")
            println("           1 pattern(s), ${names.size} literal(s), ${exceptions.size} named exception(s)")
            report.excused.forEach(::println)
        }
    }
}

fun main(args: Array<String>) {
    PersonalDataGate.run(Path.of(args.first()), "--verbose" in args)
}
