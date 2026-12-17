// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.feature.past_session.mvi.handler

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.stslex.workeeper.core.core.logger.Logger
import io.github.stslex.workeeper.core.ui.plan_editor.model.SetTypeUiModel
import io.github.stslex.workeeper.feature.past_session.di.PastSessionHandlerStore
import io.github.stslex.workeeper.feature.past_session.domain.PastSessionInteractor
import io.github.stslex.workeeper.feature.past_session.domain.model.SetDomain
import io.github.stslex.workeeper.feature.past_session.domain.model.SetTypeDomain
import io.github.stslex.workeeper.feature.past_session.mvi.model.PastExerciseUiModel
import io.github.stslex.workeeper.feature.past_session.mvi.model.PastSessionUiModel
import io.github.stslex.workeeper.feature.past_session.mvi.model.PastSetUiModel
import io.github.stslex.workeeper.feature.past_session.mvi.store.BottomSheetState
import io.github.stslex.workeeper.feature.past_session.mvi.store.DialogState
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.Action
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.Event
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.State
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class ClickHandlerTest {

    private val interactor = RecordingPastSessionInteractor()

    @Test
    fun `OnDeleteClick opens the confirmation and closes the sheet it came from`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(
            loadedState().copy(bottomSheetState = BottomSheetState.SessionMenu),
            this,
            dispatcher,
        )
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnDeleteClick)

        assertEquals(DialogState.DeleteConfirm, store.state.value.dialogState)
        assertEquals(BottomSheetState.Hidden, store.state.value.bottomSheetState)
        assertEquals(
            listOf<Event>(Event.HapticClick(HapticFeedbackType.ContextClick)),
            store.events,
        )
    }

    @Test
    fun `OnSessionMenuClick opens the overflow sheet with a haptic`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(loadedState(), this, dispatcher)
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnSessionMenuClick)

        assertEquals(BottomSheetState.SessionMenu, store.state.value.bottomSheetState)
        assertEquals(
            listOf<Event>(Event.HapticClick(HapticFeedbackType.ContextClick)),
            store.events,
        )
    }

    @Test
    fun `OnSheetDismiss hides the sheet`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(
            loadedState().copy(bottomSheetState = BottomSheetState.SessionMenu),
            this,
            dispatcher,
        )
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnSheetDismiss)

        assertEquals(BottomSheetState.Hidden, store.state.value.bottomSheetState)
    }

    @Test
    fun `OnPrTagClick opens the explainer and OnPrExplainerDismiss hides it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(loadedState(), this, dispatcher)
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnPrTagClick)
        assertEquals(DialogState.PrExplainer, store.state.value.dialogState)

        handler.invoke(Action.Click.OnPrExplainerDismiss)
        assertEquals(DialogState.Hidden, store.state.value.dialogState)
    }

    @Test
    fun `OnDeleteClick while the explainer is shown replaces the dialog`() = runTest {
        // The sealed shape's guarantee (mvi-dialog-state): opening from a non-Hidden state
        // replaces the previous dialog rather than stacking on it.
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(
            loadedState(dialogState = DialogState.PrExplainer),
            this,
            dispatcher,
        )
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnDeleteClick)

        assertEquals(DialogState.DeleteConfirm, store.state.value.dialogState)
    }

    @Test
    fun `OnDeleteConfirm deletes the session closes dialog and navigates back with snackbar`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val store = TestStore(
                loadedState(dialogState = DialogState.DeleteConfirm),
                this,
                dispatcher,
            )
            val handler = ClickHandler(interactor = interactor, store = store)

            handler.invoke(Action.Click.OnDeleteConfirm)
            advanceUntilIdle()

            assertEquals(1, interactor.deletedSessions.count { it == SESSION_UUID })
            assertEquals(DialogState.Hidden, store.state.value.dialogState)
            assertEquals(
                listOf(
                    Event.HapticClick(HapticFeedbackType.Confirm),
                    Event.DeletedSnackbar,
                ),
                store.events,
            )
            assertEquals(listOf<Action>(Action.Navigation.Back), store.consumedActions)
        }

    @Test
    fun reorderUpdatesPositionsAndPersistsTheSameOrder() = runTest {
        val initial = loadedState()
        val detail = (initial.phase as State.Phase.Loaded).detail
        val exercise = detail.exercises.single()
        val first = exercise.sets.single().copy(position = 0)
        val second = first.copy(setUuid = "second", position = 1, repsInput = "12")
        val exercises = persistentListOf(exercise.copy(sets = persistentListOf(first, second)))
        val store = TestStore(
            initial.copy(phase = State.Phase.Loaded(detail.copy(exercises = exercises))),
            this,
            StandardTestDispatcher(testScheduler),
        )

        ClickHandler(interactor, store).invoke(Action.Click.OnSetReorder(PERFORMED_EXERCISE_UUID, 1, 0))
        advanceUntilIdle()

        val updated = (store.state.value.phase as State.Phase.Loaded).detail.exercises.single()
        assertEquals(listOf(second.copy(position = 0), first.copy(position = 1)), updated.sets.toList())
        assertEquals(listOf(PERFORMED_EXERCISE_UUID to listOf("second", SET_UUID)), interactor.reorders)
    }

    @Test
    fun dismissingDeletionKeepsTheLoadedSession() = runTest {
        val initial = loadedState()
        val store = TestStore(initial, this, StandardTestDispatcher(testScheduler))
        val handler = ClickHandler(interactor, store)
        handler.invoke(Action.Click.OnDeleteClick)
        assertEquals(DialogState.DeleteConfirm, store.state.value.dialogState)
        handler.invoke(Action.Click.OnDeleteDismiss)
        advanceUntilIdle()
        assertEquals(initial, store.state.value)
        assertTrue(interactor.deletedSessions.isEmpty())
        assertTrue(store.consumedActions.isEmpty())
    }

    @Test
    fun `OnRetryLoad consumes Init`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(loadedState(), this, dispatcher)
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnRetryLoad)

        assertEquals(listOf<Action>(Action.Common.Init), store.consumedActions)
    }

    @Test
    fun `OnSetTypeChange updates the row and persists the changed type`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(loadedState(), this, dispatcher)
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(
            Action.Click.OnSetTypeChange(
                setUuid = SET_UUID,
                type = SetTypeUiModel.FAILURE,
            ),
        )
        advanceUntilIdle()

        val updatedSet = currentSet(store)
        assertEquals(SetTypeUiModel.FAILURE, updatedSet.type)
        assertEquals(
            1,
            interactor.updatedSets.count { (performedExerciseUuid, set) ->
                performedExerciseUuid == PERFORMED_EXERCISE_UUID &&
                    set.uuid == SET_UUID &&
                    set.reps == 8 &&
                    set.weight == 100.0 &&
                    set.type == SetTypeDomain.FAILURE &&
                    set.position == SET_POSITION
            },
        )
    }

    // --- the amended §7 disclosure model: a header tap is a pure toggle -----------------

    @Test
    fun `OnExerciseHeaderClick expands exactly the tapped card and touches nothing else`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val store = TestStore(
                twoExerciseState(expanded = persistentSetOf(PERFORMED_EXERCISE_UUID)),
                this,
                dispatcher,
            )
            val handler = ClickHandler(interactor = interactor, store = store)
            val phaseBefore = store.state.value.phase

            handler.invoke(Action.Click.OnExerciseHeaderClick(SECOND_EXERCISE_UUID))

            assertEquals(
                setOf(PERFORMED_EXERCISE_UUID, SECOND_EXERCISE_UUID),
                store.state.value.expandedExerciseUuids,
            )
            assertEquals(phaseBefore, store.state.value.phase)
            assertTrue(store.events.isEmpty())
            assertTrue(store.consumedActions.isEmpty())
        }

    @Test
    fun `OnExerciseHeaderClick collapses the tapped card and only that card`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(
            twoExerciseState(
                expanded = persistentSetOf(PERFORMED_EXERCISE_UUID, SECOND_EXERCISE_UUID),
            ),
            this,
            dispatcher,
        )
        val handler = ClickHandler(interactor = interactor, store = store)

        handler.invoke(Action.Click.OnExerciseHeaderClick(PERFORMED_EXERCISE_UUID))

        assertEquals(setOf(SECOND_EXERCISE_UUID), store.state.value.expandedExerciseUuids)
        assertTrue(store.events.isEmpty())
        assertTrue(store.consumedActions.isEmpty())
    }

    @Test
    fun `OnExerciseHeaderClick with an unknown uuid changes nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(
            twoExerciseState(expanded = persistentSetOf(PERFORMED_EXERCISE_UUID)),
            this,
            dispatcher,
        )
        val handler = ClickHandler(interactor = interactor, store = store)
        val before = store.state.value

        handler.invoke(Action.Click.OnExerciseHeaderClick("performed-unknown"))

        assertEquals(before, store.state.value)
    }

    private fun currentSet(store: TestStore): PastSetUiModel =
        ((store.state.value.phase as State.Phase.Loaded).detail.exercises.single().sets.single())

    private fun loadedState(dialogState: DialogState = DialogState.Hidden): State =
        State.create(sessionUuid = SESSION_UUID)
            .copy(
                phase = State.Phase.Loaded(
                    detail = PastSessionUiModel(
                        trainingName = "Push Day",
                        isAdhoc = false,
                        finishedAtAbsoluteLabel = "Apr 28",
                        durationLabel = "01:00",
                        totalsLabel = "1 exercise · 1 set",
                        exercises = persistentListOf(
                            PastExerciseUiModel(
                                performedExerciseUuid = PERFORMED_EXERCISE_UUID,
                                exerciseName = "Bench",
                                position = 0,
                                skipped = false,
                                isWeighted = true,
                                setSummary = "100×8",
                                sets = persistentListOf(
                                    PastSetUiModel(
                                        setUuid = SET_UUID,
                                        performedExerciseUuid = PERFORMED_EXERCISE_UUID,
                                        position = SET_POSITION,
                                        type = SetTypeUiModel.WORK,
                                        weightInput = "100",
                                        repsInput = "8",
                                        weightError = false,
                                        repsError = false,
                                        isPersonalRecord = false,
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
                dialogState = dialogState,
            )

    /** Two cards, [expanded] preset — the multi-open fixture the §7 purity tests need. */
    private fun twoExerciseState(expanded: ImmutableSet<String>): State {
        val base = loadedState()
        val loaded = base.phase as State.Phase.Loaded
        val second = loaded.detail.exercises.single().copy(
            performedExerciseUuid = SECOND_EXERCISE_UUID,
            exerciseName = "Row",
            position = 1,
            sets = persistentListOf(),
        )
        return base.copy(
            phase = State.Phase.Loaded(
                detail = loaded.detail.copy(
                    exercises = (loaded.detail.exercises + second).toImmutableList(),
                ),
            ),
            expandedExerciseUuids = expanded,
        )
    }

    private class TestStore(
        initialState: State,
        private val testScope: TestScope,
        private val dispatcher: TestDispatcher,
    ) : PastSessionHandlerStore {

        private var action: Action? = null

        override val state = MutableStateFlow(initialState)
        override val lastAction: Action? get() = action
        override val logger: Logger
            get() = error("logger must not be read by ClickHandler")

        val events = mutableListOf<Event>()
        val consumedActions = mutableListOf<Action>()

        override fun sendEvent(event: Event) {
            events += event
        }

        override fun consume(action: Action) {
            this.action = action
            consumedActions += action
        }

        override suspend fun consumeOnMain(action: Action) {
            this.action = action
            consumedActions += action
        }

        override fun updateState(update: (State) -> State) {
            state.value = update(state.value)
        }

        override suspend fun updateStateImmediate(update: suspend (State) -> State) {
            state.value = update(state.value)
        }

        override suspend fun updateStateImmediate(state: State) {
            this.state.value = state
        }

        override fun <T> launch(
            onError: suspend (Throwable) -> Unit,
            onSuccess: suspend CoroutineScope.(T) -> Unit,
            workDispatcher: CoroutineDispatcher?,
            eachDispatcher: CoroutineDispatcher?,
            action: suspend CoroutineScope.() -> T,
        ): Job = testScope.launch(workDispatcher ?: dispatcher) {
            runCatching { action() }
                .onSuccess {
                    withContext(eachDispatcher ?: dispatcher) { onSuccess(it) }
                }
                .onFailure {
                    withContext(eachDispatcher ?: dispatcher) { onError(it) }
                }
        }

        override fun <T> launchDefault(
            onError: suspend (Throwable) -> Unit,
            onSuccess: suspend CoroutineScope.(T) -> Unit,
            action: suspend CoroutineScope.() -> T,
        ): Job = testScope.launch(dispatcher) {
            runCatching { action() }
                .onSuccess { withContext(dispatcher) { onSuccess(it) } }
                .onFailure { withContext(dispatcher) { onError(it) } }
        }

        override fun <T> Flow<T>.launch(
            onError: suspend (cause: Throwable) -> Unit,
            workDispatcher: CoroutineDispatcher?,
            eachDispatcher: CoroutineDispatcher?,
            each: suspend (T) -> Unit,
        ): Job = this
            .catch { onError(it) }
            .onEach { withContext(eachDispatcher ?: dispatcher) { each(it) } }
            .flowOn(workDispatcher ?: dispatcher)
            .launchIn(testScope)
    }

    private class RecordingPastSessionInteractor : PastSessionInteractor {

        val deletedSessions = mutableListOf<String>()
        val reorders = mutableListOf<Pair<String, List<String>>>()
        val updatedSets = mutableListOf<Pair<String, SetDomain>>()

        override fun observeDetailWithPrs(sessionUuid: String): Nothing =
            error("observeDetailWithPrs must not be used by ClickHandler")

        override suspend fun updateSet(performedExerciseUuid: String, set: SetDomain) {
            updatedSets.add(performedExerciseUuid to set)
        }

        override suspend fun reorderSets(
            performedExerciseUuid: String,
            orderedSetUuids: List<String>,
        ) {
            reorders += performedExerciseUuid to orderedSetUuids
        }

        override suspend fun deleteSession(sessionUuid: String) {
            deletedSessions.add(sessionUuid)
        }
    }

    private companion object {

        const val SESSION_UUID = "session-1"
        const val SET_UUID = "set-1"
        const val PERFORMED_EXERCISE_UUID = "performed-1"
        const val SECOND_EXERCISE_UUID = "performed-2"
        const val SET_POSITION = 2
    }
}
