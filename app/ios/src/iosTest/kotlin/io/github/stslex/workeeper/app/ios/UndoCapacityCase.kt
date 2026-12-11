// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.posix.ENOSPC
import platform.posix.set_posix_errno
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal enum class UndoCapacityCase { Exact, OneByteShort, CopyEnospc, CapacityDrop, CorruptUndo }

private class UndoCapacitySyscalls : IosRestoreSyscalls by DarwinRestoreSyscalls {
    var capacity: Long? = null
    var capacityDuringWrite: Long? = null
    var copiedBytes = 0L
    var fillDuringCopy = false
    var partialBytes = 0L
    var failedWrites = 0

    override fun availableBytes(path: String) = capacity ?: DarwinRestoreSyscalls.availableBytes(path)

    override fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long {
        capacityDuringWrite?.let { lowerCapacity ->
            val written = DarwinRestoreSyscalls.writeBytes(fd, source, size)
            capacity = lowerCapacity
            copiedBytes += written
            return written
        }
        if (!fillDuringCopy) return DarwinRestoreSyscalls.writeBytes(fd, source, size)
        if (partialBytes == 0L) {
            partialBytes = DarwinRestoreSyscalls.writeBytes(fd, source, 1uL)
            return partialBytes
        }
        failedWrites++
        set_posix_errno(ENOSPC)
        return -1
    }
}

internal suspend fun verifyUndoCapacity(
    images: ImageStorage,
    scenario: UndoCapacityCase,
    graph: suspend IosRuntime.() -> IosAppGraph,
) {
    val io = UndoCapacitySyscalls()
    val sandbox = IosRestoreTestSandbox(io)
    val storage = sandbox.storage()
    val claims = RollbackClaims(storage.protocol)
    val epochs = DialogReadEpoch(storage.epochs)
    val runtime = IosRuntime(
        images,
        { false },
        sandbox::open,
        storage = IosRestoreStorage(epochs, storage.journal, claims, storage.files),
    )
    var complete = false
    try {
        sandbox.create()
        runtime.start().join()
        runtime.withDatabase { sandbox.seed(it, "A") }
        val originalRows = runtime.withDatabase { it.trainingDao.getAll() }
        val result = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("B"), sandbox.context)
        val owner = assertNotNull(assertIs<IosReplacementResult.Serving>(result).owner)
        val serving = runtime.graph()
        val success = assertIs<AppDialog.RestoreSuccess>(serving.appDialogRepository.currentDialog.first())
        assertEquals(owner, success.terminalOwner)
        chooseThroughStore(runtime, serving, epochs, success, AppDialogUserAction.RequestUndo)
        val displayed = serving.appDialogRepository.currentDialog.first()
        val confirmation = assertIs<AppDialog.UndoRestoreConfirmation>(displayed)
        assertEquals(UndoRef(owner), confirmation.undoRef)
        val undoSize = withContext(Dispatchers.IO) {
            val image = sandbox.files.assets.toPath() / sandbox.files.undo(confirmation.undoRef)
            assertNotNull(FileSystem.SYSTEM.metadata(image).size)
        }
        val threshold = undoSize + 16L * 1024 * 1024
        val choice = suspend {
            chooseThroughStore(runtime, serving, epochs, confirmation, AppDialogUserAction.ConfirmUndo)
        }
        if (scenario == UndoCapacityCase.CorruptUndo) {
            val undoPath = sandbox.files.assets.toPath() / sandbox.files.undo(confirmation.undoRef)
            removeTrainingTagsWithIntactRoomIdentity(undoPath.toString())
            io.capacity = Long.MAX_VALUE
            verifyRejectedUndo(runtime, sandbox, serving, confirmation, choice)
            assertTrue(claims.rollbacks.isEmpty(), "Corrupt undo claimed a rollback")
            complete = true
            return
        }
        if (scenario != UndoCapacityCase.Exact) {
            val dropDuringCopy = scenario == UndoCapacityCase.CapacityDrop
            val writeFails = scenario == UndoCapacityCase.CopyEnospc
            io.fillDuringCopy = !dropDuringCopy
            io.capacity = if (scenario == UndoCapacityCase.OneByteShort) threshold - 1 else threshold
            if (dropDuringCopy) io.capacityDuringWrite = threshold - 1
            verifyRejectedUndo(runtime, sandbox, serving, confirmation, choice)
            assertTrue(claims.rollbacks.isEmpty(), "Reversible rejection claimed a rollback")
            assertEquals(if (writeFails) 1L else 0L, io.partialBytes)
            assertEquals(if (writeFails) 1 else 0, io.failedWrites)
            assertEquals(if (dropDuringCopy) undoSize else 0L, io.copiedBytes)
        }
        io.fillDuringCopy = false
        io.capacityDuringWrite = null
        io.capacity = threshold
        choice()
        val applied = claims.rollbacks.single()
        assertEquals(confirmation.undoRef, applied.sourceRef)
        assertEquals(RestoreAttempt.RollbackOrigin.UserUndo, applied.origin)
        assertEquals(originalRows, runtime.withDatabase { it.trainingDao.getAll() })
        val terminal = assertIs<AppDialog.UndoRestoreSuccess>(runtime.graph().appDialogRepository.currentDialog.first())
        assertEquals(applied.id, terminal.terminalOwner)
        val final = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
        assertNull(final.attempt)
        assertNull(final.activeUndo)
        assertNull(final.terminalOutbox)
        complete = true
    } finally {
        runtime.dispose().join()
        sandbox.close(preserveFiles = !complete || !runtime.isDisposed)
        if (complete) assertTrue(runtime.isDisposed)
    }
}

private suspend fun verifyRejectedUndo(
    runtime: IosRuntime,
    sandbox: IosRestoreTestSandbox,
    serving: IosAppGraph,
    confirmation: AppDialog.UndoRestoreConfirmation,
    choose: suspend () -> Unit,
) {
    val id = assertNotNull(runtime.currentId())
    val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
    val preferences = sandbox.store.data.first()
    assertEquals(confirmation.undoRef, before.activeUndo?.ref)
    assertNull(before.attempt)
    assertNull(before.terminalOutbox)
    val digest = sandbox.files.undoDigest(confirmation.undoRef)
    val liveRows = runtime.withDatabase(id) { it.trainingDao.getAll() }
    assertEquals("B", liveRows.single().name)
    choose()
    assertEquals(id, runtime.currentId(), "Undo preflight sealed the healthy serving generation")
    assertNull(runtime.problem.value)
    val grant = assertNotNull(runtime.admitUiGeneration(id))
    try {
        assertSame(serving, runtime.resolve())
    } finally {
        runtime.releaseUiGeneration(grant)
    }
    assertEquals(liveRows, runtime.withDatabase(id) { it.trainingDao.getAll() })
    assertEquals(listOf("B", "A"), sandbox.imageRows(confirmation.undoRef))
    assertEquals(digest, sandbox.files.undoDigest(confirmation.undoRef))
    assertEquals(confirmation, serving.appDialogRepository.currentDialog.first())
    assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
    assertEquals(preferences, sandbox.store.data.first())
    withContext(Dispatchers.IO) {
        val scratch = "validation_${confirmation.undoRef.owner}.db"
        assertTrue(FileSystem.SYSTEM.list(sandbox.files.assets.toPath()).none { it.name.startsWith(scratch) })
    }
}

private class RollbackClaims(private val delegate: RestoreStateRepository) : RestoreStateRepository by delegate {
    val rollbacks = mutableListOf<RestoreAttempt.Rollback>()

    override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
        if (attempt is RestoreAttempt.Rollback) rollbacks += attempt
        return delegate.beginAttempt(attempt)
    }
}
