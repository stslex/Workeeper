import io.github.stslex.workeeper.KmpNativeVerification
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

class KmpDeviceBinariesTest {

    @TempDir
    lateinit var root: Path

    private val threshold = 1_700_000_000_900L

    @Test
    fun relocatedOutputsWithIdenticalBytesAreDistinct() {
        val first = binary("relocated/one")
        val second = binary("other/two")
        Files.createSymbolicLink(root.resolve("alias"), second)
        val outputs = validate("relocated/one", "alias")
        assertEquals(mapOf(":m0" to first.toRealPath(), ":m1" to second.toRealPath()), outputs)
    }

    @Test
    fun rejectsRepeatedPathsAndAliasesIncludingHardLinks() {
        val first = binary("one")
        Files.createSymbolicLink(root.resolve("alias"), first)
        Files.createLink(root.resolve("hardlink"), first)
        for (alias in listOf("one", "./one", "alias", "hardlink")) {
            val error = assertThrows(IllegalArgumentException::class.java) { validate("one", alias) }
            for (detail in listOf(":m0", ":m1", "one", alias, "same file")) {
                assertTrue(error.message.orEmpty().contains(detail), error.message)
            }
        }
    }

    @Test
    fun rejectsSymlinkToSiblingWithSharedPathPrefix() {
        val outside = binary("checkout-other/one")
        val checkout = Files.createDirectory(root.resolve("checkout"))
        Files.createSymbolicLink(checkout.resolve("alias"), outside)
        val error = assertThrows(IllegalArgumentException::class.java) {
            validate("alias", checkout = checkout)
        }
        assertTrue(error.message.orEmpty().contains("leaves the checkout"), error.message)
    }

    @Test
    fun rejectsAbsoluteAndTraversingPathsEvenWhenTheyResolveInside() {
        val binary = binary("dir/test.kexe")
        for (raw in listOf(binary.toString(), "dir/../dir/test.kexe")) {
            val error = assertThrows(IllegalArgumentException::class.java) { validate(raw) }
            assertTrue(error.message.orEmpty().contains("checkout-relative"), error.message)
        }
    }

    @Test
    fun rejectsInvalidMissingEmptyAndNonRegularOutputs() {
        Files.createFile(root.resolve("empty"))
        Files.createDirectory(root.resolve("directory"))
        for (raw in listOf("", "  ", "missing", "empty", "directory")) {
            val error = assertThrows(IllegalArgumentException::class.java) { validate(raw) }
            assertTrue(error.message.orEmpty().contains(":m0"), error.message)
        }
    }

    @ParameterizedTest
    @ValueSource(longs = [-1_000L, -900L, -800L, -1L, 0L, 1L])
    fun comparesTheUnroundedInvocationTime(offsetMillis: Long) {
        val file = binary("test.kexe", threshold + offsetMillis)
        if (offsetMillis < 0L) {
            val error = assertThrows(IllegalArgumentException::class.java) { validate("test.kexe") }
            assertTrue(error.message.orEmpty().contains("stale device binary"), error.message)
        } else {
            assertEquals(file.toRealPath(), validate("test.kexe").getValue(":m0"))
        }
    }

    private fun binary(name: String, millis: Long = threshold): Path {
        val file = root.resolve(name)
        Files.createDirectories(file.parent)
        Files.writeString(file, "identical")
        Files.setLastModifiedTime(file, FileTime.fromMillis(millis))
        assertEquals(millis, Files.getLastModifiedTime(file).toMillis())
        return file
    }

    private fun validate(vararg paths: String, checkout: Path = root): Map<String, Path> {
        val modules = paths.indices.map { ":m$it" }
        val rows = paths.mapIndexed { index, path -> mapOf("module" to modules[index], "deviceBinary" to path) }
        return KmpNativeVerification.deviceBinaries(checkout, rows, modules, threshold)
    }
}
