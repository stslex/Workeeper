# v3 — The editors arc

> **Reference and history.** Current requirements live in [exercise-editor](../../openspec/specs/exercise-editor/spec.md), [training-editor](../../openspec/specs/training-editor/spec.md), [plan-editor](../../openspec/specs/plan-editor/spec.md). See the [contract index](../../openspec/coverage.md) for related behavior.

Governing documents this one does **not** restate: `v3-redesign-spec.md` (foundation, palette,
type, gates), `screen-extraction.md` Part 3 (exercise detail), Part 7 (the editors). Where this
document and Part 7 disagree, **this document wins and says so in the row** — Part 7 was written
before the mockup pass and the pass overturned four of its rulings.

Drawing of record: `pass2e-editors-v9.html` (six screens, six switches, both themes). **Not in this
repository** — same carve-out as `v3-topbar-candidates.html`. Every claim below that says "as drawn"
means that file, and the file carries its own reasoning in `.navnote` blocks.

---

## 0. What this arc is

The plan of an exercise is edited **where it is drawn**. Today it is edited on a separate route
(`Screen.PlanEditor`), reached from a summary line with a button, on two different screens. That
route, its return-value bridge and its partial reload all die for the two editors.

Everything else in this arc follows from that one move plus the mockup pass's rulings on rhythm,
tags and the read screens.

---

## 1. Locked decisions

Numbered `ED*` so they can be cited — **not** bare `E*`. `screen-extraction.md` already owns an
`E1`–`E9` series and cites it bare ("E7's missing rung", §7.2), so a bare `E7` would name two
different things in one corpus. Nothing enforces an `E` namespace the way `v3-redesign-spec.md`
§25 enforces `B`, so the amending document is the one that moves. Ilya ruled ED1–ED13 in the
mockup pass and ED14 with the §5 rulings.

| # | Decision | Overturns |
|---|---|---|
| **ED1** | The plan is edited **inline**, in the form, on both editors. No route, no summary line, no "edit plan" button. | — |
| **ED2** | The **exercise read screen shows the plan as the set-row card** — ordinal, weight and reps in separate `.field` boxes with units, set-type chip. Not `.planline`, not a dot-separated summary, no `×` compression. | extraction §3.4 (`.plancard` + `.planline`) |
| **ED3** | **Form rhythm**: a labelled field only where text is typed (`.flabel` + `.tf`); everything else is a **section** with `.section-head`. Order — name, then the screen's main slot (sets / exercises), then tags, then description. | extraction §7.1 frame order |
| **ED4** | **No placeholders that repeat the label.** An empty name field is empty. | build (`placeholder = label`) |
| **ED5** | **Type toggle is monochrome**, in `.tabs` grammar: track `surfaceTier1`, selected on `surfaceTier2` + `slabtop`, text `textPrimary` / `textTertiary`. The accent trio leaves this call site. **The resting label read `textSecondary` until PR-A** — a transcription slip, corrected against three witnesses that agree and none that dissent: `.tabs button` (`pass2d.html:142`) and `.mseg button` (`pass2d.html:170`) both rest on `--meta`, which is `textTertiary` by the rosetta (extraction §0.1), and the shipped `.tabs` — `MetricTabs` — animates between exactly `textPrimary` and `textTertiary`. Note this row's `Overturns` cell names the **build**, never the drawing, so it never claimed authority over `.tabs` in the first place (§7). | build (`accent`, `accentTintedBackground`, `accentTintedForeground`) |
| **ED6** | **No thumbnail in the pushed top bar**, on either read or edit. | extraction §7.7, **and #213 which shipped it on the editor** (never on read — see D-OPEN-3) |
| **ED7** | **Tags are a sheet.** The form shows selected chips with `✕` plus a dashed `+ тег` chip; the chip opens `AppBottomSheet` carrying search, the dictionary as selectable chips, and `+ Создать «X»` when there is no exact match. | build (`TagPickerInline`: two `internal` copies, field + two `FlowRow`s inline) |
| **ED8** | **Long explanations move under an `i` button.** A section head carries a short label; the reason lives in a sheet. The referent is the session's exercise description (`.mini.info` → `#sh-desc`). | this arc's own first draft (a two-label head reading as one long title) |
| **ED9** | **Training read screen: exercises are cards** (`#s-past` collapsed card — ordinal, name, `.plan-line`, chevron), **history stays a ruled list**. Different object, different form. | nothing — the screen was never drawn |
| **ED10** | **`Изменить` moves from the `⋮` menu to the dock** on the training read screen, matching `#s-ex`. | build (menu item) |
| **ED11** | **Undo everywhere; confirmation only where the act is irreversible.** A set, and an exercise removed from a training: **snackbar with undo, no confirmation** (D-OPEN-11). **Permanent deletion of the entity** (`⋮`): confirmation sheet, then the same snackbar. **Mechanism, for every undoable delete: deferred.** Nothing is deleted while the snackbar lives. The order is strict and it *is* the rule — timer expires → snackbar dismissed → only then the delete commits. Never delete first and undo by re-inserting (D-OPEN-2). **A deferred delete that loses its process is not committed** — the row survives (D-OPEN-10). **Shipped as:** everywhere except the training's own permanent delete, which still confirms and deletes immediately — B-E9, placed by Ilya as follow-up work. | build (no undo anywhere); and this row's own earlier "confirmation, then a snackbar" on every exercise delete |
| **ED12** | **Type of the exercise is declared on the plan section head** (`С ВЕСОМ` / `БЕЗ ВЕСА`) on the read screen, not as a tag chip. Tags render as one `.meta` line. **Shipped as:** declared whenever the plan section renders; an empty plan renders no section on read (S8), so a plan-less exercise states no type there — the head explains rows that must exist to be explained. | extraction §3.2 (type as first `.tag`) |
| **ED13** | **Creation starts from an empty plan** — no seeded sets. `− подход` is `:disabled` while the draft is empty. | this arc's own earlier drawing |
| **ED14** | **Training-editor cards are collapsed by default.** Collapsed is the drawn form — ordinal, type glyph, name, `.plan-line` summary (`#s-past`, as ED9) — plus the head's drag handle and `✕`. Entering the editor you see the whole list; you expand the one you mean. **Collapsed-by-default governs the INITIAL state, not a limit of one: expansion is per card**, never an accordion — an accordion trades scroll stability for height (collapsing a card above the viewport shifts the page under the user's finger mid-edit), and height is the cheaper of the two. | **this document's own §3.4** ("All cards open") — reversed by D-OPEN-7 |

---

## 2. What dies

Verified by grep against `dev @ 5b3c1cb2`. Each symbol is named so CC deletes rather than orphans.

**`feature/exercise`**
- `Action.Click.OnEditPlanClick`, `ClickHandler.processEditPlanClick()`
- `Action.Navigation.OpenPlanEditorExisting`, its `NavigationHandler` branch
- `Action.Common.PlanEditorExistingReturned`, `CommonHandler.processPlanEditorExistingReturned()`, `PartialReload`
- `ExerciseGraph`'s `savedStateHandle.getStateFlow(Screen.PlanEditor.planEditorSavedAttr)` bridge
- `TypeChipReadOnly` + `feature_exercise_edit_type_chip_hint`
- `DefaultPlanSection`'s summary branch — **two identically-named private composables exist**. The
  one that dies is `ExerciseEditScreen.kt:169-216`, which branches on `isCreate` and renders the
  summary label in its else-branch. `ExerciseDetailScreen.kt:192` has **no branch** and renders
  `PlanCard` unconditionally — that one is S2's to rebuild, not S3's to delete.
- `adhocPlanSummaryLabel` — **measured, not assumed**: its only read is `ExerciseEditScreen.kt:197`,
  inside the branch above. The read screen never references it, so it dies with the branch.
- `ExerciseTopBarThumb` and its **one** call site, `ExerciseEditScreen.kt:78` (ED6). The read screen
  never had a thumb: its trailing slot is the `⋮` `AppIconButton` and its image affordance is
  `ExerciseHero` in the scrolling body, so ED6's read half is already true at HEAD.
- `ExerciseHero`'s **call site in the read body** and the `state.effectiveImageDisplay !is
  ImageDisplay.None` gate around it — `ExerciseDetailScreen.kt:121-126`, the **only** production
  call site; the image moves beside the description (D-OPEN-9). Perimeter counted by kind: 1
  production call site, 2 previews and 3 `testTag` literals, all three kinds inside
  `ExerciseHero.kt` itself, and **no test asserts the tags**. Whether the component file survives
  as the placeholder-icon source — `exercise-image.md` reuses it for the thumb — is S2's
  mechanical call, not a decision: §3.1 gives the placeholder to the description block, without
  saying which file the glyph ends up in.

**`feature/single-training`**
- `Action.Click.OnEditPlanClick(exerciseUuid)`, `ClickHandler.processEditPlanClick`
- `Action.Navigation.OpenPlanEditor`, its `NavigationHandler` branch
- `SingleTrainingGraph`'s `planEditorSavedAttr` bridge and the `Action.Common.Reload` it fires —
  `SingleTrainingGraph.kt:45` is the **only** production dispatch site of `Reload` in the feature,
  so deleting the bridge leaves `CommonHandler`'s `Reload` branch unreachable and the action goes
  with it. S4's "check for other callers" is answered: none.
- `TrainingExerciseEditRow`'s plan summary row and its `AppButton.Tertiary`

**Kit / shared**
- one of the two `internal` `TagPickerInline` copies (both are `internal`, not `private`); the
  survivor moves to the kit (ED7)

**`feature/plan-editor` — DOES NOT DIE, and this is the arc's largest scoping fact.**
`Screen.PlanEditor.Existing` has a **third consumer: the live session**
(`feature/live-workout/.../NavigationHandler.kt:26`, `LiveWorkoutGraph.kt:29`). The session's own
inline editing is not in this arc. So the module, the route and the `planEditorSavedAttr` contract
**survive with exactly one caller**, and deleting them is a later arc's work.
Recorded as blocker **B-E1** so nobody discovers it mid-PR.

---

## 3. Per-screen contract

Appearance is the drawing; this section names structure and the states the drawing does not carry.

### 3.1 Exercise — read (`ExerciseDetailScreen`)

```
topbar    ‹ · h1.sm name · ⋮
meta      tags, one line, mono                       (type is NOT here — ED12)
prhero    record                                     (absent when personalRecord == null)
head      ПЛАН ПО УМОЛЧАНИЮ            С ВЕСОМ      (absent with the card when the plan is empty — S8)
card      set rows, read-only                        (ED2)
head      ОПИСАНИЕ
          description, image beside it               (D-OPEN-9, pairing from D-OPEN-3)
head      ИСТОРИЯ                    4 СЕССИИ        (absent with the list at zero sessions — S8)
list      history rows, PR row carries .prtag not .chev
dock      Изменить (128dp) · Записать сейчас
```

**S8 made the frame's one rule explicit: a section with nothing in it does not render.** Every
optional block above — the record, the plan with its ED12 type label, the description, the
history — leaves whole, head and all, when it has nothing; only the top bar and the dock are
unconditional, so an empty exercise is a short screen, not a screen of empty sections. The
editor's empty plan card (head plus a setbar with «− подход» disabled) stays the editor's:
there the setbar is a target, and read has no target.

The set row is **the same component** `PlanEditorBody` draws. Extract it to
`core/ui/plan-editor` as a read-only host rather than copying it — a copy is the drift this
arc exists to remove.

**The drawn read frame omits both blocks, and the omission is a gap in the drawing, not a ruling.**
The drawing shows no image and no description on read at all, while the build ships an image there
today and D-OPEN-3 ruled the image must be available on read. An S2 built strictly to the drawing
would therefore **delete the image from read**, against that ruling. The build says as much in its
own hand: the hero's call site carries the comment *"hero only when a custom image is present (in
code, not drawn in the mockup — kept as shipped)"*.

**D-OPEN-9 ruled: read gains the description block, with the image beside it** — the same pairing
as the editor (§3.2). `ExerciseHero`'s role is **replaced, not kept**; §2 records its one call site
and the full perimeter. Placement is after the plan and before `ИСТОРИЯ`: it mirrors ED3's order
(description after the screen's main slot) and leaves history as the trailing log, which moves the
image down from the top of the body where HEAD draws it.

**One component, two hosts — the same class as the set row.** The description-plus-image block now
appears on read (§3.1) and on the editor (§3.2). It is **built once, in S2**, in read-only and
editable modes exactly as `PlanEditorBody` and its read-only host are one component in two modes;
**S3 consumes it and does not rebuild it**. A second copy is the drift this arc exists to remove.
Unlike the set row it needs no kit module — both hosts live in `feature/exercise`, so
`feature/exercise/.../ui/components/` is its home, next to the `ExerciseHero.kt` it replaces.

**The block carries the image affordance on both screens**, since the thumb (ED6) and the hero
(D-OPEN-9) are the two things that used to and both are gone. So it **owns the placeholder icon**
too — the glyph shown when `imageDisplay` is `None`, which today lives in `ExerciseHero.kt` and
which `exercise-image.md` also reuses for the thumb. Where that glyph ends up is S2's call and it
is **mechanical, not a decision**: nothing in §5 rides on it.

**Shipped facts about this frame, measured against the build.**

- The `.tchip` padding `Box` (`AppDimension.Space.xxs` on both axes) inside `SetTypeSlot` is drawn in
  read-only mode too. It is what positions the chip, so skipping it when `onAction == null` moves the
  trailing column by 2dp on one screen of the two — against D-OPEN-6.
- `countSessions` may legitimately **exceed** the history-section rows it labels: it counts every FINISHED
  session containing the exercise, while `getRecentHistory` truncates at `DEFAULT_HISTORY_LIMIT = 5`
  *and* additionally drops sessions with no logged sets. Two populations, not an inconsistency to
  align.
- `PersonalRecordUiModel` carries `sessionUuid`, `weightLabel` (`null` when weightless), `repsLabel`
  and `absoluteDateLabel` only; the hero composes `{weight}×{reps}` from the split parts. The drawn
  second meta term `· {training}` is deliberately **not** modelled — the PR flow does not carry the
  training name. `sessionUuid` is there for the chart entry point and the record match below.
- A history row is the day-month date plus a compact set summary (`7×12 · 7×12 · …`, first five then
  an ellipsis). The training name and the ad-hoc marker are no longer drawn on the row — the session
  screen the row opens carries both. Being *the* record row is not a field on `HistoryUiModel`: it is
  matched at render time on `sessionUuid` against the record's, which is what keeps `.prtag` live when
  the PR flow re-emits.
- `OnArchiveMenuClick` sets `bottomSheetState = BottomSheetState.Hidden` synchronously, before
  `launch { interactor.archive(uuid) }`, so an `ArchiveResult.Blocked` outcome never stacks
  `DialogState.ArchiveBlocked` over a still-open sheet. Moving the hide into the result branches is the
  tidier-looking form and is wrong.

### 3.2 Exercise — create / edit (`ExerciseEditScreen`)

```
topbar    ‹ · h1.sm (name, or «Новое упражнение» dim)     no thumb (ED6)
fgrp      Название            .tf
head      ПЛАН ПО УМОЛЧАНИЮ        (i) → sheet          (ED8)
          type toggle, monochrome                        (ED5)
          plan card + .setbar                            (ED1, ED13)
head      ТЕГИ                     2 из 10               counter only where a limit exists
          selected chips ✕ · + тег → sheet               (ED7)
head      ОПИСАНИЕ
          .tf.multi + image beside it                    (D-OPEN-3)
          — §3.1's block in its editable mode, consumed
dock      Отмена · Сохранить                             Save always enabled (§7.3)
```

`2 из 10` renders **only** on the exercise: `MAX_TAGS_PER_EXERCISE = 10` lives in
`feature/exercise`'s `ClickHandler`; `feature/single-training` has no limit. Showing it there
would be a lie.

**The create-tag action is checked twice, and both checks are at landing time.** `createTag` returns the
**existing** row for a name that already exists (`TagRepositoryImpl.create` → `TagDao.findByName`,
`WHERE name = :name COLLATE NOCASE`), so both editors' success arms re-check
`tags.any { it.uuid == tag.uuid }` before chipping — the persisted links dedup on Save and the draft
must agree. On the exercise the `MAX_TAGS_PER_EXERCISE` check also runs twice: once at dispatch, once
where the chip actually lands, because two rapid creates both pass the first while the first write is
in flight.

**WEIGHTED→WEIGHTLESS: the screen's wipe is local, the cascade is in the repository.**
`processTypeChangeConfirm`'s `adhocPlan.map { it.copy(weight = null) }` clears the DRAFT only. An
existing exercise's weights also sit on every `training_exercise.plan_sets` row that references it,
and nothing on this screen reaches those: `ExerciseRepositoryImpl.saveItem` clears them from the
referencing rows whenever the saved type is `ExerciseTypeDataModel.WEIGHTLESS`, in the same
transaction as the save. The confirm sheet only decides whether the user accepts losing them.

The image entry point is **beside the description** — not in the top bar (ED6 stands, the thumb
is deleted), not among the plan and not among the tags. The placement is the statement: the image
is optional and descriptive, so it sits with the other optional descriptive thing.

**This block is not built here.** It is §3.1's description-plus-image component in its editable
mode — one component, two hosts. S2 builds it, S3 consumes it, and S3 does **not** rebuild
it; that makes S3's dependency on S2 a code dependency, not an ordering one (§6). The
placeholder icon travels with the block, so the editor does not carry its own.

### 3.3 Training — read (`TrainingDetailScreen`)

```
topbar  ‹ · h1.sm name · ⋮
meta    tags, one line
head    УПРАЖНЕНИЯ                3
cards   collapsed cards: .ord + title + .plan-line + .chev        (ED9)
head    ОПИСАНИЕ                                                  (D-OPEN-9, amended below)
        description, absent when blank
head    ИСТОРИЯ                   2 СЕССИИ                        (absent with the rows at zero sessions — S8)
list    ruled rows
dock    Изменить (128dp) · Начать сессию                          (ED10)
```

**AMENDED (PR-C): the frame gains the description block, between the cards and `ИСТОРИЯ`.** The
first draft of this frame omitted it, and the omission made the training's description
**write-only** — the editor kept `.fgrp Описание` and nothing rendered it — which is the exact
state D-OPEN-9 was ruled against on the exercise. The block is the exercise's own, in its
description-only form (a training has no image, so the block reduces to its text half), and the
same rule rides with it: **a section with nothing in it does not render.**

### 3.4 Training — edit (`TrainingEditScreen`)

Each exercise is a card, **collapsed by default** (ED14). Collapsed head = ordinal, type glyph,
name, `.plan-line` summary, drag handle, `✕` — the drawn `#s-past` form, plus the two controls the
editor adds. Expanded body = the plan card's rows + `.setbar`. **No type toggle inside** — type
belongs to the exercise, not to a training-scoped editor, which is exactly what `PlanEditorBody`'s
`onTypeChange = null` already encodes. `.addex` below the list.

Entering the editor you see the **whole list**; you expand the one you mean. All-open makes a long
training unscannable, which is why D-OPEN-7 reversed this section's earlier "All cards open".

**An exercise inserted from the picker opens; the rest stay collapsed (D-OPEN-8).** Collapse-by-
default governs *scanning* an existing list. An insert is an addressed gesture whose next step is
the plan — and the inserted card has no plan yet — so it opens where it lands. Inserting several at
once opens **the first only**.

**Shipped structure of this editor.**

- `State.expandedExerciseUuids` is Store-owned rather than `remember`ed inside
  `TrainingExerciseCard`, because the insert-opens rule above is written by the handler and a
  card-local `remember` could not see the insert.
- Card head, three gestures with three outcomes: the head `Row`'s `clickable` is expand; `✕` is an
  `IconButton` whose own clickable node consumes the tap outright; the drag handle's `Box` carries
  **only** the long-press drag detector (`dragHandleModifier`), so a long press starts the drag and
  cancels the head's tap while a plain tap deliberately falls through to expansion. Both children are
  48dp boxes (`AppDimension.iconXl`) rather than their 18dp glyphs — the gesture sits on the container
  because a bare `pointerInput` gets none of `IconButton`'s minimum-touch-target expansion.
- `processPickerConfirm` filters `resolved` against **latest** state inside `updateStateImmediate`,
  never against the state the picker opened over: `interactor.resolveExercises` is async and a removed
  card's undo action can restore that exercise while the query is in flight, and
  `training_exercise_table`'s composite primary key (`training_uuid`, `exercise_uuid`) makes the
  duplicate unwritable at Save.
- An emptied plan draft normalizes back to `null`, never `persistentListOf()` — the write-back in
  `processExercisePlanAction` is `nextDraft.takeIf { it.isNotEmpty() }`, and `processPickerConfirm`
  inserts new cards with `planSets = null` for the same reason. `plan_sets IS NULL` is the persisted
  attached-with-no-plan shape, an empty list is a third value the row never stores, and the dirty
  signature compares this value directly — a lingering `[]` reads dirty forever.
- `interactor.saveTraining(snapshot, plans)` commits the training row and every listed exercise's plan
  in a **single** repository transaction, so a failure anywhere leaves nothing behind one save confirmation.
  That single transaction is also what makes plans editable on a not-yet-saved training (ED1): the
  plan writes land on the `training_exercise_table` rows the same transaction just wrote.
- `State.Snapshot.exercises` holds whole `TrainingExerciseItem`s while `Snapshot.matches` compares
  only `signature() = Triple(exerciseUuid, position, planSets)` — the storage is wider on purpose,
  because a signature DETECTS a change and cannot UNDO one. `planSets` is in the signature since the
  plan became an inline edit (ED1): a plan edit with no baseline echo must read as `hasChanges`, or
  back pops over an unsaved plan without the discard sheet. Name, type and tags are deliberately out —
  they belong to the exercise, are edited on its own screen, and a refresh of them arriving from there
  is not an unsaved edit to THIS training.
- `State.applySnapshotOrPop` therefore assigns `exercises = snapshot.exercises` whole, never the
  current list filtered and re-sorted: filtering can only REMOVE, so an exercise the edit removed would
  have nothing to come back from, and re-sorting moves rows without rewriting `position`, which this
  screen renders as `"${position + 1}."`. The same call clears `expandedExerciseUuids` and
  `pendingSetRestores` — expansion is part of the restored form, and a stash belongs to the dead draft.

---

## 4. Deletion and undo (ED11)

Infrastructure exists: `AppSnackbarModel(message, actionLabel, action)` and
`SnackbarManager.showSnackbar`. Nothing further is needed for the *set* case.

| Action | Confirmation | Undo | Note |
|---|---|---|---|
| `− подход` | **none** | snackbar, `Отменить` | session already does this (`session-v3f` L431) |
| `✕` — remove from this training | **none** (D-OPEN-11) | snackbar, `Отменить` | removes it from **that training only** (D-OPEN-2); the entity is untouched |
| `⋮` — delete permanently | **sheet** (`#sh-del`, form 3) | snackbar, `Отменить` | the only irreversible act on the screen, and the only one that confirms |

**"Dialog" is read as a sheet — ruled (D-OPEN-1).** §7.4 leaves no dialog primitive in this
language and none is added. The one confirmation above is an `AppBottomSheet`.

**No confirmation on `✕` — ruled (D-OPEN-11).** The editor commits nothing until Save, so the
removal is already protected three ways: undo in the snackbar, `Отмена` on the dock, and the fact
that the draft is unsaved until Save. A fourth sheet would fire once per exercise while you edit a
list of them. The confirmation stays reserved for the irreversible case — permanent delete from the
`⋮` menu — which narrows D-OPEN-2's earlier "confirmation sheet + undo snackbar" on this row.

**Which "delete an exercise" — ruled (D-OPEN-2).** The `✕` in the card head removes the exercise
from **that training only**; it does not touch the entity. Permanent deletion of the entity stays
on the `⋮` menu. The two read the same in ED11's rule and cost differently, which is why they are
separate rows above.

**The mechanism, for every undoable delete: deferred — ruled (D-OPEN-2).** Nothing is deleted
while the snackbar lives. The order is strict and it *is* the rule:

```
timer expires → snackbar dismissed → only then the delete commits
```

Never delete first and undo by re-inserting.

**MEASURED (PR-C): the expensive with-history case this section once reasoned about does not
exist.** The paragraph that stood here weighed a rejected payload-retention undo against "an
exercise with history — the exercise, its tag links, its plan rows and its logged sets", which
presumes a with-history delete is possible. The schema forbids it: `PerformedExerciseEntity`'s
FK to `ExerciseEntity` is `onDelete = RESTRICT` (`PerformedExerciseEntity.kt:24`) and
`TrainingExerciseEntity`'s is too (`TrainingExerciseEntity.kt:24`) — CASCADE runs only toward
the session and training parents (`:18` in each) — so an exercise with any performed row or any
plan row cannot be deleted at the SQLite level, and the only deletable exercise is one with
neither: no history, nothing expensive to retain. What the deferred mechanism costs is only what
it always cost: "deleted" is a UI state the DB does not share while the snackbar lives.

**The same RESTRICT reaches the session's ad-hoc cleanup.** `ExerciseDao.deleteIfAdhocOrphan(uuid)`
deletes only when the row is absent from `performed_exercise_table` **and** from
`training_exercise_table`, and the second check is load-bearing: `training_exercise_table` carries
`onDelete = RESTRICT` on `exercise_uuid`, so deleting a still-planned exercise throws
`SQLiteConstraintException` and takes the whole enclosing transaction down with it — silently
resurrecting the performed row and sets the user just deleted. An ad-hoc session reaches exactly that
state, because `createAdhocSession` and `addExerciseToActiveSession` both insert plan rows even for an
ad-hoc training. Pinned by `SessionRepositoryImplRemoveExerciseDbTest`.

**A deferred delete that loses its process is not committed — ruled (D-OPEN-10).** The row
survives. Committing at next launch would be a deletion the user never saw complete and never
confirmed; the opposite error — the item is still there — is **visible and repeatable**, and the
user simply deletes it again. It also spares the alternative's cost: a persisted queue of pending
operations, replayed at startup, for a five-second window.

**How the undos are shipped.** The toasts are app-level (`SnackbarManager`) and outlive the draft
they edited — Save or Cancel can end that draft, and Edit can start a new one, while the undo action is
still on screen. Three pieces of `State` keep a stale one from landing.

- **`draftEpoch`** — bumped on every entry into `Mode.Edit` (`ClickHandler.processEditClick`), carried
  out on `Event.ShowSetRemovedUndo` / `Event.ShowExerciseRemovedUndo`, forwarded verbatim by
  `ExerciseGraph` / `SingleTrainingGraph` into `Action.Click.OnUndoSetRemove` /
  `OnUndoExerciseRemove`, and re-checked in the handler. The guard is one disjunction, duplicated per
  handler: `isSaving || mode !is Mode.Edit || action.draftEpoch != current.draftEpoch`. The epoch
  clause is the only one that blocks a **re-entered** draft (mode is `Edit` again there); the mode
  clause is the only one that blocks a save's **flip to Read** (the epoch still matches there). Drop
  either and the code still compiles. Pinned in both features' `ClickHandlerTest` by `a stale set undo
  after save flipped to read edits nothing` and `a stale set undo does not edit a re-entered draft`.
- **`isSaving`** — the interval where the save's snapshot is already captured and the write has not
  landed. Set when Save dispatches, cleared on every outcome (the success flip to Read and the
  failures that keep the draft alive — `SaveOutcome.DuplicateName`, `SaveOutcome.ImageSaveFailed`, the
  `launch` `onError` arm) and defensively on Edit entry, so a flag orphaned with a dead draft cannot
  gag the next one. While set it refuses two **opposite** things: an undo (the restored row would reach
  the screen and miss the database) and a rollback — Back / Cancel (a create's `POP_SCREEN` would
  double-pop under the save's own Back), the discard confirm (its own copy of the check, because the
  confirm is a second action dispatched after the sheet was raised and a create's `POP_SCREEN` never
  reaches the flip choke point) and the flip to Read (a rollback there would leave `originalSnapshot`
  holding the saved values while the visible fields show reverted ones).
- **`pendingSetRestores`** (training editor only) — both removals queue toasts, so a set toast's
  the undo action can fire after the exercise card itself was removed. `processUndoSetRemove` then finds no
  card and stashes a `State.PendingSetRestore(exerciseUuid, set, index)` rather than dropping the
  restore, which would lose the row when BOTH undos are tapped. The captured index is still exact
  because the absent card's plan is frozen while it is gone. `processUndoExerciseRemove` applies that
  exercise's stashes in tap order when the card comes back; a picker insert of the same uuid and the
  exercise undo's already-back branch both **discard** them (a fresh card owes the dead removal chain
  nothing, or a later remove-and-undo would resurrect the old set); the list is cleared with the draft
  on Edit entry and in `applySnapshotOrPop`.

A set restored by undo must re-enter the weightless invariant: `processUndoSetRemove` rewrites it to
`action.set.copy(weight = null)` when the type is `ExerciseTypeUiModel.WEIGHTLESS`, because the
type-change wipe only runs over rows PRESENT in the draft and a row riding its toast is absent — while
`saveItem` strips the weight in the DB regardless, so a weight the in-memory snapshot keeps diverges
on the next reload. Pinned by `an undo restored across a type switch re-enters weightless`.

**GUARD — the deferred permanent delete may not ride the screen's event flow.**
`processConfirmPermanentDelete` deletes nothing: it hands the `AppSnackbarModel` to
`SnackbarManager.showSnackbar` directly and pops the screen on the next line, with the commit as
`onDismissed = { interactor.permanentlyDelete(uuid) }` and a deliberately empty `action` — declining a
delete that has not run is doing nothing. It must go straight onto `SnackbarManager` and never through
the Store's event flow: the pop is the next statement, and a screen-scoped event dies with its
collector (buffered or subscriber-less, silently either way) while carrying the COMMIT. The closure
captures the **interactor** — app-scoped repositories underneath — never the Store, whose scope dies
with the pop. No `interactor.permanentlyDelete` call may appear in this method outside `onDismissed`.
Pinned by `confirm permanent delete defers - nothing runs until the commit`.

**What makes D-OPEN-10 exact: `resolveSnackbarOutcomeOrRequeue`.** `SnackbarManager`'s queue does NOT
replay — its channel delivers once — and the collector is a `LaunchedEffect` that dies with its
composition. Without the requeue, an activity recreated under a visible toast drops the model with
NEITHER callback run, and a deferred delete's confirmed commit silently never happens while the
process is still alive. The host therefore puts the model back on the queue, carrying its ORIGINAL
generation epoch, whenever it dies between taking the model off the queue and completing the outcome
routing — so only PROCESS death may drop it, which is D-OPEN-10's shape. The requeue covers only
models held before the outcome is known: a commit that BEGAN always finishes, because
`resolveSnackbarOutcome` runs `onDismissed` under `NonCancellable`, so a requeued model is one whose
undo window genuinely never closed. A callback throwing `CancellationException` of its own still
escapes and requeues — that is the collector's stop signal, not an outcome.

---

## 5. Decisions

**No decision remains open. Every step, S1 through S8, is startable.**

D-OPEN-1..11 are all ruled: 1..7 in the first pass, and 8..11 — the decisions those rulings
themselves created — in the second. The rows stay, each with the question it asked and the ruling
that closed it, because later steps cite the ids. The `Blocks` column records which step each one
was holding; §6 says which PR that step now ships in.

| # | Status | Decision, and the ruling | Blocks |
|---|---|---|---|
| **D-OPEN-1** | **RULED** | dialog vs sheet for delete confirmation. → **Sheet.** §7.4 stands; **no dialog primitive is added** to this language. | S7 — unblocked |
| **D-OPEN-2** | **RULED**, both halves | which "delete an exercise", and deferred-delete (a) vs retain-and-re-insert (b). → **Scope:** removing an exercise from a training removes it **from that training only**; confirmation sheet + undo snackbar — **since narrowed by D-OPEN-11 to undo snackbar alone, no confirmation.** Cite both rows, never this one alone. → **Mechanism, for every undoable delete: deferred (a).** Nothing is deleted while the snackbar lives; the order is strict and it *is* the rule — timer expires → snackbar dismissed → only then the delete commits. **Never delete first and undo by re-inserting.** ED11 carries this as its mechanism sentence. | S7 — unblocked |
| **D-OPEN-3** | **RULED** | **where the image entry point lives now that ED6 removed the thumb.** #213 shipped the thumb on the **editor only** — `ExerciseTopBarThumb` has exactly one call site, `ExerciseEditScreen.kt:78`; the read screen's trailing slot is the `⋮` `AppIconButton` and its image affordance is `ExerciseHero` in the scrolling body, so ED6's read half is already true at HEAD. The photo, the viewer and the source picker all still exist. → **The image is available on both read and edit, and its entry point sits BESIDE THE DESCRIPTION** — not in the top bar, not among the plan, not among the tags. Its placement is what states that it is optional and descriptive. **The thumb deletion (ED6) stands.** | S3 — unblocked |
| **D-OPEN-4** | **RULED** | orphan tags. The symbol with **zero callers anywhere** is `TagRepository.delete` (`TagRepository.kt:16`); `TagDao.delete(uuid)` has exactly one production caller, `TagRepositoryImpl.delete` (`TagRepositoryImpl.kt:53`), which nothing calls. Nothing in the app ever deletes a tag, and `Создать` writes the dictionary immediately, before the exercise is saved. → **Auto-prune.** A tag with no remaining links is deleted from the dictionary — shipped as `TagDao.deleteOrphans()` inside both save transactions, which this ruling's own in-transaction ordering forced; the per-uuid `TagRepository.delete` chain is deleted rather than left callerless (B-E2's closure note has the derivation). A tag editor screen showing each tag's links is a **future item, not this arc** — recorded as **B-E5**. | S6 — unblocked |
| **D-OPEN-5** | **RULED** | dashed `--hair-s` as a control outline (`+ тег`, `.addex`) measures **1.52 dark / 1.35 light** against 3.0. → **Keep the dashed `--hair-s` outline.** The **label** identifies the control; the dash is decoration and owes no contrast threshold. Same answer for `+ тег` and `.addex`, as the row required. The measurement and this reasoning are recorded here so the pair is not re-litigated. | S6 — unblocked |
| **D-OPEN-6** | **RULED** | read card and edit card are now visually near-identical. Intended, or does read drop the chip / sit on `surfaceTier1`? → **Identical.** No chip removal, no tier change. You read the plan in the shape you will perform it. | S2 — unblocked |
| **D-OPEN-7** | **RULED**, and it **reverses §3.4** | collapsing cards in the training editor. → **Collapsed by default.** Entering the editor you see the whole list; you expand the one you mean — all-open makes a long training unscannable. The collapsed form is the drawn one: ordinal, type glyph, name, `.plan-line` summary, plus the head's drag handle and `✕`. §3.4's "All cards open" is struck; citable as **ED14**. | S4 — unblocked |
| **D-OPEN-8** | **RULED** | a newly added exercise has **no plan**. Does it open on insert, or stay collapsed like the rest (ED14)? → **It opens; the rest stay collapsed.** Collapse-by-default governs **scanning** an existing list; an **insert is an addressed gesture whose next step is the plan**. Inserting several at once opens **the first only**. | S4 — unblocked |
| **D-OPEN-9** | **RULED** | the read screen draws **no description block** today. If the image sits beside the description (D-OPEN-3), read either **gains a description section** or **keeps the image as `ExerciseHero`**. The gap this sits on: the drawing's read frame shows **no image and no description at all**, while `ExerciseHero` ships an image today and D-OPEN-3 ruled the image must be available on read — so an S2 built strictly to the drawing would **delete the image from read, against that ruling**. The omission is a gap in the drawing, not a ruling. → **Read gains a description block, with the image beside it** — the same pairing as the editor. **`ExerciseHero`'s role is replaced, not kept.** Otherwise "beside the description" would hold on one screen of two, and a description that can be typed and never read is a field with no reader. **The ruling is per-OBJECT, not per-screen (PR-C): a description without a reader is a defect wherever it appears** — which is why §3.3's frame gained the training's description block when its own omission reproduced the exact state this row was ruled against. | S2 — unblocked |
| **D-OPEN-10** | **RULED** | what happens to a **pending deferred delete when the screen or the process dies inside the window** — commit, or drop? Leaving it undefined makes it a bug, not a default. → **Not committed. The row survives.** Committing at next launch would be a deletion the user never saw complete and never confirmed; the opposite error — the item is still there — is visible and repeatable. It also spares a persisted queue of pending operations. | S7 — unblocked |
| **D-OPEN-11** | **RULED**, and it **narrows D-OPEN-2** | with a confirmation sheet on `✕`, and the editor committing nothing until Save, the removal is protected **three times** (confirm, undo, Cancel). Is the confirmation kept? → **No confirmation sheet on `✕`. Snackbar with undo only.** The action is already protected three ways — undo, `Отмена`, and the unsaved draft — and the sheet would fire once per exercise in the list. **The confirmation sheet stays reserved for the irreversible case:** permanent delete from the `⋮` menu. §4's table carries the three true confirmations; ED11 is reworded to match. | S4 — unblocked |

---

## 6. Four PRs, eight steps

**The unit of review is a stage: one stage = one PR.** The eight items S1..S8 are **commits**, not
PRs. Their ids and their content are unchanged — what changed is how they are submitted. Four
branches, four reviews, four device passes.

| PR | What it is | Steps, in commit order | Merged |
|---|---|---|---|
| **PR-A** | foundation | S1, S2 | #214, `4482e310` |
| **PR-B** | the arc's heart | S3, S4 | #215, `2ec74acb` |
| **PR-C** | periphery | S5, S6, S7 | #216, `8e381813` |
| **PR-D** | states and close | S8, then the consolidated regression pass | this PR — S8 at `3c095cdd`, the pass's one fix at `392296e2` |

**Dependencies are unchanged and are now satisfied by order:**

- **S2 after S1**, in the same branch — PR-A.
- **S3 and S4 after PR-A is merged.** PR-B branches from the merge, not from an unmerged PR-A.
- **S8 after PR-A and PR-C**, which PR-D's position gives it.

PR-D's second half is the arc's **consolidated regression pass**: every screen the arc touched
re-compared against the drawing in one sitting, every golden the arc recorded re-read rather than
re-recorded, and one on-device run across the drawn screens. It is the only place the arc is
checked whole; the three PRs before it each see only their own screens.

**S3 depends on S2 in code, not merely in order.** The description block does not exist before
S2, and S3 imports it rather than writing a second copy (§3.1, §3.2) — so S3 does not compile
against a tree without S2. That is why the S2/S3 seam is also the PR-A/PR-B seam: the code
dependency crosses a merge, where it is a fact rather than a convention. Contrast S1, which is an
ordering dependency only: the type toggle exists at HEAD and S1 restyles it, so S3 would build
either way and would simply draw the old toggle.

The step table keeps its own `Depends on` column so a step read on its own still states what it
needs.

**All eight steps are SHIPPED.** S1/S2 in PR-A (#214, `4482e310`); S3/S4 in PR-B (#215,
`2ec74acb`); S5/S6/S7 in PR-C (#216, `8e381813`); S8 in PR-D (`3c095cdd`, plus the regression
pass's ED4 fix `392296e2`). The table keeps its planning form because later rows cite it.

| Step | Content | Depends on |
|---|---|---|
| **S1** | `TypeToggle` → monochrome `.tabs` grammar (ED5). `AppSegmentedControl` **is** the text variant (`items: ImmutableList<String>` → `Text`), with `AppSegmentedIconControl` as its sibling in the same file. #191 left the text form untouched — 6dp, no selection semantics — so *collapse onto it* means bringing it up to the `.tabs` grammar, not choosing between two controls. | — |
| **S2** | Read-only set-row card extracted to `core/ui/plan-editor`; `ExerciseDetailScreen`'s `DefaultPlanSection` / `PlanCard` / `PlanLine` / `PlanValue` rebuilt onto it. Type onto the section head, tags to one `.meta` line (ED2, ED12). Read card and edit card are identical (D-OPEN-6). **Read gains the `ОПИСАНИЕ` block with the image beside it, replacing `ExerciseHero`'s role** (D-OPEN-9) — §3.1 records that the drawing omits both blocks and that building strictly to it would delete the image from read. **S2 owns that block**: one component, read-only and editable modes, and the placeholder icon travels with it. | — |
| **S3** | Exercise editor: inline plan, section rhythm, placeholders out, `TypeChipReadOnly` out, thumb out, `i` sheet in, image entry point beside the description (ED1, ED3, ED4, ED6, ED8, ED13, D-OPEN-3). **Consumes S2's description block in its editable mode; does not rebuild it.** Deletes the exercise-side route symbols from §2, whose three measurements (the two `DefaultPlanSection`s, `adhocPlanSummaryLabel`'s single read, the thumb's single call site) are settled — do not re-derive them. | S1 (ordering), **S2 (code)** |
| **S4** | Training editor: row → card, collapsed by default with the plan body inside on expand (ED14); an exercise inserted from the picker opens, and a multi-insert opens the first only (D-OPEN-8). `✕` removes from this training with an undo snackbar and **no confirmation** (D-OPEN-11). Route symbols deleted (ED1), `Action.Common.Reload` among them — §2 records it has no other dispatch site. | S3 |
| **S5** | Training read screen: cards vs list, `Изменить` to the dock (ED9, ED10). | — |
| **S6** | Tags: one kit component, the sheet, the `+ тег` chip (dashed `--hair-s` kept, D-OPEN-5), the counter where a limit exists (ED7). Auto-prune on the last link (D-OPEN-4) — `TagDao.deleteOrphans()` inside both save transactions, closing B-E2 (whose row records why the repository method went instead of gaining a caller). | — |
| **S7** | Deletion and undo (ED11): the one sheet confirmation on permanent delete (D-OPEN-1, D-OPEN-11), removal scoped to the training (D-OPEN-2), deferred delete throughout, and **nothing committed when the process dies inside the window** (D-OPEN-10). | — |
| **S8** | States and clamps: no record, empty history, weightless read, empty plan on read; single-line ellipsis on `.prhero`'s meta line. The pushed-bar title is **not** in scope — it already clamps (B-E4). | S2, S5 |

`feature/plan-editor` survives all eight steps and all four PRs (B-E1).

---

## 7. Gates

Two units now, and they are not the same unit. §6 makes a PR four commits wide; that changes which
gate runs where, and nothing about how hard each one is.

**Per commit — unchanged, and it matters *more* now, not less.** Compile · detekt with **zero
suppressions** · unit tests · Paparazzi goldens in both themes · bisect-green · cyclic-proof. Every
step commits green **on its own**. A red commit in the middle of a four-commit branch is still a
bisect landmine after the merge: merging does not smooth it over, and `git bisect` will land on it
months from now with no memory of why it was allowed. "The PR was green" is not the property being
bought here.

**Per PR — review, the §13 element-by-element comparison against the drawing, and the on-device
pass.** One branch, one review, one device pass. The comparison covers **every screen-touching
commit in that PR** and is attached **once**, to the PR, not per commit.

Carried verification discipline, restated because every one of these has already produced a false
green in this project:

- `--rerun-tasks --no-build-cache`. `FROM-CACHE` is not "executed".
- `--stop` before measuring anything built in the same invocation.
- detekt and tests as **separate** invocations — concurrent runs raced the filesystem.
- every gate proven in **both** directions: it fires on the violation and is silent on the clean tree.
- a golden locks in what **is**, not what **should be**. Look at each new golden; recording one and
  reading one are different acts (§7.10a caught `+ + Добавить` exactly this way).
- **This document wins over the drawing only where a row's `Overturns` cell states the reason.
  Where it merely *differs*, that is a transcription defect and the drawing wins.** A row that
  names what it overrules has been thought about; a row that quietly disagrees has not, and the
  header's "this document wins" was never a licence for the second kind. ED5 is the witness: its
  `Overturns` cell names the **build**, so its `textSecondary` overruled nothing — it was a slip
  read as a ruling, and it shipped to a screen outside this arc before anyone checked
  `pass2d.html:142`.

New goldens this arc: type toggle (2 states × 2 themes), read-only set card (weighted / weightless
/ empty × 2), editor plan card empty state, tag row (selected / empty × 2), training exercise card
(collapsed with plan / collapsed with no plan / expanded × 2, ED14), description block — one
component, so **both** its modes (read-only with image / read-only with the placeholder / editable
× 2, D-OPEN-9).

**The shared plan-editor body is gated in `core/ui/plan-editor` itself, not in either host**, because
neither host can photograph it: the exercise editor's whole-screen frame scrolls it off the bottom of a
single Paparazzi viewport, and the full-screen `feature/plan-editor` route's module has no goldens at
all. `PlanEditorBodyGoldenTest` shoots `weightedDraft`, `weightlessDraft` and `emptyDraft` in
`LOCALE_RU` — the empty hint and both foot labels are strings a Russian user actually sees, and the
default `en` frame cannot fail on them. `emptyDraft` is the control and the second half of the foot's
contract: with no rows the remove label is disabled at the drawn `opacity:.35` and the hint takes the
card.

---

## 8. Registry additions

- **B-E1** — `Screen.PlanEditor` survives with one caller (live session). The route, module and
  `planEditorSavedAttr` contract cannot be deleted until the session edits its plan inline. The
  later deletion arc inherits more than the three consumer features: the route is also referenced
  by `AppNavigationHost.kt:120` (`.reportScreenPlace<Screen.PlanEditor>()`, production) and by two
  test files outside those features — `app/app/.../PlanEditorExtensionIdentityTest.kt` and
  `core/ui/mvi/.../SavedStateHandleNavigationResultTest.kt` — on top of the feature-side
  `NavigationHandlerTest`s that go with their own features.
  **After PR-B the surviving caller is the only caller in either mode.** Deleting the
  exercise-side entry point left `PlanEditorStoreImpl.toMode`'s `State.Mode.Exercise` arm
  unreachable in production: the sole construction of `Screen.PlanEditor.Existing`
  (`live-workout/.../NavigationHandler.kt:26`) is fed by `Action.Navigation.OpenPlanEditor`, whose
  `performedExerciseUuid: String` is non-null and comes from `LiveExerciseUiModel`, where it is
  also non-null — so `performed != null` always wins and `Mode.Exercise` is only ever reached from
  tests and a preview. It still compiles, so no gate reports it. Recorded here so the later
  deletion arc does not mistake a dead branch for a second consumer it must preserve.
  **CONFIRMED at the arc's close (PR-D) — the census, measured, `Screen.PlanEditor` by word
  boundary plus every `feature.plan_editor` import outside the module.** Production: **one**
  route construction, `live-workout/.../NavigationHandler.kt:26` (fed by that feature's own
  `Action.Navigation.OpenPlanEditor` — `ClickHandler.kt:357`, `LiveWorkoutStore.kt:225`); **one**
  return bridge, `LiveWorkoutGraph.kt` (`planEditorSavedAttr`, two lines); **two** host
  references, `AppNavigationHost.kt` (the `planEditorGraph` import and
  `.reportScreenPlace<Screen.PlanEditor>()`); the definition in `core/ui/navigation/Screen.kt`.
  Tests outside the module: `PlanEditorExtensionIdentityTest`,
  `SavedStateHandleNavigationResultTest`, live-workout's `NavigationHandlerTest` — plus one
  **prose-only** mention in `NavigationLifecycleRegressionTest`'s KDoc that still lists Exercise
  and SingleTraining as reload consumers, stale since PR-B; a KDoc, not a caller. The arc did
  not touch the module; the exercise-side reference that survived PR-B is the kit's
  `PlanEditorBodyAction` (a `core/ui/plan-editor` symbol), not the route.
- **B-E2** — nothing in the app ever deletes a tag; the dictionary only grows. The symbol with zero
  callers anywhere is `TagRepository.delete` (`TagRepository.kt:16`); `TagDao.delete(uuid)` has one
  production caller, `TagRepositoryImpl.delete` (`TagRepositoryImpl.kt:53`), which nothing calls.
  **Closed by S6, and not by the sentence this row first predicted.** This row said auto-prune
  would give `TagRepository.delete` its first caller; D-OPEN-4's own ordering — the prune runs
  **inside the same transaction as the link writes** — put the pruner where those transactions
  live instead: `TagDao.deleteOrphans()`, one set-based statement over both link tables, called
  from `ExerciseRepositoryImpl.saveItem` and `TrainingRepositoryImpl.updateTrainingWithPlans`
  (a sibling repository's method is unreachable inside `useWriterConnection`'s transaction — a
  dispatcher hop off the writer connection). That left `TagRepository.delete` provably
  unreachable, so PR-C deleted the whole per-uuid chain — `TagRepository.delete`,
  `TagRepositoryImpl.delete`, `TagDao.delete(uuid)` and their two DB tests — rather than
  shipping zero-caller API.
- **B-E3** — `AppTagPicker` and `AppDatePickerDialog` ship with zero production consumers
  (carried from extraction §7.11, unchanged by this arc).
  **Half-closed at the arc's close (PR-D), measured:** `AppTagPicker` no longer exists —
  S6's tag rework deleted it (`df703c11`, "one picker, and it lives in a sheet"); the
  zero-consumer component was retired, not consumed. `AppDatePickerDialog` still ships with
  zero references outside its own file — that half carries forward.
- **B-E4** — no clamp is declared for `.prhero`'s meta line; a long training name grows it. The
  pushed-bar title is **not** part of this blocker: `AppTopBar` declares `maxLines = 1` +
  `TextOverflow.Ellipsis` (`AppTopBar.kt:65-66`) and has since the file was introduced.
  **CLOSED by S8, and the premise was true of the plan, not of the shipped hero:** the meta
  line has clamped (`maxLines = 1` + `Ellipsis`) since `PersonalRecordHero` was built
  (`e7577ba7`, PR-A) — the row predates the component and nobody re-measured. What S8 added is
  the **witness**: `recordHeroMetaClamped` ×2 photographs a `date · training` line long enough
  to truncate, and the top-bar clamp was re-confirmed at its current lines rather than assumed.
- **B-E5** — **future item, not this arc.** A tag editor screen showing each tag and its links.
  Opened by D-OPEN-4's ruling: auto-prune deletes a tag the moment its last link goes, which is
  the cheap answer; the screen is the one that lets you see and manage what the dictionary holds.
  Nothing in S6 depends on it.
- **B-E6** — **`syncExercises`'s inherit arm is unreachable in effect, and a green test guards
  it.** `TrainingRepositoryImpl.syncExercises` seeds a newly attached exercise's `plan_sets` from
  the exercise's own `last_adhoc_sets`. Since S4 the training editor saves through
  `updateTrainingWithPlans`, which overwrites `plan_sets` for **every** exercise in the UI list
  later in the same transaction — and a freshly picked exercise carries `planSets = null`. So the
  seeded value never survives its own transaction. The arm's only other route,
  `updateTraining`, has **zero production callers** (29 call sites, all in
  `TrainingRepositoryImplDbTest`), one of which — `updateTraining preserves existing plan_sets
  across re-saves and inherits when newly attached` — passes while asserting behaviour production
  can no longer exhibit.

  **The behaviour is not the defect; the dead code is.** A newly added exercise having no plan is
  ruled twice — D-OPEN-8 states it as the premise for auto-opening the inserted card ("the
  inserted card has no plan yet — so it opens where it lands"), and ED8's sheet tells the user the
  default plan is for performing the exercise **without** a training while the training-scoped
  plan "is set in the training editor". Inheritance would falsify the copy the `(i)` exists to
  show. Recorded rather than cleaned in PR-B: retiring the arm means retiring `updateTraining` and
  rewriting its 29 test call sites, which is a data-layer change wider than the arc's editors.
- **B-E7** — **the archive screen's with-history exercise delete promises a cascade RESTRICT
  forbids, and calls the delete unguarded.** Found by PR-C's F2 measurement, recorded here so the
  next arc inherits it rather than discovers it; the review's brief named it B-E6, which this
  registry had already spent on the row above — next free number taken instead. For an archived
  **exercise** with finished sessions, `PermanentDeleteDialog` renders
  `feature_archive_dialog_permanent_delete_body_with_history` («Также будет удалена N сессия
  истории…») — a promise that is true for **trainings** (sessions CASCADE off the training) and
  was never true for exercises: `performed_exercise_table`'s FK to `exercise_table` is
  `onDelete = RESTRICT` (`PerformedExerciseEntity.kt:24`), so the confirm's
  `ArchiveClickHandler.processDeleteConfirm` → `exerciseRepository.permanentDelete` **throws**,
  inside a `launch` with no `onError` — B17/B21's exact class: the failure surfaces nothing and
  the dialog's promise reads as kept. Sibling scope mismatch, same family:
  `canPermanentlyDeleteImmediately` counts **FINISHED** sessions and **ACTIVE** templates while
  the RESTRICT FKs fire on any session state and on archived templates too, so the app-level
  gate is narrower than the constraint it fronts. **Not this arc's work** — it is the
  archive/all-exercises cluster's (B23's neighbourhood).
- **B-E7, amendment — the same gate fronts S7's deferred delete, and there the throw was a
  crash, not a silence.** Raised by review round 2 (P1): `canPermanentlyDeleteImmediately`
  also gates the exercise screen's delete menu item, so an exercise referenced only by
  archived templates — or by an unfinished session — offers a delete whose commit hits the
  same RESTRICT the row above records. S7 runs that commit inside the app-level snackbar
  collector (`resolveSnackbarOutcome`), and there an uncaught throw does not vanish the way
  the archive screen's `launch`-with-no-`onError` does — it cancels the collector,
  crashes the composition, and takes every later toast in the process with it. The host now
  contains callback failures at the routing (rethrowing only `CancellationException`), which
  degrades this back to B17/B21's recorded silent class until the predicate work lands.
  The predicate itself stays where the row above put it: the archive/all-exercises
  cluster's, not this arc's.
- **B-E8** — **stacked set undos in one card can restore out of order, and index arithmetic
  cannot fix it.** Raised by review round 3 (P2) on the queued «Отменить» toasts. Each undo
  re-inserts its row at the index captured at removal, and captured indices live in DIFFERENT
  list frames: remove B, then A, then C from `[A,B,C,D]`, undo in toast order, and the last
  undo needs «a row was restored at index 0» to shift C right when that row was B and to
  leave A's spot alone when it was A — the two events are byte-identical in index terms, so
  no transform over indices alone can tell them apart. Exact composition needs stable row
  identity through the draft, and `PlanSetUiModel` deliberately carries none (weight, reps
  and type ARE the row); the exercise-card undo has the same ceiling — `position` is
  reindexed on every removal. Adding identity to plan rows is a `core/ui/plan_editor` model
  change that ripples through every plan surface, not a review-round edit. Recorded instead:
  the single-outstanding undo — the drawn affordance — is exact; stacked undos restore every
  row with its values intact and possibly the order swapped, in the DRAFT only, where the
  screen shows exactly what a later Save would persist. The undo handlers' KDocs cite this
  row.
- **B-E9** — **the training's own permanent delete never received ED11's deferred
  mechanism.** Raised by review round 11 (P2, the `@claude` pass).
  `feature/single-training`'s `ClickHandler.processPermanentDeleteConfirm` confirms through
  the sheet and then deletes immediately inside `launch {}` — no snackbar, no undo, no
  deferral — while ED11 states the mechanism for «Permanent deletion of the entity (`⋮`)»
  generically and S7 ships it for the exercise read screen
  (`processConfirmPermanentDelete` hands the app-level host a commit lambda). Nothing in
  the schema blocks the training: sessions CASCADE off the training row — B-E7's row
  records that asymmetry — so a deferred commit cannot hit the RESTRICT that gates the
  exercise cluster. The flow is PR-B's shipped machinery, kept by PR-C's §1a row 8 as
  «existing gate, kept»: S5's verdict measured the MENU (ED10's two items, the
  `canPermanentlyDelete` gate) and never re-measured the confirm's mechanism against ED11.
  Recorded rather than retrofitted: grafting the app-level snackbar custody onto the
  training's commit is S7-family work on PR-B's flow, not a review-round edit — Ilya
  places it (PR-D or a follow-up).
  **At the arc's close: still open.** PR-D's brief did not place it, so the arc ends with the
  training's permanent delete outside ED11's mechanism (the row above and ED11's own shipped-as
  note both point here). With the four PRs done, "PR-D or a follow-up" has resolved to a
  follow-up — the placement is still Ilya's.

---

## 9. What the drawing did not carry

The arc is closed. Four things the mockup pass reliably failed to specify, so the next arc
budgets for them instead of discovering them:

1. **States.** No-record, empty history, weightless read, empty plan on read — none drawn; all
   four resolved by one undrawn rule (a section with nothing in it does not render), and only in
   S8, the arc's last commit.
2. **The training's description.** §3.3's first frame omitted it, silently making the editor's
   field write-only — D-OPEN-9's per-object re-ruling restored it in PR-C.
3. **Order.** PR-B shipped the training editor out of ED3's sequence and §13's element-by-element
   comparison passed — the comparison verifies presence more reliably than sequence, which is why
   PR-D ran a dedicated six-surface ordering pass (result: clean).
4. **ED5's resting label.** A colour with no `Overturns` referent shipped once before anyone
   checked `pass2d.html:142` — a drawing overrules a row that does not name what it overrules
   (§7), and a transcription slip reads exactly like a ruling until measured.
