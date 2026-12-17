// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.feature.past_session.mvi.handler

import io.github.stslex.workeeper.core.core.logger.Logger
import io.github.stslex.workeeper.core.core.resources.ResourceWrapper
import io.github.stslex.workeeper.core.ui.kit.strings.StringResolver
import io.github.stslex.workeeper.feature.past_session.di.PastSessionHandlerStore
import io.github.stslex.workeeper.feature.past_session.domain.PastSessionInteractor
import io.github.stslex.workeeper.feature.past_session.domain.model.DetailWithPrs
import io.github.stslex.workeeper.feature.past_session.domain.model.ExerciseTypeDomain
import io.github.stslex.workeeper.feature.past_session.domain.model.PerformedExerciseDetailDomain
import io.github.stslex.workeeper.feature.past_session.domain.model.SessionDetailDomain
import io.github.stslex.workeeper.feature.past_session.domain.model.SetDomain
import io.github.stslex.workeeper.feature.past_session.domain.model.SetTypeDomain
import io.github.stslex.workeeper.feature.past_session.mvi.model.ErrorType
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.Action
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.Event
import io.github.stslex.workeeper.feature.past_session.mvi.store.PastSessionStore.State
import io.github.stslex.workeeper.feature.past_session.resources.Res
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_exercises_count
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_sets_count
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_tonnage_format
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_tonnage_group_separator
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_totals_format
import io.github.stslex.workeeper.feature.past_session.resources.feature_past_session_totals_format_with_tonnage
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class CommonHandlerTest {

    private val interactor = StubPastSessionInteractor()
    private val strings = HandlerStringResolver()
    private val resources = object : ResourceWrapper {
        override fun getString(id: Int, vararg args: Any): String =
            error("CommonHandler reads no copy through ResourceWrapper; id $id")

        override fun getQuantityString(id: Int, quantity: Int, vararg args: Any): String =
            error("CommonHandler reads no plural through ResourceWrapper; id $id")

        override fun getAbbreviatedRelativeTime(timestamp: Long, now: Long): String =
            error("Not used in CommonHandlerTest")

        override fun formatDayMonth(timestamp: Long): String =
            error("Not used on this screen")

        override fun formatMediumDate(timestamp: Long): String = when (timestamp) {
            60_000L -> "Apr 28"
            else -> error("Unexpected timestamp: $timestamp")
        }
    }

    @Test
    fun `Init success loads mapped detail`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        interactor.detailFlow = flowOf(
            DetailWithPrs(detail = sessionDetail(), prSetUuids = emptySet()),
        )

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()

        val phase = store.state.value.phase
        assertTrue(phase is State.Phase.Loaded)
        assertEquals("Push Day", (phase as State.Phase.Loaded).detail.trainingName)
        assertEquals("Apr 28", phase.detail.finishedAtAbsoluteLabel)
        assertEquals("01:00", phase.detail.durationLabel)
    }

    @Test
    fun `Init with missing session switches to SessionNotFound phase`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        interactor.detailFlow = flowOf(null)

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()

        assertEquals(
            State.Phase.Error(ErrorType.SessionNotFound),
            store.state.value.phase,
        )
    }

    @Test
    fun `Init failure switches to LoadFailed phase`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        interactor.detailFlow = flow {
            throw IllegalStateException("boom")
        }

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()

        assertEquals(
            State.Phase.Error(ErrorType.LoadFailed),
            store.state.value.phase,
        )

        store.onConsume = { action -> handler.invoke(action as Action.Common) }
        interactor.detailFlow = flowOf(DetailWithPrs(detail = sessionDetail(), prSetUuids = emptySet()))
        ClickHandler(interactor, store).invoke(Action.Click.OnRetryLoad)
        advanceUntilIdle()
        assertEquals(listOf(SESSION_UUID, SESSION_UUID), interactor.requestedSessions)
        assertTrue(store.state.value.phase is State.Phase.Loaded)
    }

    @Test
    fun `Init flags PR set with isPersonalRecord`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        val prSet = SetDomain(
            uuid = "set-pr",
            reps = 5,
            weight = 100.0,
            type = SetTypeDomain.WORK,
            position = 0,
        )
        val plainSet = SetDomain(
            uuid = "set-plain",
            reps = 5,
            weight = 80.0,
            type = SetTypeDomain.WORK,
            position = 1,
        )
        val performed = PerformedExerciseDetailDomain(
            performedExerciseUuid = "performed-1",
            exerciseUuid = "exercise-1",
            exerciseName = "Bench",
            exerciseType = ExerciseTypeDomain.WEIGHTED,
            position = 0,
            skipped = false,
            sets = listOf(plainSet, prSet),
        )
        val detail = sessionDetail().copy(exercises = listOf(performed))
        interactor.detailFlow = flowOf(
            DetailWithPrs(detail = detail, prSetUuids = setOf("set-pr")),
        )

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()

        val phase = store.state.value.phase as State.Phase.Loaded
        val sets = phase.detail.exercises.single().sets
        assertEquals(true, sets.first { it.setUuid == "set-pr" }.isPersonalRecord)
        assertEquals(false, sets.first { it.setUuid == "set-plain" }.isPersonalRecord)
    }

    // --- disclosure seeding and carry (the amended §7 model, Store-homed) ----------------

    @Test
    fun `Init seeds the first card open on the first Loaded emission`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        interactor.detailFlow = flowOf(
            DetailWithPrs(detail = twoExerciseDetail(), prSetUuids = emptySet()),
        )

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()

        assertEquals(setOf("performed-1"), store.state.value.expandedExerciseUuids)
    }

    @Test
    fun `a re-emission carries the user's open set instead of reseeding`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = TestStore(State.create(sessionUuid = SESSION_UUID), this, dispatcher)
        val handler = CommonHandler(
            interactor = interactor,
            resourceWrapper = resources,
            stringResolver = strings,
            store = store,
        )
        val upstream = MutableSharedFlow<DetailWithPrs?>()
        interactor.detailFlow = upstream

        handler.invoke(Action.Common.Init)
        advanceUntilIdle()
        upstream.emit(DetailWithPrs(detail = twoExerciseDetail(), prSetUuids = emptySet()))
        advanceUntilIdle()
        assertEquals(setOf("performed-1"), store.state.value.expandedExerciseUuids)

        // The user collapses everything. A PR-flow re-fetch replaces the Loaded phase —
        // the collapse must survive it: carry, never reseed, exactly like live-workout's
        // plan-editor round trip.
        store.updateState { it.copy(expandedExerciseUuids = persistentSetOf()) }
        upstream.emit(DetailWithPrs(detail = twoExerciseDetail(), prSetUuids = setOf("set-x")))
        advanceUntilIdle()

        assertEquals(emptySet<String>(), store.state.value.expandedExerciseUuids)
        // A hot SharedFlow subscription never completes on its own; without this, runTest
        // reports the collector as an uncompleted coroutine.
        coroutineContext.job.cancelChildren()
    }

    private fun twoExerciseDetail() = sessionDetail().copy(
        exercises = listOf(
            PerformedExerciseDetailDomain(
                performedExerciseUuid = "performed-1",
                exerciseUuid = "exercise-1",
                exerciseName = "Bench",
                exerciseType = ExerciseTypeDomain.WEIGHTED,
                position = 0,
                skipped = false,
                sets = emptyList(),
            ),
            PerformedExerciseDetailDomain(
                performedExerciseUuid = "performed-2",
                exerciseUuid = "exercise-2",
                exerciseName = "Row",
                exerciseType = ExerciseTypeDomain.WEIGHTED,
                position = 1,
                skipped = false,
                sets = emptyList(),
            ),
        ),
    )

    private fun sessionDetail() = SessionDetailDomain(
        sessionUuid = SESSION_UUID,
        trainingUuid = "training-1",
        trainingName = "Push Day",
        isAdhoc = false,
        startedAt = 0L,
        finishedAt = 60_000L,
        exercises = emptyList(),
    )

    private class TestStore(
        initialState: State,
        private val testScope: TestScope,
        private val dispatcher: TestDispatcher,
    ) : PastSessionHandlerStore {

        override val state = MutableStateFlow(initialState)
        override val lastAction: Action? = null
        override val logger: Logger
            get() = error("logger must not be read by CommonHandler")

        override fun sendEvent(event: Event) = Unit

        var onConsume: (Action) -> Unit = {}

        override fun consume(action: Action) = onConsume(action)

        override suspend fun consumeOnMain(action: Action) = Unit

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

    /**
     * Answers [observeDetailWithPrs] for SESSION_UUID with the flow an identity set up; any other
     * argument and the members CommonHandler never reaches fail fast.
     */
    private class StubPastSessionInteractor : PastSessionInteractor {

        val requestedSessions = mutableListOf<String>()
        var detailFlow: Flow<DetailWithPrs?>? = null

        override fun observeDetailWithPrs(sessionUuid: String): Flow<DetailWithPrs?> {
            requestedSessions += sessionUuid
            check(sessionUuid == SESSION_UUID) { "unexpected session uuid $sessionUuid" }
            return checkNotNull(detailFlow) { "the identity set up no detail flow" }
        }

        override suspend fun updateSet(performedExerciseUuid: String, set: SetDomain): Nothing =
            error("updateSet must not be used by CommonHandler")

        override suspend fun reorderSets(
            performedExerciseUuid: String,
            orderedSetUuids: List<String>,
        ): Nothing = error("reorderSets must not be used by CommonHandler")

        override suspend fun deleteSession(sessionUuid: String): Nothing =
            error("deleteSession must not be used by CommonHandler")
    }

    /**
     * The mapper's copy through the strict resolver: today's stub strings, and only for the
     * arguments production passes. CommonHandler's sessions are never ad-hoc.
     */
    private class HandlerStringResolver : StringResolver {

        override suspend fun getString(resource: StringResource, vararg formatArgs: Any): String =
            when (resource) {
                Res.string.feature_past_session_totals_format -> {
                    check(formatArgs.size == 2) { "totals_format takes exactly two arguments" }
                    "${formatArgs[0]} · ${formatArgs[1]}"
                }

                Res.string.feature_past_session_totals_format_with_tonnage -> {
                    check(formatArgs.size == 3) {
                        "totals_format_with_tonnage takes exactly three arguments"
                    }
                    "${formatArgs[0]} · ${formatArgs[1]} · ${formatArgs[2]}"
                }

                Res.string.feature_past_session_tonnage_format -> {
                    check(formatArgs.size == 1) { "tonnage_format takes exactly one argument" }
                    "${formatArgs.single()} kg"
                }

                Res.string.feature_past_session_tonnage_group_separator -> {
                    check(formatArgs.isEmpty()) { "tonnage_group_separator takes no arguments" }
                    ","
                }

                else -> error("CommonHandler must not read $resource")
            }

        override suspend fun getPluralString(
            resource: PluralStringResource,
            quantity: Int,
            vararg formatArgs: Any,
        ): String {
            check(formatArgs.toList() == listOf(quantity)) {
                "a plural read passes its quantity as its one format argument; got ${formatArgs.toList()}"
            }
            return when (resource) {
                Res.plurals.feature_past_session_exercises_count -> "$quantity exercises"
                Res.plurals.feature_past_session_sets_count -> "$quantity sets"
                else -> error("CommonHandler must not read $resource")
            }
        }
    }

    private companion object {

        const val SESSION_UUID = "session-1"
    }
}
