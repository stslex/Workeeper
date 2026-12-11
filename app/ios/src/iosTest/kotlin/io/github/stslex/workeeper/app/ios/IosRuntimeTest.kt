// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.stslex.workeeper.app.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.stslex.workeeper.app.common.di.AppUiPhase
import io.github.stslex.workeeper.core.core.images.ImageRef
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.core.images.model.ImageSaveResult
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.backup.api.scheduling.BackupErrorCode
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSThread
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class IosRuntimeTest {
    @Test
    fun directExerciseReadHoldsFirstLeaseThroughChildCleanup() = onMain {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database }, deadlineMillis = 500)
        try {
            runtime.start()
            val first = runtime.awaitGeneration()
            val entered = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            coroutineScope {
                val reader = async {
                    runtime.withDatabase { db ->
                        launch {
                            entered.complete(Unit)
                            try {
                                finish.await()
                            } finally {
                                withContext(NonCancellable) { assertNull(db.exerciseDao.getById(Uuid.NIL)) }
                            }
                        }
                    }
                }
                entered.await()
                try {
                    runtime.refresh(first.id).join()
                    assertEquals(
                        IosHostProblem.TransitionFailed,
                        runtime.problem.value,
                        "Refresh escaped an independent direct DAO lease",
                    )
                } finally {
                    finish.complete(Unit)
                }
                reader.await()
            }
            runtime.retry().join()
            val second = runtime.awaitGeneration()
            assertEquals(first.id + 1, second.id)
            var staleResolved = false
            assertFails { runtime.withDatabase(first.id) { staleResolved = true } }
            assertFalse(staleResolved)
            runtime.withDatabase(second.id) { db -> assertNull(db.exerciseDao.getById(Uuid.NIL)) }
        } finally {
            withContext(NonCancellable) {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed)
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun refreshDrainsExactUiAndDatabaseUsersBeforePublishing() = onMain {
        val fixture = IosGraphFixture()
        var opens = 0
        val runtime = IosRuntime(StartupImages, { false }, {
            assertFalse(NSThread.isMainThread)
            opens++
            fixture.database
        }, deadlineMillis = 500)
        try {
            runtime.start()
            val first = runtime.awaitGeneration()
            val token = checkNotNull(runtime.admitUiGeneration(first.id))
            val original = runtime.resolve() as IosAppGraph
            val oldHost = original.reinitializer
            val readerStarted = CompletableDeferred<Unit>()
            val releaseReader = CompletableDeferred<Unit>()
            coroutineScope {
                val read = async {
                    original.transactions {
                        val database = original.appDatabase
                        readerStarted.complete(Unit)
                        releaseReader.await()
                        assertNull(database.trainingDao.getById(Uuid.NIL))
                        database
                    }
                }
                readerStarted.await()
                oldHost.reinitialize()
                oldHost.reinitialize()
                runtime.problem.first { it != null }
                assertTrue(original.appScopeLifetime.isActive)
                assertNull(runtime.admitUiGeneration(first.id))
                assertFails { runtime.resolve() }
                runtime.releaseUiGeneration(token)
                runtime.retry().join()
                assertNotNull(runtime.problem.value, "Refresh completed with an admitted Room transaction")
                assertNull(runtime.currentId())
                assertTrue(original.appScopeLifetime.isActive)
                releaseReader.complete(Unit)
                assertSame(original.appDatabase, read.await())
            }
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertEquals(first.id + 1, next.id)
            assertNotSame(first.viewModelStoreOwner, next.viewModelStoreOwner)
            assertFalse(original.appScopeLifetime.isActive)
            assertNull(runtime.admitUiGeneration(first.id))
            val grant = checkNotNull(runtime.admitUiGeneration(next.id))
            val graph = runtime.resolve() as IosAppGraph
            assertNotSame(original, graph)
            assertSame(original.appDatabase, graph.appDatabase)
            assertEquals(1, opens)
            runtime.releaseUiGeneration(grant)
            oldHost.reinitialize()
            runtime.openRecovery(null)
            runtime.openRecovery(first.id)
            assertEquals(next.id, runtime.currentId())
            runtime.openRecovery(next.id)
            assertEquals(IosHostProblem.RecoveryRequested, runtime.problem.value)
            assertNull(runtime.currentId())
            assertNull(runtime.admitUiGeneration(next.id))
            assertFails { runtime.resolve() }
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.refresh(next.id).join()
            assertEquals(IosHostProblem.RecoveryRequested, runtime.problem.value)
            runtime.retry().join()
            val recovered = runtime.awaitGeneration()
            assertEquals(next.id + 1, recovered.id)
            runtime.withDatabase(recovered.id) { db -> assertSame(original.appDatabase, db) }
        } finally {
            withContext(NonCancellable) {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed, "The fixture still owns its database")
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun navigationOpensDatabaseIndependentRecovery() {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database })
        try {
            // Room opens on IO and publishes on the Darwin main run loop.
            onMain {
                runtime.start()
                val graph = runtime.servingGraph()
                graph.appDialogRepository.publish(AppDialog.RestoreFailure(BackupErrorCode.Unknown, newRestoreOwner()))
            }
            runComposeUiTest {
                setContent { WorkeeperRoot(runtime) }
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithText("Restore failed", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText("Report").assertDoesNotExist()
                onNodeWithText("Export diagnostics").assertDoesNotExist()
                onNodeWithText("OK").performClick()
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithText("Restore failed", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                }
                onNodeWithTag("HomeGraph").assertIsDisplayed()
                runOnIdle { (runtime.resolve() as IosAppGraph).navigator.openRecovery() }
                waitForIdle()
                onNodeWithText("Workeeper recovery").assertIsDisplayed()
                onNodeWithText("Retry").assertIsDisplayed()
                onNodeWithTag("HomeGraph").assertDoesNotExist()
                assertNull(runtime.currentId())
            }
        } finally {
            onMain {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed)
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun supersededUndoDelayedChoiceLeavesNewerUndoUsable() = onMain {
        verifySupersededUndo(SupersededUndoCase.Delayed, StartupImages) { servingGraph() }
    }

    @Test
    fun supersededUndoResurfacedConfirmationKeepsNewerRestoreServing() = onMain {
        verifySupersededUndo(SupersededUndoCase.Resurfaced, StartupImages) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingOneByteShortAndAppliesAtCapacity() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.OneByteShort) { servingGraph() }
    }

    @Test
    fun confirmUndoRestoresExactPreImageAtCapacity() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.Exact) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingAfterValidationCopyEnospc() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CopyEnospc) { servingGraph() }
    }

    @Test
    fun confirmUndoRechecksCapacityAfterValidationCopy() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CapacityDrop) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingWhenUndoSchemaValidationFails() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CorruptUndo) { servingGraph() }
    }

    @Test
    fun cleanupRegistrySweepsOnlyVerifiedOrphans() = onMain {
        compareRegistryCleanup { sandbox ->
            IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        }
    }

    @Test
    fun intactIdentityWithMissingTrainingTagsMustBeRejected() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "P") }
            val initial = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("A"), sandbox.context)
            val prior = UndoRef(assertNotNull(assertIs<IosReplacementResult.Serving>(initial).owner))
            val generation = assertNotNull(runtime.currentId())
            runtime.withDatabase(generation) { it.trainingDao.updateName(sandbox.row, "A with late write") }
            val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, before.activeUndo?.ref)
            val priorDigest = sandbox.files.undoDigest(prior)
            val dialogs = runtime.servingGraph().appDialogRepository
            val displayed = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
            assertEquals(prior.owner, displayed.terminalOwner)
            val incoming = sandbox.snapshot("B incomplete")
            removeTrainingTagsWithIntactRoomIdentity(sandbox.files.assets + "/" + incoming)

            sandbox.verifyRejectedStaging(prior, incoming) {
                val result = runtime.replace(generation, incoming, sandbox.context)
                assertIs<IosReplacementResult.Rejected>(result, "Invalid Room schema crossed staging and reached Home")
                assertEquals(generation, runtime.currentId())
                assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
                assertEquals(priorDigest, sandbox.files.undoDigest(prior))
                assertEquals(displayed, dialogs.currentDialog.first())
                runtime.withDatabase(generation) { db ->
                    assertEquals("A with late write", db.trainingDao.getById(sandbox.row)?.name)
                    assertTrue(db.trainingTagDao.getTagUuids(sandbox.row).isEmpty())
                }
                result.owner
            }
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun damagedOriginalWithoutUndoStaysSealedAcrossRetryAndFreshStart() = onMain {
        verifyDamagedOriginalAdmission(StartupImages)
    }

    @Test
    fun healthyOriginalRemainsUsableAfterPreclaimCapacityRejection() = onMain {
        verifyHealthyOriginalAdmission(StartupImages)
    }

    @Test
    fun incompleteLivePreimageCannotClaimRestore() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val barriers = mutableListOf<IosReplacementBarrier>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { phase, _ -> barriers += phase },
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "P") }
            val initial = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("A"), sandbox.context)
            val prior = UndoRef(assertNotNull(assertIs<IosReplacementResult.Serving>(initial).owner))
            val priorDigest = sandbox.files.undoDigest(prior)
            val retained = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, retained.activeUndo?.ref)
            assertNull(retained.attempt)
            assertNull(retained.terminalOutbox)
            runtime.withDatabase { it.trainingDao.updateName(sandbox.row, "A with late write") }
            removeTrainingTagsWithIntactRoomIdentity(sandbox.files.livePath)
            barriers.clear()

            val result = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("B"), sandbox.context)
            assertEquals(listOf(IosReplacementBarrier.Staged), barriers, "Restore claimed an incomplete pre-image")
            assertTrue(result is IosReplacementResult.Rejected || result is IosReplacementResult.RecoveryRequired)
            assertEquals(retained, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
            assertEquals(priorDigest, sandbox.files.undoDigest(prior))
            assertEquals(listOf("A with late write", "P"), sandbox.imageRows(prior))
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun malformedSameInstallRecordMustSealAfterRename() {
        for (raw in listOf("", "not-an-installation-id", null)) {
            onMain { verifyInterruptedRestore(raw) }
        }
    }

    private suspend fun verifyInterruptedRestore(raw: String?) {
        val sandbox = IosRestoreTestSandbox()
        try {
            sandbox.create()
            val (undo, prior) = sandbox.parkAfterRename()
            assertEquals(listOf("B", "A with late write", "P"), sandbox.imageRows(undo, prior))
            val files = sandbox.imageContents()
            val retained = sandbox.breakAttemptEpoch(raw)
            repeat(2) {
                sandbox.verifyColdStartAndRetry {
                    assertEquals(retained, sandbox.store.data.first())
                    assertEquals(files, sandbox.imageContents())
                }
            }
            assertEquals(listOf("B", "A with late write", "P"), sandbox.imageRows(undo, prior))
        } finally {
            sandbox.close()
        }
    }

    private suspend fun IosRestoreTestSandbox.parkAfterRename(): Pair<UndoRef, UndoRef> {
        var interrupt: suspend (IosReplacementBarrier) -> Unit = {}
        val first = IosRuntime(
            StartupImages,
            { false },
            this::open,
            storage = storage(),
            barrier = { phase, _ -> interrupt(phase) },
        )
        try {
            first.start().join()
            first.withDatabase { seed(it, "P") }
            val initial = first.replace(checkNotNull(first.currentId()), snapshot("A"), context)
            assertIs<IosReplacementResult.Serving>(initial)
            val prior = assertNotNull(assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state.activeUndo)
            interrupt = { phase ->
                if (phase == IosReplacementBarrier.Staged) {
                    first.withDatabase { it.trainingDao.updateName(row, "A with late write") }
                }
                check(phase != IosReplacementBarrier.Renamed) { "Stop after synced rename" }
            }
            val result = first.replace(checkNotNull(first.currentId()), snapshot("B"), context)
            val owner = assertIs<IosReplacementResult.RecoveryRequired>(result).owner
            val state = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
            assertEquals(owner, state.attempt?.id)
            assertEquals(RestoreAttempt.Phase.Prepared, state.attempt?.phase)
            assertEquals(prior, state.activeUndo)
            assertNull(state.terminalOutbox)
            assertNull(first.currentId())
            return UndoRef(owner) to prior.ref
        } finally {
            first.dispose().join()
        }
    }

    private suspend fun IosRestoreTestSandbox.verifyColdStartAndRetry(checkEvidence: suspend () -> Unit) {
        var opens = 0
        var publications = 0
        val cold = IosRuntime(
            StartupImages,
            { false },
            openDatabase = { create ->
                opens++
                open(create)
            },
            storage = storage(),
            publishTerminal = { graph, terminal ->
                publications++
                graph.appDialogRepository.publish(terminal.toDialog())
            },
        )
        try {
            cold.start().join()
            cold.assertCorruptRecovery(this, IosHostProblem.TransitionFailed)
            checkEvidence()
            cold.retry().join()
            cold.assertCorruptRecovery(this, IosHostProblem.RetryFailed)
            checkEvidence()
            assertEquals(0, publications)
            assertEquals(0, opens)
        } finally {
            cold.dispose().join()
        }
    }

    private suspend fun IosRuntime.assertCorruptRecovery(sandbox: IosRestoreTestSandbox, expected: IosHostProblem) {
        val id = currentId()
        assertNull(id, "Malformed same-install Prepared record admitted a serving generation")
        assertEquals(expected, problem.value)
        assertNull(admitUiGeneration(1))
        assertFails { resolve() }
        var entries = 0
        assertFails {
            withDatabase {
                entries++
                it.trainingDao.getById(sandbox.row)
            }
        }
        assertEquals(0, entries)
        val corrupt = assertIs<RestoreProtocolRead.Corrupt>(sandbox.journal.readProtocol())
        assertContains(corrupt.reason.lowercase(), "epoch")
        assertContains(corrupt.reason.lowercase(), "attempt")
    }

    @Test
    fun corruptJournalSealsOrdinaryRoomAndShowsRecoveryThroughRetry() {
        val sandbox = IosRestoreTestSandbox()
        var opens = 0
        var entered = false
        val runtime = IosRuntime(StartupImages, { false }, {
            opens++
            sandbox.open(it)
        }, storage = sandbox.storage())
        try {
            onMain {
                sandbox.create()
                sandbox.corrupt()
                runtime.start().join()
                assertNotNull(runtime.problem.value)
                assertFails { runtime.withDatabase { entered = true } }
                assertNull(runtime.currentId())
            }
            runComposeUiTest {
                setContent { WorkeeperRoot(runtime) }
                onNodeWithText("Workeeper recovery").assertIsDisplayed()
                onNodeWithTag("HomeGraph").assertDoesNotExist()
            }
            onMain {
                runtime.retry().join()
                assertEquals(IosHostProblem.RetryFailed, runtime.problem.value)
                assertFails { runtime.withDatabase { entered = true } }
                assertNull(runtime.currentId())
            }
            assertFalse(entered)
            assertEquals(0, opens)
        } finally {
            onMain {
                runtime.dispose().join()
                sandbox.close()
            }
        }
    }

    @Test
    fun ambiguousPreparedClaimBlocksUntilRetryRestoresExactImage() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val protocol = object : RestoreStateRepository by sandbox.journal {
            override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
                check(sandbox.journal.beginAttempt(attempt))
                error("Acknowledgement lost after durable Prepared")
            }
        }
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage(protocol))
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase(old) { sandbox.seed(it, "A") }
            val outcome = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            assertIs<IosReplacementResult.RecoveryRequired>(outcome)
            val claimed = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(outcome.owner, claimed.attempt?.id)
            assertEquals(RestoreAttempt.Phase.Prepared, claimed.attempt?.phase)
            assertNull(claimed.terminalOutbox)
            assertNull(runtime.currentId())
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertTrue(old < next.id)
            assertEquals("A", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertFails { runtime.withDatabase(old) { entered = true } }
            assertFalse(entered)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun finalizedCandidateRetriesPublicationWithoutAnotherSwap() = onMain {
        val sandbox = IosRestoreTestSandbox()
        var failArming = true
        val finalized = mutableListOf<RestoreOwnerId>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { phase, id ->
                if (phase == IosReplacementBarrier.Finalized) {
                    finalized.add(id)
                    if (failArming) error("Stopped after atomic finalization")
                }
            },
        )
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase(old) { sandbox.seed(it, "A") }
            val result = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            val owner = assertIs<IosReplacementResult.CommittedWithEffectsPending>(result).owner
            val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(state.attempt)
            assertEquals(owner, state.activeUndo?.ref?.owner)
            assertEquals(owner, state.terminalOutbox?.owner)
            assertNull(runtime.currentId())
            failArming = false
            runtime.retry().join()
            assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertEquals(listOf(owner), finalized)
            val done = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(done.terminalOutbox)
            assertEquals(owner, done.activeUndo?.ref?.owner)
            verifyLocalUndoChoices(runtime, sandbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun longCollectorFinishesDatabaseCleanupBeforeRefresh() = onMain {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database })
        try {
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            val started = CompletableDeferred<Unit>()
            val cleaned = CompletableDeferred<Unit>()
            val collector = runtime.collectDatabase { db ->
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { assertNull(db.exerciseDao.getById(Uuid.NIL)) }
                    cleaned.complete(Unit)
                }
            }
            started.await()
            runtime.refresh(old).join()
            assertTrue(collector.isCompleted && cleaned.isCompleted)
            assertEquals(old + 1, runtime.awaitGeneration().id)
        } finally {
            runtime.dispose().join()
            fixture.close(databaseAlreadyClosed = true)
        }
    }

    @Test
    fun failedTerminalWriteSealsWorkAndRetryDeliversTheOriginalOwner() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val publications = mutableListOf<RestoreTerminal>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            publishTerminal = { graph, terminal ->
                publications.add(terminal)
                if (publications.size == 1) error("Terminal write failed")
                graph.appDialogRepository.publish(terminal.toDialog())
            },
        )
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase { sandbox.seed(it, "A") }
            val outcome = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            val owner = assertIs<IosReplacementResult.CommittedWithEffectsPending>(outcome).owner
            val pending = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(pending.attempt)
            assertEquals(owner, pending.terminalOutbox?.owner)
            assertEquals(owner, pending.activeUndo?.ref?.owner)
            assertNull(runtime.currentId())
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertTrue(next.id > old)
            assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertEquals(listOf(pending.terminalOutbox, pending.terminalOutbox), publications)
            assertNull(assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state.terminalOutbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    private suspend fun IosRuntime.servingGraph(): IosAppGraph {
        val token = checkNotNull(admitUiGeneration(awaitGeneration().id))
        return try {
            resolve() as IosAppGraph
        } finally {
            releaseUiGeneration(token)
        }
    }

    private suspend fun verifyLocalUndoChoices(runtime: IosRuntime, sandbox: IosRestoreTestSandbox) {
        val previousId = checkNotNull(runtime.currentId())
        val previousDialogs = runtime.servingGraph().appDialogRepository
        val previous = assertIs<AppDialog.RestoreSuccess>(previousDialogs.currentDialog.first())
        val delayedTap = AppDialogUserChoice(previous, AppDialogUserAction.Acknowledge)
        val result = runtime.replace(previousId, sandbox.snapshot("C"), sandbox.context)
        val owner = assertIs<IosReplacementResult.Serving>(result).owner
        val id = checkNotNull(runtime.currentId())
        val dialogs = runtime.servingGraph().appDialogRepository
        val success = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
        suspend fun choose(dialog: AppDialog, action: AppDialogUserAction) =
            runtime.react(id, AppDialogUserChoice(dialog, action)).join()

        assertEquals(owner, success.terminalOwner)
        assertTrue(previous.terminalOwner != owner)
        runtime.react(previousId, delayedTap).join()
        runtime.react(id, delayedTap).join()
        assertEquals(success, dialogs.currentDialog.first())
        choose(success, AppDialogUserAction.RequestUndo)
        val confirmation = assertIs<AppDialog.UndoRestoreConfirmation>(dialogs.currentDialog.first())
        assertEquals(success.terminalOwner, confirmation.undoRef.owner)
        choose(confirmation, AppDialogUserAction.Cancel)
        assertNull(dialogs.currentDialog.first())

        dialogs.publish(success)
        choose(success, AppDialogUserAction.RequestUndo)
        assertEquals(confirmation, dialogs.currentDialog.first())
        choose(confirmation, AppDialogUserAction.ConfirmUndo)
        val next = runtime.awaitGeneration()
        assertTrue(next.id > id)
        assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
        val restoredDialogs = runtime.servingGraph().appDialogRepository
        val undone = assertIs<AppDialog.UndoRestoreSuccess>(restoredDialogs.currentDialog.first())
        assertNotNull(undone.terminalOwner)
        val acknowledgement = AppDialogUserChoice(undone, AppDialogUserAction.Acknowledge)
        runtime.react(next.id, acknowledgement).join()
        runtime.react(next.id, acknowledgement).join()
        assertNull(restoredDialogs.currentDialog.first())
    }

    private suspend fun IosRuntime.awaitGeneration(): AppUiPhase.Generation =
        appUiPhases.filterIsInstance<AppUiPhase.Generation>().first()

    private object StartupImages : ImageStorage {
        override suspend fun cleanupTempFiles() = Unit
        override suspend fun saveImage(sourceRef: ImageRef, exerciseUuid: String): ImageSaveResult =
            error("No media in this test")
        override suspend fun createTempCaptureRef(): ImageRef = error("No media in this test")
        override suspend fun deleteImage(path: String): Boolean = error("No media in this test")
        override suspend fun lastModified(path: String): Long = error("No media in this test")
    }
}
