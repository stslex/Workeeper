// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndo
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndoTransition
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolState
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.backup.api.scheduling.BackupErrorCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** All calls run under the process owner's transition mutex with ordinary admission closed. */
internal class IosReplacementPreflight(
    private val journal: RestoreStateRepository,
    private val files: IosRestoreFiles,
    private val verifyExisting: suspend () -> Unit,
    private val closeExisting: suspend () -> Unit,
    private val barrier: suspend (IosReplacementBarrier, RestoreOwnerId) -> Unit,
) {
    suspend fun reconcile(): RestoreProtocolState {
        val state = current()
        return when (val attempt = state.attempt) {
            null -> {
                validateDelivery(state)
                if (state.activeUndo != null || state.terminalOutbox != null) {
                    validatePointer(state)
                    verifyExisting()
                }
                state
            }

            is RestoreAttempt.Restore -> recoverRestore(attempt, state)
            is RestoreAttempt.Rollback -> recoverRollback(attempt, state)
        }
    }

    private suspend fun recoverRestore(
        attempt: RestoreAttempt.Restore,
        state: RestoreProtocolState,
    ): RestoreProtocolState {
        check(state.terminalOutbox == null)
        val context = checkNotNull(attempt.context)
        val undo = checkNotNull(attempt.undoRef)
        val source = checkNotNull(attempt.sourceRef)
        check(undo.owner == attempt.id && source.owner == attempt.id)
        if (attempt.phase == RestoreAttempt.Phase.Committed) {
            withContext(Dispatchers.IO) {
                check(files.verifyAsset(files.staged(source)) == context.backupSchemaVersion)
                files.requireLive()
            }
            val candidate = runCatching { verifyExisting() }
            candidate.exceptionOrNull()?.let { if (it !is IosCandidateRejected) throw it }
            if (candidate.isSuccess) {
                val active = withContext(Dispatchers.IO) { usableUndo(undo, context.startedAtEpochMs) }
                return finalize(
                    attempt,
                    ActiveUndoTransition.Replace(active),
                    RestoreTerminal.RestoreSucceeded(
                        attempt.id,
                        Clock.System.now().toEpochMilliseconds(),
                        active != null,
                    ),
                )
            }
        }
        validatePointer(state)
        withContext(Dispatchers.IO) {
            files.verifyAsset(files.undo(undo))
            files.checkRollbackCapacity(undo)
        }
        val rollback = RestoreAttempt.Rollback(
            newRestoreOwner(),
            RestoreAttempt.Phase.Prepared,
            undo,
            RestoreAttempt.RollbackOrigin.ScenarioOneRecovery,
        )
        check(journal.beginCompensation(attempt.id, rollback)) { "Cannot claim exact compensation" }
        return recoverRollback(rollback, current())
    }

    private fun usableUndo(undo: UndoRef, startedAt: Long): ActiveUndo? {
        if (!files.existingAsset(files.undo(undo))) return null
        files.verifyAsset(files.undo(undo))
        return ActiveUndo(undo, startedAt)
    }

    private suspend fun recoverRollback(
        attempt: RestoreAttempt.Rollback,
        state: RestoreProtocolState,
    ): RestoreProtocolState {
        check(state.terminalOutbox == null && state.attempt == attempt)
        if (attempt.origin == RestoreAttempt.RollbackOrigin.UserUndo) {
            check(state.activeUndo?.ref == attempt.sourceRef)
        }
        if (state.activeUndo?.ref != attempt.sourceRef) validatePointer(state)
        if (attempt.phase == RestoreAttempt.Phase.Prepared) {
            val name = files.undo(attempt.sourceRef)
            withContext(Dispatchers.IO) {
                files.verifyAsset(name)
                files.checkRollbackCapacity(attempt.sourceRef)
            }
            closeExisting()
            withContext(Dispatchers.IO) { files.install(name) }
            check(journal.recordAttemptCommitted(attempt.id)) { "Cannot commit rollback" }
        }
        withContext(Dispatchers.IO) { files.requireLive() }
        verifyExisting()
        val terminal = when (attempt.origin) {
            RestoreAttempt.RollbackOrigin.UserUndo -> RestoreTerminal.UndoSucceeded(attempt.id)
            RestoreAttempt.RollbackOrigin.ScenarioOneRecovery -> RestoreTerminal.RestoreFailed(
                attempt.id,
                BackupErrorCode.Unknown,
            )
        }
        return finalize(attempt, ActiveUndoTransition.ClearIf(attempt.sourceRef), terminal)
    }

    private suspend fun finalize(
        attempt: RestoreAttempt,
        transition: ActiveUndoTransition,
        terminal: RestoreTerminal,
    ): RestoreProtocolState {
        check(journal.finalizeAttempt(attempt.id, transition, terminal)) { "Finalization pending" }
        val final = current()
        check(final.attempt == null && final.terminalOutbox == terminal)
        validateDelivery(final)
        barrier(IosReplacementBarrier.Finalized, attempt.id)
        return final
    }

    private suspend fun validatePointer(state: RestoreProtocolState) {
        val pointer = state.activeUndo ?: return
        withContext(Dispatchers.IO) { files.verifyAsset(files.undo(pointer.ref)) }
    }

    suspend fun current(): RestoreProtocolState {
        val state = journal.readProtocol()
        check(state is RestoreProtocolRead.Current) { "Unverifiable local restore journal" }
        return state.state
    }

    private fun validateDelivery(state: RestoreProtocolState) {
        when (val terminal = state.terminalOutbox) {
            is RestoreTerminal.RestoreSucceeded -> {
                check(terminal.previousVersionAvailable == (state.activeUndo != null))
                check(state.activeUndo?.let { it.ref.owner == terminal.owner } != false)
            }
            is RestoreTerminal.UndoSucceeded -> check(state.activeUndo == null)
            is RestoreTerminal.RestoreFailed, null -> Unit
        }
    }
}

internal fun newRestoreOwner() = RestoreOwnerId(Uuid.random().toString())

internal enum class IosReplacementBarrier { Staged, Prepared, Renamed, Committed, Finalized, Delivered }
