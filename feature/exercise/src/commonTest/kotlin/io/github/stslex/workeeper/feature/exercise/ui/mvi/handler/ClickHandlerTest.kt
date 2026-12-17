// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.feature.exercise.ui.mvi.handler

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.stslex.workeeper.core.core.images.ImageRef
import io.github.stslex.workeeper.core.core.images.model.ImageSaveError
import io.github.stslex.workeeper.core.core.images.model.ImageSaveResult
import io.github.stslex.workeeper.core.core.logger.Logger
import io.github.stslex.workeeper.core.core.platform.CameraPermission
import io.github.stslex.workeeper.core.ui.kit.components.dialog.BlockedArchiveItem
import io.github.stslex.workeeper.core.ui.kit.components.tag.AppTagItem
import io.github.stslex.workeeper.core.ui.kit.strings.StringResolver
import io.github.stslex.workeeper.core.ui.plan_editor.model.ExerciseTypeUiModel
import io.github.stslex.workeeper.core.ui.plan_editor.model.PlanEditorBodyAction
import io.github.stslex.workeeper.core.ui.plan_editor.model.PlanSetUiModel
import io.github.stslex.workeeper.core.ui.plan_editor.model.SetTypeUiModel
import io.github.stslex.workeeper.feature.exercise.di.ExerciseHandlerStore
import io.github.stslex.workeeper.feature.exercise.domain.ExerciseInteractor
import io.github.stslex.workeeper.feature.exercise.domain.model.ActiveSessionDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.ArchiveResult
import io.github.stslex.workeeper.feature.exercise.domain.model.ExerciseChangeDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.ExerciseDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.HistoryEntryDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.PersonalRecordDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.PlanSetDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.SaveResult
import io.github.stslex.workeeper.feature.exercise.domain.model.TagDomain
import io.github.stslex.workeeper.feature.exercise.domain.model.TrackNowConflict
import io.github.stslex.workeeper.feature.exercise.resources.Res
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_archive_blocked_used_in_format
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_archive_success_format
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_permanent_delete_confirm_body
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_permanent_delete_confirm_button
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_permanent_delete_confirm_impact
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_detail_permanent_delete_confirm_title
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_track_now_conflict_progress_format
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_track_now_conflict_unnamed
import io.github.stslex.workeeper.feature.exercise.resources.feature_exercise_track_now_default_training_name
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.ExerciseClickCopy
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.ImageDisplay
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.ImageErrorType
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.ImageSourceUiModel
import io.github.stslex.workeeper.feature.exercise.ui.mvi.model.PendingImage
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.BottomSheetState
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.DialogState
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.Action
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.DiscardTarget
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.Event
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.State
import io.github.stslex.workeeper.feature.exercise.ui.mvi.store.ExerciseStore.State.Mode
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class ClickHandlerTest {

    private val interactor = FakeExerciseInteractor()
    private val cameraPermission = FakeCameraPermission()

    private fun setup(initialState: State = State.create(uuid = "uuid-1")): TestSetup {
        val stateFlow = MutableStateFlow(initialState)
        val store = FakeClickHandlerStore(stateFlow)
        return TestSetup(
            stateFlow = stateFlow,
            store = store,
            handler = ClickHandler(
                interactor = interactor,
                stringResolver = StrictClickStringResolver(confirmName = initialState.name),
                cameraPermission = cameraPermission,
                mainDispatcher = Dispatchers.Unconfined,
                store = store,
            ),
        )
    }

    /** Weight-bearing rows make the switch destructive, so it asks; nothing to lose is instant. */
    @Test
    fun `OnTypeToggle to WEIGHTLESS with weighted rows raises the confirm instead of switching`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))

        // The type has NOT moved yet — the sheet is the opt-in.
        assertEquals(ExerciseTypeUiModel.WEIGHTED, stateFlow.value.type)
        assertEquals(ExerciseTypeUiModel.WEIGHTLESS, stateFlow.value.pendingTypeChange)
        assertTrue(stateFlow.value.dialogState is DialogState.TypeChangeConfirm)
    }

    @Test
    fun `OnTypeToggle to WEIGHTLESS with no weights switches immediately and asks nothing`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = null, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))

        assertEquals(ExerciseTypeUiModel.WEIGHTLESS, stateFlow.value.type)
        assertNull(stateFlow.value.pendingTypeChange)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
    }

    @Test
    fun `OnTypeChangeConfirm commits the switch and clears the weights it warned about`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                    PlanSetUiModel(weight = 90.0, reps = 5, type = SetTypeUiModel.WORK),
                ),
            ),
        )
        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))

        handler.invoke(Action.Click.OnTypeChangeConfirm)

        assertEquals(ExerciseTypeUiModel.WEIGHTLESS, stateFlow.value.type)
        assertNull(stateFlow.value.pendingTypeChange)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertTrue(stateFlow.value.adhocPlan?.all { it.weight == null } == true)
        // The ROWS survive — only their weights go. A switch is not a delete.
        assertEquals(2, stateFlow.value.adhocPlan?.size)
    }

    @Test
    fun `OnTypeChangeDismiss leaves both the type and the weights alone`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )
        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))

        handler.invoke(Action.Click.OnTypeChangeDismiss)

        assertEquals(ExerciseTypeUiModel.WEIGHTED, stateFlow.value.type)
        assertNull(stateFlow.value.pendingTypeChange)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(80.0, stateFlow.value.adhocPlan?.first()?.weight)
    }

    private data class TestSetup(
        val stateFlow: MutableStateFlow<State>,
        val store: FakeClickHandlerStore,
        val handler: ClickHandler,
    )

    /** Meaningful only while Save is never disabled (§26): a save predicate would unreach this. */
    @Test
    fun `OnSaveClick with blank name sets nameError without saving — reachable`() = runTest {
        val (stateFlow, store, handler) = setup(State.create(uuid = null).copy(name = "  \t "))
        store.launches = Launches.RunThenSuccess(this)
        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()
        assertTrue(interactor.savedSnapshots.isEmpty())
        assertTrue(stateFlow.value.nameError)
        assertEquals(0, store.events.size)
    }

    /** The other direction, so the gate is shown to be a gate and not an unconditional flag. */
    @Test
    fun `OnSaveClick with a name does not set nameError and proceeds`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = null).copy(name = "Жим лёжа"),
        )
        handler.invoke(Action.Click.OnSaveClick)
        assertFalse(stateFlow.value.nameError)
        assertEquals(1, store.events.count { it == Event.Haptic(HapticFeedbackType.ContextClick) })
    }

    @Test
    fun `OnEditClick flips mode to Edit and snapshots current state`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                name = "Bench",
                type = ExerciseTypeUiModel.WEIGHTED,
                description = "Notes",
            ),
        )
        handler.invoke(Action.Click.OnEditClick)
        assertTrue(stateFlow.value.mode is Mode.Edit)
        assertEquals(false, (stateFlow.value.mode as Mode.Edit).isCreate)
        assertEquals("Bench", stateFlow.value.originalSnapshot?.name)
    }

    @Test
    fun `OnDetailMenuClick opens the detail-menu sheet`() {
        val (stateFlow, _, handler) = setup()
        handler.invoke(Action.Click.OnDetailMenuClick)
        assertEquals(BottomSheetState.DetailMenu, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnSheetDismiss hides the detail-menu sheet`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(bottomSheetState = BottomSheetState.DetailMenu),
        )
        handler.invoke(Action.Click.OnSheetDismiss)
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnPlanInfoClick opens the plan-info sheet`() {
        val (stateFlow, _, handler) = setup()
        handler.invoke(Action.Click.OnPlanInfoClick)
        assertEquals(BottomSheetState.PlanInfo, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnEditClick from the sheet closes it in the same transition`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(bottomSheetState = BottomSheetState.DetailMenu),
        )
        handler.invoke(Action.Click.OnEditClick)
        assertTrue(stateFlow.value.mode is Mode.Edit)
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnPermanentDeleteMenuClick swaps the sheet for the confirm dialog`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                canPermanentlyDelete = true,
                bottomSheetState = BottomSheetState.DetailMenu,
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        handler.invoke(Action.Click.OnPermanentDeleteMenuClick)
        advanceUntilIdle()
        assertEquals(stateFlow.value, store.changes.single())
        assertTrue(stateFlow.value.dialogState is DialogState.PermanentDeleteConfirm)
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnArchiveMenuClick closes the sheet before the archive result lands`() = runTest {
        for (result in listOf(ArchiveResult.Success, ArchiveResult.Blocked(listOf("Push", "Legs")))) {
            val (stateFlow, store, handler) = setup(
                State.create(uuid = "uuid-1").copy(name = "Bench", bottomSheetState = BottomSheetState.DetailMenu),
            )
            interactor.archiveResult = result
            store.launches = Launches.Captured
            handler.invoke(Action.Click.OnArchiveMenuClick)
            assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
            assertTrue(store.events.none { it is Event.ShowArchiveSuccess })
            assertTrue(store.consumed.isEmpty())
            store.completeCaptured()
            if (result == ArchiveResult.Success) {
                assertTrue(Event.ShowArchiveSuccess("uuid-1", "localized-archive:Bench") in store.events)
                assertTrue(Action.Navigation.Back in store.consumed)
            } else {
                assertEquals(
                    DialogState.ArchiveBlocked(BlockedArchiveItem("Bench", "localized-used-in:Push, Legs")),
                    stateFlow.value.dialogState,
                )
                assertTrue(store.consumed.isEmpty())
            }
        }
    }

    /**
     * ED11's sync half: confirming closes the dialog and schedules the registration coroutine —
     * nothing deletes, and Back is NOT consumed synchronously (it rides the coroutine only after
     * the snackbar is queued, so a scope cancelled before the coroutine starts deletes nothing and
     * pops nothing). The full registration order and the commit run in ExerciseDeferredDeleteDbTest.
     */
    @Test
    fun `confirm permanent delete defers - nothing runs until the commit`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(canPermanentlyDelete = true),
        )

        handler.invoke(Action.Click.OnPermanentDeleteMenuClick)
        handler.invoke(Action.Click.OnConfirmPermanentDelete)

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(0, interactor.calls.count { it == "permanentlyDelete" })
        assertFalse(Action.Navigation.Back in store.consumed)
        assertTrue(store.launchCount >= 1)
    }

    @Test
    fun `minus set emits the undo toast and the undo restores the row`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
            PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
        )
        // Edit mode: the plan editor renders there alone, and the undo only applies there.
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = plan,
            ),
        )
        val events = store.events

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(plan.lastIndex)),
        )
        assertEquals(1, stateFlow.value.adhocPlan?.size)
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()
        assertEquals(plan.last(), undo.set)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )
        assertEquals(plan, stateFlow.value.adhocPlan)
    }

    /** The app-level toast outlives the draft; the epoch guard makes the stale tap edit nothing. */
    @Test
    fun `a stale set undo after save flipped to read edits nothing`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = plan,
            ),
        )
        val events = store.events
        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()

        // What handleSaveSuccess does on this screen: the draft ends, Read begins.
        stateFlow.value = stateFlow.value.copy(mode = Mode.Read)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )

        assertNull(stateFlow.value.adhocPlan)
    }

    /** Save → Edit inside the toast's window: the epoch bump makes the stale «Отменить» miss. */
    @Test
    fun `a stale set undo does not edit a re-entered draft`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = plan,
            ),
        )
        val events = store.events
        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()

        stateFlow.value = stateFlow.value.copy(mode = Mode.Read) // Save's flip.
        handler.invoke(Action.Click.OnEditClick)
        assertEquals(undo.draftEpoch + 1, stateFlow.value.draftEpoch)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )

        assertNull(stateFlow.value.adhocPlan)
    }

    /** The wipe only sees rows present in the draft, so a restored row re-enters the invariant. */
    @Test
    fun `an undo restored across a type switch re-enters weightless`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = plan,
            ),
        )
        val events = store.events
        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()

        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))
        assertEquals(ExerciseTypeUiModel.WEIGHTLESS, stateFlow.value.type)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )

        val restored = stateFlow.value.adhocPlan!!.single()
        assertNull(restored.weight)
        assertEquals(10, restored.reps)
    }

    /** The in-flight interval: the recorded `launch` is the simulation — never completed. */
    @Test
    fun `an undo during the save's write edits nothing`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench",
                adhocPlan = plan,
            ),
        )
        val events = store.events
        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()

        handler.invoke(Action.Click.OnSaveClick)
        assertTrue(stateFlow.value.isSaving)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )

        assertNull(stateFlow.value.adhocPlan)
    }

    /** `DuplicateName` keeps the draft in Edit — the failure that re-arms its undos. */
    @Test
    fun `a duplicate-name save re-arms the draft's undos`() = runTest {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench",
                adhocPlan = plan,
            ),
        )
        val events = store.events
        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )
        val undo = events.filterIsInstance<Event.ShowSetRemovedUndo>().single()

        store.launches = Launches.RunThenSuccess(this)
        interactor.saveResult = SaveResult.DuplicateName

        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()
        assertTrue(stateFlow.value.nameDuplicateError)
        assertFalse(stateFlow.value.isSaving)

        handler.invoke(
            Action.Click.OnUndoSetRemove(
                set = undo.set,
                index = undo.index,
                draftEpoch = undo.draftEpoch,
            ),
        )

        assertEquals(plan, stateFlow.value.adhocPlan)
    }

    /** The same in-flight interval, the other direction: Отмена may not raise the discard sheet. */
    @Test
    fun `a cancel during the save's write raises nothing and reverts nothing`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                type = ExerciseTypeUiModel.WEIGHTED,
                name = "Bench v2",
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )
        handler.invoke(Action.Click.OnSaveClick)
        assertTrue(stateFlow.value.isSaving)

        handler.invoke(Action.Click.OnCancelClick)

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertTrue(stateFlow.value.mode is Mode.Edit)
        assertEquals("Bench v2", stateFlow.value.name)
    }

    /** The back gesture is the second entry to the same sheet — guarded the same way. */
    @Test
    fun `a back during the save's write raises nothing`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                type = ExerciseTypeUiModel.WEIGHTED,
                name = "Bench v2",
                isSaving = true,
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )

        handler.invoke(Action.Click.OnBackClick)

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertTrue(stateFlow.value.mode is Mode.Edit)
    }

    /** The confirm carries its own guard — proven on a create's POP_SCREEN, which skips flip. */
    @Test
    fun `a confirmed discard during the save's write pops nothing`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = null).copy(
                name = "Bench",
                isSaving = true,
                dialogState = DialogState.DiscardConfirm(DiscardTarget.POP_SCREEN),
            ),
        )

        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.POP_SCREEN))

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertFalse(Action.Navigation.Back in store.consumed)
    }

    /** The raw action reaches the same choke point and is refused the same way. */
    @Test
    fun `FlipToReadMode during the save's write flips nothing`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench v2",
                isSaving = true,
            ),
        )

        handler.invoke(Action.Click.FlipToReadMode)

        assertTrue(stateFlow.value.mode is Mode.Edit)
        assertEquals("Bench v2", stateFlow.value.name)
    }

    /** A flag orphaned with a dead draft must not gag the next draft's undos. */
    @Test
    fun `Edit entry resets a stuck isSaving`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Read,
                isSaving = true,
            ),
        )
        handler.invoke(Action.Click.OnEditClick)
        assertFalse(stateFlow.value.isSaving)
    }

    /** The repository returns the EXISTING row for a known name, so the chip must not double. */
    @Test
    fun `createTag resolving to an already-selected tag does not duplicate the chip`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                tags = persistentListOf(AppTagItem(uuid = "t1", name = "Push")),
                tagSearchQuery = " Push ",
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.createdTags["Push"] = TagDomain(uuid = "t1", name = "Push")

        handler.invoke(Action.Click.OnTagCreate(" Push "))
        advanceUntilIdle()

        assertEquals(listOf("t1"), stateFlow.value.tags.map { it.uuid })
        assertEquals("", stateFlow.value.tagSearchQuery)
    }

    /** The dispatch-time cap can be passed twice, so the append re-checks where the chip lands. */
    @Test
    fun `a second create landing on a full draft chips nothing past the cap`() = runTest {
        val nineTags = (1..9).map { AppTagItem(uuid = "t$it", name = "Tag$it") }
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(tags = nineTags.toImmutableList()),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.createdTags["Legs"] = TagDomain(uuid = "t10", name = "Legs")
        interactor.createdTags["Core"] = TagDomain(uuid = "t11", name = "Core")

        handler.invoke(Action.Click.OnTagCreate("Legs"))
        handler.invoke(Action.Click.OnTagCreate("Core"))

        advanceUntilIdle()

        assertEquals(10, stateFlow.value.tags.size)
        assertEquals("t10", stateFlow.value.tags.last().uuid)
    }

    /** The toast fires on the REMOVE alone — a value edit is not a removal. */
    @Test
    fun `a plan value edit emits no undo toast`() {
        val plan = persistentListOf(
            PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
        )
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(adhocPlan = plan),
        )
        val events = store.events

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetWeightChange(0, 70.0)),
        )

        assertTrue(events.filterIsInstance<Event.ShowSetRemovedUndo>().isEmpty())
    }

    @Test
    fun `the dashed add chip opens the tag picker sheet`() {
        val (stateFlow, _, handler) = setup()
        handler.invoke(Action.Click.OnTagAddClick)
        assertEquals(BottomSheetState.TagPicker, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `dismissing the tag picker clears the query with the sheet`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                bottomSheetState = BottomSheetState.TagPicker,
                tagSearchQuery = "кар",
            ),
        )
        handler.invoke(Action.Click.OnTagPickerDismiss)
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
        assertEquals("", stateFlow.value.tagSearchQuery)
    }

    @Test
    fun `OnTagToggle adds tag when not selected`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                availableTags = persistentListOf(AppTagItem("tag-1", "Push")),
            ),
        )
        handler.invoke(Action.Click.OnTagToggle("tag-1"))
        assertEquals(listOf("tag-1"), stateFlow.value.tags.map { it.uuid })
    }

    @Test
    fun `OnTagToggle blocks adding when 10 tags already selected`() {
        val tags = (1..10).map { AppTagItem("tag-$it", "Tag$it") }
        val available = tags + AppTagItem("tag-11", "Tag11")
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                tags = persistentListOf<AppTagItem>().addAll(tags),
                availableTags = persistentListOf<AppTagItem>().addAll(available),
            ),
        )
        handler.invoke(Action.Click.OnTagToggle("tag-11"))
        val captured = store.events.last()
        assertTrue(captured is Event.ShowTagLimitReached)
        assertEquals(10, stateFlow.value.tags.size)
    }

    @Test
    fun `OnDismissArchiveBlocked is no-op`() {
        val (_, store, handler) = setup()
        handler.invoke(Action.Click.OnDismissArchiveBlocked)
        assertEquals(0, store.events.size)
        assertEquals(0, store.consumed.size)
    }

    @Test
    fun `OnTrackNowClick emits ContextClick haptic`() = runTest {
        val (_, store, handler) = setup(State.create(uuid = "exercise-1"))
        interactor.trackNowConflict = TrackNowConflict.ProceedFresh
        store.launches = Launches.Captured
        handler.invoke(Action.Click.OnTrackNowClick)
        assertTrue(store.events.any { it is Event.Haptic && it.type == HapticFeedbackType.ContextClick })
        assertTrue(interactor.startedSessions.isEmpty())
        store.completeCaptured()
        assertEquals(listOf("exercise-1" to "localized-default-training"), interactor.startedSessions)
        assertTrue(Action.Navigation.OpenLiveWorkout("created-session") in store.consumed)
    }

    @Test
    fun `OnTrackNowClick reports the persisted active session progress`() = runTest {
        for (name in listOf("Push Day", null)) {
            val (stateFlow, store, handler) = setup(State.create(uuid = "exercise-1"))
            store.launches = Launches.RunActionOnly(this)
            interactor.trackNowConflict = TrackNowConflict.NeedsUserChoice(
                active = ActiveSessionDomain("active-1", "training-1", 1L),
                trainingName = name,
                doneCount = 1,
                totalCount = 2,
            )
            handler.invoke(Action.Click.OnTrackNowClick)
            advanceUntilIdle()
            assertEquals(
                DialogState.ActiveSessionConflict("active-1", name ?: "localized-unnamed", "localized-progress:1/2"),
                stateFlow.value.dialogState,
            )
        }
    }

    @Test
    fun `OnTrackNowResumeConfirm with no pending conflict is a no-op`() {
        val (_, store, handler) = setup()
        handler.invoke(Action.Click.OnTrackNowResumeConfirm)
        assertEquals(0, store.consumed.count { it is Action.Navigation.OpenLiveWorkout })
    }

    @Test
    fun `OnTrackNowResumeConfirm consumes OpenLiveWorkout with active session uuid`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                dialogState = DialogState.ActiveSessionConflict(
                    sessionUuid = "active-1",
                    activeSessionName = "Push Day",
                    progressLabel = "0 of 0",
                ),
            ),
        )
        handler.invoke(Action.Click.OnTrackNowResumeConfirm)
        assertTrue(Action.Navigation.OpenLiveWorkout("active-1") in store.consumed)
    }

    @Test
    fun `OnTrackNowConflictDismiss clears the active session conflict dialog`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                dialogState = DialogState.ActiveSessionConflict(
                    sessionUuid = "active-1",
                    activeSessionName = "Push Day",
                    progressLabel = "0 of 0",
                ),
            ),
        )
        handler.invoke(Action.Click.OnTrackNowConflictDismiss)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
    }

    @Test
    fun `OnCancelClick from clean Edit on existing flips to Read mode`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(mode = Mode.Edit(isCreate = false)),
        )
        handler.invoke(Action.Click.OnCancelClick)
        assertFalse(Action.Navigation.Back in store.consumed)
        assertEquals(Mode.Read, stateFlow.value.mode)
    }

    @Test
    fun `OnCancelClick from clean create mode pops back`() {
        val (_, store, handler) = setup(
            State.create(uuid = null),
        )
        handler.invoke(Action.Click.OnCancelClick)
        assertTrue(Action.Navigation.Back in store.consumed)
    }

    @Test
    fun `OnCancelClick from dirty Edit on existing shows FLIP_TO_READ discard dialog`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench updated",
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )
        handler.invoke(Action.Click.OnCancelClick)
        assertFalse(Action.Navigation.Back in store.consumed)
        val dialog = stateFlow.value.dialogState
        assertTrue(dialog is DialogState.DiscardConfirm)
        assertEquals(DiscardTarget.FLIP_TO_READ, (dialog as DialogState.DiscardConfirm).target)
    }

    @Test
    fun `OnConfirmDiscard with POP_SCREEN navigates back`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(mode = Mode.Edit(isCreate = false)),
        )
        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.POP_SCREEN))
        assertTrue(Action.Navigation.Back in store.consumed)
    }

    @Test
    fun `OnConfirmDiscard with FLIP_TO_READ flips mode without popping`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench edited",
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )
        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.FLIP_TO_READ))
        assertFalse(Action.Navigation.Back in store.consumed)
        assertEquals(Mode.Read, stateFlow.value.mode)
        assertEquals("Bench", stateFlow.value.name)
    }

    /** The plan is what the discard sheet is usually about (ED1), so discarding puts it back. */
    @Test
    fun `OnConfirmDiscard with FLIP_TO_READ restores the plan the edit changed`() {
        val original = persistentListOf(
            PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
        )
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 100.0, reps = 3, type = SetTypeUiModel.WORK),
                    PlanSetUiModel(weight = 100.0, reps = 3, type = SetTypeUiModel.WORK),
                ),
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = original,
                ),
            ),
        )

        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.FLIP_TO_READ))

        assertEquals(original, stateFlow.value.adhocPlan)
    }

    /** A plan that was empty before the edit comes back empty, not merely unchanged. */
    @Test
    fun `OnConfirmDiscard with FLIP_TO_READ restores a plan that was absent`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 100.0, reps = 3, type = SetTypeUiModel.WORK),
                ),
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )

        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.FLIP_TO_READ))

        assertNull(stateFlow.value.adhocPlan)
    }

    @Test
    fun `OnBackClick in clean Edit on existing flips to Read mode`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(mode = Mode.Edit(isCreate = false)),
        )
        handler.invoke(Action.Click.OnBackClick)
        assertFalse(Action.Navigation.Back in store.consumed)
        assertEquals(Mode.Read, stateFlow.value.mode)
    }

    @Test
    fun `OnPermanentDeleteMenuClick is no-op when not eligible`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(canPermanentlyDelete = false),
        )
        handler.invoke(Action.Click.OnPermanentDeleteMenuClick)
        assertEquals(0, store.events.size)
    }

    @Test
    fun `OnPermanentDeleteMenuClick surfaces the PermanentDeleteConfirm dialog when eligible`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                canPermanentlyDelete = true,
                name = "Bench",
                bottomSheetState = BottomSheetState.DetailMenu,
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        handler.invoke(Action.Click.OnPermanentDeleteMenuClick)
        advanceUntilIdle()
        assertEquals(
            DialogState.PermanentDeleteConfirm(
                "confirm-title:Bench",
                "confirm-body",
                "confirm-impact",
                "confirm-button",
            ),
            stateFlow.value.dialogState,
        )
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `OnEditImageClick opens the image source picker dialog`() {
        val (stateFlow, _, handler) = setup()
        handler.invoke(Action.Click.OnEditImageClick)
        assertEquals(DialogState.ImageSourcePicker, stateFlow.value.dialogState)
    }

    @Test
    fun `OnRemoveImageClick stages a RemoveExisting pending image`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                imagePath = "/files/old.jpg",
                imageLastModified = 100L,
            ),
        )
        handler.invoke(Action.Click.OnRemoveImageClick)
        assertEquals(
            PendingImage.RemoveExisting,
            stateFlow.value.pendingImage,
        )
    }

    @Test
    fun `saving an image removal clears the persisted path before deleting the old file`() = runTest {
        val uuid = "00000000-0000-0000-0000-000000000001"
        val oldPath = "/files/old.jpg"
        val (stateFlow, store, handler) = setup(
            State.create(uuid = uuid).copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench",
                imagePath = oldPath,
                pendingImage = PendingImage.RemoveExisting,
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.saveResult = SaveResult.Success(kotlin.uuid.Uuid.parse(uuid))

        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()

        assertNull(interactor.savedSnapshots.single().imagePath)
        assertEquals(
            listOf("saveExercise", "deleteImageFile:$oldPath"),
            interactor.calls.filter { it == "saveExercise" || it.startsWith("deleteImageFile") },
        )
        assertEquals(Mode.Read, stateFlow.value.mode)
        assertNull(stateFlow.value.imagePath)
        assertEquals(PendingImage.Unchanged, stateFlow.value.pendingImage)
    }

    @Test
    fun `a rejected image removal keeps the attachment file and the staged draft`() = runTest {
        val oldPath = "/files/old.jpg"
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench",
                imagePath = oldPath,
                pendingImage = PendingImage.RemoveExisting,
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.saveResult = SaveResult.DuplicateName

        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()

        assertTrue(stateFlow.value.mode is Mode.Edit)
        assertEquals(PendingImage.RemoveExisting, stateFlow.value.pendingImage)
        assertEquals(ImageDisplay.None, stateFlow.value.effectiveImageDisplay)
        assertEquals(0, interactor.calls.count { it.startsWith("deleteImageFile") })
    }

    @Test
    fun failedImageWriteKeepsTheDraftAndSkipsTheRowSave() = runTest {
        val pending = PendingImage.NewFromUri(ImageRef("staged-photo"))
        val old = "/files/original.jpg"
        val (state, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Press",
                imagePath = old,
                pendingImage = pending,
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.imageResult = ImageSaveResult.Failure(ImageSaveError.OutOfSpace)
        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()

        assertEquals(listOf("saveImage"), interactor.calls)
        assertTrue(interactor.savedSnapshots.isEmpty())
        assertEquals(old, state.value.imagePath)
        assertEquals(pending, state.value.pendingImage)
        assertEquals(
            Event.ShowImageError(ImageErrorType.SaveFailed),
            store.events.filterIsInstance<Event.ShowImageError>().single(),
        )
    }

    @Test
    fun rejectedImageReplacementDiscardsOnlyPrivateCandidate() = runTest {
        val pending = PendingImage.NewFromUri(ImageRef("staged-photo"))
        val old = "/files/original.jpg"
        val candidate = "/files/candidate.jpg"
        val (state, store, handler) = setup(
            State.create(uuid = "00000000-0000-0000-0000-000000000001").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Duplicate",
                imagePath = old,
                pendingImage = pending,
            ),
        )
        store.launches = Launches.RunThenSuccess(this)
        interactor.saveResult = SaveResult.DuplicateName
        interactor.imageResult = ImageSaveResult.Success(candidate, discardOnRejection = true)
        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()
        assertEquals(candidate, interactor.savedSnapshots.single().imagePath)
        assertEquals(listOf("deleteImageFile:$candidate"), interactor.calls.filter { it.startsWith("deleteImageFile") })
        assertEquals(old, state.value.imagePath)
        assertEquals(pending, state.value.pendingImage)
        assertTrue(state.value.nameDuplicateError)

        interactor.calls.clear()
        interactor.imageResult = ImageSaveResult.Success(old)
        handler.invoke(Action.Click.OnSaveClick)
        advanceUntilIdle()
        assertTrue(interactor.calls.none { it.startsWith("deleteImageFile") })
    }

    @Test
    fun `cancelling an image removal restores the attachment without deleting its file`() {
        val oldPath = "/files/old.jpg"
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                name = "Bench",
                imagePath = oldPath,
                imageLastModified = 100L,
                pendingImage = PendingImage.RemoveExisting,
                originalSnapshot = State.Snapshot(
                    name = "Bench",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )

        handler.invoke(Action.Click.OnCancelClick)
        assertEquals(
            DialogState.DiscardConfirm(DiscardTarget.FLIP_TO_READ),
            stateFlow.value.dialogState,
        )

        handler.invoke(Action.Click.OnConfirmDiscard(DiscardTarget.FLIP_TO_READ))

        assertEquals(Mode.Read, stateFlow.value.mode)
        assertEquals(PendingImage.Unchanged, stateFlow.value.pendingImage)
        assertEquals(ImageDisplay.FromPath(oldPath, 100L), stateFlow.value.effectiveImageDisplay)
        assertEquals(0, interactor.calls.count { it.startsWith("deleteImageFile") })
    }

    @Test
    fun `OnImageSourceDialogDismiss hides the source dialog`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.ImageSourcePicker),
        )
        handler.invoke(Action.Click.OnImageSourceDialogDismiss)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
    }

    @Test
    fun `OnPermissionDeniedDialogDismiss hides the permission dialog`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.PermissionDenied),
        )
        handler.invoke(Action.Click.OnPermissionDeniedDialogDismiss)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
    }

    @Test
    fun `OnCameraPermissionDenied surfaces the permission denied dialog`() {
        val (stateFlow, _, handler) = setup()
        handler.invoke(Action.Click.OnCameraPermissionDenied)
        assertEquals(DialogState.PermissionDenied, stateFlow.value.dialogState)
    }

    @Test
    fun `OnPermissionDeniedSettingsClick emits NavigateOpenAppSettings`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.PermissionDenied),
        )
        handler.invoke(Action.Click.OnPermissionDeniedSettingsClick)
        val events = store.events
        assertTrue(events.isNotEmpty())
        assertTrue(events.any { it is Event.NavigateOpenAppSettings })
    }

    private val captureRef = ImageRef("content://capture/1.jpg")

    @Test
    fun `camera with the permission creates a capture target and launches the camera`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.ImageSourcePicker),
        )
        store.launches = Launches.RunThenSuccess(this)
        val events = store.events
        interactor.captureRef = captureRef

        handler.invoke(Action.Click.OnImageSourceSelected(ImageSourceUiModel.Camera))
        advanceUntilIdle()

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(
            listOf(
                Event.Haptic(HapticFeedbackType.ContextClick),
                Event.NavigateLaunchCamera(ImageRef("content://capture/1.jpg")),
            ),
            events,
        )
        assertEquals(1, interactor.calls.count { it == "createTempCaptureRef" })
        assertEquals(1, cameraPermission.calls)
    }

    @Test
    fun `camera without the permission asks for it and creates no capture target`() = runTest {
        cameraPermission.granted = false
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.ImageSourcePicker),
        )
        store.launches = Launches.RunThenSuccess(this)
        val events = store.events

        handler.invoke(Action.Click.OnImageSourceSelected(ImageSourceUiModel.Camera))
        advanceUntilIdle()

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(
            listOf(
                Event.Haptic(HapticFeedbackType.ContextClick),
                Event.NavigateRequestCameraPermission,
            ),
            events,
        )
        assertEquals(0, interactor.calls.count { it == "createTempCaptureRef" })
        assertEquals(1, cameraPermission.calls)
    }

    @Test
    fun `gallery launches the photo picker and reads no permission`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(dialogState = DialogState.ImageSourcePicker),
        )
        store.launches = Launches.RunThenSuccess(this)
        val events = store.events

        handler.invoke(Action.Click.OnImageSourceSelected(ImageSourceUiModel.Gallery))
        advanceUntilIdle()

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(
            listOf(
                Event.Haptic(HapticFeedbackType.ContextClick),
                Event.NavigateLaunchGallery,
            ),
            events,
        )
        assertEquals(0, cameraPermission.calls)
        assertEquals(0, interactor.calls.count { it == "createTempCaptureRef" })
    }

    @Test
    fun `a granted permission launches the camera on a fresh capture target`() = runTest {
        val (_, store, handler) = setup()
        store.launches = Launches.RunThenSuccess(this)
        val events = store.events
        interactor.captureRef = captureRef

        handler.invoke(Action.Click.RequestCameraCapture)
        advanceUntilIdle()

        assertEquals(listOf<Event>(Event.NavigateLaunchCamera(ImageRef("content://capture/1.jpg"))), events)
        assertEquals(1, interactor.calls.count { it == "createTempCaptureRef" })
    }

    @Test
    fun `OnImageThumbnailClick with committed path consumes OpenImageViewer with the path`() {
        val path = "/data/user/0/app/files/exercise_images/uuid-1.jpg"
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                imagePath = path,
                imageLastModified = 100L,
            ),
        )
        handler.invoke(Action.Click.OnImageThumbnailClick)
        assertTrue(Action.Navigation.OpenImageViewer(path, editable = false) in store.consumed)
    }

    /** Only a caller that can honour replace/remove is offered them, and Read mode cannot. */
    @Test
    fun `Edit mode opens the viewer as editable`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                imagePath = "/img/a.png",
            ),
        )

        handler.invoke(Action.Click.OnImageThumbnailClick)

        assertEquals(
            1,
            store.consumed.count {
                it == Action.Navigation.OpenImageViewer(model = "/img/a.png", editable = true)
            },
        )
    }

    @Test
    fun `Read mode opens the viewer as NOT editable`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Read,
                imagePath = "/img/a.png",
            ),
        )

        handler.invoke(Action.Click.OnImageThumbnailClick)

        assertEquals(
            1,
            store.consumed.count {
                it == Action.Navigation.OpenImageViewer(model = "/img/a.png", editable = false)
            },
        )
    }

    @Test
    fun `OnImageThumbnailClick with no image is a no-op`() {
        val (_, store, handler) = setup()
        handler.invoke(Action.Click.OnImageThumbnailClick)
        assertEquals(0, store.consumed.count { it is Action.Navigation.OpenImageViewer })
        assertEquals(0, store.events.size)
    }

    @Test
    fun `OnAdhocPlanEditorAction OnAddSet appends a default set to the in-memory plan`() {
        val (stateFlow, _, handler) = setup(State.create(uuid = null))

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnAddSet),
        )

        val plan = stateFlow.value.adhocPlan
        assertEquals(1, plan?.size)
        assertEquals(SetTypeUiModel.WORK, plan?.first()?.type)
    }

    @Test
    fun `OnAdhocPlanEditorAction OnSetRemove on the only row normalizes the plan back to null`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(0)),
        )

        // An empty draft normalizes to null — the persisted shape of `last_adhoc_sets`.
        assertNull(stateFlow.value.adhocPlan)
    }

    @Test
    fun `OnAdhocPlanEditorAction OnSetWeightChange routes through the reducer`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(
                PlanEditorBodyAction.OnSetWeightChange(index = 0, value = 95.0),
            ),
        )

        assertEquals(95.0, stateFlow.value.adhocPlan?.first()?.weight)
    }

    @Test
    fun `OnAdhocPlanEditorAction OnSetRepsChange routes through the reducer`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = null, reps = 5, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(
                PlanEditorBodyAction.OnSetRepsChange(index = 0, value = 12),
            ),
        )

        assertEquals(12, stateFlow.value.adhocPlan?.first()?.reps)
    }

    @Test
    fun `OnAdhocPlanEditorAction OnSetTypeChange routes through the reducer`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(
                PlanEditorBodyAction.OnSetTypeChange(
                    index = 0,
                    value = SetTypeUiModel.FAILURE,
                ),
            ),
        )

        assertEquals(SetTypeUiModel.FAILURE, stateFlow.value.adhocPlan?.first()?.type)
    }

    @Test
    fun `OnCancelClick from create-mode with edited plan surfaces POP_SCREEN discard dialog`() {
        val (_, store, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(Action.Click.OnCancelClick)

        assertFalse(Action.Navigation.Back in store.consumed)
        assertTrue(store.events.isNotEmpty())
        assertTrue((store.state.value.dialogState as? DialogState.DiscardConfirm)?.target == DiscardTarget.POP_SCREEN)
    }

    @Test
    fun `OnBackClick from create-mode with edited plan surfaces POP_SCREEN discard dialog`() {
        val (_, store, handler) = setup(
            State.create(uuid = null).copy(
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
            ),
        )

        handler.invoke(Action.Click.OnBackClick)

        assertFalse(Action.Navigation.Back in store.consumed)
        assertTrue(store.events.isNotEmpty())
        assertTrue((store.state.value.dialogState as? DialogState.DiscardConfirm)?.target == DiscardTarget.POP_SCREEN)
    }

    /** D-01: a typed field is a change too, so the create draft asks before it is lost. */
    @Test
    fun `OnBackClick in create mode with a typed name raises the discard sheet`() {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = null).copy(
                isLoading = false,
                name = "Bench",
                originalSnapshot = State.Snapshot(
                    name = "",
                    type = ExerciseTypeUiModel.WEIGHTED,
                    description = "",
                    tagUuids = emptyList(),
                    adhocPlan = null,
                ),
            ),
        )

        handler.invoke(Action.Click.OnBackClick)

        assertEquals(DialogState.DiscardConfirm(DiscardTarget.POP_SCREEN), stateFlow.value.dialogState)
        assertFalse(Action.Navigation.Back in store.consumed)
    }

    /** What `Init` resolves (D2); a distinct string per field, so a read of the wrong one fails. */
    private val clickCopy = ExerciseClickCopy(
        typeChangeTitle = "type-title",
        typeChangeBody = "type-body",
        typeChangeImpact = "type-impact",
        typeChangeConfirm = "type-confirm",
        setRemoved = "set-removed",
        tagLimit = "tag-limit",
        permanentDeleteSuccess = "exercise-deleted",
        undoLabel = "undo",
    )

    /** D2: the confirm's copy resolves on use, and its write lands only on the menu it replaces. */
    @Test
    fun `a menu dismissed before the confirm's copy lands stays dismissed`() = runTest {
        val (stateFlow, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                name = "Bench",
                canPermanentlyDelete = true,
                bottomSheetState = BottomSheetState.DetailMenu,
            ),
        )
        store.launches = Launches.Captured

        handler.invoke(Action.Click.OnPermanentDeleteMenuClick)
        assertEquals(BottomSheetState.DetailMenu, stateFlow.value.bottomSheetState)
        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)

        handler.invoke(Action.Click.OnSheetDismiss)
        store.completeCaptured()

        assertEquals(DialogState.Hidden, stateFlow.value.dialogState)
        assertEquals(BottomSheetState.Hidden, stateFlow.value.bottomSheetState)
    }

    @Test
    fun `the type-change confirm carries the copy Init resolved`() {
        val (stateFlow, _, handler) = setup(
            State.create(uuid = null).copy(
                type = ExerciseTypeUiModel.WEIGHTED,
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
                clickCopy = clickCopy,
            ),
        )

        handler.invoke(Action.Click.OnTypeToggle(ExerciseTypeUiModel.WEIGHTLESS))

        assertEquals(
            DialogState.TypeChangeConfirm(
                title = "type-title",
                body = "type-body",
                impactSummary = "type-impact",
                confirmLabel = "type-confirm",
            ),
            stateFlow.value.dialogState,
        )
    }

    @Test
    fun `the set-removed toast carries the copy Init resolved`() {
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                mode = Mode.Edit(isCreate = false),
                adhocPlan = persistentListOf(
                    PlanSetUiModel(weight = 60.0, reps = 10, type = SetTypeUiModel.WORK),
                    PlanSetUiModel(weight = 80.0, reps = 8, type = SetTypeUiModel.WORK),
                ),
                clickCopy = clickCopy,
            ),
        )
        val events = store.events

        handler.invoke(
            Action.Click.OnAdhocPlanEditorAction(PlanEditorBodyAction.OnSetRemove(1)),
        )

        assertEquals("set-removed", events.filterIsInstance<Event.ShowSetRemovedUndo>().single().message)
    }

    @Test
    fun `both tag-limit toasts carry the copy Init resolved`() {
        val tags = (1..10).map { AppTagItem("tag-$it", "Tag$it") }
        val (_, store, handler) = setup(
            State.create(uuid = "uuid-1").copy(
                tags = tags.toImmutableList(),
                availableTags = (tags + AppTagItem("tag-11", "Tag11")).toImmutableList(),
                clickCopy = clickCopy,
            ),
        )
        val events = store.events

        handler.invoke(Action.Click.OnTagToggle("tag-11"))
        handler.invoke(Action.Click.OnTagCreate("New"))

        assertEquals(
            listOf("tag-limit", "tag-limit"),
            events.filterIsInstance<Event.ShowTagLimitReached>().map { it.message },
        )
        assertEquals(0, store.launchCount)
    }

    /** How [FakeClickHandlerStore.launch] answers for one identity (SPEC B11.1's table). */
    private sealed interface Launches {

        /** The relaxed mock's default: the launch is recorded and nothing runs. */
        data object Recorded : Launches

        /** The action, then `onSuccess`, launched on the identity's `runTest` scheduler. */
        class RunThenSuccess(val scope: CoroutineScope) : Launches

        /** The action only, launched on the identity's `runTest` scheduler. */
        class RunActionOnly(val scope: CoroutineScope) : Launches

        /** Held until the identity completes it through [FakeClickHandlerStore.completeCaptured]. */
        data object Captured : Launches
    }

    /**
     * The store as the relaxed MockK store answered it: [state] is the identity's flow,
     * [updateState] and the update-lambda [updateStateImmediate] apply to it, [sendEvent] and
     * [consume] record, and [launch] records, follows [launches] and returns a [Job]. A throw from
     * a launch that runs is routed nowhere, so it fails the identity. Every other member fails fast.
     */
    private class FakeClickHandlerStore(
        private val flow: MutableStateFlow<State>,
    ) : ExerciseHandlerStore {

        val events = mutableListOf<Event>()
        val changes = mutableListOf<State>()
        val consumed = mutableListOf<Action>()
        var launchCount = 0
            private set
        var launches: Launches = Launches.Recorded
        private var captured: (suspend () -> Unit)? = null

        override val state: StateFlow<State> = flow

        override val lastAction: Nothing
            get() = error("lastAction must not be read by ClickHandler")

        override val logger: Logger
            get() = error("logger must not be read by ClickHandler")

        override fun sendEvent(event: Event) {
            events.add(event)
        }

        override fun consume(action: Action) {
            consumed.add(action)
        }

        override suspend fun consumeOnMain(action: Action) {
            consumed.add(action)
        }

        override fun updateState(update: (State) -> State) {
            flow.value = update(flow.value)
            changes += flow.value
        }

        override suspend fun updateStateImmediate(update: suspend (State) -> State) {
            flow.value = update(flow.value)
            changes += flow.value
        }

        override suspend fun updateStateImmediate(state: State): Nothing =
            error("updateStateImmediate(state) must not be used by ClickHandler")

        override fun <T> launch(
            onError: suspend (Throwable) -> Unit,
            onSuccess: suspend CoroutineScope.(T) -> Unit,
            workDispatcher: CoroutineDispatcher?,
            eachDispatcher: CoroutineDispatcher?,
            action: suspend CoroutineScope.() -> T,
        ): Job {
            launchCount++
            when (val mode = launches) {
                Launches.Recorded -> Unit
                is Launches.RunThenSuccess -> mode.scope.launch { onSuccess(action()) }
                is Launches.RunActionOnly -> mode.scope.launch { action() }
                Launches.Captured -> captured = { coroutineScope { onSuccess(action()) } }
            }
            return Job()
        }

        /** Runs the captured launch to its end — the action, then `onSuccess` — on the caller. */
        suspend fun completeCaptured() {
            val pending = checkNotNull(captured) { "no launch was captured" }
            captured = null
            pending()
        }

        override fun <T> launchDefault(
            onError: suspend (Throwable) -> Unit,
            onSuccess: suspend CoroutineScope.(T) -> Unit,
            action: suspend CoroutineScope.() -> T,
        ): Nothing = error("launchDefault must not be used by ClickHandler")

        override fun <T> Flow<T>.launch(
            onError: suspend (cause: Throwable) -> Unit,
            workDispatcher: CoroutineDispatcher?,
            eachDispatcher: CoroutineDispatcher?,
            each: suspend (T) -> Unit,
        ): Nothing = error("Flow.launch must not be used by ClickHandler")
    }

    /**
     * The interactor as the relaxed MockK one answered it: what an identity sets up answers from
     * [saveResult], [createdTags], [captureRef] and [trackNowConflict], and every other member
     * answers the relaxed default — `Unit`, an empty list or flow, `false`, `0` or `null`. A member
     * whose relaxed answer was a mock throws instead; no identity reaches one unset. Every call is
     * logged in order in [calls] (with its path, for the image file), and every saved snapshot in
     * [savedSnapshots].
     */
    private class FakeExerciseInteractor : ExerciseInteractor {

        var saveResult: SaveResult? = null
        var imageResult: ImageSaveResult? = null
        var archiveResult: ArchiveResult? = null
        val startedSessions = mutableListOf<Pair<String, String>>()
        val createdTags = mutableMapOf<String, TagDomain>()
        var captureRef: ImageRef? = null
        var trackNowConflict: TrackNowConflict? = null
        val calls = mutableListOf<String>()
        val savedSnapshots = mutableListOf<ExerciseChangeDomain>()

        override suspend fun getExercise(uuid: String): ExerciseDomain? = called("getExercise", null)

        override suspend fun getLabels(exerciseUuid: String): List<String> = called("getLabels", emptyList())

        override suspend fun getRecentHistory(exerciseUuid: String, limit: Int): List<HistoryEntryDomain> =
            called("getRecentHistory", emptyList())

        override suspend fun countSessions(exerciseUuid: String): Int = called("countSessions", 0)

        override fun observeAvailableTags(): Flow<List<TagDomain>> = called("observeAvailableTags", emptyFlow())

        override fun observePersonalRecord(exerciseUuid: String): Flow<PersonalRecordDomain?> =
            called("observePersonalRecord", emptyFlow())

        override suspend fun saveExercise(snapshot: ExerciseChangeDomain): SaveResult {
            savedSnapshots.add(snapshot)
            return called("saveExercise", saveResult ?: error("saveExercise was not set up"))
        }

        override suspend fun createTag(name: String): TagDomain =
            called("createTag", createdTags[name] ?: error("createTag($name) was not set up"))

        override suspend fun archive(uuid: String): ArchiveResult {
            calls.add("archive")
            check(uuid == "uuid-1")
            return checkNotNull(archiveResult) { "archive was not set up" }
        }

        override suspend fun restore(uuid: String) {
            called("restore", Unit)
        }

        override suspend fun canPermanentlyDelete(uuid: String): Boolean = called("canPermanentlyDelete", false)

        override suspend fun permanentlyDelete(uuid: String) {
            called("permanentlyDelete", Unit)
        }

        override suspend fun getAdhocPlan(uuid: String): List<PlanSetDomain>? = called("getAdhocPlan", null)

        override suspend fun setAdhocPlan(uuid: String, plan: List<PlanSetDomain>?) {
            called("setAdhocPlan", Unit)
        }

        override suspend fun saveImage(ref: ImageRef, exerciseUuid: String): ImageSaveResult {
            calls.add("saveImage")
            return imageResult ?: error("saveImage was not set up")
        }

        override suspend fun createTempCaptureRef(): ImageRef =
            called("createTempCaptureRef", captureRef ?: error("createTempCaptureRef was not set up"))

        override suspend fun deleteImageFile(path: String): Boolean = called("deleteImageFile:$path", false)

        override suspend fun getImageLastModified(path: String): Long = called("getImageLastModified", 0L)

        override suspend fun resolveTrackNowConflict(): TrackNowConflict = called(
            "resolveTrackNowConflict",
            trackNowConflict ?: error("resolveTrackNowConflict was not set up"),
        )

        override suspend fun startTrackNowSession(exerciseUuid: String, defaultName: String): String {
            calls.add("startTrackNowSession")
            startedSessions += exerciseUuid to defaultName
            return "created-session"
        }

        override suspend fun deleteSession(sessionUuid: String) {
            called("deleteSession", Unit)
        }

        private fun <T> called(member: String, answer: T): T {
            calls.add(member)
            return answer
        }
    }

    /** `isGranted()` answers [granted] (`true`, as the relaxed stub did) and counts its [calls]. */
    private class FakeCameraPermission : CameraPermission {

        var granted = true
        var calls = 0
            private set

        override fun isGranted(): Boolean {
            calls++
            return granted
        }
    }

    private class StrictClickStringResolver(private val confirmName: String) : StringResolver {
        override suspend fun getString(resource: StringResource, vararg formatArgs: Any): String {
            val args = formatArgs.toList()
            return when (resource) {
                Res.string.feature_exercise_track_now_conflict_progress_format -> {
                    check(args == listOf<Any>(1, 2)) { "the progress passes done, then total; got $args" }
                    "localized-progress:1/2"
                }
                Res.string.feature_exercise_detail_permanent_delete_confirm_title -> {
                    check(args == listOf<Any>(confirmName)) { "the title passes the exercise's name; got $args" }
                    "confirm-title:${args.single()}"
                }
                Res.string.feature_exercise_detail_archive_success_format -> {
                    check(args == listOf<Any>("Bench"))
                    "localized-archive:${args.single()}"
                }
                Res.string.feature_exercise_detail_archive_blocked_used_in_format -> {
                    check(args == listOf<Any>("Push, Legs"))
                    "localized-used-in:${args.single()}"
                }
                Res.string.feature_exercise_detail_permanent_delete_confirm_body -> plain(args, "confirm-body")
                Res.string.feature_exercise_detail_permanent_delete_confirm_impact -> plain(args, "confirm-impact")
                Res.string.feature_exercise_detail_permanent_delete_confirm_button -> plain(args, "confirm-button")
                Res.string.feature_exercise_track_now_conflict_unnamed -> plain(args, "localized-unnamed")
                Res.string.feature_exercise_track_now_default_training_name -> plain(args, "localized-default-training")
                else -> error("these identities must not read $resource")
            }
        }

        private fun plain(args: List<Any>, value: String): String {
            check(args.isEmpty())
            return value
        }

        override suspend fun getPluralString(
            resource: PluralStringResource,
            quantity: Int,
            vararg formatArgs: Any,
        ): String = error("ClickHandler reads no plural; got $resource")
    }
}
