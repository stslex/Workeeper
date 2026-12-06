// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.data.dataStore.restore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndo
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndoTransition
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpoch
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpochSource
import io.github.stslex.workeeper.core.data.backup.api.restore.LegacyRestoreOwners
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolState
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.dataStore.core.DataStorePathResolver
import io.github.stslex.workeeper.core.data.dataStore.core.DataStoreProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

const val RESTORE_STATE_PREFERENCES = "restore_state_prefs"

/** Owner-checked attempt, undo pointer and terminal edits share a single Preferences file. */
class PreferencesRestoreJournal(
    private val dataStore: DataStore<Preferences>,
    private val epochs: InstallEpochSource,
    private val requireEnvelope: Boolean = false,
) : RestoreStateRepository {

    constructor(paths: DataStorePathResolver, epochs: InstallEpochSource) : this(
        DataStoreProvider(RESTORE_STATE_PREFERENCES, paths).dataStore,
        epochs,
        requireEnvelope = true,
    )

    /** The collector may touch only names issued by this installation's journal. */
    suspend fun registerAssets(owner: RestoreOwnerId) {
        val epoch = epochs.installEpoch()
        dataStore.edit { prefs ->
            check(reconcileForMutation(prefs, epoch))
            val state = checkNotNull(decodeCurrentOrNull(prefs, epoch))
            check(state.attempt == null && state.terminalOutbox == null)
            val issued = prefs[KEY_LOCAL_ASSET_OWNERS].orEmpty()
            check(owner.value !in issued)
            prefs[KEY_LOCAL_ASSET_OWNERS] = issued + owner.value
        }
    }

    suspend fun issuedOwnerForLiveValidation(): RestoreOwnerId? {
        val epoch = epochs.installEpoch()
        val prefs = dataStore.data.first()
        check(epochError(prefs, epoch) == null && prefs[KEY_INSTALL_EPOCH] == epoch.toString())
        check(!hasForeignRecord(prefs, epoch))
        val state = checkNotNull(decodeCurrentOrNull(prefs, epoch))
        check(state.attempt == null && state.activeUndo == null && state.terminalOutbox == null)
        return prefs[KEY_LOCAL_ASSET_OWNERS].orEmpty().asSequence()
            .mapNotNull(::parseIssuedOwner)
            .minByOrNull(RestoreOwnerId::value)
    }

    suspend fun sweepUnusedAssets(remove: (RestoreOwnerId, keepUndo: Boolean) -> Unit) {
        val epoch = epochs.installEpoch()
        dataStore.edit { prefs ->
            check(reconcileForMutation(prefs, epoch))
            val state = checkNotNull(decodeCurrentOrNull(prefs, epoch))
            if (state.attempt != null || state.terminalOutbox != null) return@edit
            val issued = prefs[KEY_LOCAL_ASSET_OWNERS].orEmpty()
            val retained = issued.toMutableSet()
            for (raw in issued) {
                val owner = parseIssuedOwner(raw) ?: continue
                val keepUndo = state.activeUndo?.ref?.owner == owner
                remove(owner, keepUndo)
                if (!keepUndo) retained.remove(raw)
            }
            if (retained.isEmpty()) prefs.remove(KEY_LOCAL_ASSET_OWNERS) else prefs[KEY_LOCAL_ASSET_OWNERS] = retained
        }
    }

    private fun parseIssuedOwner(raw: String): RestoreOwnerId? = try {
        RestoreOwnerId(raw)
    } catch (_: IllegalArgumentException) {
        null
    }

    override suspend fun readProtocol(): RestoreProtocolRead =
        readProtocol(epochs.installEpoch())

    override suspend fun installLegacyState(
        epoch: InstallEpoch,
        attempt: RestoreAttempt?,
        activeUndo: ActiveUndo?,
    ): Boolean {
        val localEpoch = epochs.installEpoch()
        if (epoch != localEpoch) return false
        validateAttempt(attempt)

        var installed = false
        dataStore.edit { prefs ->
            if (epochError(prefs, localEpoch) != null) return@edit
            when (prefs[KEY_INSTALL_EPOCH]) {
                null -> {
                    if (!hasReleasedState(prefs)) {
                        clearAllKnownState(prefs)
                        prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
                        return@edit
                    }
                    clearAllKnownState(prefs)
                    prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
                    attempt?.let { writeAttempt(prefs, localEpoch, it) }
                    activeUndo?.let { writeActiveUndo(prefs, localEpoch, it) }
                    installed = true
                }

                localEpoch.toString() -> {
                    reconcileRecordEpochs(prefs, localEpoch)
                    clearReleasedAndObsoleteState(prefs)
                    val current = decodeCurrentOrNull(prefs, localEpoch) ?: return@edit
                    installed = current.attempt == attempt &&
                        current.activeUndo == activeUndo &&
                        current.terminalOutbox == null
                }

                else -> {
                    // A migration snapshot must never overwrite state that raced in from elsewhere.
                    clearAllKnownState(prefs)
                    prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
                }
            }
        }
        return installed
    }

    override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
        require(attempt.phase == RestoreAttempt.Phase.Prepared) {
            "an attempt enters the slot as Prepared, not ${attempt.phase}"
        }
        validateAttempt(attempt)
        val epoch = epochs.installEpoch()
        var claimed = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val state = decodeCurrentOrNull(prefs, epoch) ?: return@edit
            if (state.terminalOutbox != null) return@edit
            when (state.attempt) {
                attempt -> claimed = true

                null -> {
                    if (!attempt.hasValidUserUndoPointer(state)) return@edit
                    writeAttempt(prefs, epoch, attempt)
                    claimed = true
                }

                else -> claimed = false
            }
        }
        return claimed
    }

    override suspend fun recordAttemptCommitted(attemptId: RestoreOwnerId): Boolean {
        val epoch = epochs.installEpoch()
        var committed = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val attempt = decodeCurrentOrNull(prefs, epoch)?.attempt ?: return@edit
            if (attempt.id != attemptId) return@edit
            if (attempt.phase == RestoreAttempt.Phase.Committed) {
                committed = true
                return@edit
            }
            prefs[KEY_ATTEMPT_PHASE] = RestoreAttempt.Phase.Committed.name
            committed = true
        }
        return committed
    }

    override suspend fun beginCompensation(
        restoreAttemptId: RestoreOwnerId,
        rollback: RestoreAttempt.Rollback,
    ): Boolean {
        require(rollback.phase == RestoreAttempt.Phase.Prepared) {
            "a compensation enters the slot as Prepared, not ${rollback.phase}"
        }
        val epoch = epochs.installEpoch()
        var replaced = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val state = decodeCurrentOrNull(prefs, epoch) ?: return@edit
            val restore = state.attempt as? RestoreAttempt.Restore ?: return@edit
            if (restore.id != restoreAttemptId) return@edit
            if (rollback.id == restore.id) return@edit
            if (restore.undoRef != rollback.sourceRef) return@edit
            if (rollback.origin != RestoreAttempt.RollbackOrigin.ScenarioOneRecovery) return@edit
            if (state.terminalOutbox != null) return@edit
            writeAttempt(prefs, epoch, rollback)
            replaced = true
        }
        return replaced
    }

    override suspend fun discardPreparedAttempt(attemptId: RestoreOwnerId): Boolean {
        val epoch = epochs.installEpoch()
        var discarded = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val attempt = decodeCurrentOrNull(prefs, epoch)?.attempt ?: return@edit
            if (attempt.id != attemptId || attempt.phase != RestoreAttempt.Phase.Prepared) {
                return@edit
            }
            clearAttempt(prefs)
            discarded = true
        }
        return discarded
    }

    override suspend fun finalizeAttempt(
        attemptId: RestoreOwnerId,
        activeUndoTransition: ActiveUndoTransition,
        terminal: RestoreTerminal,
    ): Boolean {
        if (terminal.owner != attemptId) return false
        val epoch = epochs.installEpoch()
        var finalized = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val state = decodeCurrentOrNull(prefs, epoch) ?: return@edit
            if (state.attempt == null && state.terminalOutbox == terminal) {
                finalized = finalizedStateMatches(state, activeUndoTransition, terminal)
                return@edit
            }
            val attempt = state.attempt ?: return@edit
            if (attempt.id != attemptId || attempt.phase != RestoreAttempt.Phase.Committed) {
                return@edit
            }
            if (state.terminalOutbox != null ||
                !finalizationMatches(attempt, activeUndoTransition, terminal) ||
                !attempt.hasValidUserUndoPointer(state)
            ) {
                return@edit
            }

            applyActiveUndoTransition(
                transition = activeUndoTransition,
                currentActiveUndo = state.activeUndo,
                clear = { clearActiveUndo(prefs) },
                write = { writeActiveUndo(prefs, epoch, it) },
            )
            clearAttempt(prefs)
            writeTerminal(prefs, epoch, terminal)
            if (requireEnvelope) {
                prefs[KEY_LOCAL_FINALIZATION] = finalizedProof(terminal, decodeActiveUndo(prefs, epoch))
            }
            finalized = true
        }
        return finalized
    }

    override suspend fun acknowledgeTerminal(owner: RestoreOwnerId): Boolean {
        val epoch = epochs.installEpoch()
        var acknowledged = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val terminal = decodeCurrentOrNull(prefs, epoch)?.terminalOutbox ?: return@edit
            if (terminal.owner != owner) return@edit
            clearTerminal(prefs)
            if (requireEnvelope) prefs.remove(KEY_LOCAL_FINALIZATION)
            acknowledged = true
        }
        return acknowledged
    }

    override suspend fun abandonInterruptedAttempt(attemptId: RestoreOwnerId): Boolean {
        val epoch = epochs.installEpoch()
        var abandoned = false
        dataStore.edit { prefs ->
            if (!reconcileForMutation(prefs, epoch)) return@edit
            val attempt = decodeCurrentOrNull(prefs, epoch)?.attempt
            if (!attempt.isAbandonableInterrupted(attemptId)) return@edit
            clearAttempt(prefs)
            clearActiveUndo(prefs)
            clearTerminal(prefs)
            abandoned = true
        }
        return abandoned
    }

    override fun observeActiveUndo(): Flow<ActiveUndo?> = flow {
        val localEpoch = epochs.installEpoch()
        readProtocol(localEpoch)
        emitAll(
            dataStore.data.map { prefs ->
                if (requireEnvelope) return@map observeLocalUndo(prefs, localEpoch)
                if (prefs[KEY_INSTALL_EPOCH] != localEpoch.toString()) return@map null
                val recordEpoch = prefs[KEY_ACTIVE_UNDO_EPOCH]
                if (recordEpoch != null && recordEpoch != localEpoch.toString()) return@map null
                runCatching { decodeActiveUndo(prefs, localEpoch) }.getOrNull()
            },
        )
    }.distinctUntilChanged()

    private suspend fun observeLocalUndo(prefs: Preferences, localEpoch: InstallEpoch): ActiveUndo? {
        if (epochError(prefs, localEpoch) != null) return null
        if (prefs[KEY_INSTALL_EPOCH] == localEpoch.toString() && !hasForeignRecord(prefs, localEpoch)) {
            return decodeCurrentOrNull(prefs, localEpoch)?.activeUndo
        }
        return (readProtocol(localEpoch) as? RestoreProtocolRead.Current)?.state?.activeUndo
    }

    private suspend fun readProtocol(localEpoch: InstallEpoch): RestoreProtocolRead {
        lateinit var result: RestoreProtocolRead
        dataStore.edit { prefs ->
            epochError(prefs, localEpoch)?.let { reason ->
                result = RestoreProtocolRead.Corrupt(localEpoch, reason)
                return@edit
            }
            val storedEpoch = prefs[KEY_INSTALL_EPOCH]
            if (storedEpoch == null && hasReleasedState(prefs)) {
                result = RestoreProtocolRead.Legacy(
                    epoch = localEpoch,
                    state = readLegacyState(prefs),
                )
                return@edit
            }
            if (storedEpoch != localEpoch.toString()) {
                clearAllKnownState(prefs)
                prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
            } else {
                reconcileRecordEpochs(prefs, localEpoch)
                clearReleasedAndObsoleteState(prefs)
            }
            result = decodeCurrent(prefs, localEpoch)
        }
        return result
    }

    private fun epochError(prefs: Preferences, localEpoch: InstallEpoch): String? =
        if (requireEnvelope) validateProtocolEpochs(prefs, localEpoch) else null

    private fun reconcileForMutation(
        prefs: MutablePreferences,
        localEpoch: InstallEpoch,
    ): Boolean {
        if (epochError(prefs, localEpoch) != null) return false
        val storedEpoch = prefs[KEY_INSTALL_EPOCH]
        if (storedEpoch == null && hasReleasedState(prefs)) return false
        if (storedEpoch != localEpoch.toString()) {
            clearAllKnownState(prefs)
            prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
            return true
        }
        reconcileRecordEpochs(prefs, localEpoch)
        clearReleasedAndObsoleteState(prefs)
        return true
    }

    private fun reconcileRecordEpochs(
        prefs: MutablePreferences,
        localEpoch: InstallEpoch,
    ) {
        if (hasForeignRecord(prefs, localEpoch)) {
            // GUARD: a mixed-epoch envelope is foreign as a whole. See backup-recovery.md.
            clearAllKnownState(prefs)
            prefs[KEY_INSTALL_EPOCH] = localEpoch.toString()
        }
    }

    private fun hasForeignRecord(prefs: Preferences, localEpoch: InstallEpoch): Boolean =
        listOf(prefs[KEY_ATTEMPT_EPOCH], prefs[KEY_ACTIVE_UNDO_EPOCH], prefs[KEY_TERMINAL_EPOCH])
            .any { recordEpoch -> recordEpoch != null && recordEpoch != localEpoch.toString() }

    private fun decodeCurrent(
        prefs: Preferences,
        epoch: InstallEpoch,
    ): RestoreProtocolRead = try {
        val state = RestoreProtocolState(
            installEpoch = epoch,
            attempt = decodeAttempt(prefs, epoch),
            activeUndo = decodeActiveUndo(prefs, epoch),
            terminalOutbox = decodeTerminal(prefs, epoch),
        )
        if (requireEnvelope) {
            val expected = state.terminalOutbox?.let { finalizedProof(it, state.activeUndo) }
            if (prefs[KEY_LOCAL_FINALIZATION] != expected) corrupt("Finalized owner or payload mismatch")
        }
        RestoreProtocolRead.Current(state)
    } catch (failure: ProtocolDecodeException) {
        RestoreProtocolRead.Corrupt(epoch, failure.message.orEmpty())
    } catch (failure: IllegalArgumentException) {
        RestoreProtocolRead.Corrupt(epoch, failure.message.orEmpty())
    }

    private fun decodeCurrentOrNull(
        prefs: Preferences,
        epoch: InstallEpoch,
    ): RestoreProtocolState? =
        (decodeCurrent(prefs, epoch) as? RestoreProtocolRead.Current)?.state

    private fun finalizationMatches(
        attempt: RestoreAttempt,
        transition: ActiveUndoTransition,
        terminal: RestoreTerminal,
    ): Boolean = when (attempt) {
        is RestoreAttempt.Restore -> {
            val replacement = (transition as? ActiveUndoTransition.Replace)?.activeUndo
            transition is ActiveUndoTransition.Replace &&
                terminal is RestoreTerminal.RestoreSucceeded &&
                terminal.previousVersionAvailable == (replacement != null) &&
                (replacement == null || replacement.ref == attempt.undoRef)
        }

        is RestoreAttempt.Rollback -> {
            val terminalMatchesOrigin = when (attempt.origin) {
                RestoreAttempt.RollbackOrigin.UserUndo -> terminal is RestoreTerminal.UndoSucceeded
                RestoreAttempt.RollbackOrigin.ScenarioOneRecovery ->
                    terminal is RestoreTerminal.RestoreFailed
            }
            transition is ActiveUndoTransition.ClearIf &&
                transition.appliedRef == attempt.sourceRef &&
                terminalMatchesOrigin
        }
    }

    private fun finalizedStateMatches(
        state: RestoreProtocolState,
        transition: ActiveUndoTransition,
        terminal: RestoreTerminal,
    ): Boolean = when (transition) {
        is ActiveUndoTransition.Replace ->
            state.activeUndo == transition.activeUndo &&
                terminal is RestoreTerminal.RestoreSucceeded &&
                terminal.previousVersionAvailable == (transition.activeUndo != null)

        // GUARD: the terminal outbox does not retain the applied ref; never approve a guessed ref.
        is ActiveUndoTransition.ClearIf -> false
    }
}

internal fun RestoreAttempt.hasValidUserUndoPointer(state: RestoreProtocolState): Boolean =
    this !is RestoreAttempt.Rollback ||
        origin != RestoreAttempt.RollbackOrigin.UserUndo ||
        state.activeUndo?.ref == sourceRef

internal fun applyActiveUndoTransition(
    transition: ActiveUndoTransition,
    currentActiveUndo: ActiveUndo?,
    clear: () -> Unit,
    write: (ActiveUndo) -> Unit,
) {
    when (transition) {
        is ActiveUndoTransition.Replace -> {
            clear()
            transition.activeUndo?.let(write)
        }

        is ActiveUndoTransition.ClearIf -> {
            if (currentActiveUndo?.ref == transition.appliedRef) clear()
        }
    }
}

internal fun corrupt(reason: String): Nothing = throw ProtocolDecodeException(reason)

internal fun restoreOwner(raw: String, label: String): RestoreOwnerId =
    try {
        RestoreOwnerId(raw)
    } catch (_: IllegalArgumentException) {
        corrupt("$label is invalid")
    }

internal fun RestoreAttempt?.isAbandonableInterrupted(attemptId: RestoreOwnerId): Boolean {
    if (this !is RestoreAttempt.Restore) return false
    if (id != attemptId) return false
    if (id != LegacyRestoreOwners.InterruptedAttempt) return false
    if (phase != RestoreAttempt.Phase.Prepared) return false
    if (undoRef != null) return false
    return sourceRef == null
}

internal fun finalizedProof(terminal: RestoreTerminal, active: ActiveUndo?): String {
    val outcome = when (terminal) {
        is RestoreTerminal.RestoreFailed -> "compensated/${terminal.reason.name}"
        is RestoreTerminal.UndoSucceeded -> "undone"
        is RestoreTerminal.RestoreSucceeded ->
            "restored/${terminal.restoredAtEpochMs}/${terminal.previousVersionAvailable}"
    }
    return "1/${terminal.owner}/$outcome/${active?.ref ?: "-"}/${active?.originalDataDateEpochMs ?: "-"}"
}
