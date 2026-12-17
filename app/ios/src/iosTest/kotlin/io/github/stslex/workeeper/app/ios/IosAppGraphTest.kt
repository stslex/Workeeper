// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.stslex.workeeper.app.ios

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.stslex.workeeper.App
import io.github.stslex.workeeper.app.common.di.AppUiPhase
import io.github.stslex.workeeper.core.core.coroutine.scope.AppScopeLifetime
import io.github.stslex.workeeper.core.core.images.ImageRef
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.core.images.model.ImageSaveResult
import io.github.stslex.workeeper.core.data.dataStore.core.IosDataStorePathResolver
import io.github.stslex.workeeper.core.data.database.exercise.ExerciseEntity
import io.github.stslex.workeeper.core.data.database.exercise.ExerciseTypeEntity
import io.github.stslex.workeeper.core.data.database.session.PerformedExerciseEntity
import io.github.stslex.workeeper.core.data.database.session.SessionEntity
import io.github.stslex.workeeper.core.data.database.session.SessionStateEntity
import io.github.stslex.workeeper.core.data.database.session.model.SetEntity
import io.github.stslex.workeeper.core.data.database.session.model.SetTypeEntity
import io.github.stslex.workeeper.core.data.database.training.TrainingEntity
import io.github.stslex.workeeper.core.data.database.training.TrainingExerciseEntity
import io.github.stslex.workeeper.core.ui.navigation.Screen
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.ImageDisplay
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.Action
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSThread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class IosAppGraphTest {
    @Test
    fun qualifiedDispatchersReachProductionConsumers() {
        val fixture = IosGraphFixture()
        val lifetime = AppScopeLifetime()
        try {
            val graph = fixture.graph(lifetime = lifetime)
            assertSame(lifetime, graph.appScopeLifetime)
            assertTrue(lifetime.isActive)
            assertSame(Dispatchers.Default, graph.storeDispatchers.defaultDispatcher)
            assertSame(Dispatchers.Main.immediate, graph.storeDispatchers.mainImmediateDispatcher)
            assertSame(Dispatchers.Main, graph.mainDispatcher)
            assertSame(Dispatchers.Main.immediate, graph.mainImmediateDispatcher)
            assertSame(Dispatchers.Default, graph.defaultDispatcher)
            assertSame(Dispatchers.IO, graph.ioDispatcher)
            assertSame(graph.defaultDispatcher, graph.storeDispatchers.defaultDispatcher)
            assertSame(graph.mainImmediateDispatcher, graph.storeDispatchers.mainImmediateDispatcher)
            val settings = graph.settingsGraphFactory.createSettingsGraph()
            assertSame(graph.defaultDispatcher, settings.defaultDispatcher)
            assertSame(graph.ioDispatcher, settings.ioDispatcher)
            val exercise = graph.exerciseGraphFactory.createExerciseGraph(Screen.Exercise(null))
            assertSame(graph.defaultDispatcher, exercise.defaultDispatcher)
            assertSame(graph.mainImmediateDispatcher, exercise.mainImmediateDispatcher)
            assertSame(fixture.database, graph.appDatabase)
        } finally {
            runBlocking { fixture.close() }
        }
    }

    @Test
    fun allThirteenFactoriesConstructRealStores() = runComposeUiTest {
        val fixture = IosGraphFixture()
        val graph = fixture.graph()
        val owner = GraphTestOwner()
        val session = Uuid.random().toString()
        val stores = linkedMapOf(
            "home" to graph.homeGraphFactory.createHomeGraph().homeStore,
            "all-trainings" to graph.allTrainingsGraphFactory.createAllTrainingsGraph().allTrainingsStore,
            "all-exercises" to graph.allExercisesGraphFactory.createAllExercisesGraph().allExercisesStore,
            "settings" to graph.settingsGraphFactory.createSettingsGraph().settingsStore,
            "archive" to graph.archiveGraphFactory.createArchiveGraph().archiveStore,
            "image-viewer" to graph.imageViewerGraphFactory.createImageViewerGraph(
                Screen.ExerciseImage("file:///unused-graph-test.jpg"),
            ).imageViewerStore,
            "plan-editor" to graph.planEditorGraphFactory.createPlanEditorGraph(
                Screen.PlanEditor.Existing(null, Uuid.random().toString(), null),
            ).planEditorStore,
            "past-session" to graph.pastSessionGraphFactory.createPastSessionGraph(
                Screen.PastSession(session),
            ).pastSessionStore,
            "exercise-chart" to graph.exerciseChartGraphFactory.createExerciseChartGraph(
                Screen.ExerciseChart(null),
            ).exerciseChartStore,
            "single-training" to graph.singleTrainingGraphFactory.createSingleTrainingGraph(
                Screen.Training(null),
            ).singleTrainingStore,
            "exercise" to graph.exerciseGraphFactory.createExerciseGraph(Screen.Exercise(null)).exerciseStore,
            "live-workout" to graph.liveWorkoutGraphFactory.createLiveWorkoutGraph(
                Screen.LiveWorkout(null, null),
            ).liveWorkoutStore,
            "app-dialogs" to graph.appDialogGraphFactory.createAppDialogGraph().appDialogStore,
        )
        try {
            assertEquals(13, stores.size)
            assertEquals(13, stores.values.toSet().size)
            assertTrue(stores.values.all { it.name.isNotBlank() })
            println("Constructed real feature Stores: ${stores.keys.joinToString()}")
        } finally {
            runOnIdle {
                stores.values.forEach { it.dispose() }
                owner.clear()
            }
            fixture.close()
        }
    }

    @Test
    fun navigatorIsSharedAndRestartReachesHost() {
        val fixture = IosGraphFixture()
        try {
            val graph = fixture.graph()
            assertSame(graph.navigatorEventBus, graph.navigator)
            assertEquals(0, fixture.restartHost.requests)
            graph.navigator.restartApp()
            assertEquals(1, fixture.restartHost.requests)
        } finally {
            runBlocking { fixture.close() }
        }
    }

    @Test
    fun unadmittedRootSkipsGraphResolution() = withOwnedGraphScene { fixture, owner ->
        val graph = fixture.graph()
        val generations = GraphTestGenerations(owner)
        val visible = mutableStateOf(true)
        val revision = mutableStateOf(0)
        var resolves = 0
        generations.appUiPhases.value = AppUiPhase.Transitioning
        setContent {
            val current = revision.value
            if (visible.value) App(
                generations,
                {
                    resolves++
                    graph
                },
                { check(current >= 0) },
            )
        }
        onNodeWithTag("AppTransitioning").assertIsDisplayed()
        assertEquals(0, resolves)
        assertTrue(generations.gate.awaitRetired(1, timeoutMillis = 1_000))
        runOnIdle {
            generations.appUiPhases.value = AppUiPhase.Generation(1, owner)
        }
        waitForIdle()
        assertEquals(0, resolves)
        onNodeWithTag("HomeGraph").assertDoesNotExist()
        runOnIdle {
            generations.appUiPhases.value = AppUiPhase.Generation(2, owner)
        }
        waitForIdle()
        onNodeWithTag("HomeGraph").assertIsDisplayed()
        repeat(3) {
            runOnIdle { revision.value++ }
            waitForIdle()
        }
        assertEquals(1, resolves)
        assertEquals(1, generations.admitted.size)
        runOnIdle { visible.value = false }
        waitForIdle()
        assertSame(generations.admitted.single(), generations.released.single())
    }

    @Test
    fun abortedRootJoinsMainCleanupBeforeReopeningOwnedDatabase() {
        val abort = AssertionError("Controlled abort after Home admission")
        val row = training("Owned before abort", archived = false)
        lateinit var cleanupRead: CompletableDeferred<Result<TrainingEntity?>>
        lateinit var generations: GraphTestGenerations
        lateinit var lifetime: AppScopeLifetime
        val failure = assertFailsWith<AssertionError> {
            withOwnedGraphScene { fixture, owner ->
                val graph = fixture.graph()
                generations = GraphTestGenerations(owner)
                lifetime = graph.appScopeLifetime
                setContent { App(generations, { graph }, {}) }
                onNodeWithTag("HomeGraph").assertIsDisplayed()
                withContext(Dispatchers.IO) { fixture.database.trainingDao.insert(row) }
                val refusal = assertFailsWith<AssertionError> { IosGraphFixture() }
                assertEquals("Refuse a pre-existing default database directory", refusal.message)
                cleanupRead = fixture.readOnGenerationCleanup(lifetime, row)
                throw abort
            }
        }
        assertSame(abort, failure)
        assertTrue(failure.suppressedExceptions.isEmpty(), failure.suppressedExceptions.toString())
        assertSame(generations.admitted.single(), generations.released.single())
        assertTrue(lifetime.job.isCompleted)
        assertTrue(cleanupRead.isCompleted)
        assertEquals(row, runBlocking { cleanupRead.await().getOrThrow() })
        withOwnedGraphScene { successor, _ ->
            assertNull(withContext(Dispatchers.IO) { successor.database.trainingDao.getById(row.uuid) })
        }
    }

    @Test
    @OptIn(InternalComposeUiApi::class)
    fun admittedRootShowsTrainingFromOwnedDatabase() = withOwnedGraphScene { fixture, owner ->
        val graph = fixture.graph()
        val generations = GraphTestGenerations(owner)
        val active = training("Active ${Uuid.random()}", archived = false)
        val archived = training("Archived ${Uuid.random()}", archived = true)
        withContext(Dispatchers.IO) {
            fixture.database.trainingDao.insert(active)
            fixture.database.trainingDao.insert(archived)
            assertEquals(active, fixture.database.trainingDao.getById(active.uuid))
            assertEquals(archived, fixture.database.trainingDao.getById(archived.uuid))
        }
        setContent {
            CompositionLocalProvider(LocalSystemTheme provides SystemTheme.Light) {
                App(generations, { graph }, {})
            }
        }
        onNodeWithTag("HomeGraph").assertIsDisplayed()
        runOnIdle { graph.navigator.navTo(Screen.BottomBar.AllTrainings) }
        waitUntil(timeoutMillis = 15_000) {
            onAllNodesWithText(active.name, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        onNodeWithText(active.name, useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText(archived.name, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun settingsPersistTheChoiceAndForwardBothExternalLinks() = withOwnedGraphScene { fixture, owner ->
        val links = mutableListOf<String>()
        val graph = mount(fixture, owner, links)
        val original = graph.commonDataStore.homeStartCardMode.first()
        try {
            graph.commonDataStore.setHomeStartCardMode("WEEK")
            runOnIdle { graph.navigator.navTo(Screen.Settings) }
            awaitTag("SettingsStartCardModeRow")
            onNodeWithText("GPLv3 license").performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) { links.size == 1 }
            onNodeWithText("Privacy Policy").performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) { links.size == 2 }
            assertEquals(
                listOf(
                    "https://github.com/stslex/Workeeper/blob/master/LICENSE",
                    "https://stslex.github.io/Workeeper/",
                ),
                links,
            )
            onNodeWithTag("SettingsStartCardModeRow").performScrollTo().performClick()
            awaitTag("StartCardModeCheck_WEEK")
            onNodeWithTag("StartCardModeRow_LAGGING_GROUPS").performClick()
            graph.commonDataStore.homeStartCardMode.first { it == "LAGGING_GROUPS" }
            waitForIdle()
            onNodeWithTag("SettingsBackButton").performClick()
            awaitTag("HomeGraph")
            runOnIdle { graph.navigator.navTo(Screen.Settings) }
            awaitTag("SettingsStartCardModeRow")
            onNodeWithTag("SettingsStartCardModeRow").performScrollTo().performClick()
            awaitTag("StartCardModeCheck_LAGGING_GROUPS")
            onNodeWithTag("StartCardModeCheck_WEEK", useUnmergedTree = true).assertDoesNotExist()
        } finally {
            graph.commonDataStore.setHomeStartCardMode(original)
        }
    }

    @Test
    fun missingWorkoutReportsFailureAndReturnsHome() = withOwnedGraphScene { fixture, owner ->
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.LiveWorkout(Uuid.random().toString(), null)) }
        awaitText("Could not open the workout")
        onNodeWithText("Could not open the workout").assertIsDisplayed()
        awaitTag("HomeGraph")
        onNodeWithTag("LiveWorkoutScreen").assertDoesNotExist()
    }

    @Test
    fun archiveActionsOnlyChangeTheSelectedTraining() = withOwnedGraphScene { fixture, owner ->
        val target = training("Deadlift day", archived = true)
        val other = training("Leg day", archived = true)
        val dao = fixture.database.trainingDao
        dao.insert(target)
        dao.insert(other)
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Archive) }
        awaitText("Trainings (2)")
        onNodeWithText("Trainings (2)").performClick()
        val restore = "ArchivedItemRestore_${target.uuid}"
        val menu = "ArchivedItemMenu_${target.uuid}"
        awaitTag(restore)
        onNodeWithTag(restore).performClick()
        awaitText("UNDO")
        awaitText("Trainings (1)")
        assertEquals(false, dao.getById(target.uuid)?.archived)
        assertEquals(listOf(target.uuid), dao.observeRecentTemplates(limit = 10).first().map { it.uuid })
        assertEquals(other, dao.getById(other.uuid))
        onNodeWithText("UNDO").performClick()
        awaitText("Trainings (2)")
        awaitTag(menu)
        assertEquals(true, dao.getById(target.uuid)?.archived)
        assertEquals(other, dao.getById(other.uuid))
        assertTrue(dao.observeRecentTemplates(limit = 10).first().isEmpty())
        for (decision in listOf("Cancel", "Delete")) {
            onNodeWithTag(menu).performClick()
            onNodeWithText("Delete permanently").performClick()
            awaitText("Delete ‘Deadlift day’ permanently?")
            onNodeWithText(decision).performClick()
            waitForIdle()
            if (decision == "Cancel") {
                onNodeWithTag(menu).assertIsDisplayed()
                assertEquals(true, dao.getById(target.uuid)?.archived)
            }
        }
        awaitText("Trainings (1)")
        awaitText("Deadlift day permanently deleted")
        onNodeWithTag(menu).assertDoesNotExist()
        assertNull(dao.getById(target.uuid))
        assertEquals(other, dao.getById(other.uuid))
    }

    @Test
    fun linkedExerciseExplainsArchiveBlockAndStaysActive() = withOwnedGraphScene { fixture, owner ->
        val row = exercise("Bench")
        val plan = training("Push day", archived = false)
        val db = fixture.database
        db.exerciseDao.insert(row)
        db.trainingDao.insert(plan)
        db.trainingExerciseDao.insert(TrainingExerciseEntity(plan.uuid, row.uuid, 0))
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Exercise(row.uuid.toString())) }
        awaitTag("ExerciseTrackNowButton")
        onNodeWithContentDescription("More actions").performClick()
        onNodeWithTag("ExerciseDetailMenu_Archive").performClick()
        awaitText("Cannot archive")
        onNodeWithText("used in Push day", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(listOf(row), db.exerciseDao.getAllActive())
    }

    @Test
    fun undoAfterConfirmKeepsTheExercisePastTheWindow() = withOwnedGraphScene { fixture, owner ->
        val row = exercise("Curl")
        val dao = fixture.database.exerciseDao
        dao.insert(row)
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Exercise(row.uuid.toString())) }
        awaitTag("ExerciseTrackNowButton")
        onNodeWithContentDescription("More actions").performClick()
        awaitTag("ExerciseDetailMenu_PermanentDelete")
        onNodeWithTag("ExerciseDetailMenu_PermanentDelete").performClick()
        awaitText("Delete")
        onNodeWithText("Delete").performClick()
        awaitTag("HomeGraph")
        awaitText("Exercise deleted")
        awaitText("UNDO")
        onNodeWithText("UNDO").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        waitUntil(timeoutMillis = 3_000) {
            onAllNodesWithText("Exercise deleted").fetchSemanticsNodes().isEmpty()
        }
        mainClock.advanceTimeBy(15_000)
        waitForIdle()
        onNodeWithText("UNDO").assertDoesNotExist()
        assertEquals(row, dao.getById(row.uuid))
    }

    @Test
    fun finishedSessionHidesExerciseDeletion() = withOwnedGraphScene { fixture, owner ->
        val row = exercise("Bench")
        val plan = training("Upper", archived = false)
        val db = fixture.database
        db.exerciseDao.insert(row)
        db.trainingDao.insert(plan)
        val session = SessionEntity(
            trainingUuid = plan.uuid,
            state = SessionStateEntity.FINISHED,
            startedAt = plan.createdAt,
            finishedAt = plan.createdAt + 60_000,
        )
        db.sessionDao.insert(session)
        db.performedExerciseDao.insert(
            PerformedExerciseEntity(sessionUuid = session.uuid, exerciseUuid = row.uuid, position = 0, skipped = false),
        )
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Exercise(row.uuid.toString())) }
        awaitTag("ExerciseTrackNowButton")
        onNodeWithContentDescription("More actions").performClick()
        onNodeWithTag("ExerciseDetailMenu_Archive").assertIsDisplayed()
        onNodeWithTag("ExerciseDetailMenu_PermanentDelete").assertDoesNotExist()
    }

    @Test
    fun startingAnIdleTemplateOpensItsOwnSession() = withOwnedGraphScene { fixture, owner ->
        val plan = training("Upper", archived = false)
        val row = exercise("Bench")
        val db = fixture.database
        db.trainingDao.insert(plan)
        db.exerciseDao.insert(row)
        db.trainingExerciseDao.insert(TrainingExerciseEntity(plan.uuid, row.uuid, 0))
        assertNull(db.sessionDao.getActive())
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Training(plan.uuid.toString())) }
        awaitTag("TrainingStartSessionButton")
        onNodeWithTag("TrainingStartSessionButton").performClick()
        awaitTag("LiveWorkoutFinishButton")
        awaitText("Bench")
        assertEquals(plan.uuid, db.sessionDao.getActive()?.trainingUuid)
    }

    @Test
    fun logNowNamesAndSeedsTheNewWorkout() = checkLogNow("Row", "Row")

    @Test
    fun logNowUsesTheLocalizedDefaultForBlankNames() = checkLogNow("  ", "Track now")

    private fun checkLogNow(name: String, expected: String) = withOwnedGraphScene { fixture, owner ->
        val row = exercise(name)
        val db = fixture.database
        db.exerciseDao.insert(row)
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Exercise(row.uuid.toString())) }
        awaitTag("ExerciseTrackNowButton")
        onNodeWithTag("ExerciseTrackNowButton").performClick()
        awaitTag("LiveWorkoutFinishButton")
        val session = checkNotNull(db.sessionDao.getActive())
        assertEquals(expected, db.trainingDao.getById(session.trainingUuid)?.name)
        assertEquals(row.uuid, db.performedExerciseDao.getBySession(session.uuid).single().exerciseUuid)
    }

    @Test
    fun sameExerciseStillPromptsAndResumeKeepsRecordedWork() = withOwnedGraphScene { fixture, owner ->
        val row = exercise("Bench")
        val plan = training("Upper", archived = false)
        val db = fixture.database
        db.exerciseDao.insert(row)
        db.trainingDao.insert(plan)
        val session = SessionEntity(
            trainingUuid = plan.uuid,
            state = SessionStateEntity.IN_PROGRESS,
            startedAt = plan.createdAt,
            finishedAt = null,
        )
        db.sessionDao.insert(session)
        val performed = PerformedExerciseEntity(
            sessionUuid = session.uuid,
            exerciseUuid = row.uuid,
            position = 0,
            skipped = false,
        )
        db.performedExerciseDao.insert(performed)
        val recorded = SetEntity(
            performedExerciseUuid = performed.uuid,
            position = 0,
            reps = 8,
            weight = 95.0,
            type = SetTypeEntity.WORK,
        )
        db.setDao.insert(recorded)
        val graph = mount(fixture, owner)
        runOnIdle { graph.navigator.navTo(Screen.Exercise(row.uuid.toString())) }
        awaitTag("ExerciseTrackNowButton")
        onNodeWithTag("ExerciseTrackNowButton").performClick()
        awaitText("Active session in progress")
        onNodeWithText("Resume").performClick()
        awaitTag("LiveWorkoutFinishButton")
        awaitText("Bench")
        assertEquals(session.uuid, db.sessionDao.getActive()?.uuid)
        awaitText("1 of 1 exercises · 1 of 1 sets")
        assertEquals(listOf(recorded), db.setDao.getByPerformedExercise(performed.uuid))
    }

    @Test
    fun replacingAnImageSurvivesReopeningTheExercise() = withOwnedGraphScene { fixture, _ ->
        val original = "original.jpg"
        val replacement = "replacement.jpg"
        val row = exercise("Row").copy(imagePath = original)
        val dao = fixture.database.exerciseDao
        dao.insert(row)
        val picked = ImageRef("picker-result")
        val images = object : ImageStorage by UnusedImages {
            override suspend fun lastModified(path: String) = if (path == replacement) 2L else 1L

            override suspend fun saveImage(sourceRef: ImageRef, exerciseUuid: String): ImageSaveResult {
                assertEquals(picked, sourceRef)
                assertEquals(row.uuid.toString(), exerciseUuid)
                return ImageSaveResult.Success(replacement)
            }

            override suspend fun deleteImage(path: String): Boolean {
                assertEquals(original, path)
                assertEquals(replacement, dao.getById(row.uuid)?.imagePath)
                return true
            }
        }
        val factory = fixture.graph(images = images).exerciseGraphFactory
        val route = Screen.Exercise(row.uuid.toString())
        val first = factory.createExerciseGraph(route).exerciseStore
        val reopened = factory.createExerciseGraph(route).exerciseStore
        val visible = mutableStateOf(first)
        setContent {
            val owner = LocalLifecycleOwner.current
            val store = visible.value
            DisposableEffect(store) {
                store.init(owner)
                onDispose { store.dispose() }
            }
        }
        waitUntil(timeoutMillis = 15_000) {
            first.state.value.effectiveImageDisplay == ImageDisplay.FromPath(original, 1L)
        }
        runOnIdle { first.consume(Action.Click.OnEditClick) }
        runOnIdle { first.consume(Action.Common.ImagePicked(picked)) }
        waitUntil(timeoutMillis = 5_000) { first.state.value.effectiveImageDisplay == ImageDisplay.FromUri(picked) }
        runOnIdle { first.consume(Action.Click.OnSaveClick) }
        waitUntil(timeoutMillis = 15_000) { first.state.value.imagePath == replacement }
        assertEquals(replacement, dao.getById(row.uuid)?.imagePath)
        runOnIdle { visible.value = reopened }
        waitUntil(timeoutMillis = 15_000) { !reopened.state.value.isLoading }
        assertEquals(ImageDisplay.FromPath(replacement, 2L), reopened.state.value.effectiveImageDisplay)
    }

    @Test
    fun preferencesAndDialogsSurviveGraphRecreation() {
        val fixture = IosGraphFixture()
        try {
            val first = fixture.graph()
            val dialog = AppDialog.UndoRestoreSuccess()
            runBlocking {
                first.commonDataStore.setThemePreference("DARK")
                first.appDialogRepository.publish(dialog)
                assertEquals(dialog, first.appDialogRepository.currentDialog.first())
                first.appScopeLifetime.cancelAndJoin()
                val successor = fixture.graph()
                assertNotSame(first, successor)
                assertEquals("DARK", successor.commonDataStore.themePreference.first())
                assertEquals(dialog, successor.appDialogRepository.currentDialog.first())
                successor.appDialogRepository.dismiss(dialog)
                assertNull(successor.appDialogRepository.currentDialog.first())
            }
            listOf("common_prefs", "app_dialogs_prefs").forEach { name ->
                val path = IosDataStorePathResolver().resolve(name).toString()
                assertEquals("${NSHomeDirectory()}/Documents/datastore/$name.preferences_pb", path)
                assertTrue(NSFileManager.defaultManager.fileExistsAtPath(path), path)
            }
        } finally {
            runBlocking { fixture.close() }
        }
    }

    @Test
    fun generationLifetimesAreIndependent() = runComposeUiTest {
        val fixture = IosGraphFixture()
        val first = fixture.graph()
        val successor = fixture.graph()
        val owner = GraphTestOwner()
        val generations = GraphTestGenerations(owner)
        val visible = mutableStateOf(true)
        val active = training("Successor ${Uuid.random()}", archived = false)
        withContext(Dispatchers.IO) { fixture.database.trainingDao.insert(active) }
        val started = CompletableDeferred<Unit>()
        val completed = CompletableDeferred<Unit>()
        val child = first.appScopeLifetime.childScope(Dispatchers.Default).launch {
            try {
                started.complete(Unit)
                awaitCancellation()
            } finally {
                completed.complete(Unit)
            }
        }
        setContent { if (visible.value) App(generations, { successor }, {}) }
        try {
            onNodeWithTag("HomeGraph").assertIsDisplayed()
            started.await()
            first.appScopeLifetime.cancelAndJoin()
            completed.await()
            val borrowedRead = withContext(Dispatchers.IO) {
                runCatching { fixture.database.trainingDao.getById(active.uuid) }
            }
            assertTrue(borrowedRead.isSuccess, "Ending one graph must leave the borrowed database open")
            assertEquals(active, borrowedRead.getOrNull())
            assertTrue(child.isCompleted)
            assertFalse(first.appScopeLifetime.isActive)
            assertTrue(successor.appScopeLifetime.isActive)
            assertNotSame(first.navigator, successor.navigator)
            runOnIdle { successor.navigator.navTo(Screen.BottomBar.AllTrainings) }
            waitUntil(timeoutMillis = 15_000) {
                onAllNodesWithText(active.name, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            onNodeWithText(active.name, useUnmergedTree = true).assertIsDisplayed()
            assertSame(fixture.database, successor.appDatabase)
        } finally {
            runOnIdle { visible.value = false }
            waitForIdle()
            runOnIdle { owner.clear() }
            fixture.close()
        }
    }

    @Test
    fun mountedRootHoldsAdmissionUntilDisposal() = runComposeUiTest {
        val owner = GraphTestOwner()
        val fixture = IosGraphFixture()
        val generations: GraphTestGenerations
        val remainingGrants: Int
        try {
            val graph = fixture.graph()
            generations = GraphTestGenerations(owner)
            val visible = mutableStateOf(true)
            var resolves = 0
            try {
                setContent {
                    if (visible.value) App(
                        generations,
                        {
                            resolves++
                            graph
                        },
                        {},
                    )
                }
                onNodeWithTag("HomeGraph").assertIsDisplayed()
                assertEquals(1, resolves)
                assertEquals(1, generations.gate.admittedCount(1), "mounted root must hold its issuing gate's grant")
                assertFalse(generations.gate.awaitRetired(1, timeoutMillis = 50))
                assertEquals(1, generations.gate.admittedCount(1))

                runOnIdle { generations.appUiPhases.value = AppUiPhase.Transitioning }
                onNodeWithTag("AppTransitioning").assertIsDisplayed()
                waitForIdle()
                assertEquals(0, generations.gate.admittedCount(1))
                assertSame(generations.admitted.single(), generations.released.single())
                assertTrue(generations.gate.awaitRetired(1, timeoutMillis = 1_000))

                runOnIdle { generations.appUiPhases.value = AppUiPhase.Generation(1, owner) }
                waitForIdle()
                onNodeWithTag("HomeGraph").assertDoesNotExist()
                assertEquals(1, resolves, "a retired publication must resolve no graph dependencies")
                assertEquals(1, generations.admitted.size)
                assertEquals(0, generations.gate.admittedCount(1))

                runOnIdle { generations.appUiPhases.value = AppUiPhase.Transitioning }
                waitForIdle()
                runOnIdle {
                    generations.gate.reopen(1)
                    generations.appUiPhases.value = AppUiPhase.Generation(1, owner)
                }
                onNodeWithTag("HomeGraph").assertIsDisplayed()
                assertEquals(2, resolves, "same-ID reopening must resolve the graph exactly once more")
                assertEquals(1, generations.gate.admittedCount(1))
            } finally {
                runOnIdle { visible.value = false }
                waitForIdle()
                remainingGrants = generations.gate.admittedCount(1)
            }
        } finally {
            try {
                runOnUiThread { owner.clear() }
            } finally {
                withContext(NonCancellable) { fixture.close() }
            }
        }
        assertEquals(0, remainingGrants)
        assertEquals(2, generations.admitted.size)
        assertEquals(generations.admitted, generations.released)
    }
}

private fun withOwnedGraphScene(block: suspend ComposeUiTest.(IosGraphFixture, GraphTestOwner) -> Unit) {
    var owned: IosGraphFixture? = null
    val owner = GraphTestOwner()
    // Scene disposal releases UI admission before the owner is cleared and its Main-bound cleanup joins.
    val cleanup = AutoCloseable {
        onMain {
            try {
                owner.clear()
            } finally {
                owned?.close()
            }
        }
    }
    cleanup.use {
        runComposeUiTest {
            val fixture = IosGraphFixture()
            owned = fixture
            block(fixture, owner)
        }
    }
}

private suspend fun IosGraphFixture.readOnGenerationCleanup(
    lifetime: AppScopeLifetime,
    row: TrainingEntity,
): CompletableDeferred<Result<TrainingEntity?>> {
    val entered = CompletableDeferred<Unit>()
    val read = CompletableDeferred<Result<TrainingEntity?>>()
    lifetime.childScope(Dispatchers.Default).launch {
        try {
            entered.complete(Unit)
            awaitCancellation()
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                val result = runCatching {
                    check(NSThread.isMainThread)
                    withContext(Dispatchers.IO) { database.trainingDao.getById(row.uuid) }
                }
                read.complete(result)
            }
        }
    }
    entered.await()
    return read
}

@OptIn(InternalComposeUiApi::class)
private fun ComposeUiTest.mount(
    fixture: IosGraphFixture,
    owner: GraphTestOwner,
    links: MutableList<String> = mutableListOf(),
): IosAppGraph {
    val graph = fixture.graph()
    val generations = GraphTestGenerations(owner)
    val handler = object : UriHandler {
        override fun openUri(uri: String) {
            links += uri
        }
    }
    setContent {
        CompositionLocalProvider(LocalSystemTheme provides SystemTheme.Light, LocalUriHandler provides handler) {
            App(generations, { graph }, {})
        }
    }
    onNodeWithTag("HomeGraph").assertIsDisplayed()
    return graph
}

private suspend fun ComposeUiTest.awaitTag(tag: String) {
    waitUntil(timeoutMillis = 15_000) {
        onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size == 1
    }
}

private suspend fun ComposeUiTest.awaitText(text: String) {
    waitUntil(timeoutMillis = 15_000) {
        onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size == 1
    }
}

private fun exercise(name: String) = ExerciseEntity(
    name = name,
    type = ExerciseTypeEntity.WEIGHTED,
    description = null,
    imagePath = null,
    archived = false,
    createdAt = 1_793_664_000_000,
    archivedAt = null,
    lastAdhocSets = null,
)

private fun training(name: String, archived: Boolean) = TrainingEntity(
    name = name,
    description = null,
    isAdhoc = false,
    archived = archived,
    createdAt = 1_793_664_000_000,
    archivedAt = if (archived) 1_793_664_000_001 else null,
)
