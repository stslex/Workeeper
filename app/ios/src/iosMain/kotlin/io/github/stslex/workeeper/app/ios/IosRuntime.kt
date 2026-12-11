// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import io.github.stslex.workeeper.app.common.di.AppRootDeps
import io.github.stslex.workeeper.app.common.di.AppUiAdmissionToken
import io.github.stslex.workeeper.app.common.di.AppUiGenerationsHolder
import io.github.stslex.workeeper.app.common.di.AppUiPhase
import io.github.stslex.workeeper.app.common.runtime.UiAdmissionGate
import io.github.stslex.workeeper.core.core.coroutine.scope.AppScopeLifetime
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.core.logger.Log
import io.github.stslex.workeeper.core.core.platform.CameraPermission
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreInProgressContext
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.buildIosAppDatabase
import io.github.stslex.workeeper.core.data.database.openExistingIosAppDatabase
import io.github.stslex.workeeper.core.ui.kit.snackbar.SnackbarGenerationTransition
import io.github.stslex.workeeper.core.ui.kit.snackbar.SnackbarManager
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSThread
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

@OptIn(SnackbarGenerationTransition::class)
internal class IosRuntime(
    private val images: ImageStorage,
    private val cameraGranted: () -> Boolean,
    openDatabase: (Boolean) -> AppDatabase = { allowCreate ->
        if (allowCreate) buildIosAppDatabase() else openExistingIosAppDatabase()
    },
    private val deadlineMillis: Long = 10_000,
    private val storage: IosRestoreStorage = IosRestoreStorage(),
    barrier: suspend (IosReplacementBarrier, RestoreOwnerId) -> Unit = { _, _ -> },
    private val publishTerminal: suspend (IosAppGraph, RestoreTerminal) -> Unit = { graph, terminal ->
        graph.appDialogRepository.publish(terminal.toDialog())
    },
) : AppUiGenerationsHolder {

    private class Generation(val id: Int) : ViewModelStoreOwner {
        val lifetime = AppScopeLifetime()
        override val viewModelStore = ViewModelStore()
        lateinit var graph: IosAppGraph
        var clearing = false
        val collectors = mutableSetOf<Job>()
    }

    private class Lease(val host: IosRuntime, val id: Int) : AbstractCoroutineContextElement(Key) {
        val active = MutableStateFlow(true)
        companion object Key : CoroutineContext.Key<Lease>
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gate = UiAdmissionGate(Log.tag("IosUiAdmission"))
    private val users = UiAdmissionGate(Log.tag("IosDatabaseAdmission"))
    private val phases = MutableStateFlow<AppUiPhase>(AppUiPhase.Transitioning)
    override val appUiPhases = phases.asStateFlow()
    val problem = MutableStateFlow<IosHostProblem?>(null)
    private val room = IosRoomOwner(scope, deadlineMillis, factory = openDatabase)
    private val database: AppDatabase? get() = room.database
    private val serial = Mutex()
    internal val staging = IosStagingValidation(scope, deadlineMillis, storage.files)
    private val replacement = IosReplacement(this, storage, barrier)
    private var generation: Generation? = null
    private var sequence = 0
    var isDisposed = false
        private set

    fun currentId(): Int? = (phases.value as? AppUiPhase.Generation)?.id

    fun pagingLifetime(id: Int?) = generation?.takeIf { it.id == id && currentId() == id }?.lifetime

    fun resolve(): AppRootDeps {
        val owner = checkNotNull(generation)
        check(currentId() == owner.id && gate.admittedCount(owner.id) > 0)
        return owner.graph
    }

    override fun admitUiGeneration(id: Int): AppUiAdmissionToken? =
        if (currentId() == id) gate.admit(id) else null

    override fun releaseUiGeneration(token: AppUiAdmissionToken) = gate.release(token)

    suspend fun <T> withDatabase(
        expectedGeneration: Int? = null,
        operation: suspend CoroutineScope.(AppDatabase) -> T,
    ): T = withContext(Dispatchers.Main.immediate) {
        val id = admittedId(expectedGeneration)
        useDatabase(id) {
            val db = checkNotNull(database)
            withContext(Dispatchers.IO) { operation(db) }
        }
    }

    private suspend fun admittedId(expectedGeneration: Int?): Int {
        val held = currentCoroutineContext()[Lease]
        return expectedGeneration ?: held?.takeIf { it.host === this }?.id ?: withTimeout(deadlineMillis) {
            combine(phases, problem) { phase, failure ->
                check(failure == null && !isDisposed) { "Database recovery pending" }
                (phase as? AppUiPhase.Generation)?.id
            }.filterNotNull().first()
        }
    }

    fun collectDatabase(collect: suspend CoroutineScope.(AppDatabase) -> Unit): Job = scope.launch {
        val id = admittedId(null)
        useDatabase(id) {
            val owner = checkNotNull(generation)
            val job = currentCoroutineContext().job
            owner.collectors.add(job)
            try {
                val db = checkNotNull(database)
                withContext(Dispatchers.IO) { collect(db) }
            } finally {
                owner.collectors.remove(job)
            }
        }
    }

    private suspend fun <T> useDatabase(id: Int, block: suspend () -> T): T {
        val held = currentCoroutineContext()[Lease]
        if (held != null && held.host === this) {
            ensureDatabaseLease(held.id == id && held.active.value)
            return coroutineScope { block() }
        }
        val lease = Lease(this, id)
        val grant = users.admit(id) ?: throw CancellationException("Retired database user")
        try {
            ensureDatabaseLease(id == currentId())
            return withContext(lease) { block() }
        } finally {
            lease.active.value = false
            users.release(grant)
        }
    }

    private fun ensureDatabaseLease(valid: Boolean) {
        if (!valid) throw CancellationException("Retired database user")
    }

    fun start() = submit {
        if (generation == null && problem.value == null) recover(allowCreate = true)
    }

    fun openRecovery(id: Int?) {
        check(NSThread.isMainThread)
        if (id == null || !serial.tryLock()) return
        try {
            if (currentId() != id) return
            phases.value = AppUiPhase.Transitioning
            problem.value = IosHostProblem.RecoveryRequested
        } finally {
            serial.unlock()
        }
    }

    fun retry() = submit {
        if (problem.value != null) recover(allowCreate = false)
    }

    fun refresh(generationId: Int) = submit {
        if (currentId() == generationId) {
            sealAndRetire()
            armCandidate(allowCreate = false)
            admitCandidate()
        }
    }

    suspend fun replace(generationId: Int, input: String, context: RestoreInProgressContext): IosReplacementResult {
        check(currentCoroutineContext()[Lease]?.host !== this) { "Cannot await replacement inside a database lease" }
        return scope.async {
            serial.withLock {
                if (currentId() != generationId || isDisposed) IosReplacementResult.Unavailable
                else replacement.restore(input, context)
            }
        }.await()
    }

    private fun submit(operation: suspend () -> Unit) = scope.launch {
        serial.withLock {
            if (isDisposed) return@withLock
            val retrying = problem.value != null
            runCatching { operation() }.onFailure { block(it, retrying) }
        }
    }

    internal fun block(failure: Throwable, retrying: Boolean = false) {
        phases.value = AppUiPhase.Transitioning
        Log.tag("IosRuntime").e(failure, "Could not complete the application transition")
        problem.value = if (retrying) IosHostProblem.RetryFailed else IosHostProblem.TransitionFailed
    }

    private suspend fun recover(allowCreate: Boolean) {
        sealAndRetire()
        staging.finish()
        room.discardRejectedCandidate()
        replacement.activate(null, allowCreate)
    }

    private suspend fun sealAndRetire() {
        phases.value = AppUiPhase.Transitioning
        problem.value = null
        generation?.let { retire(it) }
    }

    internal suspend fun quiesceForReplacement(original: Int): AppDatabase {
        check(currentId() == original)
        sealAndRetire()
        return checkNotNull(database)
    }

    internal suspend fun resumeAfterRejection(original: Int, cause: Throwable) {
        val old = generation
        runCatching {
            if (old == null) {
                armCandidate(allowCreate = false)
            } else {
                check(old.id == original && !old.clearing && old.lifetime.isActive)
                gate.reopen(original)
                users.reopen(original)
            }
            admitCandidate()
        }.onFailure { failure ->
            failure.addSuppressed(cause)
            block(failure)
        }.getOrThrow()
    }

    internal suspend fun closeDatabase() {
        check(generation == null)
        room.close()
    }

    internal suspend fun verifyExistingCandidate() {
        room.verified(allowCreate = false)
    }

    internal suspend fun armCandidate(allowCreate: Boolean) {
        val db = room.verified(allowCreate)
        withContext(Dispatchers.IO) { images.cleanupTempFiles() }
        check(generation == null)
        val next = Generation(++sequence)
        generation = next
        val id = next.id
        val host = object : IosGenerationHost {
            override fun requestReinitialize() {
                refresh(id)
            }
            override suspend fun <T> use(block: suspend () -> T): T = useDatabase(id, block)
        }
        next.graph = buildIosAppGraph(
            database = db,
            lifetime = next.lifetime,
            imageStorage = images,
            cameraPermission = object : CameraPermission {
                override fun isGranted() = cameraGranted()
            },
            resources = buildIosResourceWrapper(),
            installEpochSource = storage.epochs,
            generationHost = host,
        ) as IosAppGraph
        val graph = next.graph
        next.lifetime.childScope(Dispatchers.Main.immediate).launch(start = CoroutineStart.UNDISPATCHED) {
            graph.dialogObserver.observeUserActions().collect { choice -> react(next.id, choice) }
        }
    }

    internal fun react(id: Int, choice: AppDialogUserChoice) = submit {
        if (currentId() == id) {
            replacement.react(checkNotNull(generation).graph, choice)
        }
    }

    internal suspend fun deliverTerminal(terminal: RestoreTerminal) {
        publishTerminal(checkNotNull(generation).graph, terminal)
    }

    internal fun admitCandidate() {
        val next = checkNotNull(generation)
        SnackbarManager.unfenceResolves()
        phases.value = AppUiPhase.Generation(next.id, next)
    }

    private suspend fun retire(old: Generation) {
        val collectors = old.collectors.toList()
        collectors.forEach { it.cancel() }
        withTimeout(deadlineMillis) { collectors.joinAll() }
        check(gate.awaitRetired(old.id, deadlineMillis)) { "UI admission drain timed out" }
        check(users.awaitRetired(old.id, deadlineMillis)) { "Database admission drain timed out" }
        withTimeout(deadlineMillis) { SnackbarManager.fenceResolves() }
        old.clearing = true
        old.viewModelStore.clear()
        withTimeout(deadlineMillis) { old.lifetime.cancelAndJoin() }
        SnackbarManager.advanceGenerationEpoch()
        generation = null
    }

    fun dispose() = submit {
        sealAndRetire()
        staging.finish()
        closeDatabase()
        isDisposed = true
    }
}

internal enum class IosHostProblem { RecoveryRequested, TransitionFailed, RetryFailed }
