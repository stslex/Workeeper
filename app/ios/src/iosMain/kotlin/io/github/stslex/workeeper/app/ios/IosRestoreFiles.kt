// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.database.AppDatabase
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.posix.AT_SYMLINK_NOFOLLOW
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_NONBLOCK
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.RENAME_EXCL
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.errno
import platform.posix.fstat
import platform.posix.fstatat
import platform.posix.fsync
import platform.posix.open
import platform.posix.openat
import platform.posix.read
import platform.posix.renameat
import platform.posix.renameatx_np
import platform.posix.stat
import platform.posix.unlinkat
import platform.posix.write

/** All methods run on the host's serialized I/O path after epoch reconciliation. */
internal class IosRestoreFiles(
    private val io: IosRestoreSyscalls = DarwinRestoreSyscalls,
    supportRoot: () -> String,
) {
    private val support by lazy(supportRoot)

    val assets get() = "$support/$INSTALLATION_DIRECTORY"
    val liveDirectory get() = "$support/Workeeper"
    val livePath get() = "$liveDirectory/${AppDatabase.NAME}"

    fun staged(ref: RestoreSourceRef) = "staged_restore_${ref.owner}.db"
    fun undo(ref: UndoRef) = "undo_${ref.owner}.db"

    fun removeUnused(owner: RestoreOwnerId, keepUndo: Boolean) {
        val stage = staged(RestoreSourceRef(owner))
        val undo = undo(UndoRef(owner))
        val validation = "validation_$owner.db"
        directory(assets) { owned ->
            removeValidationFiles(owned, validation)
            listOf(stage, "$stage.creating", "$undo.creating").forEach {
                removeRegular(owned, it)
            }
            if (!keepUndo) removeRegular(owned, undo)
            check(fsync(owned) == 0)
        }
        removeLivePartials(stage, undo)
    }

    private fun removeLivePartials(staged: String, undo: String) {
        val descriptor = open(liveDirectory, O_RDONLY or O_DIRECTORY or O_NOFOLLOW)
        if (descriptor < 0 && errno == ENOENT) return
        installEpochDescriptor(descriptor, "open directory", liveDirectory) { live ->
            removeRegular(live, "$staged.creating")
            removeRegular(live, "$undo.creating")
            check(fsync(live) == 0)
        }
    }

    fun stage(input: String, ref: RestoreSourceRef) {
        val owner = RestoreOwnerId(input.removePrefix("snapshot-").removeSuffix(".db"))
        require(input == "snapshot-$owner.db")
        directory(assets) { owned ->
            requireNoSidecars(owned, input)
            publishCopy(io, owned, input, owned, staged(ref), replace = false)
            requireNoSidecars(owned, input)
        }
    }

    fun validationCopy(owner: RestoreOwnerId, source: String, expected: Int? = null): String {
        check(source == staged(RestoreSourceRef(owner)) || source == undo(UndoRef(owner)))
        val version = verifyAsset(source)
        check(expected == null || version == expected) { "Snapshot schema differs from restore context" }
        val name = "validation_$owner.db"
        directory(assets) { owned -> publishCopy(io, owned, source, owned, name, replace = false) }
        return "$assets/$name"
    }

    fun liveValidationCopy(owner: RestoreOwnerId): String {
        requireLive()
        val name = "validation_$owner.db"
        val path = "$assets/$name"
        directory(assets) { owned ->
            val fd = openat(owned, name, O_CREAT or O_EXCL or O_NOFOLLOW or O_WRONLY, PRIVATE_FILE_MODE)
            installEpochDescriptor(fd, "reserve validation copy", name) { copyLiveSnapshot(livePath, path) }
        }
        return path
    }

    fun removeValidation(owner: RestoreOwnerId) {
        directory(assets) { owned -> removeValidationFiles(owned, "validation_$owner.db") }
    }

    fun captureUndo(source: RestoreSourceRef, ref: UndoRef) {
        directory(assets) { owned ->
            directory(liveDirectory) { live ->
                checkCapacity(fileSize(live, AppDatabase.NAME), fileSize(owned, staged(source)))
                publishCopy(io, live, AppDatabase.NAME, owned, undo(ref), replace = false)
            }
        }
    }

    fun hasRollbackCapacity(ref: UndoRef): Boolean = directory(assets) { owned ->
        val undoSize = fileSize(owned, undo(ref))
        hasRestoreCapacity(io.availableBytes(assets), undoSize)
    }

    fun checkRollbackCapacity(ref: UndoRef) {
        check(hasRollbackCapacity(ref)) { "Insufficient restore capacity" }
    }

    fun existingAsset(name: String): Boolean = directory(assets) { owned -> existsRegular(owned, name) }
    fun verifyAsset(name: String): Int = directory(assets) { owned ->
        check(existsRegular(owned, name)) { "Missing restore asset $name" }
        requireNoSidecars(owned, name)
        inspectSnapshot("$assets/$name")
    }

    fun requireLive() = directory(liveDirectory) { live ->
        fileSize(live, AppDatabase.NAME)
        sidecars.forEach { suffix -> existsRegular(live, AppDatabase.NAME + suffix) }
    }

    fun install(name: String) = directory(assets) { owned ->
        val owner = RestoreOwnerId(name.substringAfterLast('_').removeSuffix(".db"))
        require(name == staged(RestoreSourceRef(owner)) || name == undo(UndoRef(owner)))
        requireNoSidecars(owned, name)
        directory(liveDirectory) { live ->
            publishCopy(io, owned, name, live, AppDatabase.NAME, replace = true)
        }
    }

    private fun checkCapacity(vararg sizes: Long) {
        requireRestoreCapacity(io.availableBytes(assets), *sizes)
    }
}

internal fun requireRestoreCapacity(available: Long, vararg sizes: Long) {
    check(hasRestoreCapacity(available, *sizes)) { "Insufficient restore capacity" }
}

private fun hasRestoreCapacity(available: Long, vararg sizes: Long): Boolean {
    var remaining = available
    require(remaining >= 0) { "Invalid capacity" }
    for (size in sizes) {
        require(size >= 0) { "Invalid restore size" }
        if (size > remaining) return false
        remaining -= size
    }
    return remaining >= CAPACITY_MARGIN
}

private const val CAPACITY_MARGIN = 16L * 1024 * 1024
private const val PRIVATE_FILE_MODE = 0x180
private const val COPY_BUFFER_SIZE = 64 * 1024
private val sidecars = listOf("-wal", "-shm", "-journal")

private fun <T> directory(path: String, block: (Int) -> T): T =
    installEpochDescriptor(open(path, O_RDONLY or O_DIRECTORY or O_NOFOLLOW), "open directory", path, block)

private fun existsRegular(directory: Int, name: String): Boolean = memScoped {
    val metadata = alloc<stat>()
    if (fstatat(directory, name, metadata.ptr, AT_SYMLINK_NOFOLLOW) != 0) {
        check(errno == ENOENT) { "Cannot inspect $name: $errno" }
        false
    } else {
        check(metadata.st_mode.toInt() and S_IFMT == S_IFREG && metadata.st_nlink.toInt() == 1) {
            "Unsafe database file $name"
        }
        true
    }
}

private fun removeRegular(dir: Int, name: String) {
    if (existsRegular(dir, name)) check(unlinkat(dir, name, 0) == 0)
}

private fun requireNoSidecars(dir: Int, name: String) {
    sidecars.forEach { suffix -> check(!existsRegular(dir, name + suffix)) { "Snapshot has $suffix" } }
}

private fun removeValidationFiles(dir: Int, name: String) {
    for (suffix in listOf("", ".creating", ".lck") + sidecars) {
        removeRegular(dir, name + suffix)
    }
}

private fun fileSize(dir: Int, name: String): Long = withInput(dir, name) { _, size -> size }

private fun <T> withInput(dir: Int, name: String, body: (Int, Long) -> T): T {
    val flags = O_RDONLY or O_NOFOLLOW or O_NONBLOCK
    return installEpochDescriptor(openat(dir, name, flags), "open database file", name) { fd ->
        memScoped {
            val metadata = alloc<stat>()
            check(fstat(fd, metadata.ptr) == 0 && metadata.st_mode.toInt() and S_IFMT == S_IFREG)
            check(metadata.st_nlink.toInt() == 1 && metadata.st_size > 0) { "Unsafe or empty database file $name" }
            val result = body(fd, metadata.st_size)
            val current = alloc<stat>()
            check(fstatat(dir, name, current.ptr, AT_SYMLINK_NOFOLLOW) == 0)
            check(
                current.st_ino == metadata.st_ino && current.st_dev == metadata.st_dev &&
                    current.st_nlink == metadata.st_nlink && current.st_size == metadata.st_size &&
                    current.st_ctimespec.tv_sec == metadata.st_ctimespec.tv_sec &&
                    current.st_ctimespec.tv_nsec == metadata.st_ctimespec.tv_nsec,
            ) { "Database image changed during copy: $name" }
            result
        }
    }
}

private fun publishCopy(
    io: IosRestoreSyscalls,
    sourceDir: Int,
    source: String,
    targetDir: Int,
    target: String,
    replace: Boolean,
) {
    val temporary = if (replace) "$source.creating" else "$target.creating"
    // A replay of this exact undo may itself have died while copying into its live-directory slot.
    if (replace) removeRegular(targetDir, temporary)
    val fd = openat(targetDir, temporary, O_CREAT or O_EXCL or O_NOFOLLOW or O_WRONLY, PRIVATE_FILE_MODE)
    check(fd >= 0) { "Cannot create temporary $temporary: $errno" }
    try {
        installEpochDescriptor(fd, "open temporary", temporary) { output ->
            withInput(sourceDir, source) { input, size -> copyBytes(io, input, size, output) }
            check(fsync(output) == 0) { "Cannot sync $temporary: $errno" }
        }
        if (replace) {
            // A rollback journal may contain the only pre-image of an unfinished SQLite transaction.
            check(!existsRegular(targetDir, "$target-journal")) { "Unexpected rollback journal" }
            val oldSidecars = listOf("$target-wal", "$target-shm").filter { existsRegular(targetDir, it) }
            existsRegular(targetDir, target)
            oldSidecars.forEach { check(unlinkat(targetDir, it, 0) == 0) { "Cannot remove $it: $errno" } }
            check(io.install(targetDir, temporary, target) == 0) { "Cannot install $target: $errno" }
        } else {
            check(renameatx_np(targetDir, temporary, targetDir, target, RENAME_EXCL.toUInt()) == 0) {
                "Cannot publish immutable $target: $errno"
            }
        }
        check(io.syncDirectory(targetDir) == 0) { "Cannot sync directory for $target: $errno" }
    } finally {
        // Only this call could have created the partial. Failed cleanup is retryable by the owner sweep.
        unlinkat(targetDir, temporary, 0)
    }
}

private fun copyBytes(io: IosRestoreSyscalls, input: Int, size: Long, output: Int) {
    val bytes = ByteArray(COPY_BUFFER_SIZE)
    var total = 0L
    bytes.usePinned { pinned ->
        while (true) {
            var count: Long
            do {
                count = read(input, pinned.addressOf(0), bytes.size.toULong())
            } while (count < 0 && errno == EINTR)
            check(count >= 0 && count <= size - total) { "Cannot read stable database image: $errno" }
            if (count == 0L) break
            var at = 0
            while (at < count) {
                val n = io.writeBytes(output, pinned.addressOf(at), (count - at).toULong())
                if (n < 0 && errno == EINTR) continue
                check(n > 0) { "Cannot write database image: $errno" }
                at += n.toInt()
            }
            total += count
        }
    }
    check(total == size) { "Incomplete database image" }
}

internal interface IosRestoreSyscalls {
    fun availableBytes(path: String): Long
    fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long
    fun install(dir: Int, temporary: String, name: String): Int
    fun syncDirectory(dir: Int): Int
}

internal object DarwinRestoreSyscalls : IosRestoreSyscalls {
    override fun availableBytes(path: String): Long {
        val free = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null)
            ?.get(NSFileSystemFreeSize) as? NSNumber ?: error("Cannot query restore capacity")
        return free.longLongValue
    }

    override fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long = write(fd, source, size)

    override fun install(dir: Int, temporary: String, name: String): Int = renameat(dir, temporary, dir, name)

    override fun syncDirectory(dir: Int): Int = fsync(dir)
}
