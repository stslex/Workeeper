// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.database.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlin.uuid.Uuid

/** Accessed on Main under the process transition mutex, except for already-admitted borrowers. */
internal class IosRoomOwner(
    private val process: CoroutineScope,
    private val deadlineMillis: Long,
    private val closeRoom: (AppDatabase) -> Unit = AppDatabase::close,
    private val queryRoom: suspend (AppDatabase) -> Unit = { db ->
        db.trainingDao.getById(Uuid.NIL)
        db.exerciseDao.getById(Uuid.NIL)
    },
    private val factory: (allowCreate: Boolean) -> AppDatabase,
) {
    var database: AppDatabase? = null
        private set
    private var opening: Deferred<AppDatabase>? = null
    private var probing: Deferred<Unit>? = null
    private var closing: Deferred<Unit>? = null
    private var rejected = false

    suspend fun verified(allowCreate: Boolean): AppDatabase {
        check(closing == null) { "Room close has not been confirmed" }
        val db = database ?: awaitOpen(
            opening ?: process.async(Dispatchers.IO) { factory(allowCreate) }.also { opening = it },
        )
        val query = probing ?: process.async(Dispatchers.IO) {
            probeDatabase(db)
        }.also { probing = it }
        try {
            withTimeout(deadlineMillis) { query.await() }
        } catch (failure: IosCandidateRejected) {
            rejected = true
            throw failure
        } finally {
            if (query.isCompleted) probing = null
        }
        return db
    }

    private suspend fun probeDatabase(db: AppDatabase) {
        runCatching { queryRoom(db) }.onFailure { failure ->
            if (failure is Exception && failure !is CancellationException) throw IosCandidateRejected(failure)
        }.getOrThrow()
    }

    private suspend fun awaitOpen(task: Deferred<AppDatabase>): AppDatabase {
        try {
            return withTimeout(deadlineMillis) { task.await() }.also {
                database = it
                opening = null
            }
        } finally {
            if (task.isCancelled) opening = null
        }
    }

    suspend fun discardRejectedCandidate() {
        if (rejected) close()
    }

    suspend fun close() {
        val db = database ?: opening?.let { awaitOpen(it) } ?: return
        probing?.let { withTimeout(deadlineMillis) { it.join() } }
        probing = null
        // An exceptional close keeps its task and handle. A second close cannot prove ownership.
        val task = closing ?: process.async(Dispatchers.IO) { closeRoom(db) }.also { closing = it }
        withTimeout(deadlineMillis) { task.await() }
        database = null
        rejected = false
        closing = null
    }
}

internal class IosCandidateRejected(cause: Exception) : Exception("Candidate Room query failed", cause)
