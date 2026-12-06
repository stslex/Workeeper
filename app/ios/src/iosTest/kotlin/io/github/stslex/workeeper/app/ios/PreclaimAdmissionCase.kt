// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

internal suspend fun verifyDamagedOriginalAdmission(images: ImageStorage) {
    val sandbox = IosRestoreTestSandbox()
    val barriers = mutableListOf<IosReplacementBarrier>()
    val publications = mutableListOf<RestoreTerminal>()
    fun runtime() = IosRuntime(
        images,
        { false },
        sandbox::open,
        storage = sandbox.storage(),
        barrier = { phase, _ -> barriers += phase },
        publishTerminal = { graph, terminal ->
            publications += terminal
            graph.appDialogRepository.publish(terminal.toDialog())
        },
    )
    val observations = mutableMapOf<String, PreclaimAdmission>()
    try {
        sandbox.create()
        val (result, undoPath) = runtime().whileStarted {
            val original = assertNotNull(currentId())
            withDatabase { db ->
                sandbox.seed(db, "A with late write")
                assertTrue(db.trainingTagDao.getTagUuids(sandbox.row).isEmpty())
            }
            sandbox.assertNoRestoreClaim()
            removeTrainingTagsWithIntactRoomIdentity(sandbox.files.livePath)
            val outcome = replace(original, sandbox.snapshot("B"), sandbox.context)
            val (owner, failure) = when (outcome) {
                is IosReplacementResult.Rejected -> outcome.owner to outcome.reason
                is IosReplacementResult.RecoveryRequired -> outcome.owner to outcome.reason
                else -> fail("Incomplete pre-image produced $outcome")
            }
            val structuralFailure = (listOf(failure) + failure.suppressedExceptions).asSequence()
                .flatMap { generateSequence(it) { cause -> cause.cause } }
                .mapNotNull { it.message }.firstOrNull { "training_tag_table" in it }
            assertNotNull(structuralFailure, "The captured pre-image did not report its missing table: $failure")
            val live = damagedOriginalIdentity(sandbox.files.livePath)
            val undoPath = sandbox.files.assets + "/" + sandbox.files.undo(UndoRef(owner))
            assertEquals(live, damagedOriginalIdentity(undoPath), "N must contain A's damaged captured pre-image")
            println("No-P preclaim N=$owner Room=$live rejection=${structuralFailure.lineSequence().first()}")
            observations["immediate"] = inspectPreclaimAdmission(sandbox, original)
            // A falsely serving host needs a real recovery request to exercise Retry.
            currentId()?.let(this::openRecovery)
            assertNotNull(problem.value)
            retry().join()
            observations["retry"] = inspectPreclaimAdmission(sandbox, original)
            outcome to undoPath
        }
        observations["fresh"] = runtime().whileStarted { inspectPreclaimAdmission(sandbox, 1) }
        damagedOriginalIdentity(sandbox.files.livePath)
        assertTrue(publications.isEmpty(), "Unexpected terminal deliveries: $publications")
        assertEquals(listOf(IosReplacementBarrier.Staged), barriers)
        println("No-P preclaim admission=$observations")
        observations.forEach { (phase, admission) -> admission.assertSealed(phase) }
        assertIs<IosReplacementResult.RecoveryRequired>(result)
        // Losing an unclaimed undo file cannot make the untouched live database eligible.
        withContext(Dispatchers.IO) { FileSystem.SYSTEM.delete(undoPath.toPath(), mustExist = true) }
        runtime().whileStarted { inspectPreclaimAdmission(sandbox, 1).assertSealed("fresh without N") }
        damagedOriginalIdentity(sandbox.files.livePath)
        assertTrue(publications.isEmpty())
    } finally {
        sandbox.close()
    }
}

private suspend fun damagedOriginalIdentity(path: String): String = withContext(Dispatchers.IO) {
    val flags = SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW
    BundledSQLiteDriver().open(path, flags).use { db ->
        val sql = """
            SELECT name, (SELECT identity_hash FROM room_master_table WHERE id = 42),
                   (SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = 'training_tag_table')
            FROM training_table
        """.trimIndent()
        db.prepare(sql).use { row ->
            assertTrue(row.step(), path)
            assertEquals("A with late write", row.getText(0), path)
            val identity = row.getText(1)
            assertTrue(identity.isNotEmpty(), path)
            assertEquals(0L, row.getLong(2), path)
            assertFalse(row.step(), path)
            identity
        }
    }
}

internal suspend fun verifyHealthyOriginalAdmission(images: ImageStorage) {
    var denyCapture = false
    var failures = 0
    val sandbox = IosRestoreTestSandbox(object : IosRestoreSyscalls by DarwinRestoreSyscalls {
        override fun availableBytes(path: String): Long {
            if (!denyCapture) return DarwinRestoreSyscalls.availableBytes(path)
            denyCapture = false
            failures++
            return 0
        }
    })
    val barriers = mutableListOf<IosReplacementBarrier>()
    val publications = mutableListOf<RestoreTerminal>()
    fun runtime() = IosRuntime(
        images,
        { false },
        sandbox::open,
        storage = sandbox.storage(),
        barrier = { phase, _ ->
            barriers += phase
            if (phase == IosReplacementBarrier.Staged) denyCapture = true
        },
        publishTerminal = { graph, terminal ->
            publications += terminal
            graph.appDialogRepository.publish(terminal.toDialog())
        },
    )
    try {
        sandbox.create()
        runtime().whileStarted {
            val original = assertNotNull(currentId())
            withDatabase { sandbox.seed(it, "A with late write") }
            val result = replace(original, sandbox.snapshot("B"), sandbox.context)
            val rejected = assertIs<IosReplacementResult.Rejected>(result)
            assertContains(rejected.reason.message.orEmpty(), "Insufficient restore capacity")
            assertEquals(1, failures)
            assertEquals(listOf(IosReplacementBarrier.Staged), barriers)
            inspectPreclaimAdmission(sandbox, original).assertHealthy()
            openRecovery(assertNotNull(currentId()))
            retry().join()
            inspectPreclaimAdmission(sandbox, original).assertHealthy()
        }
        runtime().whileStarted { inspectPreclaimAdmission(sandbox, 1).assertHealthy() }
        assertTrue(publications.isEmpty(), "Unexpected terminal deliveries: $publications")
    } finally {
        sandbox.close()
    }
}

private data class PreclaimAdmission(
    val generation: Int?,
    val problem: IosHostProblem?,
    val uiGranted: Boolean,
    val daoEntries: Int,
    val daoFailure: String?,
) {
    fun assertSealed(phase: String) {
        assertNull(generation, "Incomplete A admitted at $phase: $this")
        assertNotNull(problem, phase)
        assertFalse(uiGranted, phase)
        assertEquals(0, daoEntries, phase)
        assertNotNull(daoFailure, phase)
    }

    fun assertHealthy() {
        assertNotNull(generation)
        assertNull(problem)
        assertTrue(uiGranted)
        assertEquals(1, daoEntries)
        assertNull(daoFailure)
    }
}

private suspend fun IosRuntime.inspectPreclaimAdmission(
    sandbox: IosRestoreTestSandbox,
    lastId: Int,
): PreclaimAdmission {
    val generation = currentId()
    val grant = admitUiGeneration(generation ?: lastId)
    if (grant != null) {
        try {
            resolve()
        } finally {
            releaseUiGeneration(grant)
        }
    }
    var entries = 0
    val failure = runCatching {
        withDatabase { db ->
            entries++
            assertEquals("A with late write", db.trainingDao.getById(sandbox.row)?.name)
            assertTrue(db.trainingTagDao.getTagUuids(sandbox.row).isEmpty())
        }
    }.exceptionOrNull()
    if (failure is CancellationException || failure is AssertionError) throw failure
    sandbox.assertNoRestoreClaim()
    return PreclaimAdmission(generation, problem.value, grant != null, entries, failure?.toString())
}

private suspend fun IosRestoreTestSandbox.assertNoRestoreClaim() {
    val state = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
    assertNull(state.attempt)
    assertNull(state.activeUndo)
    assertNull(state.terminalOutbox)
}

private suspend fun <T> IosRuntime.whileStarted(block: suspend IosRuntime.() -> T): T = try {
    start().join()
    block()
} finally {
    dispose().join()
    assertTrue(isDisposed)
}
