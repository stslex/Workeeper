// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.room3.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.execSQL
import io.github.stslex.workeeper.core.core.logger.Log
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.database.buildIosDatabaseAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal class IosStagingValidation(
    private val process: CoroutineScope,
    private val deadline: Long,
    private val files: IosRestoreFiles,
) {
    private class Probe(val owner: RestoreOwnerId, var room: IosRoomOwner? = null)
    private var probe: Probe? = null

    suspend fun verify(source: RestoreSourceRef, schema: Int) = verifyCopy(source.owner) {
        files.validationCopy(source.owner, files.staged(source), schema)
    }

    suspend fun verifyUndo(undo: UndoRef) = verifyCopy(undo.owner) {
        files.validationCopy(undo.owner, files.undo(undo))
    }

    suspend fun canClaimUndo(undo: UndoRef): Boolean = runCatching {
        if (!hasRollbackCapacity(undo)) return@runCatching false
        verifyUndo(undo)
        hasRollbackCapacity(undo)
    }.onFailure { Log.tag("IosReplacement").e(it, "Undo preflight failed before rollback claim") }.getOrDefault(false)

    private suspend fun hasRollbackCapacity(undo: UndoRef) = withContext(Dispatchers.IO) {
        files.hasRollbackCapacity(undo)
    }

    suspend fun verifyLive(owner: RestoreOwnerId) = verifyCopy(owner) { files.liveValidationCopy(owner) }

    private suspend fun verifyCopy(owner: RestoreOwnerId, copy: () -> String) {
        finish()
        val owned = Probe(owner)
        probe = owned
        try {
            val path = withContext(Dispatchers.IO) {
                files.removeValidation(owner)
                copy()
            }
            val room = IosRoomOwner(process, deadline, queryRoom = { db ->
                db.useReaderConnection { it.usePrepared("SELECT 1") { row -> check(row.step()) } }
            }) { buildIosDatabaseAt(path, allowCreate = false) }
            owned.room = room
            room.verified(allowCreate = false)
            room.close()
            // A matching identity skips Room's generated schema check. Force it only on the private copy.
            withContext(Dispatchers.IO) {
                BundledSQLiteDriver().open(path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use {
                    it.execSQL("DROP TABLE IF EXISTS room_master_table")
                }
            }
            room.verified(allowCreate = false)
        } finally {
            finish()
        }
    }

    suspend fun finish() {
        val owned = probe ?: return
        owned.room?.close()
        withContext(Dispatchers.IO) { files.removeValidation(owned.owner) }
        probe = null
    }
}
