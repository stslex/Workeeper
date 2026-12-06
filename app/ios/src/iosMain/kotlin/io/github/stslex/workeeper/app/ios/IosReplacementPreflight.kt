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
    private val validation: IosStagingValidation,
    private val verifyExisting: suspend () -> Unit,
    private val closeExisting: suspend () -> Unit,
    private val barrier: suspend (IosReplacementBarrier, RestoreOwnerId) -> Unit,
) {
    suspend fun reconcile(): RestoreProtocolState {
        val state = current()
        return when (val attempt = state.attempt) {
            null -> {
                validateDelivery(state)
                val owner = state.activeUndo?.ref?.owner ?: state.terminalOutbox?.owner
                if (owner != null) {
                    validatePointer(state)
                    verifyCandidate(owner)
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
            validation.verify(source, context.backupSchemaVersion)
            if (validCommittedSchema(attempt.id)) {
                verifyExisting()
                val active = usableUndo(undo, context.startedAtEpochMs)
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
        validation.verifyUndo(undo)
        withContext(Dispatchers.IO) { files.checkRollbackCapacity(undo) }
        val rollback = RestoreAttempt.Rollback(
            newRestoreOwner(),
            RestoreAttempt.Phase.Prepared,
            undo,
            RestoreAttempt.RollbackOrigin.ScenarioOneRecovery,
        )
        check(journal.beginCompensation(attempt.id, rollback)) { "Cannot claim exact compensation" }
        return recoverRollback(rollback, current())
    }

    private suspend fun validCommittedSchema(owner: RestoreOwnerId): Boolean = try {
        validation.verifyLive(owner)
        true
    } catch (failure: IosCandidateRejected) {
        // Only Room's explicit schema verdict permits replacing committed data. Operational failures retry.
        val cause = failure.cause
        val message = cause?.message.orEmpty()
        if (cause !is IllegalStateException || roomSchemaErrors.none(message::startsWith)) throw failure
        false
    }

    private suspend fun usableUndo(undo: UndoRef, startedAt: Long): ActiveUndo? {
        if (!withContext(Dispatchers.IO) { files.existingAsset(files.undo(undo)) }) return null
        validation.verifyUndo(undo)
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
            validation.verifyUndo(attempt.sourceRef)
            withContext(Dispatchers.IO) { files.checkRollbackCapacity(attempt.sourceRef) }
            closeExisting()
            withContext(Dispatchers.IO) { files.install(name) }
            check(journal.recordAttemptCommitted(attempt.id)) { "Cannot commit rollback" }
        }
        verifyCandidate(attempt.id)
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

    private suspend fun verifyCandidate(owner: RestoreOwnerId) {
        validation.verifyLive(owner)
        verifyExisting()
    }

    private suspend fun validatePointer(state: RestoreProtocolState) {
        val pointer = state.activeUndo ?: return
        validation.verifyUndo(pointer.ref)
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

private val roomSchemaErrors = listOf(
    "Pre-packaged database has an invalid schema:",
    "Migration didn't properly handle:",
    "Room cannot verify the data integrity.",
)
