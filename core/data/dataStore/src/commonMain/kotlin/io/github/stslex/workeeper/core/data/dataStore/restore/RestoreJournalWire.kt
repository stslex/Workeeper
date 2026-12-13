// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.data.dataStore.restore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndo
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpoch
import io.github.stslex.workeeper.core.data.backup.api.restore.LegacyRestoreOwners
import io.github.stslex.workeeper.core.data.backup.api.restore.LegacyRestoreState
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef

internal fun decodeAttempt(
    prefs: Preferences,
    epoch: InstallEpoch,
): RestoreAttempt? {
    val rawEpoch = prefs[KEY_ATTEMPT_EPOCH]
    val rawId = prefs[KEY_ATTEMPT_ID]
    val rawType = prefs[KEY_ATTEMPT_TYPE]
    val rawPhase = prefs[KEY_ATTEMPT_PHASE]
    val hasDetails = listOf(
        prefs[KEY_RESTORE_UNDO_REF],
        prefs[KEY_RESTORE_SOURCE_REF],
        prefs[KEY_ROLLBACK_SOURCE_REF],
        prefs[KEY_ROLLBACK_ORIGIN],
        prefs[KEY_ATTEMPT_BACKUP_SCHEMA],
        prefs[KEY_ATTEMPT_BACKUP_CREATED_AT],
        prefs[KEY_ATTEMPT_BACKUP_APP_VERSION],
        prefs[KEY_ATTEMPT_STARTED_AT],
    ).any { it != null }
    val hasPayload = rawId != null || rawType != null || rawPhase != null || hasDetails
    if (!hasPayload && rawEpoch == null) return null
    requireRecordEpoch("attempt", rawEpoch, epoch)
    val id = restoreOwner(rawId ?: corrupt("attempt id is missing"), "attempt id")
    val phase = enumValue<RestoreAttempt.Phase>(
        rawPhase ?: corrupt("attempt phase is missing"),
        "attempt phase",
    )
    return when (rawType ?: corrupt("attempt type is missing")) {
        TYPE_RESTORE -> RestoreAttempt.Restore(
            id = id,
            phase = phase,
            context = decodeContext(prefs),
            undoRef = prefs[KEY_RESTORE_UNDO_REF]?.let { UndoRef(restoreOwner(it, "undo ref")) },
            sourceRef = prefs[KEY_RESTORE_SOURCE_REF]
                ?.let { RestoreSourceRef(restoreOwner(it, "restore source ref")) },
        )

        TYPE_ROLLBACK -> RestoreAttempt.Rollback(
            id = id,
            phase = phase,
            sourceRef = UndoRef(
                restoreOwner(
                    prefs[KEY_ROLLBACK_SOURCE_REF]
                        ?: corrupt("rollback source ref is missing"),
                    "rollback source ref",
                ),
            ),
            origin = enumValue(
                prefs[KEY_ROLLBACK_ORIGIN] ?: corrupt("rollback origin is missing"),
                "rollback origin",
            ),
        )

        else -> corrupt("attempt type is unknown")
    }.also(::validateAttempt)
}

internal fun decodeActiveUndo(
    prefs: Preferences,
    epoch: InstallEpoch,
): ActiveUndo? {
    val rawEpoch = prefs[KEY_ACTIVE_UNDO_EPOCH]
    val rawRef = prefs[KEY_ACTIVE_UNDO_REF]
    val rawDate = prefs[KEY_ACTIVE_UNDO_DATE]
    if (rawEpoch == null && rawRef == null && rawDate == null) return null
    requireRecordEpoch("active undo", rawEpoch, epoch)
    return ActiveUndo(
        ref = UndoRef(
            restoreOwner(
                rawRef ?: corrupt("active undo ref is missing"),
                "active undo ref",
            ),
        ),
        originalDataDateEpochMs = rawDate ?: corrupt("active undo date is missing"),
    )
}

internal fun decodeTerminal(
    prefs: Preferences,
    epoch: InstallEpoch,
): RestoreTerminal? {
    val rawEpoch = prefs[KEY_TERMINAL_EPOCH]
    val rawOwner = prefs[KEY_TERMINAL_OWNER]
    val rawType = prefs[KEY_TERMINAL_TYPE]
    val hasPayload = rawOwner != null || rawType != null ||
        prefs[KEY_TERMINAL_RESTORED_AT] != null ||
        prefs[KEY_TERMINAL_PREVIOUS_AVAILABLE] != null ||
        prefs[KEY_TERMINAL_FAILURE_REASON] != null
    if (!hasPayload && rawEpoch == null) return null
    requireRecordEpoch("terminal outbox", rawEpoch, epoch)
    val owner = restoreOwner(rawOwner ?: corrupt("terminal owner is missing"), "terminal owner")
    return when (rawType ?: corrupt("terminal type is missing")) {
        TERMINAL_RESTORE_SUCCEEDED -> RestoreTerminal.RestoreSucceeded(
            owner = owner,
            restoredAtEpochMs = prefs[KEY_TERMINAL_RESTORED_AT]
                ?: corrupt("restore-success timestamp is missing"),
            previousVersionAvailable = prefs[KEY_TERMINAL_PREVIOUS_AVAILABLE]
                ?: corrupt("restore-success availability is missing"),
        )

        TERMINAL_RESTORE_FAILED -> RestoreTerminal.RestoreFailed(
            owner = owner,
            reason = enumValue(
                prefs[KEY_TERMINAL_FAILURE_REASON]
                    ?: corrupt("restore-failure reason is missing"),
                "restore-failure reason",
            ),
        )

        TERMINAL_UNDO_SUCCEEDED -> RestoreTerminal.UndoSucceeded(owner)
        else -> corrupt("terminal type is unknown")
    }
}

private fun decodeContext(prefs: Preferences): RestoreInProgressContext? {
    val schema = prefs[KEY_ATTEMPT_BACKUP_SCHEMA]
    val createdAt = prefs[KEY_ATTEMPT_BACKUP_CREATED_AT]
    val appVersion = prefs[KEY_ATTEMPT_BACKUP_APP_VERSION]
    val startedAt = prefs[KEY_ATTEMPT_STARTED_AT]
    if (listOf(schema, createdAt, appVersion, startedAt).all { it == null }) {
        return null
    }
    return RestoreInProgressContext(
        backupSchemaVersion = schema ?: corrupt("restore context schema is missing"),
        backupCreatedAtEpochMs = createdAt ?: corrupt("restore context created-at is missing"),
        backupAppVersion = appVersion ?: corrupt("restore context app version is missing"),
        startedAtEpochMs = startedAt ?: corrupt("restore context started-at is missing"),
    )
}

internal fun writeAttempt(
    prefs: MutablePreferences,
    epoch: InstallEpoch,
    attempt: RestoreAttempt,
) {
    clearAttempt(prefs)
    prefs[KEY_ATTEMPT_EPOCH] = epoch.toString()
    prefs[KEY_ATTEMPT_ID] = attempt.id.toString()
    prefs[KEY_ATTEMPT_PHASE] = attempt.phase.name
    when (attempt) {
        is RestoreAttempt.Restore -> {
            prefs[KEY_ATTEMPT_TYPE] = TYPE_RESTORE
            attempt.context?.let { context ->
                prefs[KEY_ATTEMPT_BACKUP_SCHEMA] = context.backupSchemaVersion
                prefs[KEY_ATTEMPT_BACKUP_CREATED_AT] = context.backupCreatedAtEpochMs
                prefs[KEY_ATTEMPT_BACKUP_APP_VERSION] = context.backupAppVersion
                prefs[KEY_ATTEMPT_STARTED_AT] = context.startedAtEpochMs
            }
            attempt.undoRef?.let { prefs[KEY_RESTORE_UNDO_REF] = it.toString() }
            attempt.sourceRef?.let { prefs[KEY_RESTORE_SOURCE_REF] = it.toString() }
        }

        is RestoreAttempt.Rollback -> {
            prefs[KEY_ATTEMPT_TYPE] = TYPE_ROLLBACK
            prefs[KEY_ROLLBACK_SOURCE_REF] = attempt.sourceRef.toString()
            prefs[KEY_ROLLBACK_ORIGIN] = attempt.origin.name
        }
    }
}

internal fun writeActiveUndo(
    prefs: MutablePreferences,
    epoch: InstallEpoch,
    activeUndo: ActiveUndo,
) {
    clearActiveUndo(prefs)
    prefs[KEY_ACTIVE_UNDO_EPOCH] = epoch.toString()
    prefs[KEY_ACTIVE_UNDO_REF] = activeUndo.ref.toString()
    prefs[KEY_ACTIVE_UNDO_DATE] = activeUndo.originalDataDateEpochMs
}

internal fun writeTerminal(
    prefs: MutablePreferences,
    epoch: InstallEpoch,
    terminal: RestoreTerminal,
) {
    clearTerminal(prefs)
    prefs[KEY_TERMINAL_EPOCH] = epoch.toString()
    prefs[KEY_TERMINAL_OWNER] = terminal.owner.toString()
    when (terminal) {
        is RestoreTerminal.RestoreSucceeded -> {
            prefs[KEY_TERMINAL_TYPE] = TERMINAL_RESTORE_SUCCEEDED
            prefs[KEY_TERMINAL_RESTORED_AT] = terminal.restoredAtEpochMs
            prefs[KEY_TERMINAL_PREVIOUS_AVAILABLE] = terminal.previousVersionAvailable
        }

        is RestoreTerminal.RestoreFailed -> {
            prefs[KEY_TERMINAL_TYPE] = TERMINAL_RESTORE_FAILED
            prefs[KEY_TERMINAL_FAILURE_REASON] = terminal.reason.name
        }

        is RestoreTerminal.UndoSucceeded -> {
            prefs[KEY_TERMINAL_TYPE] = TERMINAL_UNDO_SUCCEEDED
        }
    }
}

internal fun validateAttempt(attempt: RestoreAttempt?) {
    if (attempt !is RestoreAttempt.Restore) return
    val undoRef = attempt.undoRef
    val sourceRef = attempt.sourceRef
    require(undoRef == null || undoRef.owner == attempt.id) {
        "a restore undo ref must be owned by its attempt"
    }
    require(sourceRef == null || sourceRef.owner == attempt.id) {
        "a staged restore source must be owned by its attempt"
    }
    if (attempt.id != LegacyRestoreOwners.InterruptedAttempt) {
        require(attempt.context != null && undoRef != null && sourceRef != null) {
            "only the released interrupted-restore owner may omit protocol assets"
        }
    }
}

internal fun readLegacyState(prefs: Preferences): LegacyRestoreState = LegacyRestoreState(
    restoreInProgress = prefs[KEY_LEGACY_RESTORE_IN_PROGRESS] == true,
    context = readLegacyContext(prefs),
    preRestoreBackupAvailable = prefs[KEY_LEGACY_PRE_RESTORE_AVAILABLE] == true,
    preRestoreOriginalDateEpochMs = prefs[KEY_LEGACY_PRE_RESTORE_DATE],
)

private fun readLegacyContext(prefs: Preferences): RestoreInProgressContext? =
    RestoreInProgressContext(
        backupSchemaVersion = prefs[KEY_LEGACY_BACKUP_SCHEMA] ?: return null,
        backupCreatedAtEpochMs = prefs[KEY_LEGACY_BACKUP_CREATED_AT] ?: return null,
        backupAppVersion = prefs[KEY_LEGACY_BACKUP_APP_VERSION] ?: return null,
        startedAtEpochMs = prefs[KEY_LEGACY_RESTORE_STARTED_AT] ?: return null,
    )

internal fun hasReleasedState(prefs: Preferences): Boolean =
    prefs[KEY_LEGACY_RESTORE_IN_PROGRESS] != null ||
        prefs[KEY_LEGACY_BACKUP_SCHEMA] != null ||
        prefs[KEY_LEGACY_BACKUP_CREATED_AT] != null ||
        prefs[KEY_LEGACY_BACKUP_APP_VERSION] != null ||
        prefs[KEY_LEGACY_RESTORE_STARTED_AT] != null ||
        prefs[KEY_LEGACY_PRE_RESTORE_AVAILABLE] != null ||
        prefs[KEY_LEGACY_PRE_RESTORE_DATE] != null

private fun requireRecordEpoch(
    record: String,
    rawEpoch: String?,
    epoch: InstallEpoch,
) {
    if (rawEpoch == null) corrupt("$record epoch is missing")
    if (rawEpoch != epoch.toString()) corrupt("$record epoch is foreign")
}

internal val KEY_LOCAL_FINALIZATION = stringPreferencesKey("restore_protocol_local_finalization_v1")
internal val KEY_LOCAL_ASSET_OWNERS = stringSetPreferencesKey("restore_protocol_local_asset_owners")
internal val KEY_INSTALL_EPOCH = stringPreferencesKey("restore_protocol_install_epoch")

internal val KEY_ATTEMPT_EPOCH = stringPreferencesKey("restore_protocol_attempt_epoch")
private val KEY_ATTEMPT_ID = stringPreferencesKey("restore_protocol_attempt_id")
private val KEY_ATTEMPT_TYPE = stringPreferencesKey("restore_protocol_attempt_type")
internal val KEY_ATTEMPT_PHASE = stringPreferencesKey("restore_protocol_attempt_phase")
private val KEY_RESTORE_UNDO_REF = stringPreferencesKey("restore_protocol_restore_undo_ref")
private val KEY_RESTORE_SOURCE_REF = stringPreferencesKey("restore_protocol_restore_source_ref")
private val KEY_ROLLBACK_SOURCE_REF = stringPreferencesKey("restore_protocol_rollback_source_ref")
private val KEY_ROLLBACK_ORIGIN = stringPreferencesKey("restore_protocol_rollback_origin")
private val KEY_ATTEMPT_BACKUP_SCHEMA =
    intPreferencesKey("restore_protocol_attempt_backup_schema_version")
private val KEY_ATTEMPT_BACKUP_CREATED_AT =
    longPreferencesKey("restore_protocol_attempt_backup_created_at_epoch_ms")
private val KEY_ATTEMPT_BACKUP_APP_VERSION =
    stringPreferencesKey("restore_protocol_attempt_backup_app_version")
private val KEY_ATTEMPT_STARTED_AT =
    longPreferencesKey("restore_protocol_attempt_started_at_epoch_ms")

internal val KEY_ACTIVE_UNDO_EPOCH = stringPreferencesKey("restore_protocol_active_undo_epoch")
private val KEY_ACTIVE_UNDO_REF = stringPreferencesKey("restore_protocol_active_undo_ref")
private val KEY_ACTIVE_UNDO_DATE =
    longPreferencesKey("restore_protocol_active_undo_original_date_epoch_ms")

internal val KEY_TERMINAL_EPOCH = stringPreferencesKey("restore_protocol_terminal_outbox_epoch")
private val KEY_TERMINAL_OWNER = stringPreferencesKey("restore_protocol_terminal_outbox_owner")
private val KEY_TERMINAL_TYPE = stringPreferencesKey("restore_protocol_terminal_outbox_type")
private val KEY_TERMINAL_RESTORED_AT =
    longPreferencesKey("restore_protocol_terminal_restored_at_epoch_ms")
private val KEY_TERMINAL_PREVIOUS_AVAILABLE =
    booleanPreferencesKey("restore_protocol_terminal_previous_version_available")
private val KEY_TERMINAL_FAILURE_REASON =
    stringPreferencesKey("restore_protocol_terminal_failure_reason")

private const val TYPE_RESTORE = "Restore"
private const val TYPE_ROLLBACK = "Rollback"
private const val TERMINAL_RESTORE_SUCCEEDED = "RestoreSucceeded"
private const val TERMINAL_RESTORE_FAILED = "RestoreFailed"
private const val TERMINAL_UNDO_SUCCEEDED = "UndoSucceeded"

// Released wire keys. They stay readable until the explicit rollout table is installed.
private val KEY_LEGACY_RESTORE_IN_PROGRESS = booleanPreferencesKey("restore_in_progress")
private val KEY_LEGACY_BACKUP_SCHEMA =
    intPreferencesKey("restore_in_progress_backup_schema_version")
private val KEY_LEGACY_BACKUP_CREATED_AT =
    longPreferencesKey("restore_in_progress_backup_created_at_epoch_ms")
private val KEY_LEGACY_BACKUP_APP_VERSION =
    stringPreferencesKey("restore_in_progress_backup_app_version")
private val KEY_LEGACY_RESTORE_STARTED_AT =
    longPreferencesKey("restore_in_progress_started_at_epoch_ms")
private val KEY_LEGACY_PRE_RESTORE_AVAILABLE =
    booleanPreferencesKey("pre_restore_backup_available")
private val KEY_LEGACY_PRE_RESTORE_DATE =
    longPreferencesKey("pre_restore_backup_original_date_epoch_ms")

// GUARD: remove obsolete path-bearing keys without interpreting their values.
private val KEY_OBSOLETE_ATTEMPT_ID = stringPreferencesKey("restore_attempt_id")
private val KEY_OBSOLETE_ATTEMPT_KIND = stringPreferencesKey("restore_attempt_kind")
private val KEY_OBSOLETE_ATTEMPT_PHASE = stringPreferencesKey("restore_attempt_phase")
private val KEY_OBSOLETE_ROLLBACK_PATH =
    stringPreferencesKey("restore_attempt_rollback_snapshot_path")
private val KEY_OBSOLETE_ROLLBACK_ORIGIN =
    stringPreferencesKey("restore_attempt_rollback_origin")
private val KEY_OBSOLETE_MUTATION_INTERRUPTED =
    booleanPreferencesKey("restore_mutation_interrupted")

private val attemptKeys = listOf(
    KEY_ATTEMPT_EPOCH,
    KEY_ATTEMPT_ID,
    KEY_ATTEMPT_TYPE,
    KEY_ATTEMPT_PHASE,
    KEY_RESTORE_UNDO_REF,
    KEY_RESTORE_SOURCE_REF,
    KEY_ROLLBACK_SOURCE_REF,
    KEY_ROLLBACK_ORIGIN,
    KEY_ATTEMPT_BACKUP_SCHEMA,
    KEY_ATTEMPT_BACKUP_CREATED_AT,
    KEY_ATTEMPT_BACKUP_APP_VERSION,
    KEY_ATTEMPT_STARTED_AT,
)

private val activeUndoKeys = listOf(
    KEY_ACTIVE_UNDO_EPOCH,
    KEY_ACTIVE_UNDO_REF,
    KEY_ACTIVE_UNDO_DATE,
)

private val terminalKeys = listOf(
    KEY_TERMINAL_EPOCH,
    KEY_TERMINAL_OWNER,
    KEY_TERMINAL_TYPE,
    KEY_TERMINAL_RESTORED_AT,
    KEY_TERMINAL_PREVIOUS_AVAILABLE,
    KEY_TERMINAL_FAILURE_REASON,
)

private val recordEpochKeys = mapOf(
    KEY_ATTEMPT_EPOCH to attemptKeys,
    KEY_ACTIVE_UNDO_EPOCH to activeUndoKeys,
    KEY_TERMINAL_EPOCH to terminalKeys + KEY_LOCAL_FINALIZATION,
)

internal fun validateProtocolEpochs(prefs: Preferences, localEpoch: InstallEpoch): String? {
    val values = prefs.asMap()
    val envelope = values[KEY_INSTALL_EPOCH]
    if (envelope == null) {
        val hasProtocolState = values.keys.any { it.name.startsWith("restore_protocol_") }
        return if (hasProtocolState) "Missing installation epoch" else null
    }
    val owner = parseEpoch(envelope) ?: return "Malformed installation epoch"
    if (owner != localEpoch) return null

    // A foreign sibling can clear a local envelope only once every populated record has a verifiable epoch.
    val invalid = recordEpochKeys.entries.firstOrNull { (epoch, fields) ->
        fields.any(values::containsKey) && parseEpoch(values[epoch]) == null
    }
    return invalid?.let { "Missing or malformed epoch: ${it.key.name}" }
}

private fun parseEpoch(raw: Any?): InstallEpoch? = try {
    (raw as? String)?.let { InstallEpoch(RestoreOwnerId(it)) }
} catch (_: IllegalArgumentException) {
    null
}

internal fun clearAttempt(prefs: MutablePreferences) {
    attemptKeys.forEach { prefs.remove(it) }
}

internal fun clearActiveUndo(prefs: MutablePreferences) {
    activeUndoKeys.forEach { prefs.remove(it) }
}

internal fun clearTerminal(prefs: MutablePreferences) {
    terminalKeys.forEach { prefs.remove(it) }
}

internal fun clearReleasedAndObsoleteState(prefs: MutablePreferences) {
    prefs.remove(KEY_LEGACY_RESTORE_IN_PROGRESS)
    prefs.remove(KEY_LEGACY_BACKUP_SCHEMA)
    prefs.remove(KEY_LEGACY_BACKUP_CREATED_AT)
    prefs.remove(KEY_LEGACY_BACKUP_APP_VERSION)
    prefs.remove(KEY_LEGACY_RESTORE_STARTED_AT)
    prefs.remove(KEY_LEGACY_PRE_RESTORE_AVAILABLE)
    prefs.remove(KEY_LEGACY_PRE_RESTORE_DATE)
    prefs.remove(KEY_OBSOLETE_ATTEMPT_ID)
    prefs.remove(KEY_OBSOLETE_ATTEMPT_KIND)
    prefs.remove(KEY_OBSOLETE_ATTEMPT_PHASE)
    prefs.remove(KEY_OBSOLETE_ROLLBACK_PATH)
    prefs.remove(KEY_OBSOLETE_ROLLBACK_ORIGIN)
    prefs.remove(KEY_OBSOLETE_MUTATION_INTERRUPTED)
}

internal fun clearAllKnownState(prefs: MutablePreferences) {
    prefs.remove(KEY_LOCAL_FINALIZATION)
    prefs.remove(KEY_LOCAL_ASSET_OWNERS)
    prefs.remove(KEY_INSTALL_EPOCH)
    clearAttempt(prefs)
    clearActiveUndo(prefs)
    clearTerminal(prefs)
    clearReleasedAndObsoleteState(prefs)
}

private inline fun <reified T : Enum<T>> enumValue(raw: String, label: String): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: corrupt("$label is unknown")

internal class ProtocolDecodeException(message: String) : IllegalStateException(message)
