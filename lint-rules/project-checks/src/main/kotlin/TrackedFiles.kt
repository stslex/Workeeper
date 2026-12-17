// SPDX-License-Identifier: GPL-3.0-only

import java.nio.file.Path
import kotlin.io.path.isRegularFile

internal fun trackedFiles(root: Path, vararg globs: String): List<String> {
    check(root.resolve("settings.gradle.kts").isRegularFile()) { "Expected a repository root at $root" }
    // Git owns the list. A worktree may have a .git file, and a tracked path may contain a newline.
    val process = ProcessBuilder("git", "-C", root.toString(), "ls-files", "-z", "--", *globs)
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    val paths = process.inputStream.reader(Charsets.UTF_8).use { it.readText() }
    check(process.waitFor() == 0) { "Cannot enumerate tracked files under $root" }
    return paths.split('\u0000').filter(String::isNotEmpty)
}
