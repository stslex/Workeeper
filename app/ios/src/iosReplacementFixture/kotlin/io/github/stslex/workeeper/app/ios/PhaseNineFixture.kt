// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.sqlite.SQLiteException
import io.github.stslex.workeeper.app.common.di.AppUiPhase
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.buildIosDatabaseAt
import io.github.stslex.workeeper.core.data.database.exercise.ExerciseEntity
import io.github.stslex.workeeper.core.data.database.exercise.ExerciseTypeEntity
import io.github.stslex.workeeper.core.data.database.migration.APP_DATABASE_VERSION
import io.github.stslex.workeeper.core.data.database.training.TrainingEntity
import io.github.stslex.workeeper.core.data.database.training.TrainingExerciseEntity
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.uuid.Uuid

class PhaseNineFixture(
    media: AppleMediaServices,
    private val barrierName: String,
    private val nonce: String,
    private val record: (String, String, String, String) -> Unit,
) {
    private val storage = IosRestoreStorage()
    private val fixtureScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val runtime = IosRuntime(IosImages(media), media::cameraGranted, storage = storage, barrier = ::barrier)
    val host = WorkeeperHost(media, runtime)
    private var recordedLate = false
    private var successor: Deferred<Int>? = null
    private var prior: RestoreOwnerId? = null

    fun start() {
        fixtureScope.launch {
            try {
                if (barrierName == "Observe") observeAdmission() else runScenario()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: IllegalStateException) {
                record("Error", "", "", failure.toString())
            } catch (failure: SQLiteException) {
                record("Error", "", "", failure.toString())
            }
        }
    }

    private suspend fun observeAdmission() {
        val served = runtime.appUiPhases.filterIsInstance<AppUiPhase.Generation>().first()
        val state = (storage.protocol.readProtocol() as RestoreProtocolRead.Current).state
        check(state.attempt == null)
        record("Admitted", "", state.activeUndo?.ref?.owner?.value.orEmpty(), served.id.toString())
    }

    private suspend fun runScenario() {
        val first = runtime.appUiPhases.filterIsInstance<AppUiPhase.Generation>().first()
        runtime.withDatabase(first.id) { seed(it, "P") }
        val a = snapshot("A")
        val p = runtime.replace(first.id, a, context())
        check(p is IosReplacementResult.Serving) { "Could not install the baseline dataset: $p" }
        val current = checkNotNull(runtime.currentId())
        val success = checkNotNull(p.terminal).toDialog()
        runtime.react(current, AppDialogUserChoice(success, AppDialogUserAction.Acknowledge)).join()
        prior = checkNotNull(p.owner)
        val incoming = snapshot("B")
        val original = if (barrierName == "Warm") proveTimeout(current, incoming) else null
        val result = runtime.replace(current, incoming, context())
        check(result is IosReplacementResult.Serving) { "Could not serve the incoming dataset: $result" }
        if (original != null) {
            val next = checkNotNull(successor).await()
            check(next != current && next == runtime.currentId())
            runtime.withDatabase(next) { check(it !== original) { "Replacement reused the outgoing Room handle" } }
            record("SuccessorAdmitted", result.owner.toString(), prior.toString(), "$current/$next")
            checkRetired(current)
        }
        record("Serving", result.owner.toString(), prior.toString(), "B")
    }

    private suspend fun checkRetired(id: Int) {
        var entered = false
        try {
            runtime.withDatabase(id) { entered = true }
            error("Retired generation was admitted")
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            check(!entered) { "Retired generation reached the database" }
        }
    }

    private suspend fun proveTimeout(id: Int, input: String): AppDatabase {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val read = fixtureScope.async {
            runtime.withDatabase(id) { db ->
                entered.complete(Unit)
                release.await()
                db.trainingDao.getById(Uuid.NIL)
            }
        }
        entered.await()
        try {
            val outcome = runtime.replace(id, input, context())
            check(outcome is IosReplacementResult.Rejected && runtime.currentId() == id)
            val original = runtime.withDatabase(id) { db ->
                db.trainingDao.getById(Uuid.NIL)
                db
            }
            record("LeaseTimedOut", outcome.owner.value, prior.toString(), id.toString())
            return original
        } finally {
            release.complete(Unit)
            read.await()
        }
    }

    private suspend fun barrier(point: IosReplacementBarrier, owner: RestoreOwnerId) {
        if (barrierName == "Observe") {
            recordTerminal(point, owner)
            return
        }
        val previous = prior ?: return
        if (point == IosReplacementBarrier.Staged && !recordedLate) {
            runtime.withDatabase { seed(it, "Late A") }
            recordedLate = true
        }
        if (barrierName == "Warm" && point == IosReplacementBarrier.Prepared) {
            successor = fixtureScope.async(start = CoroutineStart.UNDISPATCHED) {
                runtime.withDatabase { candidate ->
                    candidate.trainingDao.getById(Uuid.NIL)
                    withContext(Dispatchers.Main.immediate) { checkNotNull(runtime.currentId()) }
                }
            }
        }
        if (point.name != barrierName) return
        val state = (storage.journal.readProtocol() as RestoreProtocolRead.Current).state
        check(state.attempt?.id == owner || state.terminalOutbox?.owner == owner)
        if (point == IosReplacementBarrier.Prepared || point == IosReplacementBarrier.Renamed) {
            check(state.attempt?.phase == RestoreAttempt.Phase.Prepared && state.activeUndo?.ref == UndoRef(previous))
        }
        if (point == IosReplacementBarrier.Committed) check(state.attempt?.phase == RestoreAttempt.Phase.Committed)
        record(point.name, owner.value, previous.value, state.attempt?.phase?.name ?: "Finalized")
        awaitCancellation()
    }

    private suspend fun recordTerminal(point: IosReplacementBarrier, owner: RestoreOwnerId) {
        val state = (storage.protocol.readProtocol() as RestoreProtocolRead.Current).state
        val terminal = state.terminalOutbox ?: return
        check(terminal.owner == owner && state.attempt == null)
        val outcome = when (terminal) {
            is RestoreTerminal.RestoreSucceeded -> "RestoreSucceeded"
            is RestoreTerminal.RestoreFailed -> "RestoreFailed"
            is RestoreTerminal.UndoSucceeded -> "UndoSucceeded"
        }
        record(point.name, owner.value, state.activeUndo?.ref?.owner?.value.orEmpty(), outcome)
    }

    private suspend fun snapshot(label: String): String = withContext(Dispatchers.IO) {
        val name = "snapshot-" + Uuid.random() + ".db"
        val db = buildIosDatabaseAt(storage.files.assets + "/" + name, allowCreate = true)
        try {
            seed(db, label)
            checkpointLiveDatabase(db)
        } finally {
            db.close()
        }
        name
    }

    private suspend fun seed(db: AppDatabase, label: String) {
        val created = Clock.System.now().toEpochMilliseconds()
        val training = TrainingEntity(Uuid.random(), "$label training $nonce", null, false, false, created, null)
        val exercise = ExerciseEntity(
            Uuid.random(),
            "$label exercise $nonce",
            ExerciseTypeEntity.WEIGHTED,
            null,
            null,
            false,
            created,
            null,
            null,
        )
        db.trainingDao.insert(training)
        db.exerciseDao.insert(exercise)
        db.trainingExerciseDao.insert(TrainingExerciseEntity(training.uuid, exercise.uuid, 0))
    }

    private fun context(): RestoreInProgressContext {
        val now = Clock.System.now().toEpochMilliseconds()
        return RestoreInProgressContext(APP_DATABASE_VERSION, now, "fixture", now)
    }
}
