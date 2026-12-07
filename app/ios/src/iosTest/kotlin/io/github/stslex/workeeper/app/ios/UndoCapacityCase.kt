// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal suspend fun verifyUndoCapacity(
    images: ImageStorage,
    rejectFirst: Boolean,
    graph: suspend IosRuntime.() -> IosAppGraph,
) {
    val capacity = MutableStateFlow<Long?>(null)
    val sandbox = IosRestoreTestSandbox(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
        override fun availableBytes(path: String) = capacity.value ?: DarwinRestoreSyscalls.availableBytes(path)
    })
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
        val threshold = withContext(Dispatchers.IO) {
            val image = sandbox.files.assets.toPath() / sandbox.files.undo(confirmation.undoRef)
            assertNotNull(FileSystem.SYSTEM.metadata(image).size) + 16L * 1024 * 1024
        }
        val choice = suspend {
            chooseThroughStore(runtime, serving, epochs, confirmation, AppDialogUserAction.ConfirmUndo)
        }
        if (rejectFirst) {
            capacity.value = threshold - 1
            verifyRejectedUndo(runtime, sandbox, serving, confirmation, choice)
            assertTrue(claims.rollbacks.isEmpty(), "Reversible rejection claimed a rollback")
        }
        capacity.value = threshold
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
    assertEquals(id, runtime.currentId(), "Insufficient undo capacity sealed the healthy serving generation")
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
}

private class RollbackClaims(private val delegate: RestoreStateRepository) : RestoreStateRepository by delegate {
    val rollbacks = mutableListOf<RestoreAttempt.Rollback>()

    override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
        if (attempt is RestoreAttempt.Rollback) rollbacks += attempt
        return delegate.beginAttempt(attempt)
    }
}
