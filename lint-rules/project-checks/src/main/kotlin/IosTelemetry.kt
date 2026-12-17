// SPDX-License-Identifier: GPL-3.0-only
import java.io.File

private const val PACKAGE = "io.github.stslex.workeeper.core.core.logger"

internal fun verifyNoIosSink(name: String, source: String) {
    // A payload probe misses a sink forwarding just the event name.
    val declarations = source.replace(Regex("""(?s)/\*.*?\*/|//[^\n]*"""), "")
    val method = """actual\s+fun\s+\w+\s*\([\w:,\s]*\)\s*=\s*Unit\s*"""
    val pattern = Regex("""\s*package\s+${Regex.escape(PACKAGE)}\s+actual\s+object\s+$name\s*\{\s*(?:$method)+}\s*""")
    check(pattern.matches(declarations)) { "$name must remain a no-op until an iOS sink is specified" }
}

fun main(args: Array<String>) {
    val root = File(args.single(), "core/core/src/iosMain/kotlin/${PACKAGE.replace('.', '/')}")
    listOf("FirebaseAnalyticsHolder", "FirebaseCrashlyticsHolder").forEach { name ->
        verifyNoIosSink(name, root.resolve("$name.kt").readText())
        println("Verified iOS no-op holder $name")
    }
}
