package io.github.stslex.workeeper

import java.io.File

/**
 * Minimal strict JSON parser that rejects duplicate object keys, trailing content,
 * and malformed tokens.
 */
object StrictJson {

    private val moduleKeyRegex = Regex("^[A-Za-z0-9_-]+(?::[A-Za-z0-9_-]+)+$")

    /** Parses [text] into nested `Map<String, Any?>`, `List<Any?>`, `String`, `Number`, `Boolean`, or `null`. */
    fun parse(text: String): Any? {
        val parser = Parser(text)
        val value = parser.readValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw IllegalArgumentException("Unexpected trailing JSON content at index ${parser.index}")
        }
        return value
    }

    /** Reads and validates a roster JSON file mapping module paths to classes and test names. */
    fun readRoster(file: File): Map<String, Map<String, List<String>>> =
        readRosterText(file.readText(Charsets.UTF_8), file.path)

    /** Reads and validates a roster JSON payload mapping module paths to classes and test names. */
    fun readRosterText(text: String, source: String = "roster"): Map<String, Map<String, List<String>>> {
        val root = parse(text) as? Map<*, *>
            ?: throw IllegalArgumentException("$source: expected top-level JSON object")
        if (root.isEmpty()) {
            throw IllegalArgumentException("$source: roster must be non-empty")
        }
        val result = linkedMapOf<String, Map<String, List<String>>>()
        for ((rawModule, rawClasses) in root) {
            val module = rawModule as? String
                ?: throw IllegalArgumentException("$source: module key must be a string")
            require(moduleKeyRegex.matches(module)) {
                "$source: invalid module key '$module'"
            }
            val classMap = rawClasses as? Map<*, *>
                ?: throw IllegalArgumentException("$source: '$module' must map to a class object")
            require(classMap.isNotEmpty()) {
                "$source: '$module' must declare at least one class"
            }
            result[module] = parseClassMap(source, module, classMap)
        }
        return result
    }

    private fun parseClassMap(
        source: String,
        module: String,
        classMap: Map<*, *>,
    ): Map<String, List<String>> {
        val classes = linkedMapOf<String, List<String>>()
        for ((rawClass, rawNames) in classMap) {
            val className = rawClass as? String
            require(!className.isNullOrBlank()) {
                "$source: '$module' contains blank or non-string class key"
            }
            val nameList = rawNames as? List<*>
                ?: throw IllegalArgumentException("$source: '$module.$className' must map to a name array")
            require(nameList.isNotEmpty()) {
                "$source: '$module.$className' must declare at least one test name"
            }
            val names = nameList.map { rawName ->
                val name = rawName as? String
                require(!name.isNullOrEmpty()) {
                    "$source: '$module.$className' contains empty or non-string test name"
                }
                name
            }
            require(names.size == names.toSet().size) {
                "$source: '$module.$className' contains duplicate test names"
            }
            classes[className] = names
        }
        return classes
    }

    /** Parses the host unit-test floor configuration JSON. */
    fun readHostFloor(file: File): HostUnitTestFloor =
        readHostFloorText(file.readText(Charsets.UTF_8), file.path)

    /** Parses the host unit-test floor configuration JSON payload. */
    fun readHostFloorText(text: String, source: String = "host-unit-test-floor"): HostUnitTestFloor {
        val root = parse(text) as? Map<*, *>
            ?: throw IllegalArgumentException("$source: expected JSON object")
        val suites = (root["minimumSuites"] as? Number)?.toIntOrNullExact()
            ?: throw IllegalArgumentException("$source: missing or non-integer minimumSuites")
        val testcases = (root["minimumTestcases"] as? Number)?.toIntOrNullExact()
            ?: throw IllegalArgumentException("$source: missing or non-integer minimumTestcases")
        require(suites >= 1 && testcases >= 1) {
            "$source: minimumSuites ($suites) and minimumTestcases ($testcases) must be >= 1"
        }
        val rawSkipped = root["allowedSkipped"] as? List<*>
            ?: throw IllegalArgumentException("$source: missing allowedSkipped array")
        val skipped = rawSkipped.map { entry ->
            val id = entry as? String
            require(!id.isNullOrBlank()) { "$source: allowedSkipped entries must be non-blank strings" }
            id
        }.toSet()
        return HostUnitTestFloor(
            minimumSuites = suites,
            minimumTestcases = testcases,
            allowedSkipped = skipped,
        )
    }

    private fun Number.toIntOrNullExact(): Int? = when (this) {
        is Long -> if (this in Int.MIN_VALUE..Int.MAX_VALUE) toInt() else null
        is Int -> this
        else -> null
    }

    /** Host unit-test floor policy loaded from `gradle/verification/host-unit-test-floor.json`. */
    data class HostUnitTestFloor(
        val minimumSuites: Int,
        val minimumTestcases: Int,
        val allowedSkipped: Set<String>,
    )

    private class Parser(private val text: String) {
        var index: Int = 0
            private set

        fun isAtEnd(): Boolean = index >= text.length

        fun skipWhitespace() {
            while (index < text.length && text[index] in charArrayOf(' ', '\t', '\r', '\n')) {
                index++
            }
        }

        fun readValue(): Any? {
            skipWhitespace()
            if (isAtEnd()) fail("Unexpected end of JSON")
            return when (val ch = text[index]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                '-', in '0'..'9' -> readNumber()
                else -> fail("Unexpected character '$ch'")
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = linkedMapOf<String, Any?>()
            if (peek('}')) {
                index++
                return result
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) fail("Expected object key string")
                val key = readString()
                if (result.containsKey(key)) {
                    fail("Duplicate JSON key '$key'")
                }
                skipWhitespace()
                expect(':')
                result[key] = readValue()
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek('}') -> {
                        index++
                        return result
                    }
                    else -> fail("Expected ',' or '}' in object")
                }
            }
        }

        private fun readArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = mutableListOf<Any?>()
            if (peek(']')) {
                index++
                return result
            }
            while (true) {
                result += readValue()
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek(']') -> {
                        index++
                        return result
                    }
                    else -> fail("Expected ',' or ']' in array")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (index < text.length) {
                val ch = text[index++]
                when {
                    ch == '"' -> return out.toString()
                    ch == '\\' -> out.append(readEscape())
                    ch.code < 0x20 -> fail("Unescaped control character in string")
                    else -> out.append(ch)
                }
            }
            fail("Unterminated JSON string")
        }

        private fun readEscape(): Char {
            if (index >= text.length) fail("Unterminated escape sequence")
            return when (val esc = text[index++]) {
                '"', '\\', '/' -> esc
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> readUnicodeEscape()
                else -> fail("Invalid escape '\\$esc'")
            }
        }

        private fun readUnicodeEscape(): Char {
            if (index + 4 > text.length) fail("Truncated unicode escape")
            val hex = text.substring(index, index + 4)
            index += 4
            val code = hex.toIntOrNull(16) ?: fail("Invalid unicode escape '\\u$hex'")
            return code.toChar()
        }

        private fun readLiteral(expected: String, value: Any?): Any? {
            if (!text.startsWith(expected, index)) fail("Expected '$expected'")
            index += expected.length
            return value
        }

        private fun readNumber(): Number {
            val start = index
            if (peek('-')) index++
            if (index >= text.length || text[index] !in '0'..'9') fail("Invalid number")
            if (text[index] == '0') {
                index++
            } else {
                while (index < text.length && text[index] in '0'..'9') index++
            }
            var isDecimal = false
            if (index < text.length && text[index] == '.') {
                isDecimal = true
                index++
                if (index >= text.length || text[index] !in '0'..'9') fail("Invalid fraction")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                isDecimal = true
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                if (index >= text.length || text[index] !in '0'..'9') fail("Invalid exponent")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            val raw = text.substring(start, index)
            return if (isDecimal) {
                raw.toDoubleOrNull() ?: fail("Invalid floating-point number '$raw'")
            } else {
                raw.toLongOrNull() ?: fail("Invalid integer '$raw'")
            }
        }

        private fun peek(expected: Char): Boolean = index < text.length && text[index] == expected

        private fun expect(expected: Char) {
            if (isAtEnd() || text[index] != expected) {
                fail("Expected '$expected'")
            }
            index++
        }

        private fun fail(message: String): Nothing =
            throw IllegalArgumentException("$message at index $index")
    }
}
