// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.dataStore.restore.PreferencesRestoreJournal
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.buildIosDatabaseAt
import io.github.stslex.workeeper.core.data.database.migration.APP_DATABASE_VERSION
import io.github.stslex.workeeper.core.data.database.training.TrainingEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import kotlin.uuid.Uuid

internal class IosRestoreTestSandbox(io: IosRestoreSyscalls = DarwinRestoreSyscalls) {
    private val root = NSTemporaryDirectory().trimEnd('/') + "/phase-nine-" + Uuid.random()
    private val job = SupervisorJob()
    private val epochs = IosInstallEpochSource(applicationSupport = { NSURL.fileURLWithPath(root) })
    val store = PreferenceDataStoreFactory.createWithPath(scope = CoroutineScope(job + Dispatchers.IO)) {
        (root + "/journal.preferences_pb").toPath()
    }
    val journal = PreferencesRestoreJournal(store, epochs, requireEnvelope = true)
    val files = IosRestoreFiles(io) { root }
    val row = Uuid.random()
    val context = RestoreInProgressContext(APP_DATABASE_VERSION, 1, "local", 2)

    fun storage(protocol: RestoreStateRepository = journal) = IosRestoreStorage(epochs, journal, protocol, files)

    suspend fun create() = withContext(Dispatchers.IO) {
        epochs.installEpoch()
        check(NSFileManager.defaultManager.createDirectoryAtPath(files.liveDirectory, true, null, null))
    }

    suspend fun breakAttemptEpoch(raw: String?): Preferences {
        val key = stringPreferencesKey("restore_protocol_attempt_epoch")
        val previous = store.data.first()
        check(previous[key] == storage().epochs.installEpoch().toString())
        val broken = store.edit { prefs ->
            if (raw == null) prefs.remove(key) else prefs[key] = raw
        }
        val expected = if (raw == null) previous.asMap() - key else previous.asMap() + kotlin.Pair(key, raw)
        check(broken.asMap() == expected)
        return broken
    }

    suspend fun imageContents() = withContext(Dispatchers.IO) {
        val fs = FileSystem.SYSTEM
        val filesOnDisk = fs.list(files.liveDirectory.toPath()) + fs.list(files.assets.toPath())
        filesOnDisk.associateWith { path -> fs.read(path) { readByteString().sha256() } }
    }

    suspend fun imageRows(vararg refs: UndoRef) = withContext(Dispatchers.IO) {
        val paths = listOf(files.livePath) + refs.map { files.assets + "/" + files.undo(it) }
        paths.map {
            val copy = (root + "/inspect-" + Uuid.random() + ".db").toPath()
            FileSystem.SYSTEM.copy(it.toPath(), copy)
            val db = buildIosDatabaseAt(copy.toString(), allowCreate = false)
            try {
                db.trainingDao.getById(row)?.name
            } finally {
                db.close()
            }
        }
    }

    suspend fun corrupt() {
        check(journal.readProtocol() is RestoreProtocolRead.Current)
        store.edit { it[stringPreferencesKey("restore_protocol_attempt_id")] = "malformed" }
    }

    fun open(create: Boolean) = buildIosDatabaseAt(files.livePath, allowCreate = create)

    suspend fun snapshot(label: String): String = withContext(Dispatchers.IO) {
        val file = "snapshot-" + Uuid.random() + ".db"
        val db = buildIosDatabaseAt(files.assets + "/" + file, allowCreate = true)
        try {
            seed(db, label)
            checkpointLiveDatabase(db)
        } finally {
            db.close()
        }
        file
    }

    suspend fun seed(db: AppDatabase, label: String) {
        db.trainingDao.insert(TrainingEntity(row, label, null, false, false, 1, null))
    }

    suspend fun close(preserveFiles: Boolean = false) {
        job.cancelAndJoin()
        if (preserveFiles) return
        withContext(Dispatchers.IO) { check(NSFileManager.defaultManager.removeItemAtPath(root, null)) }
    }
}

internal suspend fun removeTrainingTagsWithIntactRoomIdentity(path: String) = withContext(Dispatchers.IO) {
    BundledSQLiteDriver().open(path).use { db ->
        val identity = db.singleText("SELECT identity_hash FROM room_master_table")
        check(identity.isNotEmpty())
        db.execSQL("DROP TABLE training_tag_table")
        check(db.singleText("SELECT identity_hash FROM room_master_table") == identity)
        check(db.singleText("PRAGMA integrity_check") == "ok")
        db.prepare("PRAGMA foreign_key_check").use { check(!it.step()) }
    }
}

private fun SQLiteConnection.singleText(sql: String): String = prepare(sql).use { result ->
    check(result.step())
    val value = result.getText(0)
    check(!result.step())
    value
}

internal suspend fun IosRestoreFiles.undoDigest(ref: UndoRef) = withContext(Dispatchers.IO) {
    FileSystem.SYSTEM.read(assets.toPath() / undo(ref)) { readByteString().sha256() }
}
