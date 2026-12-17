// SPDX-License-Identifier: GPL-3.0-only

import java.nio.file.Path
import kotlin.io.path.readBytes

internal object WearTransportGate {
    const val forbiddenPackage = "com.google.android.gms.wearable"

    // Whole repository paths exempt only from naming the package. See wear-live-sync.md §8.
    val allowlist = setOf(
        "app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/PlayServicesWearLink.kt",
        "app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/PhoneChangeListenerService.kt",
        "feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/" +
            "PlayServicesWatchNudgeLink.kt",
        "feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/" +
            "WearRpcListenerService.kt",
    )

    private val forbidden = Regex(Regex.escape(forbiddenPackage) + "(?![A-Za-z0-9_])")
    private val suppressCall = Regex("""(?U)@(?:file:)?Suppress\s*\(([^)]*)\)""")
    private val silencesGate = Regex(
        "\"(?:detekt[:.])?(?:WearDataLayerApiRule|ForbiddenImport|mvi-architecture|style|ALL|all)\"",
    )
    private val horizontalDot = Regex("""[ \t]*\.[ \t]*""")
    private val wrappedDot = Regex("""(?U)\s*\.\s*""")
    private val unicode = Regex("""\\u+([0-9a-fA-F]{4})""")

    // Possessive repetition keeps long ordinary strings off the regex engine's call stack.
    private const val LITERAL = "(?:\"\"\"(?s:.*?)\"\"\"|\"(?:[^\"\\\\\\n]++|\\\\[^\\n])*+\")"
    private val literal = Regex(LITERAL)
    private val adjacent = Regex("""(?U)($LITERAL)\s*\+\s*($LITERAL)""")
    private val grouped = Regex("""(?U)(?<![A-Za-z0-9_)\]])\(\s*($LITERAL)\s*\)""")
    private val breakers = Regex("[\"\\\\\n]")
    private val identifier = Regex("""(?U)\b[A-Za-z_][A-Za-z0-9_]*\b""")
    private val declaration = Regex(
        """(?U)\b(?:const\s+val|val|var)\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?::\s*String\s*)?=\s*($LITERAL)""",
    )

    private fun decodeEscapes(value: String): String = unicode.replace(value) { escape ->
        val char = escape.groupValues[1].toInt(16).toChar()
        if (char == '"' || char == '\\') escape.value else char.toString()
    }

    private fun stripComments(source: String): String = buildString(source.length) {
        var index = 0
        while (index < source.length) {
            val current = source[index]
            when {
                source.startsWith("\"\"\"", index) -> {
                    val end = source.indexOf("\"\"\"", index + 3)
                    val next = if (end < 0) source.length else end + 3
                    append(source, index, next)
                    index = next
                }
                current == '"' || current == '\'' -> {
                    var next = index + 1
                    while (next < source.length) {
                        val char = source[next++]
                        if (char == '\\' && next < source.length) next++
                        else if (char == current || char == '\n') break
                    }
                    append(decodeEscapes(source.substring(index, next)))
                    index = next
                }
                source.startsWith("//", index) -> {
                    append(' ')
                    index = source.indexOf('\n', index).let { if (it < 0) source.length else it }
                }
                source.startsWith("/*", index) -> {
                    val end = source.indexOf("*/", index + 2)
                    val next = if (end < 0) source.length else end + 2
                    append(' ')
                    while (index < next) if (source[index++] == '\n') append('\n')
                }
                else -> {
                    append(current)
                    index++
                }
            }
        }
    }

    // Newlines inside raw literals are data. Only collapse whitespace between code tokens.
    private inline fun outsideLiterals(text: String, transform: (String) -> String): String = buildString {
        var cursor = 0
        for (match in literal.findAll(text)) {
            append(transform(text.substring(cursor, match.range.first)))
            append(match.value)
            cursor = match.range.last + 1
        }
        append(transform(text.substring(cursor)))
    }

    private fun body(value: String): String {
        val width = if (value.startsWith("\"\"\"")) 3 else 1
        return value.substring(width, value.length - width)
    }

    private fun fold(text: String): String {
        var current = text
        while (true) {
            val joined = adjacent.replace(current) { match ->
                val body = body(match.groupValues[1]) + body(match.groupValues[2])
                "\"" + breakers.replace(body, " ") + "\""
            }
            // The negative lookbehind protects the argument list in f("a") + ("b").
            val next = grouped.replace(joined) { it.groupValues[1] }
            if (next == current) return current
            current = next
        }
    }

    private const val MAX_ROUNDS = 1_000

    private inline fun settle(label: String, input: String, step: (String) -> String): String {
        var current = input
        repeat(MAX_ROUNDS) {
            val next = step(current)
            if (next == current) return current
            current = next
        }
        error("constant $label did not settle in $MAX_ROUNDS rounds")
    }

    private fun substitute(text: String): String = settle("substitution", text) { current ->
        val constants = declaration.findAll(current).associate { it.groupValues[1] to it.groupValues[2] }
        if (constants.isEmpty()) return current
        outsideLiterals(current) { code ->
            identifier.replace(code) { constants[it.value] ?: it.value }
        }
    }

    private fun canonical(source: String): String {
        val text = source.replace("\r\n", "\n").replace('\r', '\n')
        return settle("reduction", stripComments(text)) { substitute(fold(it)) }
    }

    private fun packageViolations(path: String, text: String): List<String> {
        val spaced = outsideLiterals(text) { horizontalDot.replace(it, ".") }
        val hits = spaced.lineSequence().mapIndexedNotNull { line, value ->
            if (forbidden.containsMatchIn(value)) "$path:${line + 1}: names $forbiddenPackage" else null
        }.toList()
        if (hits.isNotEmpty()) return hits
        val wrapped = outsideLiterals(text) { wrappedDot.replace(it, ".") }
        return if (forbidden.containsMatchIn(wrapped)) {
            listOf("$path: names $forbiddenPackage, split across lines")
        } else {
            emptyList()
        }
    }

    fun violations(path: String, source: String): List<String> {
        if (path.endsWith(".java")) return listOf("$path: tracked Java source; this gate canonicalises Kotlin only")
        if (path.startsWith("lint-rules/")) return emptyList()
        val text = try {
            canonical(source)
        } catch (failure: IllegalStateException) {
            return listOf("$path: ${failure.message}; cannot prove this file clean")
        }
        val packages = if (path in allowlist) emptyList() else packageViolations(path, text)
        val suppressions = suppressCall.findAll(text).mapNotNull { call ->
            val arguments = call.groupValues[1]
            if (!silencesGate.containsMatchIn(arguments)) return@mapNotNull null
            val line = 1 + text.substring(0, call.range.first).count { it == '\n' }
            "$path:$line: @Suppress(${arguments.trim()}) silences the Wear transport gate"
        }
        return packages + suppressions
    }
}

fun main(args: Array<String>) {
    val root = Path.of(args.single())
    val files = trackedFiles(root, "*.kt", "*.kts", "*.java")
    val (java, kotlin) = files.partition { it.endsWith(".java") }
    val scanned = kotlin.filterNot { it.startsWith("lint-rules/") }
    val allowed = WearTransportGate.allowlist
    val violations = java.flatMap { WearTransportGate.violations(it, "") } +
        scanned.flatMap { WearTransportGate.violations(it, root.resolve(it).readBytes().toString(Charsets.UTF_8)) }
    println(
        "wear transport gate: ${scanned.size} tracked Kotlin file(s) scanned, " +
            "${kotlin.size - scanned.size} exempt under lint-rules/, " +
            "${scanned.count { it in allowed }} of ${allowed.size} file(s) on the Data Layer allowlist present " +
            "(exempt from check 1 only)",
    )
    if (violations.isNotEmpty()) {
        violations.forEach { println("  $it") }
        error("${violations.size} Wear transport violation(s). See documentation/feature-specs/wear-live-sync.md §8.")
    }
    println(
        "no reference to ${WearTransportGate.forbiddenPackage} outside the Data Layer allowlist, " +
            "nothing suppresses the gate, no Java sources",
    )
}
