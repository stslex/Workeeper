// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.core.logger.Log
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Runtime retains the mutex and Room ownership through publication or recovery. */
internal class IosReplacement(
    private val host: IosRuntime,
    private val storage: IosRestoreStorage,
    private val barrier: suspend (IosReplacementBarrier, RestoreOwnerId) -> Unit,
) {
    private val files = storage.files
    private val journal = storage.protocol
    private val replay = IosReplacementPreflight(
        journal,
        files,
        host.staging,
        host::verifyExistingCandidate,
        host::closeDatabase,
        barrier,
    )

    suspend fun restore(input: String, context: RestoreInProgressContext): IosReplacementResult {
        val owner = newRestoreOwner()
        val source = RestoreSourceRef(owner)
        val undo = UndoRef(owner)
        val original = host.currentId() ?: return IosReplacementResult.Unavailable
        val state = runCatching {
            replay.current().also { check(it.attempt == null) { "Another restore needs reconciliation" } }
        }.getOrElse { failure ->
            host.block(failure)
            return IosReplacementResult.RecoveryRequired(owner, failure)
        }
        val staged = runCatching {
            check(state.terminalOutbox == null) { "Previous terminal is awaiting acknowledgement" }
            withContext(Dispatchers.IO) {
                storage.journal.registerAssets(owner)
                files.stage(input, source)
            }
            host.staging.verify(source, context.backupSchemaVersion)
            barrier(IosReplacementBarrier.Staged, owner)
        }
        staged.exceptionOrNull()?.let { return IosReplacementResult.Rejected(owner, it) }

        val attempt = RestoreAttempt.Restore(owner, RestoreAttempt.Phase.Prepared, context, undo, source)
        var requiresRecovery = false
        var committed = false
        return runCatching {
            val db = host.quiesceForReplacement(original)
            withContext(Dispatchers.IO) {
                checkpointLiveDatabase(db)
                // Publication can succeed before a directory sync reports failure.
                requiresRecovery = true
                runCatching { files.captureUndo(source, undo) }
                    .onFailure { requiresRecovery = undoMayHaveBeenPublished(undo, it) }
                    .getOrThrow()
            }
            host.staging.verifyUndo(undo)
            check(journal.beginAttempt(attempt)) { "Restore claim is ambiguous" }
            barrier(IosReplacementBarrier.Prepared, owner)
            host.closeDatabase()
            withContext(Dispatchers.IO) { files.install(files.staged(source)) }
            barrier(IosReplacementBarrier.Renamed, owner)
            check(journal.recordAttemptCommitted(owner)) { "Restore commit is ambiguous" }
            committed = true
            barrier(IosReplacementBarrier.Committed, owner)
            activate(owner)
        }.getOrElse { failure ->
            if (requiresRecovery) {
                host.block(failure)
                if (committed) IosReplacementResult.CommittedWithEffectsPending(owner, failure)
                else IosReplacementResult.RecoveryRequired(owner, failure)
            } else {
                runCatching { host.resumeAfterRejection(original, failure) }.fold(
                    onSuccess = {
                        sweepUnusedAssets()
                        IosReplacementResult.Rejected(owner, failure)
                    },
                    onFailure = { IosReplacementResult.RecoveryRequired(owner, it) },
                )
            }
        }
    }

    suspend fun activate(owner: RestoreOwnerId?, allowCreate: Boolean = false): IosReplacementResult {
        host.staging.finish()
        val state = replay.reconcile()
        val terminal = state.terminalOutbox
        val idle = state.activeUndo == null && terminal == null
        val scratchOwner = if (idle) storage.journal.issuedOwnerForLiveValidation() else null
        // An issued name owns scratch only. Its abandoned undo may already be gone.
        if (scratchOwner != null) {
            host.closeDatabase()
            host.staging.verifyLive(scratchOwner)
        }
        host.armCandidate(allowCreate = allowCreate && idle && scratchOwner == null)
        val pending = terminal?.let {
            host.deliverTerminal(terminal)
            barrier(IosReplacementBarrier.Delivered, terminal.owner)
            acknowledgeDelivered(terminal)
        }
        sweepUnusedAssets()
        host.admitCandidate()
        return when {
            owner != null && terminal is RestoreTerminal.RestoreFailed -> IosReplacementResult.Compensated(
                owner,
                terminal.owner,
            )
            owner != null && pending != null -> IosReplacementResult.CommittedWithEffectsPending(owner, pending)
            else -> IosReplacementResult.Serving(owner, terminal)
        }
    }

    private fun undoMayHaveBeenPublished(undo: UndoRef, failure: Throwable): Boolean =
        runCatching { files.existingAsset(files.undo(undo)) }
            .onFailure(failure::addSuppressed)
            .getOrDefault(true)

    private suspend fun sweepUnusedAssets() {
        withContext(Dispatchers.IO) {
            runCatching { storage.journal.sweepUnusedAssets(files::removeUnused) }
                .onFailure { Log.tag("IosReplacement").e(it, "Restore file cleanup will retry") }
        }
    }

    private suspend fun acknowledgeDelivered(terminal: RestoreTerminal): Throwable? {
        val acknowledgement = runCatching { check(journal.acknowledgeTerminal(terminal.owner)) }
        val failure = acknowledgement.exceptionOrNull() ?: return null
        val state = replay.current()
        check(state.attempt == null && (state.terminalOutbox == null || state.terminalOutbox == terminal))
        return if (state.terminalOutbox == null) null else failure.also {
            Log.tag("IosReplacement").e(it, "Restore terminal acknowledgement will retry")
        }
    }

    suspend fun react(graph: IosAppGraph, choice: AppDialogUserChoice) {
        val dialog = choice.dialog
        if (graph.appDialogRepository.currentDialog.first() != dialog) return
        val state = replay.current()
        check(state.attempt == null)
        state.terminalOutbox?.let { terminal ->
            if (terminal.toDialog() != dialog || acknowledgeDelivered(terminal) != null) return
        }
        when (choice.action) {
            AppDialogUserAction.Acknowledge -> check(dialog !is AppDialog.UndoRestoreConfirmation)
            AppDialogUserAction.Cancel -> check(dialog is AppDialog.UndoRestoreConfirmation)
            AppDialogUserAction.RequestUndo -> {
                check(dialog is AppDialog.RestoreSuccess && dialog.previousVersionAvailable)
                val active = checkNotNull(state.activeUndo)
                check(active.ref.owner == dialog.terminalOwner)
                graph.appDialogRepository.publish(
                    AppDialog.UndoRestoreConfirmation(active.ref, active.originalDataDateEpochMs),
                )
            }
            AppDialogUserAction.ConfirmUndo -> {
                check(dialog is AppDialog.UndoRestoreConfirmation)
                if (state.activeUndo?.ref != dialog.undoRef) {
                    graph.dialogObserver.acknowledgeReaction(dialog)
                    return
                }
                val original = checkNotNull(host.currentId())
                val undo = RestoreAttempt.Rollback(
                    newRestoreOwner(),
                    RestoreAttempt.Phase.Prepared,
                    dialog.undoRef,
                    RestoreAttempt.RollbackOrigin.UserUndo,
                )
                host.staging.verifyUndo(undo.sourceRef)
                if (!withContext(Dispatchers.IO) { files.hasRollbackCapacity(undo.sourceRef) }) return
                runCatching { host.quiesceForReplacement(original) }.onFailure { failure ->
                    host.resumeAfterRejection(original, failure)
                    return
                }
                check(journal.beginAttempt(undo))
                activate(undo.id)
                return
            }
            AppDialogUserAction.Report, AppDialogUserAction.ExportDiagnostics -> return
        }
        graph.dialogObserver.acknowledgeReaction(dialog)
    }
}

internal fun RestoreTerminal.toDialog(): AppDialog = when (this) {
    is RestoreTerminal.RestoreSucceeded -> AppDialog.RestoreSuccess(restoredAtEpochMs, previousVersionAvailable, owner)
    is RestoreTerminal.RestoreFailed -> AppDialog.RestoreFailure(reason, owner)
    is RestoreTerminal.UndoSucceeded -> AppDialog.UndoRestoreSuccess(owner)
}

internal sealed interface IosReplacementResult {
    data object Unavailable : IosReplacementResult
    data class CommittedWithEffectsPending(val owner: RestoreOwnerId, val reason: Throwable) : IosReplacementResult
    data class Rejected(val owner: RestoreOwnerId, val reason: Throwable) : IosReplacementResult
    data class RecoveryRequired(val owner: RestoreOwnerId, val reason: Throwable) : IosReplacementResult
    data class Serving(val owner: RestoreOwnerId?, val terminal: RestoreTerminal?) : IosReplacementResult
    data class Compensated(val restore: RestoreOwnerId, val rollback: RestoreOwnerId) : IosReplacementResult
}
