// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndo
import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpoch
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolState
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosJournalOwnershipTest {

    @Test
    fun invalidPopulatedEpochsSealReadsAndMutations() = withSandbox {
        val epoch = storage().epochs.installEpoch()
        val owner = newRestoreOwner()
        val attempt = RestoreAttempt.Restore(
            owner,
            RestoreAttempt.Phase.Prepared,
            context,
            UndoRef(owner),
            RestoreSourceRef(owner),
        )
        val fields = mapOf(
            kotlin.Pair(install, "install"),
            kotlin.Pair(attemptEpoch, "attempt"),
            kotlin.Pair(undoEpoch, "undo"),
            kotlin.Pair(terminalEpoch, "terminal"),
        )
        for ((key, record) in fields) {
            for (invalid in InvalidEpoch.entries) {
                val before = store.edit {
                    it.writeOwnedRecords(epoch)
                    invalid.write(it, key)
                }
                val failure = assertIs<RestoreProtocolRead.Corrupt>(journal.readProtocol(), "$record $invalid")
                assertContains(failure.reason.lowercase(), record)
                assertContains(failure.reason.lowercase(), "epoch")
                assertNull(journal.observeActiveUndo().first())
                assertFalse(journal.installLegacyState(epoch, null, null))
                assertFalse(journal.beginAttempt(attempt))
                assertFalse(journal.recordAttemptCommitted(owner))
                assertFalse(journal.acknowledgeTerminal(owner))
                assertFailsWith<IllegalStateException> { journal.registerAssets(owner) }
                var removals = 0
                assertFailsWith<IllegalStateException> { journal.sweepUnusedAssets { _, _ -> removals++ } }
                assertEquals(0, removals)
                assertEquals(before, store.data.first(), "$record $invalid")
            }
        }
    }

    @Test
    fun malformedSiblingTakesPrecedenceOverForeignRecord() = withSandbox {
        val epoch = storage().epochs.installEpoch()
        val before = store.edit {
            it.writeOwnedRecords(epoch)
            it[attemptEpoch] = newRestoreOwner().value
            it.remove(terminalEpoch)
        }
        val failure = assertIs<RestoreProtocolRead.Corrupt>(journal.readProtocol())
        assertContains(failure.reason.lowercase(), "terminal")
        assertEquals(before, store.data.first())
    }

    @Test
    fun confirmedForeignOwnershipClearsBeforeRefsAndKeepsLocalFiles() = withSandbox {
        val epoch = storage().epochs.installEpoch()
        snapshot("Unrelated local backup")
        val filesBefore = imageContents()
        val foreign = newRestoreOwner().value
        for (envelope in listOf(foreign, epoch.toString())) {
            store.edit {
                it.writeOwnedRecords(epoch)
                it[install] = envelope
                it[attemptEpoch] = foreign
                it[undoRef] = "../unowned"
                if (envelope == foreign) InvalidEpoch.WrongType.write(it, terminalEpoch)
            }
            val current = assertIs<RestoreProtocolRead.Current>(journal.readProtocol())
            assertEquals(RestoreProtocolState(epoch, null, null, null), current.state)
            val expected = buildMap<Preferences.Key<*>, Any> {
                put(install, epoch.toString())
                put(ordinary, "retained")
            }
            assertEquals(expected, store.data.first().asMap())
            var removals = 0
            journal.sweepUnusedAssets { _, _ -> removals++ }
            assertEquals(0, removals)
            assertEquals(filesBefore, imageContents())
        }
    }

    @Test
    fun activeUndoObserverChecksEverySnapshot() = withSandbox {
        val epoch = storage().epochs.installEpoch()
        val active = ActiveUndo(UndoRef(newRestoreOwner()), 7)
        store.edit {
            it[install] = epoch.toString()
            it[undoEpoch] = epoch.toString()
            it[undoRef] = active.ref.toString()
            it[undoDate] = active.originalDataDateEpochMs
        }
        withTimeout(5_000) {
            val first = CompletableDeferred<ActiveUndo?>()
            val observed = async {
                journal.observeActiveUndo().onEach { first.complete(it) }.take(2).toList()
            }
            assertEquals(active, first.await())
            val before = store.edit { it[finalization] = "unowned proof without terminal epoch" }
            assertEquals(listOf(active, null), observed.await())
            assertEquals(before, store.data.first())
        }
    }

    @Test
    fun freshAndReleasedStateRetainTheirMigrationBehavior() = withSandbox {
        store.edit { it[ordinary] = "retained" }
        val fresh = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
        assertEquals(RestoreProtocolState(storage().epochs.installEpoch(), null, null, null), fresh)
        store.edit {
            it.remove(install)
            it[booleanPreferencesKey("pre_restore_backup_available")] = true
        }
        val legacy = assertIs<RestoreProtocolRead.Legacy>(journal.readProtocol())
        assertTrue(legacy.state.preRestoreBackupAvailable)
        val active = ActiveUndo(UndoRef(newRestoreOwner()), 7)
        assertTrue(journal.installLegacyState(legacy.epoch, null, active))
        assertEquals(active, assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state.activeUndo)
        assertEquals("retained", store.data.first()[ordinary])
    }

    private fun withSandbox(block: suspend IosRestoreTestSandbox.() -> Unit) = runBlocking(Dispatchers.IO) {
        val sandbox = IosRestoreTestSandbox()
        try {
            sandbox.create()
            sandbox.block()
        } finally {
            sandbox.close()
        }
    }

    private fun MutablePreferences.writeOwnedRecords(epoch: InstallEpoch) {
        this[ordinary] = "retained"
        this[install] = epoch.toString()
        this[attemptEpoch] = epoch.toString()
        this[stringPreferencesKey("restore_protocol_restore_source_ref")] = newRestoreOwner().value
        this[undoEpoch] = epoch.toString()
        this[undoRef] = newRestoreOwner().value
        this[terminalEpoch] = epoch.toString()
        this[stringPreferencesKey("restore_protocol_terminal_outbox_owner")] = newRestoreOwner().value
        this[stringPreferencesKey("restore_protocol_terminal_outbox_type")] = "UndoSucceeded"
        this[stringSetPreferencesKey("restore_protocol_local_asset_owners")] = setOf(newRestoreOwner().value)
    }

    private enum class InvalidEpoch {
        Missing,
        Empty,
        NonUuid,
        WrongType,
        ;

        fun write(prefs: MutablePreferences, key: Preferences.Key<String>) {
            when (this) {
                Missing -> prefs.remove(key)
                Empty -> prefs[key] = ""
                NonUuid -> prefs[key] = "not-an-installation-id"
                WrongType -> prefs[intPreferencesKey(key.name)] = 17
            }
        }
    }

    private companion object {
        val ordinary = stringPreferencesKey("ordinary")
        val install = stringPreferencesKey("restore_protocol_install_epoch")
        val attemptEpoch = stringPreferencesKey("restore_protocol_attempt_epoch")
        val undoEpoch = stringPreferencesKey("restore_protocol_active_undo_epoch")
        val undoRef = stringPreferencesKey("restore_protocol_active_undo_ref")
        val undoDate = longPreferencesKey("restore_protocol_active_undo_original_date_epoch_ms")
        val terminalEpoch = stringPreferencesKey("restore_protocol_terminal_outbox_epoch")
        val finalization = stringPreferencesKey("restore_protocol_local_finalization_v1")
    }
}
