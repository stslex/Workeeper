package io.github.stslex.workeeper

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure structural JUnit XML identity, freshness, and floor verifier.
 *
 * Enforces per-suite count reconciliation (closing cross-suite cancellation), rejects negative or
 * non-numeric counts, rejects unexpected skips/failures/errors, rejects duplicate testcase
 * identities within a result directory, and verifies freshness against a start timestamp.
 */
object JUnitIdentityVerifier {

    private val countAttributes = listOf("tests", "skipped", "failures", "errors")
    private val failureTags = setOf("failure", "error")

    /** Declarative specification for one verified module or aggregated floor check. */
    data class ModuleSpec(
        val module: String,
        val resultsDirs: List<File>,
        val expectedIdentities: List<Pair<String, String>> = emptyList(),
        val classnamePrefix: String = "",
        val freshAfterMillis: Long? = null,
        val ignoreStale: Boolean = false,
        val minimumSuites: Int? = null,
        val minimumTestcases: Int? = null,
        val allowedSkipped: Set<String> = emptySet(),
    )

    /** Result of verifying a single [ModuleSpec]. */
    data class ModuleVerdict(
        val summaryLine: String,
        val suites: Int,
        val testcases: Int,
        val skipped: Int,
        val ignoredStaleFiles: Int,
    )

    /** Result of verifying a complete gate across one or more [ModuleSpec] entries. */
    data class GateReport(
        val verifiedLines: List<String>,
        val summary: String,
    )

    /** Exception raised when one or more modules fail JUnit XML verification. */
    class VerificationException(message: String) : IllegalStateException(message)

    /** Verifies every [ModuleSpec] without short-circuiting so all failures are reported together. */
    fun verifyGate(gateName: String, specs: List<ModuleSpec>): GateReport {
        if (specs.isEmpty() || specs.map { it.module }.toSet().size != specs.size) {
            throw VerificationException("$gateName FAILED: expected a nonempty, unique module inventory")
        }
        val verified = mutableListOf<String>()
        val failures = mutableListOf<String>()
        for (spec in specs) {
            try {
                verified += verifyModule(spec).summaryLine
            } catch (error: VerificationException) {
                failures += error.message ?: "$gateName: verification failed for ${spec.module}"
            }
        }
        if (failures.isNotEmpty()) {
            val details = buildString {
                verified.forEach { appendLine("  ok: $it") }
                appendLine("$gateName FAILED (every module was checked, so no verdict is hidden):")
                failures.forEach { appendLine("  $it") }
            }.trimEnd()
            throw VerificationException(details)
        }
        val output = buildString {
            appendLine("$gateName live:")
            verified.forEach { appendLine("  $it") }
        }.trimEnd()
        return GateReport(verifiedLines = verified, summary = output)
    }

    /** Verifies a single [ModuleSpec] against all XML files in its [ModuleSpec.resultsDirs]. */
    fun verifyModule(spec: ModuleSpec): ModuleVerdict {
        validateSpecConfiguration(spec)
        val freshThreshold = spec.freshAfterMillis?.let { (it / 1_000L) * 1_000L }
        val collected = collectXmlFiles(spec, freshThreshold)
        val parsed = parseAllSuites(spec, collected.files)
        validateParsedResults(spec, parsed)

        val staleNote = if (collected.ignoredStale > 0) {
            ", ignored ${collected.ignoredStale} stale file(s)"
        } else {
            ""
        }
        val identityNote = if (spec.expectedIdentities.isNotEmpty()) {
            val noun = if (spec.expectedIdentities.size == 1) "identity" else "identities"
            " — verified ${spec.expectedIdentities.size} exact $noun"
        } else {
            ""
        }
        val summary = "${spec.module}: ${parsed.suites} suites / ${parsed.testcases} testcases / " +
            "${parsed.skipped} skipped / 0 failed / 0 errored$identityNote$staleNote"
        return ModuleVerdict(
            summaryLine = summary,
            suites = parsed.suites,
            testcases = parsed.testcases,
            skipped = parsed.skipped,
            ignoredStaleFiles = collected.ignoredStale,
        )
    }

    private fun validateSpecConfiguration(spec: ModuleSpec) {
        val hasRoster = spec.expectedIdentities.isNotEmpty()
        val hasFloor = spec.minimumSuites != null || spec.minimumTestcases != null
        if (!hasRoster && !hasFloor) {
            throw VerificationException("${spec.module}: no expected identities or floor configured")
        }
        if (spec.expectedIdentities.size != spec.expectedIdentities.toSet().size) {
            throw VerificationException("${spec.module}: duplicate identities in the required inventory")
        }
        if (spec.resultsDirs.isEmpty()) {
            throw VerificationException("${spec.module}: no result directories configured")
        }
    }

    private data class CollectedFiles(
        val files: List<Pair<File, List<File>>>,
        val ignoredStale: Int,
    )

    private fun collectXmlFiles(spec: ModuleSpec, freshThreshold: Long?): CollectedFiles {
        val perDir = mutableListOf<Pair<File, List<File>>>()
        var ignoredStale = 0
        var totalFiles = 0

        for (dir in spec.resultsDirs) {
            if (!dir.isDirectory) {
                if (spec.ignoreStale) continue
                throw VerificationException("${spec.module}: result directory $dir does not exist")
            }
            val allXmls = dir.listFiles { file ->
                file.isFile && file.name.startsWith("TEST-") && file.name.endsWith(".xml")
            }?.sortedBy { it.name }.orEmpty()

            if (allXmls.isEmpty()) {
                if (spec.ignoreStale) continue
                throw VerificationException("${spec.module}: no TEST-*.xml under $dir")
            }

            val freshXmls = mutableListOf<File>()
            for (xml in allXmls) {
                val mtime = Files.getLastModifiedTime(xml.toPath()).toMillis()
                if (freshThreshold != null && mtime < freshThreshold) {
                    if (spec.ignoreStale) {
                        ignoredStale++
                        continue
                    }
                    throw VerificationException(
                        "${spec.module}: stale XML ${xml.name} (mtime=$mtime < freshAfter=$freshThreshold)",
                    )
                }
                freshXmls += xml
            }
            if (freshXmls.isNotEmpty()) {
                perDir += dir to freshXmls
                totalFiles += freshXmls.size
            }
        }

        if (totalFiles == 0) {
            throw VerificationException(
                "${spec.module}: no fresh TEST-*.xml parsed (ignored $ignoredStale stale file(s))",
            )
        }
        return CollectedFiles(files = perDir, ignoredStale = ignoredStale)
    }

    private data class ParsedAccumulator(
        val suites: Int,
        val testcases: Int,
        val skipped: Int,
        val globalCounts: Map<Pair<String, String>, Int>,
    )

    private fun parseAllSuites(
        spec: ModuleSpec,
        perDirFiles: List<Pair<File, List<File>>>,
    ): ParsedAccumulator {
        var suitesSeen = 0
        var totalTests = 0
        var totalSkipped = 0
        val globalIdentities = linkedMapOf<Pair<String, String>, Int>()

        for ((dir, xmlFiles) in perDirFiles) {
            val dirIdentities = linkedMapOf<Pair<String, String>, Int>()
            for (xmlFile in xmlFiles) {
                val root = parseXmlRoot(spec.module, xmlFile)
                for (suite in extractSuites(spec.module, xmlFile, root)) {
                    suitesSeen++
                    val suiteResult = validateSuite(spec, xmlFile, suite)
                    totalTests += suiteResult.cases.size
                    totalSkipped += suiteResult.skippedCount
                    for (id in suiteResult.cases) {
                        dirIdentities[id] = (dirIdentities[id] ?: 0) + 1
                        globalIdentities[id] = (globalIdentities[id] ?: 0) + 1
                    }
                }
            }
            val dirDuplicates = dirIdentities.filterValues { it > 1 }.keys
            if (dirDuplicates.isNotEmpty()) {
                throw VerificationException(
                    "${spec.module}: duplicate testcase identities under $dir: ${dirDuplicates.sortedBy { it.second }}",
                )
            }
        }

        if (suitesSeen < 1) {
            throw VerificationException("${spec.module}: no <testsuite> parsed")
        }
        if (totalTests < 1) {
            throw VerificationException("${spec.module}: no <testcase> parsed")
        }
        return ParsedAccumulator(
            suites = suitesSeen,
            testcases = totalTests,
            skipped = totalSkipped,
            globalCounts = globalIdentities,
        )
    }

    private data class SuiteResult(
        val cases: List<Pair<String, String>>,
        val skippedCount: Int,
    )

    private fun validateSuite(
        spec: ModuleSpec,
        xmlFile: File,
        suite: Element,
    ): SuiteResult {
        val label = "<testsuite name='${suite.getAttribute("name").ifEmpty { "?" }}'> in ${xmlFile.name}"
        val declared = countAttributes.associateWith { key ->
            parseCountAttribute(spec.module, xmlFile, suite, key)
        }
        val suiteCases = suite.directChildren("testcase")
        if (declared.getValue("tests") != suiteCases.size) {
            throw VerificationException(
                "${spec.module}: inconsistent XML — $label declares tests=${declared.getValue("tests")} " +
                    "but contains ${suiteCases.size} <testcase> element(s)",
            )
        }
        if (declared.getValue("failures") != 0 || declared.getValue("errors") != 0) {
            throw VerificationException(
                "${spec.module}: $label reports failures=${declared.getValue("failures")}, " +
                    "errors=${declared.getValue("errors")}, expected 0",
            )
        }

        var skippedCases = 0
        val identities = mutableListOf<Pair<String, String>>()
        for (case in suiteCases) {
            val rawClass = case.getAttribute("classname")
            val normalizedClass = normalizeClassname(rawClass, spec.classnamePrefix)
            val name = case.getAttribute("name")
            val identityLabel = if (normalizedClass.isEmpty()) name else "$normalizedClass.$name"
            for (tag in failureTags) {
                if (case.directChildren(tag).isNotEmpty()) {
                    throw VerificationException(
                        "${spec.module}: testcase $identityLabel carries a <$tag> element",
                    )
                }
            }
            if (case.directChildren("skipped").isNotEmpty()) {
                skippedCases++
                val skipKey = "$normalizedClass#$name"
                if (skipKey !in spec.allowedSkipped) {
                    throw VerificationException(
                        "${spec.module}: unexpected skipped testcase $skipKey in ${xmlFile.name}",
                    )
                }
            }
            identities += normalizedClass to name
        }

        if (declared.getValue("skipped") != skippedCases) {
            throw VerificationException(
                "${spec.module}: inconsistent XML — $label declares skipped=${declared.getValue("skipped")} " +
                    "but contains $skippedCases <skipped> testcase(s)",
            )
        }
        return SuiteResult(cases = identities, skippedCount = skippedCases)
    }

    private fun validateParsedResults(spec: ModuleSpec, parsed: ParsedAccumulator) {
        spec.minimumSuites?.let { minSuites ->
            if (parsed.suites < minSuites) {
                throw VerificationException(
                    "${spec.module}: executed ${parsed.suites} suites, below minimumSuites=$minSuites",
                )
            }
        }
        spec.minimumTestcases?.let { minCases ->
            if (parsed.testcases < minCases) {
                throw VerificationException(
                    "${spec.module}: executed ${parsed.testcases} testcases, below minimumTestcases=$minCases",
                )
            }
        }
        if (spec.expectedIdentities.isNotEmpty()) {
            val missing = spec.expectedIdentities.mapNotNull { expected ->
                val count = parsed.globalCounts[expected] ?: 0
                if (count != 1) {
                    "expected exactly one testcase with classname='${expected.first}' " +
                        "name='${expected.second}', found $count"
                } else {
                    null
                }
            }
            if (missing.isNotEmpty()) {
                val found = parsed.globalCounts.keys.map { (cls, name) -> "$cls.$name" }.sorted()
                throw VerificationException(
                    "${spec.module}: ${missing.joinToString("; ")}; parsed ${parsed.testcases} testcase(s): $found",
                )
            }
        }
    }

    private fun parseXmlRoot(module: String, xmlFile: File): Element {
        val content = try {
            xmlFile.readText(Charsets.UTF_8)
        } catch (error: Exception) {
            throw VerificationException("$module: cannot read ${xmlFile.name}: ${error.message}")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isExpandEntityReferences = false
        }
        return try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(content))).documentElement
        } catch (error: Exception) {
            throw VerificationException("$module: ${xmlFile.name} is not parseable XML: ${error.message}")
        }
    }

    private fun extractSuites(module: String, xmlFile: File, root: Element): List<Element> {
        val suites = when (root.tagName) {
            "testsuite" -> listOf(root)
            "testsuites" -> root.directChildren("testsuite").also { list ->
                if (list.isEmpty()) {
                    throw VerificationException(
                        "$module: ${xmlFile.name} <testsuites> wrapper contains no <testsuite> element",
                    )
                }
            }
            else -> throw VerificationException(
                "$module: ${xmlFile.name} root element is <${root.tagName}>, expected <testsuite> or <testsuites>",
            )
        }
        for (suite in suites) {
            if (suite.directChildren("testsuite").isNotEmpty()) {
                throw VerificationException(
                    "$module: ${xmlFile.name} nests <testsuite> inside <testsuite>",
                )
            }
        }
        return suites
    }

    private fun parseCountAttribute(module: String, xmlFile: File, suite: Element, key: String): Int {
        val raw = if (suite.hasAttribute(key)) suite.getAttribute(key) else "0"
        val parsed = raw.toIntOrNull()
            ?: throw VerificationException("$module: ${xmlFile.name} has non-numeric $key='$raw' on <testsuite>")
        if (parsed < 0) {
            throw VerificationException("$module: ${xmlFile.name} has negative $key=$parsed on <testsuite>")
        }
        return parsed
    }

    /** Strips at most one leading [prefix] so a doubled prefix stays a mismatch. */
    fun normalizeClassname(raw: String, prefix: String): String =
        if (prefix.isNotEmpty() && raw.startsWith(prefix)) raw.substring(prefix.length) else raw

    private fun Element.directChildren(tagName: String): List<Element> {
        val children = mutableListOf<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.tagName == tagName) {
                children += node
            }
        }
        return children
    }
}
