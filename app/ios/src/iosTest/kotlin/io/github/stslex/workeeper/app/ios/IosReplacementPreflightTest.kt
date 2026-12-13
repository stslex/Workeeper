// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndo
import io.github.stslex.workeeper.core.data.backup.api.restore.ActiveUndoTransition
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolState
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.dataStore.restore.PreferencesRestoreJournal
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.buildIosDatabaseAt
import io.github.stslex.workeeper.core.data.database.migration.APP_DATABASE_VERSION
import io.github.stslex.workeeper.core.data.database.training.TrainingEntity
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.posix.ENOSPC
import platform.posix.set_posix_errno
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class IosReplacementPreflightTest {
    @Test
    fun cleanupRemovesOnlyIssuedCopySlotsAndKeepsActiveUndo() = scenario {
        val fs = FileSystem.SYSTEM
        val assets = files.assets.toPath()
        val live = files.liveDirectory.toPath()
        journal.registerAssets(owner)
        val stage = files.staged(source)
        val captured = files.undo(undo)
        val owned = listOf(
            assets / "$stage.creating",
            assets / "validation_$owner.db.creating",
            assets / "$captured.creating",
            live / "$stage.creating",
            live / "$captured.creating",
        )
        val unrelated = listOf(
            assets / "${files.staged(RestoreSourceRef(newRestoreOwner()))}.creating",
            assets / "$stage.${Uuid.random()}.creating",
            live / "app.db.${Uuid.random()}.creating",
        )
        (owned + unrelated).forEach { path -> fs.write(path) { writeUtf8(path.name) } }
        val published = assets / files.undo(prior)
        val priorBytes = fs.read(published) { readByteString() }
        journal.sweepUnusedAssets(files::removeUnused)
        assertTrue(owned.none(fs::exists))
        unrelated.forEach { path -> assertEquals(path.name, fs.read(path) { readUtf8() }) }
        assertEquals(priorBytes, fs.read(published) { readByteString() })
        assertEquals(prior, replay.current().activeUndo?.ref)
    }

    @Test
    fun interruptedExactUndoCopyIsRebuiltFromItsSourceDuringRollback() = scenario {
        prepare()
        files.install(files.staged(source))
        assertEquals("B", label())
        claimCompensation()
        val temporary = files.liveDirectory.toPath() / "${files.undo(undo)}.creating"
        FileSystem.SYSTEM.write(temporary) { writeUtf8("incomplete undo copy") }
        val final = replay.reconcile()
        assertEquals("A with late write", label())
        assertCompensation(final)
        assertTrue(!FileSystem.SYSTEM.exists(temporary))
    }

    @Test
    fun preparedAfterRenameRestoresLateOriginal() = scenario {
        prepare()
        files.install(files.staged(source))
        assertEquals("B", label())
        val final = replay.reconcile()
        assertEquals("A with late write", label(), "Post-rename Prepared did not recover A")
        assertCompensation(final)
    }

    @Test
    fun compensationUsesExactUndoEvenWithPriorActivePointer() = scenario {
        prepare()
        val final = replay.reconcile()
        assertEquals("A with late write", label(), "Compensation substituted unrelated P for N")
        assertCompensation(final)
    }

    @Test
    fun durableCommitKeepsIncomingRowsAndActivatesOnlyNewUndo() = scenario {
        commit()
        val final = replay.reconcile()
        assertEquals("B", label(), "Durable commit was rolled back")
        assertEquals(undo, final.activeUndo?.ref)
        val success = assertIs<RestoreTerminal.RestoreSucceeded>(final.terminalOutbox)
        assertEquals(owner, success.owner)
        assertTrue(success.previousVersionAvailable)
        assertNull(final.attempt)
        assertEquals(final, replay.reconcile())
    }

    @Test
    fun committedMissingUndoClearsUnrelatedPriorPointer() = scenario {
        commit()
        remove(files.assets + "/" + files.undo(undo))
        val final = replay.reconcile()
        assertEquals("B", label())
        assertNull(final.activeUndo)
        assertEquals(false, assertIs<RestoreTerminal.RestoreSucceeded>(final.terminalOutbox).previousVersionAvailable)
    }

    @Test
    fun preparedMissingUndoPreservesEvidenceAndRefusesPriorPointer() = scenario {
        prepare()
        files.install(files.staged(source))
        remove(files.assets + "/" + files.undo(undo))
        assertFails { replay.reconcile() }
        assertEquals("B", label())
        assertEquals(owner, replay.current().attempt?.id)
        assertEquals(prior, replay.current().activeUndo?.ref)
        assertNull(replay.current().terminalOutbox)
    }

    @Test
    fun committedMissingLiveCannotOpenEmptyDatabase() = scenario {
        commit()
        remove(files.livePath)
        assertFails { replay.reconcile() }
        assertTrue(!NSFileManager.defaultManager.fileExistsAtPath(files.livePath))
        assertEquals(owner, replay.current().attempt?.id)
        assertNull(replay.current().terminalOutbox)
    }

    @Test
    fun committedWithMissingSourceCannotCompensateOrSucceed() = scenario {
        commit()
        remove(files.assets + "/" + files.staged(source))
        assertFails { replay.reconcile() }
        assertEquals("B", label())
        assertEquals(owner, replay.current().attempt?.id)
        assertNull(replay.current().terminalOutbox)
    }

    @Test
    fun failedCommittedCandidateCanOnlyCompensateFromItsOwnImage() = scenario {
        commit()
        BundledSQLiteDriver().open(files.livePath).use { it.execSQL("DROP TABLE training_table") }
        val final = replay.reconcile()
        assertCompensation(final)
        assertEquals("A with late write", label())
    }

    @Test
    fun committedIncompleteLiveSchemaCompensatesFromExactUndo() = scenario {
        commit()
        val priorDigest = files.undoDigest(prior)
        removeTrainingTagsWithIntactRoomIdentity(files.livePath)
        val final = replay.reconcile()
        assertCompensation(final)
        assertEquals("A with late write", label())
        assertEquals(priorDigest, files.undoDigest(prior))
        assertEquals(final, replay.reconcile())
    }

    @Test
    fun committedIncompleteSourcePreservesInstalledRowsAndJournal() = scenario {
        commit()
        removeTrainingTagsWithIntactRoomIdentity(files.assets + "/" + files.staged(source))
        assertIncompleteRecoveryStaysPending(RestoreAttempt.Phase.Committed)
    }

    @Test
    fun committedReplayReclaimsOnlyItsInterruptedValidationCopy() = scenario {
        commit()
        val fs = FileSystem.SYSTEM
        val owned = files.assets.toPath() / "validation_$owner.db.creating"
        val unrelated = files.assets.toPath() / "validation_${newRestoreOwner()}.db.creating"
        fs.write(owned) { writeUtf8("incomplete validation copy") }
        fs.write(unrelated) { writeUtf8("unrelated") }
        val final = replay.reconcile()
        assertEquals(owner, assertIs<RestoreTerminal.RestoreSucceeded>(final.terminalOutbox).owner)
        assertEquals(undo, final.activeUndo?.ref)
        assertEquals("B", label())
        assertTrue(!fs.exists(owned), "Replay did not reclaim the owned partial validation copy")
        assertEquals("unrelated", fs.read(unrelated) { readUtf8() })
    }

    @Test
    fun transientLiveRoomOpenFailureKeepsCommittedForRetry() = scenario {
        commit()
        val retained = replay.current()
        assertEquals(RestoreAttempt.Phase.Committed, retained.attempt?.phase)
        assertEquals(owner, retained.attempt?.id)
        assertNull(retained.terminalOutbox)
        val undoDigest = files.undoDigest(undo)
        val priorDigest = files.undoDigest(prior)
        candidateOpenPath = "$supportRoot/unavailable.db"
        val failure = assertFails { replay.reconcile() }
        assertTrue(generateSequence(failure) { it.cause }.any { it is SQLiteException }, failure.toString())
        assertEquals(retained, replay.current(), "Room could not open the file but the committed journal changed")
        assertEquals("B", label())
        assertEquals(undoDigest, files.undoDigest(undo))
        assertEquals(priorDigest, files.undoDigest(prior))
        restoreLiveRoomAccess()
        val final = replay.reconcile()
        assertEquals(owner, assertIs<RestoreTerminal.RestoreSucceeded>(final.terminalOutbox).owner)
        assertEquals(undo, final.activeUndo?.ref)
        assertNull(final.attempt)
        assertEquals("B", label())
    }

    @Test
    fun preparedIncompleteUndoPreservesInstalledRowsAndJournal() = scenario {
        prepare()
        files.install(files.staged(source))
        removeTrainingTagsWithIntactRoomIdentity(files.assets + "/" + files.undo(undo))
        assertIncompleteRecoveryStaysPending(RestoreAttempt.Phase.Prepared)
    }

    @Test
    fun committedCompensationFinalizesWithoutConsumedSource() = scenario {
        prepare()
        val rollback = claimCompensation()
        files.install(files.undo(undo))
        check(journal.recordAttemptCommitted(rollback.id))
        remove(files.assets + "/" + files.undo(undo))
        val final = replay.reconcile()
        assertEquals("A with late write", label())
        assertEquals(rollback.id, assertIs<RestoreTerminal.RestoreFailed>(final.terminalOutbox).owner)
        assertEquals(prior, final.activeUndo?.ref)
    }

    @Test
    fun preparedUserUndoReplaysItsOwnActiveRef() = scenario {
        val rollback = RestoreAttempt.Rollback(
            newRestoreOwner(),
            RestoreAttempt.Phase.Prepared,
            prior,
            RestoreAttempt.RollbackOrigin.UserUndo,
        )
        check(journal.beginAttempt(rollback))
        val final = replay.reconcile()
        assertEquals("P", label())
        assertNull(final.activeUndo)
        assertEquals(rollback.id, assertIs<RestoreTerminal.UndoSucceeded>(final.terminalOutbox).owner)
    }

    @Test
    fun staleFinalizerCannotOverwriteACompletedRestore() = scenario {
        commit()
        val final = replay.reconcile()
        val wrong = newRestoreOwner()
        val terminal = RestoreTerminal.RestoreSucceeded(wrong, 7, true)
        assertEquals(false, journal.finalizeAttempt(wrong, ActiveUndoTransition.Replace(final.activeUndo), terminal))
        assertEquals(false, journal.acknowledgeTerminal(wrong))
        assertEquals(final, replay.reconcile())
        assertEquals("B", label())
    }

    @Test
    fun foreignEpochIsClearedBeforeMalformedRefsAndLocalFilesSurviveSweep() = scenario {
        prepare()
        setRaw("restore_protocol_install_epoch", newRestoreOwner().value)
        setRaw("restore_protocol_restore_undo_ref", "../outside")
        val clean = replay.reconcile()
        assertNull(clean.attempt)
        assertNull(clean.activeUndo)
        assertNull(clean.terminalOutbox)
        journal.sweepUnusedAssets(files::removeUnused)
        assertTrue(files.existingAsset(files.undo(prior)))
        assertTrue(files.existingAsset(files.undo(undo)))
        assertEquals("A with late write", label())
    }

    @Test
    fun sameInstallMalformedReferencePreservesAttemptAndFiles() = scenario {
        prepare()
        setRaw("restore_protocol_restore_undo_ref", "../outside")
        assertIs<RestoreProtocolRead.Corrupt>(journal.readProtocol())
        assertFails { replay.reconcile() }
        assertTrue(files.existingAsset(files.undo(undo)))
        assertEquals("A with late write", label())
    }

    @Test
    fun terminalWithAlteredOwnerCannotReachDelivery() = scenario {
        commit()
        val final = replay.reconcile()
        setRaw("restore_protocol_terminal_outbox_owner", newRestoreOwner().value)
        assertFails { replay.reconcile() }
        assertTrue(files.existingAsset(files.undo(checkNotNull(final.activeUndo).ref)))
        assertEquals("B", label())
    }

    @Test
    fun failedCapacityQueryNeverPublishesUndoOrClaimsTheJournal() = scenario {
        val failing = IosRestoreFiles(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            override fun availableBytes(path: String): Long = error("capacity unavailable")
        }) { supportRoot }
        assertFails { failing.captureUndo(source, undo) }
        assertEquals(false, files.existingAsset(files.undo(undo)))
        assertNull(replay.current().attempt)
        assertEquals(prior, replay.current().activeUndo?.ref)
        assertEquals("A with late write", label())
    }

    @Test
    fun pinnedWalReaderPreventsCheckpointUntilItDrains() = scenario {
        val db = buildIosDatabaseAt(files.livePath, allowCreate = false)
        try {
            BundledSQLiteDriver().open(files.livePath).use { reader ->
                reader.execSQL("BEGIN")
                reader.prepare("SELECT name FROM training_table").use { check(it.step()) }
                db.trainingDao.insert(TrainingEntity(Uuid.random(), "acknowledged", null, false, false, 3, null))
                val failure = assertFails { checkpointLiveDatabase(db) }
                assertTrue(failure.message.orEmpty().contains("Incomplete WAL checkpoint"))
                reader.execSQL("ROLLBACK")
            }
            checkpointLiveDatabase(db)
            assertNull(replay.current().attempt)
            assertEquals(prior, replay.current().activeUndo?.ref)
        } finally {
            db.close()
        }
    }

    @Test
    fun uncertainCloseRetainsOwnershipAndRefusesASecondOpenOrClose() = scenario {
        val process = SupervisorJob()
        val db = buildIosDatabaseAt(files.livePath, allowCreate = false)
        var closes = 0
        var opens = 0
        val holder = IosRoomOwner(
            CoroutineScope(process + Dispatchers.IO),
            10_000,
            closeRoom = {
                closes++
                error("Unconfirmed Room close")
            },
        ) {
            opens++
            db
        }
        try {
            holder.verified(false)
            assertFails { holder.close() }
            assertTrue(holder.database === db)
            assertFails { holder.verified(false) }
            assertFails { holder.close() }
            assertEquals(1, opens)
            assertEquals(1, closes)
        } finally {
            process.cancelAndJoin()
            db.close()
        }
    }

    @Test
    fun partialWriteWithEnospcNeverPublishesAnImmutableUndo() = scenario {
        var writes = 0
        val failing = IosRestoreFiles(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            override fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long {
                if (writes++ == 0) return DarwinRestoreSyscalls.writeBytes(fd, source, 1uL)
                set_posix_errno(ENOSPC)
                return -1
            }
        }) { supportRoot }
        val failure = assertFails { failing.captureUndo(source, undo) }
        assertTrue(failure.message.orEmpty().contains("Cannot write database image: $ENOSPC"))
        assertEquals(2, writes)
        assertEquals(false, files.existingAsset(files.undo(undo)))
        assertNull(replay.current().attempt)
        assertEquals(prior, replay.current().activeUndo?.ref)
        assertEquals("A with late write", label())
    }

    @Test
    fun failedLiveRenameLeavesPreparedAndOriginalForCompensation() = scenario {
        prepare()
        val failing = IosRestoreFiles(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            override fun install(dir: Int, temporary: String, name: String): Int = -1
        }) { supportRoot }
        assertFails { failing.install(files.staged(source)) }
        assertEquals(RestoreAttempt.Phase.Prepared, replay.current().attempt?.phase)
        assertEquals("A with late write", label())
        assertCompensation(replay.reconcile())
    }

    @Test
    fun directorySyncFailureAfterRenameStillRequiresExactCompensation() = scenario {
        prepare()
        val failing = IosRestoreFiles(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            override fun syncDirectory(dir: Int): Int = -1
        }) { supportRoot }
        assertFails { failing.install(files.staged(source)) }
        assertEquals(RestoreAttempt.Phase.Prepared, replay.current().attempt?.phase)
        assertEquals("B", label())
        assertCompensation(replay.reconcile())
        assertEquals("A with late write", label())
    }

    @Test
    fun capacityHandlesEqualityOneByteShortAndOverflow() {
        val margin = 16L * 1024 * 1024
        requireRestoreCapacity(margin + 30, 10, 20)
        requireRestoreCapacity(margin + 20, 20)
        assertFails { requireRestoreCapacity(margin + 29, 10, 20) }
        assertFails { requireRestoreCapacity(margin + 19, 20) }
        assertFails { requireRestoreCapacity(-1, 0) }
        assertFails { requireRestoreCapacity(Long.MAX_VALUE, Long.MAX_VALUE - 1, 10) }
    }

    private fun scenario(body: suspend Fixture.() -> Unit) = runBlocking(Dispatchers.IO) {
        val root = NSTemporaryDirectory().trimEnd('/') + "/phase-nine-" + Uuid.random()
        val fixture = Fixture(root)
        try {
            fixture.create()
            fixture.body()
        } finally {
            fixture.close()
        }
    }

    private class Fixture(private val root: String) {
        val supportRoot get() = root
        val files = IosRestoreFiles { root }
        private val job = SupervisorJob()
        private val epochs = IosInstallEpochSource(applicationSupport = { NSURL.fileURLWithPath(root) })
        private val store = PreferenceDataStoreFactory.createWithPath(scope = CoroutineScope(job + Dispatchers.IO)) {
            (root + "/journal.preferences_pb").toPath()
        }
        val journal = PreferencesRestoreJournal(store, epochs, requireEnvelope = true)
        var candidateOpenPath = files.livePath
        private val room = IosRoomOwner(CoroutineScope(job + Dispatchers.IO), 10_000) { create ->
            buildIosDatabaseAt(candidateOpenPath, create)
        }
        val owner = newRestoreOwner()
        val source = RestoreSourceRef(owner)
        val undo = UndoRef(owner)
        val prior = UndoRef(newRestoreOwner())
        private val row = Uuid.random()
        private val context = RestoreInProgressContext(APP_DATABASE_VERSION, 1, "fixture", 2)
        private val validation = IosStagingValidation(CoroutineScope(job + Dispatchers.IO), 10_000, files)
        val replay = IosReplacementPreflight(
            journal,
            files,
            validation,
            { room.verified(false) },
            room::close,
        ) { _, _ -> }

        suspend fun restoreLiveRoomAccess() {
            candidateOpenPath = files.livePath
            room.discardRejectedCandidate()
        }

        suspend fun create() {
            epochs.installEpoch()
            check(NSFileManager.defaultManager.createDirectoryAtPath(files.liveDirectory, true, null, null))
            createImage(files.livePath, "A with late write")
            createImage(files.assets + "/" + files.undo(prior), "P")
            createImage(files.assets + "/" + files.staged(source), "B")
            journal.registerAssets(prior.owner)
            val old = restore(prior.owner)
            check(journal.beginAttempt(old))
            check(journal.recordAttemptCommitted(old.id))
            check(
                journal.finalizeAttempt(
                    old.id,
                    ActiveUndoTransition.Replace(ActiveUndo(prior, 1)),
                    RestoreTerminal.RestoreSucceeded(old.id, 1, true),
                ),
            )
            check(journal.acknowledgeTerminal(old.id))
        }

        private fun restore(id: RestoreOwnerId) =
            RestoreAttempt.Restore(id, RestoreAttempt.Phase.Prepared, context, UndoRef(id), RestoreSourceRef(id))

        suspend fun setRaw(key: String, value: String) {
            store.edit { it[stringPreferencesKey(key)] = value }
        }

        suspend fun prepare() {
            journal.registerAssets(owner)
            files.captureUndo(source, undo)
            check(journal.beginAttempt(restore(owner)))
        }

        suspend fun claimCompensation(): RestoreAttempt.Rollback {
            val rollback = RestoreAttempt.Rollback(
                newRestoreOwner(),
                RestoreAttempt.Phase.Prepared,
                undo,
                RestoreAttempt.RollbackOrigin.ScenarioOneRecovery,
            )
            check(journal.beginCompensation(owner, rollback))
            return rollback
        }

        suspend fun commit() {
            prepare()
            files.install(files.staged(source))
            check(journal.recordAttemptCommitted(owner))
        }

        suspend fun label(): String {
            val db = buildIosDatabaseAt(files.livePath, allowCreate = false)
            return try {
                checkNotNull(db.trainingDao.getById(row)).name
            } finally {
                db.close()
            }
        }

        fun assertCompensation(final: RestoreProtocolState) {
            assertEquals(prior, final.activeUndo?.ref)
            assertNull(final.attempt)
            val terminal = assertIs<RestoreTerminal.RestoreFailed>(final.terminalOutbox)
            assertTrue(terminal.owner != owner && terminal.owner != prior.owner)
        }

        suspend fun assertIncompleteRecoveryStaysPending(phase: RestoreAttempt.Phase) {
            val retained = replay.current()
            assertEquals(owner, retained.attempt?.id)
            assertEquals(phase, retained.attempt?.phase)
            assertEquals(prior, retained.activeUndo?.ref)
            assertNull(retained.terminalOutbox)
            val images = listOf(files.staged(source), files.undo(undo), files.undo(prior))
            fun digests() = images.associateWith { name ->
                FileSystem.SYSTEM.read(files.assets.toPath() / name) { readByteString().sha256() }
            }
            val digestsBefore = digests()
            repeat(2) {
                assertFails("$phase replay accepted an incomplete image") { replay.reconcile() }
                assertEquals(retained, replay.current())
                assertEquals("B", label())
                assertEquals(digestsBefore, digests())
            }
        }

        private suspend fun createImage(path: String, name: String) {
            val db: AppDatabase = buildIosDatabaseAt(path, allowCreate = true)
            try {
                db.trainingDao.insert(TrainingEntity(row, name, null, false, false, 1, null))
                checkpointLiveDatabase(db)
            } finally {
                db.close()
            }
        }

        fun remove(path: String) = check(NSFileManager.defaultManager.removeItemAtPath(path, null))

        suspend fun close() {
            room.close()
            job.cancelAndJoin()
            remove(root)
        }
    }
}
