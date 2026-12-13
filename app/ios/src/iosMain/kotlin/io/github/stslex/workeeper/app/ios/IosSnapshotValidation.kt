// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_URI
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.migration.APP_DATABASE_VERSION
import io.github.stslex.workeeper.core.data.database.migration.hasMigrationPath
import platform.Foundation.NSURL

internal fun inspectSnapshot(path: String): Int {
    val url = checkNotNull(NSURL.fileURLWithPath(path).absoluteString)
    val flags = SQLITE_OPEN_READONLY or SQLITE_OPEN_URI or SQLITE_OPEN_NOFOLLOW
    return BundledSQLiteDriver().open("$url?immutable=1", flags).use(::inspectSnapshot)
}

private fun inspectSnapshot(connection: SQLiteConnection): Int {
    connection.prepare("PRAGMA integrity_check").use { result ->
        check(result.step() && result.getText(0) == "ok" && !result.step()) { "Invalid SQLite snapshot" }
    }
    connection.prepare("PRAGMA foreign_key_check").use { result ->
        check(!result.step()) { "Database contains broken references" }
    }
    return connection.prepare("PRAGMA user_version").use { result ->
        check(result.step())
        val schema = result.getLong(0)
        require(
            schema in 1L..APP_DATABASE_VERSION.toLong() && hasMigrationPath(schema.toInt(), APP_DATABASE_VERSION),
        ) {
            "Unsupported snapshot schema $schema"
        }
        schema.toInt()
    }
}

internal fun copyLiveSnapshot(live: String, scratch: String) {
    // Read through SQLite so a committed schema or write still in the live WAL is part of the proof.
    BundledSQLiteDriver().open(live, SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { connection ->
        inspectSnapshot(connection)
        connection.prepare("VACUUM INTO ?").use { statement ->
            statement.bindText(1, scratch)
            check(!statement.step())
        }
    }
}

internal suspend fun checkpointLiveDatabase(db: AppDatabase) {
    db.useWriterConnection { connection ->
        val wal = connection.usePrepared("PRAGMA journal_mode") { row ->
            check(row.step())
            row.getText(0).equals("wal", ignoreCase = true)
        }
        connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { row ->
            check(row.step()) { "WAL checkpoint returned no row" }
            val busy = row.getLong(0)
            val log = row.getLong(1)
            val copied = row.getLong(2)
            check(busy == 0L && log == copied && (!wal || log >= 0L) && !row.step()) {
                "Incomplete WAL checkpoint: busy=$busy log=$log checkpointed=$copied"
            }
        }
    }
}
