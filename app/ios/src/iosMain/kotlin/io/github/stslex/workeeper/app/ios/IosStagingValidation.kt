// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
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
    private class Probe(val source: RestoreSourceRef, val room: IosRoomOwner)
    private var probe: Probe? = null

    suspend fun verify(source: RestoreSourceRef, schema: Int) {
        finish()
        val path = withContext(Dispatchers.IO) { files.validationCopy(source, schema) }
        val room = IosRoomOwner(process, deadline) { buildIosDatabaseAt(path, allowCreate = false) }
        probe = Probe(source, room)
        try {
            room.verified(allowCreate = false)
        } finally {
            finish()
        }
    }

    suspend fun finish() {
        val owned = probe ?: return
        owned.room.close()
        withContext(Dispatchers.IO) { files.removeValidation(owned.source) }
        probe = null
    }
}
