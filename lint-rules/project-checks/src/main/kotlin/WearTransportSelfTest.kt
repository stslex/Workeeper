// SPDX-License-Identifier: GPL-3.0-only

// Pin the paths from wear-live-sync.md §8 independently of the scanner.
private val pinnedPaths = sortedSetOf(
    "app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/PhoneChangeListenerService.kt",
    "app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/PlayServicesWearLink.kt",
    "feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/" +
        "PlayServicesWatchNudgeLink.kt",
    "feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/" +
        "WearRpcListenerService.kt",
)

fun main() {
    var count = 0
    var failures = 0

    fun record(passed: Boolean, label: String) {
        count++
        if (!passed) failures++
        val verdict = if (passed) "ok" else "MISMATCH"
        println("  [$verdict] $label")
    }

    fun sample(label: String, path: String, source: String, expected: Int) {
        val found = WearTransportGate.violations(path, source).size
        record(found == expected, "$label: $found violation(s), expected $expected")
    }

    fun source(label: String, expected: Int, vararg lines: String) {
        sample(label, "synthetic.kt", lines.joinToString("\n", postfix = "\n"), expected)
    }

    source("clean file", 0, "package io.github.stslex.workeeper.wear", "", "val x = 1")
    source("comment inside the name", 1, "val c = com. /*gap*/ google.android.gms.wearable.Wearable")
    source("name split across lines", 1, "val c = com.", "    google.android.gms.wearable.Wearable")
    source(
        "string literal is not a comment",
        1,
        "val u = \"https://example.com\"; val c = com.google.android.gms.wearable.Wearable",
    )
    source("commented-out reference", 0, "// com.google.android.gms.wearable.Wearable")
    source(
        "split reflective literal",
        1,
        "val c = Class.forName(\"com.google.android.gms.\" + \"wearable.Wearable\")",
    )
    source(
        "three-way split literal",
        1,
        "val c = Class.forName(\"com.google.\" + \"android.gms.\" + \"wearable.Wearable\")",
    )
    source(
        "split literal across lines",
        1,
        "val c = Class.forName(",
        "    \"com.google.android.gms.\"",
        "        + \"wearable.Wearable\",",
        ")",
    )
    source(
        "unicode escape in a literal",
        1,
        "val c = Class.forName(\"com.google.android.gms.wea\\u0072able.Wearable\")",
    )
    source(
        "escape survives folding",
        1,
        "val c = Class.forName(\"com.google.android.gms.wea\" + \"\\u0072able.Wearable\")",
    )
    source(
        "parenthesised fold",
        1,
        "val c = Class.forName(\"com.google.android.gms.\" + (\"wearable.\" + \"Wearable\"))",
    )
    source(
        "nested parenthesised fold",
        1,
        "val c = Class.forName((\"com.google.\" + (\"android.gms.\" + \"wearable.Wearable\")))",
    )
    source(
        "call argument list is not unwrapped",
        0,
        "val c = f(\"com.google.android.gms.\") + (\"wearable.Wearable\")",
    )
    source("raw string escapes nothing", 0, "val c = \"\"\"com.google.android.gms.wea\\u0072able.Wearable\"\"\"")
    source(
        "raw string concatenation",
        1,
        "val c = Class.forName(\"\"\"com.google.android.gms.\"\"\" + \"wearable.Wearable\")",
    )
    source(
        "raw string newline is part of the constant",
        0,
        "val c = \"\"\"com.google.android.gms.",
        "wearable.Wearable\"\"\"",
    )
    source(
        "const val constants",
        1,
        "const val PREFIX = \"com.google.android.gms.\"",
        "const val SUFFIX = \"wearable.Wearable\"",
        "val c = Class.forName(PREFIX + SUFFIX)",
    )
    source(
        "constant defined through another constant",
        1,
        "const val HEAD = \"com.google.\"",
        "const val TAIL = \"android.gms.wearable.Wearable\"",
        "val c = Class.forName(HEAD + TAIL)",
    )
    source(
        "constant alias chain",
        1,
        "const val HEAD = \"com.google.android.gms.\"",
        "const val PREFIX = HEAD",
        "val c = Class.forName(PREFIX + \"wearable.Wearable\")",
    )
    source(
        "deep constant alias chain",
        1,
        "const val A = \"com.google.android.gms.\"",
        "const val B = A",
        "const val C = B",
        "const val D = C",
        "const val E = D",
        "const val F = E",
        "const val G = F",
        "val c = Class.forName(G + \"wearable.Wearable\")",
    )
    source(
        "constant with a folded initialiser",
        1,
        "const val PREFIX = \"com.google.\" + \"android.gms.\"",
        "val c = Class.forName(PREFIX + \"wearable.Wearable\")",
    )
    source(
        "identifier inside a literal is not substituted",
        0,
        "const val WORD = \"wearable.Wearable\"",
        "val doc = \"com.google.android.gms.WORD\"",
    )
    source(
        "runtime-assembled name is the documented limit",
        0,
        "val c = Class.forName(\"com.google.android.gms.\" + suffix)",
    )
    source("reflective load", 1, "val c = Class.forName(\"com.google.android.gms.wearable.Wearable\")")
    source("qualified call", 1, "val c = com.google.android.gms.wearable.Wearable.get()")
    source("package directive", 1, "package com.google.android.gms.wearable")
    source("rule suppression", 1, "@file:Suppress(\"WearDataLayerApiRule\")")
    source("rule-set suppression", 1, "@Suppress(\"style\")", "val x = 1")
    source("prefixed suppression", 1, "@Suppress(\"detekt:ForbiddenImport\")", "val x = 1")
    source("blanket suppression", 1, "@file:Suppress(\"ALL\")")
    source("unrelated suppression", 0, "@Suppress(\"TooManyFunctions\")", "val x = 1")
    source("near-miss package", 0, "package com.google.android.gms.wearablefake")

    val sourceCount = count
    val call = "import com.google.android.gms.wearable.MessageClient\n" +
        "val c = com.google.android.gms.wearable.Wearable.API\n"
    for (name in pinnedPaths) {
        sample("allowlisted file naming the package: $name", name, call, 0)
    }
    for (name in pinnedPaths) {
        val sibling = name.substringBeforeLast('/') + "/Sibling.kt"
        sample("sibling in the same directory: $name", sibling, call, 2)
    }
    for (name in pinnedPaths) {
        sample("path merely ending with an allowlisted path: $name", "vendor/$name", call, 2)
    }
    for (name in pinnedPaths) {
        sample("allowlisted path as a directory prefix: $name", "$name/Nested.kt", call, 2)
    }
    for (name in pinnedPaths) {
        val suppressed = "@file:Suppress(\"WearDataLayerApiRule\")\n$call"
        sample("suppression inside an allowlisted file: $name", name, suppressed, 1)
    }
    val pathCount = count - sourceCount
    record(WearTransportGate.allowlist == pinnedPaths, "the Data Layer allowlist is exactly the 4 section 8 paths")
    check(sourceCount == 32 && pathCount == 20 && count == 53) { "Incomplete Wear transport self-test" }
    check(failures == 0) { "self-test FAILED: $failures of $count case(s) disagree" }
    println(
        "\nself-test passed: $count cases ($pathCount over the 4-file Data Layer allowlist), both anchors exercised",
    )
}
