// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpoch
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpochSource
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import io.github.stslex.workeeper.feature.app_dialogs.impl.mvi.store.AppDialogStore.Action
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import platform.Foundation.NSThread
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal enum class SupersededUndoCase { Delayed, Resurfaced }

internal suspend fun verifySupersededUndo(
    case: SupersededUndoCase,
    images: ImageStorage,
    graph: suspend IosRuntime.() -> IosAppGraph,
) {
    val sandbox = IosRestoreTestSandbox()
    val storage = sandbox.storage()
    val epochs = DialogReadEpoch(storage.epochs)
    val acknowledgement = DialogAcknowledgement(storage.protocol)
    val runtime = IosRuntime(
        images,
        { false },
        sandbox::open,
        storage = IosRestoreStorage(epochs, storage.journal, acknowledgement, storage.files),
    )
    var complete = false
    try {
        sandbox.create()
        runtime.start().join()
        runtime.withDatabase { sandbox.seed(it, "A") }
        val firstResult = restore(runtime, sandbox, "B")
        val firstOwner = assertNotNull(assertIs<IosReplacementResult.Serving>(firstResult).owner)
        val firstGraph = runtime.graph()
        val first = firstGraph.successFor(firstOwner)
        chooseThroughStore(runtime, firstGraph, epochs, first, AppDialogUserAction.RequestUndo)
        val previous = assertIs<AppDialog.UndoRestoreConfirmation>(firstGraph.appDialogRepository.currentDialog.first())
        assertEquals(first.terminalOwner, previous.undoRef.owner)
        acknowledgement.deferNext = case == SupersededUndoCase.Delayed
        val result = restore(runtime, sandbox, "C")
        val owner = when (case) {
            SupersededUndoCase.Delayed -> assertIs<IosReplacementResult.CommittedWithEffectsPending>(result).owner
            SupersededUndoCase.Resurfaced -> assertNotNull(assertIs<IosReplacementResult.Serving>(result).owner)
        }
        val currentGraph = runtime.graph()
        val current = currentGraph.successFor(owner)
        assertNotEquals(previous.undoRef.owner, current.terminalOwner)
        val actions = SupersededChoices(runtime, sandbox, currentGraph, epochs)
        actions.verifyStaleChoice(case, previous, current, acknowledgement.pending)
        if (case == SupersededUndoCase.Delayed) {
            actions.confirmCurrentUndo(current)
            val final = runtime.graph().appDialogRepository.currentDialog.first()
            val rollback = assertNotNull(assertIs<AppDialog.UndoRestoreSuccess>(final).terminalOwner)
            assertNotEquals(current.terminalOwner, rollback)
            assertNotEquals(previous.undoRef.owner, rollback)
            println("confirmed N dialog=$final")
        }
        complete = true
    } finally {
        runtime.dispose().join()
        sandbox.close(preserveFiles = !complete || !runtime.isDisposed)
        if (complete) assertTrue(runtime.isDisposed, "Release the Room owner before removing the sandbox")
    }
}

private suspend fun restore(runtime: IosRuntime, sandbox: IosRestoreTestSandbox, label: String) =
    runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot(label), sandbox.context)

private suspend fun IosAppGraph.successFor(owner: RestoreOwnerId): AppDialog.RestoreSuccess {
    val dialog = assertIs<AppDialog.RestoreSuccess>(appDialogRepository.currentDialog.first())
    assertEquals(owner, dialog.terminalOwner)
    assertTrue(dialog.previousVersionAvailable)
    return dialog
}

private class DialogAcknowledgement(private val journal: RestoreStateRepository) : RestoreStateRepository by journal {
    var deferNext = false
    var pending: RestoreTerminal? = null
        private set

    override suspend fun acknowledgeTerminal(owner: RestoreOwnerId): Boolean {
        if (!deferNext) return journal.acknowledgeTerminal(owner)
        deferNext = false
        val state = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
        val actual = assertNotNull(state.terminalOutbox)
        assertEquals(owner, actual.owner)
        pending = actual
        return false
    }
}

private class SupersededChoices(
    private val runtime: IosRuntime,
    private val sandbox: IosRestoreTestSandbox,
    private val graph: IosAppGraph,
    private val epochs: DialogReadEpoch,
) {
    private val dialogs = graph.appDialogRepository

    suspend fun verifyStaleChoice(
        case: SupersededUndoCase,
        previous: AppDialog.UndoRestoreConfirmation,
        current: AppDialog.RestoreSuccess,
        pending: RestoreTerminal?,
    ) {
        val id = assertNotNull(runtime.currentId())
        val owner = assertNotNull(current.terminalOwner)
        val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
        assertEquals(UndoRef(owner), before.activeUndo?.ref)
        assertNull(before.attempt)
        assertEquals(pending, before.terminalOutbox)
        if (case == SupersededUndoCase.Delayed) assertEquals(current, assertNotNull(pending).toDialog())
        assertEquals(current, dialogs.currentDialog.first())
        println("case=$case P=${previous.undoRef.owner} N=$owner generation=$id path=${sandbox.files.livePath}")
        println("dialogBefore=$current journalBefore=$before")
        when (case) {
            SupersededUndoCase.Delayed -> {
                chooseThroughStore(
                    runtime,
                    graph,
                    epochs,
                    previous,
                    AppDialogUserAction.ConfirmUndo,
                    displayed = current,
                )
                assertCurrent(id, current, UndoRef(owner), pending, "delayed P while N displayed")
            }
            SupersededUndoCase.Resurfaced -> {
                chooseThroughStore(runtime, graph, epochs, current, AppDialogUserAction.Acknowledge)
                assertEquals(previous, dialogs.currentDialog.first())
                chooseThroughStore(runtime, graph, epochs, previous, AppDialogUserAction.ConfirmUndo)
                assertCurrent(id, null, UndoRef(owner), null, "resurfaced P after N acknowledgement")
            }
        }
        assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
    }

    private suspend fun assertCurrent(
        id: Int,
        expected: AppDialog?,
        owner: UndoRef,
        pending: RestoreTerminal?,
        phase: String,
    ) {
        val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
        val displayed = dialogs.currentDialog.first()
        val rows = sandbox.imageRows(owner)
        val observation = "$phase id=${runtime.currentId()}/$id problem=${runtime.problem.value} " +
            "dialog=$displayed journal=$state liveAndUndoRows=$rows"
        println("$observation durablePreferences=${sandbox.store.data.first()}")
        assertEquals(id, runtime.currentId(), observation)
        assertNull(runtime.problem.value, observation)
        assertEquals(expected, displayed, observation)
        assertEquals(owner, state.activeUndo?.ref, observation)
        assertNull(state.attempt, observation)
        assertEquals(pending, state.terminalOutbox, observation)
        assertEquals(listOf("C", "B"), rows, observation)
        assertEquals("C", runtime.withDatabase(id) { it.trainingDao.getById(sandbox.row)?.name })
    }

    suspend fun confirmCurrentUndo(current: AppDialog.RestoreSuccess) {
        val previousId = assertNotNull(runtime.currentId())
        chooseThroughStore(runtime, graph, epochs, current, AppDialogUserAction.RequestUndo)
        val actual = assertIs<AppDialog.UndoRestoreConfirmation>(dialogs.currentDialog.first())
        assertEquals(current.terminalOwner, actual.undoRef.owner)
        val acknowledged = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
        assertNull(acknowledged.terminalOutbox)
        assertEquals(actual.undoRef, acknowledged.activeUndo?.ref)
        chooseThroughStore(runtime, graph, epochs, actual, AppDialogUserAction.ConfirmUndo)
        val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
        val nextId = assertNotNull(runtime.currentId())
        assertTrue(nextId > previousId)
        assertNull(runtime.problem.value)
        assertNull(state.attempt)
        assertNull(state.activeUndo)
        assertNull(state.terminalOutbox)
        val live = runtime.withDatabase(nextId) { it.trainingDao.getById(sandbox.row)?.name }
        println("confirmed N undo id=$nextId journal=$state liveRow=$live")
        assertEquals("B", live)
    }
}

internal suspend fun chooseThroughStore(
    runtime: IosRuntime,
    graph: IosAppGraph,
    epochs: DialogReadEpoch,
    dialog: AppDialog,
    action: AppDialogUserAction,
    displayed: AppDialog = dialog,
) = coroutineScope {
    val lifecycle = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
    }
    val store = graph.appDialogGraphFactory.createAppDialogGraph().appDialogStore
    store.init(lifecycle)
    try {
        store.state.first { it.current == displayed }
        val expected = AppDialogUserChoice(dialog, action)
        val emitted = async(start = CoroutineStart.UNDISPATCHED) {
            graph.dialogObserver.observeUserActions().first { it == expected }
        }
        val reading = epochs.nextDialogRead()
        store.consume(Action.Choose(dialog, action))
        assertEquals(expected, emitted.await())
        reading.await()
        // The current-dialog read holds the transition mutex. An obsolete refresh joins behind that decision.
        runtime.refresh(0).join()
    } finally {
        store.dispose()
        lifecycle.lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}

internal class DialogReadEpoch(private val delegate: InstallEpochSource) : InstallEpochSource {
    private val reader = MutableStateFlow<CompletableDeferred<Unit>?>(null)

    fun nextDialogRead() = CompletableDeferred<Unit>().also { check(reader.compareAndSet(null, it)) }

    override suspend fun installEpoch(): InstallEpoch {
        val onMain = NSThread.isMainThread
        val epoch = delegate.installEpoch()
        if (onMain) reader.getAndUpdate { null }?.complete(Unit)
        return epoch
    }
}
