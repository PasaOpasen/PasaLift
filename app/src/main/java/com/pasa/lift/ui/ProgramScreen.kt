package com.pasa.lift.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.DomainResult
import com.pasa.lift.domain.ExerciseAvailability
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.PlannedSet
import com.pasa.lift.domain.ProgramEditorRules
import com.pasa.lift.domain.LoggedSet
import com.pasa.lift.domain.PlannedExercise
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.ProgramRules
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.SessionProgress
import com.pasa.lift.domain.SessionSetAdjuster
import com.pasa.lift.domain.SetCompletion
import com.pasa.lift.domain.SetKind
import com.pasa.lift.domain.TrainingWeek
import com.pasa.lift.domain.WeightAccounting
import com.pasa.lift.domain.WeightMath
import com.pasa.lift.domain.WorkoutDraft

private data class SetDraft(
    val kind: SetKind,
    val weightText: String,
    val reps: Int?,
    val rpe: Double?,
    val usesAddedLoad: Boolean,
    val completed: Boolean = false,
    val targetRpe: Double? = null,
    val adjustedHint: String? = null,
)

@Composable
fun ProgramScreen(
    viewModel: PasaLiftViewModel,
    modifier: Modifier = Modifier,
    onCreateProgram: () -> Unit = {},
    onEditProgram: () -> Unit = {},
) {
    val state = viewModel.state
    val programs = state.snapshot.programs
    val active = state.snapshot.activeProgram
    val program = active?.block
    var replaceKey by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var renameOpen by remember { mutableStateOf(false) }
    var renameName by remember { mutableStateOf("") }
    var copyOpen by remember { mutableStateOf(false) }
    var copyName by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var historyOpen by remember { mutableStateOf(false) }
    var skipConfirm by remember { mutableStateOf(false) }
    var recordPreview by remember { mutableStateOf<List<LoggedExercise>?>(null) }
    var extraPicker by remember { mutableStateOf(false) }
    var editingWorkoutId by remember { mutableStateOf<String?>(null) }
    var replaceCurrent by remember { mutableStateOf<Int?>(null) }
    var addCurrent by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val completedCount = state.snapshot.diary.workouts.count { workout ->
        workout.completed && (active == null || workout.programId == null || workout.programId == active.id)
    }
    val weekExpanded = remember(active?.id, completedCount) { mutableStateMapOf<Int, Boolean>() }
    val dayExpanded = remember(active?.id, completedCount) { mutableStateMapOf<String, Boolean>() }
    val week = program?.weeks?.getOrNull(state.snapshot.currentWeekIndex) ?: program?.weeks?.firstOrNull()
    val session = week?.sessions?.getOrNull(state.snapshot.currentSessionIndex)
    val storedDraft = state.snapshot.workoutDrafts.firstOrNull { draft ->
        draft.programId == active?.id &&
            draft.weekIndex == state.snapshot.currentWeekIndex &&
            draft.sessionIndex == state.snapshot.currentSessionIndex
    }
    var note by remember(active?.id, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, state.revision) {
        mutableStateOf(storedDraft?.note.orEmpty())
    }
    var drafts by remember(active?.id, session, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, state.revision) {
        mutableStateOf(initialDrafts(session?.exercises.orEmpty(), storedDraft, state.exercises))
    }
    var extraName by remember(active?.id, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, state.revision) {
        mutableStateOf(storedDraft?.extraName.orEmpty())
    }
    var extraWeight by remember { mutableStateOf("") }
    var extraReps by remember { mutableStateOf<Int?>(5) }
    var extraRpe by remember { mutableStateOf(RpeScale.DEFAULT) }
    var extraSets by remember(active?.id, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, state.revision) {
        mutableStateOf(storedDraft?.extraSets?.map { it.toDraft(null) }.orEmpty())
    }
    var currentWorkoutOpen by remember(active?.id, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex) {
        mutableStateOf(true)
    }

    fun persistDraft(
        nextDrafts: Map<String, List<SetDraft>> = drafts,
        nextNote: String = note,
        nextExtraName: String = extraName,
        nextExtraSets: List<SetDraft> = extraSets,
    ) {
        val programId = active?.id ?: return
        if (session == null) return
        viewModel.saveWorkoutDraft(
            WorkoutDraft(
                programId = programId,
                weekIndex = state.snapshot.currentWeekIndex,
                sessionIndex = state.snapshot.currentSessionIndex,
                note = nextNote,
                extraName = nextExtraName,
                extraSets = nextExtraSets.map { it.toLoggedSet() },
                exercises = session.exercises.map { exercise ->
                    LoggedExercise(exercise.exerciseId, nextDrafts[exercise.exerciseId].orEmpty().map { it.toLoggedSet() })
                },
            ),
        )
    }

    val finished = active != null && SessionProgress.isProgramCompleted(active, state.snapshot.diary)
    val currentItemIndex = if (active == null || program == null) {
        0
    } else {
        2 + (if (finished) 1 else 0) + (if (state.snapshot.profile.manualSubstitutions.isNotEmpty()) 1 else 0)
    }
    androidx.compose.runtime.LaunchedEffect(active?.id, state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, state.loaded) {
        if (state.loaded && active != null && session != null) {
            listState.animateScrollToItem(currentItemIndex)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "programs") {
            ScrollRow {
                programs.forEach { item ->
                    ScrollChip(
                        selected = item.id == active?.id,
                        onClick = { viewModel.selectProgram(item.id) },
                        label = item.name,
                    )
                }
                CreateIconButton(onClick = onCreateProgram)
            }
        }
        if (active == null || program == null) {
            item(key = "empty") {
                Text("Создайте программу: заполните профиль и каталог, затем нажмите +.")
            }
            if (state.canUndo) {
                item(key = "empty-undo") {
                    TextButton(onClick = { viewModel.undo() }) {
                        Text("Отменить", maxLines = 1, softWrap = false)
                    }
                }
            }
        } else {
            item(key = "rename") {
                ScrollRow {
                    OneLineText(active.name, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        renameName = active.name
                        renameOpen = true
                    }) { Text("Переименовать", maxLines = 1, softWrap = false) }
                    TextButton(onClick = onEditProgram) { Text("Изменить", maxLines = 1, softWrap = false) }
                    TextButton(onClick = {
                        copyName = "${active.name} копия"
                        copyOpen = true
                    }) { Text("Копия", maxLines = 1, softWrap = false) }
                    DeleteIconButton(onClick = { deleteId = active.id })
                    TextButton(
                        onClick = { viewModel.undo() },
                        enabled = state.canUndo,
                    ) { Text("Отменить", maxLines = 1, softWrap = false) }
                }
            }
            if (finished) {
                item(key = "finished") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Программа закончена.")
                        Button(onClick = { viewModel.startNextBlock() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Следующий блок", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            if (state.snapshot.profile.manualSubstitutions.isNotEmpty()) {
                item(key = "subs") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Закреплённые замены", style = MaterialTheme.typography.titleSmall)
                        state.snapshot.profile.manualSubstitutions.forEach { substitution ->
                            val from = state.exercises.firstOrNull { it.id == substitution.fromExerciseId }?.name ?: substitution.fromExerciseId
                            val to = state.exercises.firstOrNull { it.id == substitution.toExerciseId }?.name ?: substitution.toExerciseId
                            ScrollRow {
                                OneLineText("$from → $to")
                                DeleteIconButton(onClick = { viewModel.clearManualSubstitution(substitution.fromExerciseId) })
                            }
                        }
                    }
                }
            }
            if (session != null) {
                item(key = "current") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(
                        modifier = Modifier.padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScrollRow {
                            ExpandIconButton(
                                expanded = currentWorkoutOpen,
                                onClick = { currentWorkoutOpen = !currentWorkoutOpen },
                            )
                            Text("Текущая тренировка", style = MaterialTheme.typography.titleMedium)
                        }
                        if (currentWorkoutOpen) {
                        val today = state.snapshot.diary.workouts.firstOrNull { workout ->
                            workout.programId == active.id &&
                                workout.weekIndex == state.snapshot.currentWeekIndex &&
                                workout.sessionIndex == state.snapshot.currentSessionIndex &&
                                workout.blockIndex == active.block.blockIndex
                        }
                        Text(
                            "День: ${Labels.weekday(session.weekday)}" + Labels.date(today?.loggedAtMillis).let { if (it.isBlank()) "" else " · $it" },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        session.exercises.forEachIndexed { exerciseIndex, exercise ->
                            val catalogExercise = state.exercises.firstOrNull { it.id == exercise.exerciseId }
                            ScrollRow {
                                OneLineText(exercise.name, style = MaterialTheme.typography.titleSmall)
                                MoveUpIconButton(
                                    enabled = exerciseIndex > 0,
                                    onClick = {
                                        persistDraft()
                                        viewModel.moveExercise(
                                            state.snapshot.currentWeekIndex,
                                            state.snapshot.currentSessionIndex,
                                            exerciseIndex,
                                            -1,
                                        )
                                    },
                                )
                                MoveDownIconButton(
                                    enabled = exerciseIndex < session.exercises.lastIndex,
                                    onClick = {
                                        persistDraft()
                                        viewModel.moveExercise(
                                            state.snapshot.currentWeekIndex,
                                            state.snapshot.currentSessionIndex,
                                            exerciseIndex,
                                            1,
                                        )
                                    },
                                )
                                TextButton(onClick = { replaceCurrent = exerciseIndex }) {
                                    Text("Заменить", maxLines = 1, softWrap = false)
                                }
                            }
                            if (replaceCurrent == exerciseIndex) {
                                ScrollRow {
                                    state.exercises.filter {
                                        it.pattern == exercise.pattern &&
                                            ExerciseAvailability.isAvailable(it, viewModel.currentEngine().generationProfile()) &&
                                            ProgramEditorRules.canInclude(it, state.snapshot.profile)
                                    }.forEach { candidate ->
                                        TextButton(onClick = {
                                            persistDraft()
                                            viewModel.replaceExercise(
                                                state.snapshot.currentWeekIndex,
                                                state.snapshot.currentSessionIndex,
                                                exerciseIndex,
                                                candidate.id,
                                            )
                                            replaceCurrent = null
                                        }) { Text(candidate.name, maxLines = 1, softWrap = false) }
                                    }
                                }
                            }
                            catalogExercise?.let { OneLineText(CategoryRules.describe(it), style = MaterialTheme.typography.bodySmall) }
                            OneLineText("отдых ${Labels.rest(exercise.rest.prescribedSeconds)}", style = MaterialTheme.typography.bodySmall)
                            val sets = drafts[exercise.exerciseId].orEmpty()
                            sets.forEachIndexed { index, draft ->
                                DiarySetRow(
                                    draft = draft,
                                    bodyWeightKg = state.snapshot.profile.bodyWeightKg,
                                    onChange = { next ->
                                        if (draft.completed) return@DiarySetRow
                                        var updated = updateDraft(drafts, exercise.exerciseId, index) { next }
                                        updated = maybeRecalculate(
                                            updated,
                                            exercise,
                                            index,
                                            catalogExercise,
                                            state.snapshot.profile.bodyWeightKg,
                                        )
                                        drafts = updated
                                        persistDraft(nextDrafts = updated)
                                    },
                                    onToggle = { checked ->
                                        if (checked && !SetCompletion.canMarkCompleted(draft.toLoggedSet())) {
                                            viewModel.showMessage(SetCompletion.missingWeightMessage())
                                        } else {
                                            val updated = updateDraft(drafts, exercise.exerciseId, index) { it.copy(completed = checked) }
                                            drafts = updated
                                            persistDraft(nextDrafts = updated)
                                        }
                                    },
                                    onDelete = {
                                        if (!draft.completed) {
                                            val updated = drafts + (exercise.exerciseId to sets.filterIndexed { setIndex, _ -> setIndex != index })
                                            drafts = updated
                                            persistDraft(nextDrafts = updated)
                                        }
                                    },
                                )
                                if (draft.kind == SetKind.CALIBRATION && catalogExercise != null) {
                                    val predicted = PredictedDailyMax.estimateFromLogged(
                                        catalogExercise,
                                        state.snapshot.profile.bodyWeightKg,
                                        draft.toLoggedSet(),
                                    )
                                    if (predicted != null) {
                                        OneLineText("Максимум: ${Labels.formatKg(predicted)} кг", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            TextButton(onClick = {
                                val last = sets.lastOrNull()
                                val added = SetDraft(
                                    kind = SetKind.WORKING,
                                    weightText = last?.weightText.orEmpty(),
                                    reps = last?.reps,
                                    rpe = last?.rpe,
                                    usesAddedLoad = last?.usesAddedLoad ?: false,
                                    targetRpe = last?.targetRpe,
                                )
                                val updated = drafts + (exercise.exerciseId to (sets + added))
                                drafts = updated
                                persistDraft(nextDrafts = updated)
                            }) { Text("Добавить подход", maxLines = 1, softWrap = false) }
                        }
                        TextButton(onClick = { addCurrent = true }) {
                            Text("Добавить упражнение", maxLines = 1, softWrap = false)
                        }
                        Text("Работа вне плана")
                        TextButton(onClick = { extraPicker = true }) {
                            Text(extraName.ifBlank { "Выбрать упражнение" }, maxLines = 1, softWrap = false)
                        }
                        val extraExercise = state.exercises.firstOrNull { it.name.equals(extraName.trim(), ignoreCase = true) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(Modifier.width(SetCheckWidth))
                            Box(Modifier.width(SetKindWidth), contentAlignment = Alignment.CenterStart) {
                                OneLineText("вне плана", style = MaterialTheme.typography.bodySmall)
                            }
                            CompactWeightInputField(
                                extraWeight,
                                placeholder = if (extraExercise?.accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD) "+кг" else "кг",
                            ) { extraWeight = it }
                            RepsPickerButton(extraReps, compact = true) { extraReps = it }
                            RpePickerButton(extraRpe, compact = true) { extraRpe = it ?: RpeScale.DEFAULT }
                            Spacer(Modifier.width(SetDeleteWidth))
                        }
                        Labels.weightError(extraWeight)?.let { OneLineText(it, style = MaterialTheme.typography.bodySmall) }
                        Button(onClick = {
                            if (WeightMath.validateInputKg(extraWeight) is DomainResult.Err) {
                                viewModel.showMessage("Укажите вес подхода: число не меньше 0 и кратное 2.5 кг.")
                            } else {
                                val updated = extraSets + SetDraft(
                                    kind = SetKind.TOP,
                                    weightText = extraWeight,
                                    reps = extraReps,
                                    rpe = extraRpe,
                                    usesAddedLoad = extraExercise?.accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD,
                                )
                                extraSets = updated
                                persistDraft(nextExtraSets = updated)
                            }
                        }) { Text("Добавить подход вне плана", maxLines = 1, softWrap = false) }
                        extraSets.forEachIndexed { index, draft ->
                            DiarySetRow(
                                draft = draft,
                                bodyWeightKg = state.snapshot.profile.bodyWeightKg,
                                onChange = { next ->
                                    if (draft.completed) return@DiarySetRow
                                    val updated = recalculateLogged(
                                        extraSets.toMutableList().also { it[index] = next },
                                        extraExercise,
                                        state.snapshot.profile.bodyWeightKg,
                                    )
                                    extraSets = updated
                                    persistDraft(nextExtraSets = updated)
                                },
                                onToggle = { checked ->
                                    if (checked && !SetCompletion.canMarkCompleted(draft.toLoggedSet())) {
                                        viewModel.showMessage(SetCompletion.missingWeightMessage())
                                    } else {
                                        val updated = extraSets.toMutableList().also { it[index] = draft.copy(completed = checked) }
                                        extraSets = updated
                                        persistDraft(nextExtraSets = updated)
                                    }
                                },
                                onDelete = {
                                    if (!draft.completed) {
                                        val updated = extraSets.filterIndexed { setIndex, _ -> setIndex != index }
                                        extraSets = updated
                                        persistDraft(nextExtraSets = updated)
                                    }
                                },
                            )
                        }
                        OutlinedTextField(
                            note,
                            {
                                note = it
                                persistDraft(nextNote = it)
                            },
                            label = { Text("Заметка") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                val logged = session.exercises.map { exercise ->
                                    LoggedExercise(exercise.exerciseId, drafts[exercise.exerciseId].orEmpty().map { it.toLoggedSet() })
                                }.toMutableList()
                                val extra = state.exercises.firstOrNull { it.name.equals(extraName.trim(), ignoreCase = true) }
                                if (extra != null && extraSets.isNotEmpty()) {
                                    logged += LoggedExercise(extra.id, extraSets.map { it.toLoggedSet() }, planned = false)
                                }
                                recordPreview = logged
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Записать тренировку", maxLines = 1, softWrap = false) }
                        Button(onClick = { skipConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Пропустить тренировку", maxLines = 1, softWrap = false)
                        }
                        }
                    }
                }
                }
            }
            item(key = "plan-title") {
                Text("Вся программа: ${program.weeks.size} нед. Каждая ${ProgramRules.DELOAD_EVERY}-я неделя легче.")
            }
            program.weeks.forEachIndexed { weekIndex, item ->
                val weekCompleted = SessionProgress.isWeekCompleted(active, state.snapshot.diary, weekIndex)
                val weekOpen = ProgramPlanReveal.weekOpen(weekExpanded[weekIndex], weekCompleted)
                item(key = "week-$weekIndex") {
                    WeekBlock(
                        viewModel = viewModel,
                        state = state,
                        weekIndex = weekIndex,
                        week = item,
                        current = weekIndex == state.snapshot.currentWeekIndex,
                        currentSessionIndex = state.snapshot.currentSessionIndex,
                        completed = weekCompleted,
                        expanded = weekOpen,
                        onToggleWeek = { weekExpanded[weekIndex] = !weekOpen },
                        dayExpanded = dayExpanded,
                        programId = active.id,
                        blockIndex = active.block.blockIndex,
                        replaceKey = replaceKey,
                        onReplaceKey = { replaceKey = it },
                    )
                }
            }
        }
        item(key = "history-toggle") {
            ScrollRow {
                ExpandIconButton(expanded = historyOpen, onClick = { historyOpen = !historyOpen })
                OneLineText(if (historyOpen) "Скрыть историю" else "История")
            }
        }
        if (historyOpen) {
            val history = state.snapshot.diary.workouts.filter {
                active == null || it.programId == null || it.programId == active.id
            }
            if (history.isEmpty()) {
                item(key = "history-empty") {
                    Text("Записей пока нет.")
                }
            }
            history.asReversed().forEach { workout ->
                item(key = "history-${workout.id}") {
                    HistoryWorkout(
                        workout = workout,
                        exercises = state.exercises,
                        editing = editingWorkoutId == workout.id,
                        onEdit = { editingWorkoutId = if (editingWorkoutId == workout.id) null else workout.id },
                        onSave = { exercises, note ->
                            viewModel.correctWorkout(workout.id, exercises, note)
                            editingWorkoutId = null
                        },
                    )
                }
            }
        }
    }

    if (renameOpen && active != null) {
        NameDialog(
            title = "Переименовать программу",
            value = renameName,
            confirm = "Сохранить",
            onValue = { renameName = it },
            onDismiss = { renameOpen = false },
            onConfirm = {
                viewModel.renameProgram(active.id, renameName)
                renameOpen = false
            },
        )
    }
    if (copyOpen && active != null) {
        NameDialog(
            title = "Скопировать программу",
            value = copyName,
            confirm = "Скопировать",
            onValue = { copyName = it },
            onDismiss = { copyOpen = false },
            onConfirm = {
                if (viewModel.copyProgram(active.id, copyName)) {
                    copyOpen = false
                }
            },
        )
    }
    if (skipConfirm) {
        AlertDialog(
            onDismissRequest = { skipConfirm = false },
            title = { Text("Пропустить тренировку?") },
            text = { Text("Неделя сдвинется. Этот день не будет считаться выполненным.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.missWorkout()
                    skipConfirm = false
                }) { Text("Пропустить") }
            },
            dismissButton = { TextButton(onClick = { skipConfirm = false }) { Text("Отмена") } },
        )
    }
    recordPreview?.let { logged ->
        val lines = viewModel.previewWorkout(logged)
        AlertDialog(
            onDismissRequest = { recordPreview = null },
            title = { Text("Записать тренировку?") },
            text = { Text(lines.joinToString("\n")) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.completeWorkout(note, logged)
                    recordPreview = null
                }) { Text("Записать") }
            },
            dismissButton = { TextButton(onClick = { recordPreview = null }) { Text("Отмена") } },
        )
    }
    if (extraPicker) {
        AlertDialog(
            onDismissRequest = { extraPicker = false },
            title = { Text("Упражнение вне плана") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.exercises.filter { !it.disabled }.forEach { exercise ->
                        TextButton(onClick = {
                            extraName = exercise.name
                            persistDraft(nextExtraName = exercise.name)
                            extraPicker = false
                        }) { Text(exercise.name, maxLines = 1, softWrap = false) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { extraPicker = false }) { Text("Закрыть") } },
        )
    }
    if (addCurrent && session != null) {
        AlertDialog(
            onDismissRequest = { addCurrent = false },
            title = { Text("Добавить упражнение") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.exercises.filter { exercise ->
                        session.exercises.none { it.exerciseId == exercise.id } &&
                            ProgramEditorRules.canInclude(exercise, state.snapshot.profile)
                    }.forEach { exercise ->
                        TextButton(onClick = {
                            persistDraft()
                            viewModel.addExercise(state.snapshot.currentWeekIndex, state.snapshot.currentSessionIndex, exercise.id)
                            addCurrent = false
                        }) { Text(exercise.name, maxLines = 1, softWrap = false) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addCurrent = false }) { Text("Закрыть") } },
        )
    }
    deleteId?.let { id ->
        val name = programs.firstOrNull { it.id == id }?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Удалить программу?") },
            text = { Text("«$name» будет удалена.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProgram(id, confirmed = true)
                    deleteId = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun NameDialog(
    title: String,
    value: String,
    confirm: String,
    onValue: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValue,
                label = { Text("Имя программы") },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun WeekBlock(
    viewModel: PasaLiftViewModel,
    state: LiftUiState,
    weekIndex: Int,
    week: TrainingWeek,
    current: Boolean,
    currentSessionIndex: Int,
    completed: Boolean,
    expanded: Boolean,
    onToggleWeek: () -> Unit,
    dayExpanded: MutableMap<String, Boolean>,
    programId: String,
    blockIndex: Int,
    replaceKey: Triple<Int, Int, Int>?,
    onReplaceKey: (Triple<Int, Int, Int>?) -> Unit,
) {
    val title = buildString {
        append("Неделя ${week.weekNumber}")
        if (current) append(" · текущая")
        if (completed) append(" · выполнена")
        if (ProgramRules.isDeloadWeek(week.weekNumber)) append(" · легче")
    }
    ScrollRow {
        ExpandIconButton(expanded = expanded, onClick = onToggleWeek)
        OneLineText(title, style = MaterialTheme.typography.titleMedium)
    }
    if (!expanded) return
    if (week.calibrationOnly) {
        Text("Пока нет личного рекорда приоритетов, неделя собрана как калибровочная.")
    }
    week.messages.forEach { Text(it, color = MaterialTheme.colorScheme.secondary) }
    week.sessions.forEachIndexed { sessionIndex, session ->
        val currentDay = current && sessionIndex == currentSessionIndex
        val completedDay = SessionProgress.isCompleted(
            diary = state.snapshot.diary,
            programId = programId,
            weekIndex = weekIndex,
            sessionIndex = sessionIndex,
            blockIndex = blockIndex,
        )
        val dayKey = "$weekIndex-$sessionIndex"
        val dayOpen = ProgramPlanReveal.dayOpen(dayExpanded[dayKey], completedDay)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (currentDay) {
                        Modifier
                            .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                            .padding(8.dp)
                    } else {
                        Modifier
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            var addOpen by remember(dayKey) { mutableStateOf(false) }
            ScrollRow {
                ExpandIconButton(
                    expanded = dayOpen,
                    onClick = { dayExpanded[dayKey] = !dayOpen },
                )
                OneLineText(
                    buildString {
                        append("День ${sessionIndex + 1} · ${Labels.weekday(session.weekday)}")
                        val loggedAt = state.snapshot.diary.workouts.firstOrNull { workout ->
                            workout.programId == programId &&
                                workout.weekIndex == weekIndex &&
                                workout.sessionIndex == sessionIndex &&
                                workout.blockIndex == blockIndex
                        }?.loggedAtMillis
                        val date = Labels.date(loggedAt)
                        if (date.isNotBlank()) append(" · $date")
                        if (currentDay) append(" · текущий")
                        if (completedDay) append(" · выполнен")
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (!dayOpen) return@Column
            val editable = !completedDay
            if (editable) {
                ScrollRow {
                    Labels.weekdays.forEachIndexed { weekday, label ->
                        ScrollChip(
                            selected = session.weekday == weekday,
                            onClick = { viewModel.shiftDay(weekIndex, sessionIndex, weekday) },
                            label = label,
                        )
                    }
                }
            }
            session.exercises.forEachIndexed { exerciseIndex, exercise ->
                val source = state.exercises.firstOrNull { it.id == exercise.exerciseId }
                ProgramExercise(
                    viewModel = viewModel,
                    state = state,
                    weekIndex = weekIndex,
                    sessionIndex = sessionIndex,
                    exerciseIndex = exerciseIndex,
                    exercise = exercise,
                    groups = source?.let(CategoryRules::describe).orEmpty(),
                    editable = editable,
                    canMoveUp = exerciseIndex > 0,
                    canMoveDown = exerciseIndex < session.exercises.lastIndex,
                    replaceKey = replaceKey,
                    onReplaceKey = onReplaceKey,
                )
            }
            if (editable) {
                TextButton(onClick = { addOpen = true }) {
                    Text("Добавить упражнение", maxLines = 1, softWrap = false)
                }
            }
            if (addOpen) {
                AlertDialog(
                    onDismissRequest = { addOpen = false },
                    title = { Text("Добавить упражнение") },
                    text = {
                        Column(
                            modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            state.exercises.filter { candidate ->
                                session.exercises.none { it.exerciseId == candidate.id } &&
                                    ProgramEditorRules.canInclude(candidate, state.snapshot.profile)
                            }.forEach { candidate ->
                                TextButton(onClick = {
                                    viewModel.addExercise(weekIndex, sessionIndex, candidate.id)
                                    addOpen = false
                                }) { Text(candidate.name, maxLines = 1, softWrap = false) }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { addOpen = false }) { Text("Закрыть") } },
                )
            }
        }
    }
}

@Composable
private fun ProgramExercise(
    viewModel: PasaLiftViewModel,
    state: LiftUiState,
    weekIndex: Int,
    sessionIndex: Int,
    exerciseIndex: Int,
    exercise: PlannedExercise,
    groups: String,
    editable: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    replaceKey: Triple<Int, Int, Int>?,
    onReplaceKey: (Triple<Int, Int, Int>?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        ScrollRow {
            OneLineText(exercise.name, style = MaterialTheme.typography.titleSmall)
            if (editable) {
                MoveUpIconButton(
                    enabled = canMoveUp,
                    onClick = { viewModel.moveExercise(weekIndex, sessionIndex, exerciseIndex, -1) },
                )
                MoveDownIconButton(
                    enabled = canMoveDown,
                    onClick = { viewModel.moveExercise(weekIndex, sessionIndex, exerciseIndex, 1) },
                )
            }
        }
        if (groups.isNotBlank()) OneLineText(groups, style = MaterialTheme.typography.bodySmall)
        OneLineText("${Labels.role(exercise.role)} · ${Labels.mode(exercise.mode)} · отдых ${Labels.rest(exercise.rest.prescribedSeconds)}")
        exercise.substitutedFromName?.let { OneLineText("Замена вместо «$it»") }
        exercise.sets.forEachIndexed { setIndex, set ->
            PlannedSetRow(
                set = set,
                editable = editable,
                onRemove = { viewModel.removeSet(weekIndex, sessionIndex, exerciseIndex, setIndex) },
                onChange = { reps, rpe, weight, added ->
                    viewModel.updatePlannedSet(weekIndex, sessionIndex, exerciseIndex, setIndex, reps, rpe, weight, added)
                },
            )
        }
        if (editable) {
            TextButton(onClick = { viewModel.addPlannedSet(weekIndex, sessionIndex, exerciseIndex) }) {
                Text("Добавить подход", maxLines = 1, softWrap = false)
            }
            TextButton(onClick = { onReplaceKey(Triple(weekIndex, sessionIndex, exerciseIndex)) }) {
                Text("Заменить упражнение", maxLines = 1, softWrap = false)
            }
        }
        if (replaceKey == Triple(weekIndex, sessionIndex, exerciseIndex)) {
            ScrollRow {
                state.exercises.filter {
                    it.pattern == exercise.pattern &&
                        ExerciseAvailability.isAvailable(it, viewModel.currentEngine().generationProfile()) &&
                        ProgramEditorRules.canInclude(it, state.snapshot.profile)
                }.forEach { candidate ->
                    TextButton(onClick = {
                        viewModel.replaceExercise(weekIndex, sessionIndex, exerciseIndex, candidate.id)
                        onReplaceKey(null)
                    }) { Text(candidate.name, maxLines = 1, softWrap = false) }
                }
            }
        }
    }
}

@Composable
private fun DiarySetRow(
    draft: SetDraft,
    bodyWeightKg: Double? = null,
    correction: Boolean = false,
    onChange: (SetDraft) -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val editable = correction || !draft.completed
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(SetCheckWidth), contentAlignment = Alignment.Center) {
                CompactCheckbox(checked = draft.completed, onCheckedChange = onToggle)
            }
            Box(Modifier.width(SetKindWidth), contentAlignment = Alignment.CenterStart) {
                OneLineText(Labels.setKind(draft.kind), style = MaterialTheme.typography.bodySmall)
            }
            CompactWeightInputField(
                value = draft.weightText,
                enabled = editable,
                placeholder = if (draft.usesAddedLoad) "+кг" else "кг",
                onValue = { onChange(draft.copy(weightText = it, adjustedHint = null)) },
            )
            RepsPickerButton(
                reps = draft.reps,
                enabled = editable,
                compact = true,
                onSelect = { onChange(draft.copy(reps = it, adjustedHint = null)) },
            )
            Box(Modifier.width(SetRpeWidth), contentAlignment = Alignment.CenterStart) {
                if (draft.kind != SetKind.WARMUP) {
                    RpePickerButton(
                        rpe = draft.rpe,
                        enabled = editable,
                        allowClear = draft.kind != SetKind.TOP && draft.kind != SetKind.CALIBRATION,
                        targetRpe = draft.targetRpe,
                        compact = true,
                        onSelect = { onChange(draft.copy(rpe = it)) },
                    )
                }
            }
            Box(Modifier.width(SetDeleteWidth), contentAlignment = Alignment.Center) {
                if (editable && !correction) {
                    DeleteIconButton(onClick = onDelete, compact = true)
                }
            }
        }
        Labels.weightError(draft.weightText)?.let { OneLineText(it, style = MaterialTheme.typography.bodySmall) }
        if (draft.usesAddedLoad) {
            val added = (WeightMath.validateInputKg(draft.weightText) as? DomainResult.Ok)?.value
            val total = if (added != null && bodyWeightKg != null) added + bodyWeightKg else null
            OneLineText(
                "отягощение" + (total?.let { " · всего ${Labels.formatKg(it)} кг" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        draft.adjustedHint?.let { OneLineText(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun PlannedSetRow(
    set: PlannedSet,
    editable: Boolean,
    onRemove: () -> Unit,
    onChange: (Int?, Double?, Double?, Double?) -> Unit,
) {
    val added = set.addedWeightKg != null
    var weightText by remember(set.weightKg, set.addedWeightKg) {
        mutableStateOf((set.addedWeightKg ?: set.weightKg)?.let(Labels::formatKg).orEmpty())
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(SetKindWidth), contentAlignment = Alignment.CenterStart) {
                OneLineText(Labels.setKind(set.kind), style = MaterialTheme.typography.bodySmall)
            }
            if (editable) {
                RepsPickerButton(set.reps, compact = true) { reps ->
                    onChange(reps, set.targetRpe, set.weightKg, set.addedWeightKg)
                }
                CompactWeightInputField(weightText, placeholder = if (added) "+кг" else "кг") { text ->
                    weightText = text
                    val parsed = WeightMath.validateInputKg(text)
                    if (parsed is DomainResult.Ok) {
                        if (added) onChange(set.reps, set.targetRpe, null, parsed.value) else onChange(set.reps, set.targetRpe, parsed.value, null)
                    }
                }
                if (set.kind != SetKind.WARMUP) {
                    RpePickerButton(set.targetRpe, compact = true, allowClear = true) { rpe ->
                        onChange(set.reps, rpe, set.weightKg, set.addedWeightKg)
                    }
                }
                Box(Modifier.width(SetDeleteWidth), contentAlignment = Alignment.Center) {
                    DeleteIconButton(onClick = onRemove, compact = true)
                }
            } else {
                Box(Modifier.width(SetRepsWidth), contentAlignment = Alignment.CenterStart) {
                    OneLineText(Labels.plannedReps(set), style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.width(CompactWeightFieldWidth), contentAlignment = Alignment.CenterStart) {
                    OneLineText(Labels.plannedWeight(set), style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.width(SetRpeWidth), contentAlignment = Alignment.CenterStart) {
                    OneLineText(Labels.plannedRpe(set), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (editable) {
            Labels.weightError(weightText)?.let { OneLineText(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun HistoryWorkout(
    workout: com.pasa.lift.domain.WorkoutLog,
    exercises: List<com.pasa.lift.domain.Exercise>,
    editing: Boolean,
    onEdit: () -> Unit,
    onSave: (List<LoggedExercise>, String?) -> Unit,
) {
    var drafts by remember(workout.id, editing) {
        mutableStateOf(workout.exercises.map { logged ->
            logged to logged.sets.map { set ->
                SetDraft(
                    kind = set.kind,
                    weightText = (set.addedWeightKg ?: set.weightKg)?.let(Labels::formatKg).orEmpty(),
                    reps = set.reps,
                    rpe = set.rpe,
                    usesAddedLoad = set.addedWeightKg != null,
                    completed = set.completed,
                )
            }
        })
    }
    var note by remember(workout.id, editing) { mutableStateOf(workout.note.orEmpty()) }
    val status = if (workout.completed) "выполнена" else "пропущена"
    val date = Labels.date(workout.loggedAtMillis)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OneLineText("Тренировка $status" + (if (date.isBlank()) "" else " · $date") + (workout.note?.let { " · $it" } ?: ""))
        workout.exercises.forEach { logged ->
            val name = exercises.firstOrNull { it.id == logged.exerciseId }?.name ?: logged.exerciseId
            logged.sets.forEach { set ->
                val weight = set.addedWeightKg?.let { "+${Labels.formatKg(it)}" } ?: set.weightKg?.let(Labels::formatKg).orEmpty()
                OneLineText("$name · ${Labels.setKind(set.kind)} · $weight кг · ${set.reps ?: "—"} · ${set.rpe?.let { "RPE ${Labels.formatRpe(it)}" } ?: ""}")
            }
        }
        if (workout.completed) {
            TextButton(onClick = onEdit) { Text(if (editing) "Закрыть правку" else "Поправить", maxLines = 1, softWrap = false) }
        }
        if (editing) {
            OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
            drafts.forEachIndexed { exerciseIndex, (logged, sets) ->
                val name = exercises.firstOrNull { it.id == logged.exerciseId }?.name ?: logged.exerciseId
                Text(name, style = MaterialTheme.typography.titleSmall)
                sets.forEachIndexed { setIndex, draft ->
                    DiarySetRow(
                        draft = draft,
                        correction = true,
                        onChange = { next ->
                            drafts = drafts.mapIndexed { index, item ->
                                if (index != exerciseIndex) item else item.first to item.second.mapIndexed { i, set -> if (i == setIndex) next else set }
                            }
                        },
                        onToggle = {},
                        onDelete = {},
                    )
                }
            }
            Button(onClick = {
                onSave(
                    drafts.map { (logged, sets) -> logged.copy(sets = sets.map { it.toLoggedSet().copy(completed = true) }) },
                    note.ifBlank { null },
                )
            }) { Text("Сохранить запись", maxLines = 1, softWrap = false) }
        }
    }
}

private fun initialDrafts(
    exercises: List<PlannedExercise>,
    stored: WorkoutDraft?,
    catalog: List<com.pasa.lift.domain.Exercise>,
): Map<String, List<SetDraft>> {
    return exercises.associate { exercise ->
        val restored = stored?.exercises?.firstOrNull { it.exerciseId == exercise.exerciseId }?.sets
        val accounting = catalog.firstOrNull { it.id == exercise.exerciseId }?.accounting
        val sets = if (!restored.isNullOrEmpty()) {
            restored.mapIndexed { index, logged -> logged.toDraft(exercise.sets.getOrNull(index)) }
        } else {
            exercise.sets.map { planned ->
                SetDraft(
                    kind = planned.kind,
                    weightText = (planned.addedWeightKg ?: planned.weightKg)?.let(Labels::formatKg).orEmpty(),
                    reps = planned.reps,
                    rpe = null,
                    usesAddedLoad = planned.addedWeightKg != null || accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD,
                    targetRpe = planned.targetRpe,
                )
            }
        }
        exercise.exerciseId to sets
    }
}

private fun LoggedSet.toDraft(planned: com.pasa.lift.domain.PlannedSet?): SetDraft {
    return SetDraft(
        kind = kind,
        weightText = (addedWeightKg ?: weightKg)?.let(Labels::formatKg).orEmpty(),
        reps = reps,
        rpe = rpe,
        usesAddedLoad = addedWeightKg != null,
        completed = completed,
        targetRpe = planned?.targetRpe,
    )
}

private fun updateDraft(
    drafts: Map<String, List<SetDraft>>,
    exerciseId: String,
    index: Int,
    transform: (SetDraft) -> SetDraft,
): Map<String, List<SetDraft>> {
    val sets = drafts[exerciseId].orEmpty().toMutableList()
    if (index !in sets.indices) return drafts
    sets[index] = transform(sets[index])
    return drafts + (exerciseId to sets)
}

private fun maybeRecalculate(
    drafts: Map<String, List<SetDraft>>,
    exercise: PlannedExercise,
    index: Int,
    catalogExercise: com.pasa.lift.domain.Exercise?,
    bodyWeightKg: Double?,
): Map<String, List<SetDraft>> {
    val sets = drafts[exercise.exerciseId].orEmpty()
    val edited = sets.getOrNull(index) ?: return drafts
    if (edited.kind == SetKind.WARMUP) return drafts
    if (edited.rpe == null || edited.reps == null) return drafts
    if (WeightMath.validateInputKg(edited.weightText) is DomainResult.Err) return drafts
    return recalculate(drafts, exercise, catalogExercise, bodyWeightKg)
}

private fun recalculate(
    drafts: Map<String, List<SetDraft>>,
    exercise: PlannedExercise,
    catalogExercise: com.pasa.lift.domain.Exercise?,
    bodyWeightKg: Double?,
): Map<String, List<SetDraft>> {
    val source = catalogExercise ?: return drafts
    val draftsNow = drafts[exercise.exerciseId].orEmpty()
    return drafts + (exercise.exerciseId to applyAdjusted(draftsNow, source, bodyWeightKg, exercise.sets))
}

private fun recalculateLogged(
    drafts: List<SetDraft>,
    catalogExercise: com.pasa.lift.domain.Exercise?,
    bodyWeightKg: Double?,
): List<SetDraft> {
    val source = catalogExercise ?: return drafts
    return applyAdjusted(drafts, source, bodyWeightKg, emptyList())
}

private fun applyAdjusted(
    draftsNow: List<SetDraft>,
    source: com.pasa.lift.domain.Exercise,
    bodyWeightKg: Double?,
    planned: List<com.pasa.lift.domain.PlannedSet>,
): List<SetDraft> {
    val logged = draftsNow.map { it.toLoggedSet() }
    val adjusted = SessionSetAdjuster.afterInput(source, bodyWeightKg, planned, logged)
    val lastRated = draftsNow.indexOfLast { it.rpe != null && it.kind != SetKind.WARMUP }
    return adjusted.mapIndexed { index, set ->
        val previous = draftsNow.getOrNull(index) ?: return@mapIndexed SetDraft(
            kind = set.kind,
            weightText = (set.addedWeightKg ?: set.weightKg)?.let(Labels::formatKg).orEmpty(),
            reps = set.reps,
            rpe = set.rpe,
            usesAddedLoad = set.addedWeightKg != null,
            completed = set.completed,
            targetRpe = planned.getOrNull(index)?.targetRpe,
        )
        if (previous.completed || previous.kind == SetKind.WARMUP || index <= lastRated) {
            previous
        } else {
            val weightText = (set.addedWeightKg ?: set.weightKg)?.let(Labels::formatKg).orEmpty()
            val reps = set.reps ?: previous.reps
            val changed = weightText != previous.weightText || reps != previous.reps
            previous.copy(
                weightText = weightText,
                reps = reps,
                adjustedHint = if (changed) {
                    "после RPE: ${weightText.ifBlank { "—" }} кг · ${reps ?: "—"} повт."
                } else {
                    previous.adjustedHint
                },
            )
        }
    }
}

private fun SetDraft.toLoggedSet(): LoggedSet {
    val parsed = WeightMath.validateInputKg(weightText)
    val number = (parsed as? DomainResult.Ok)?.value
    return LoggedSet(
        kind = kind,
        weightKg = if (usesAddedLoad) null else number,
        addedWeightKg = if (usesAddedLoad) number else null,
        reps = reps,
        rpe = rpe,
        completed = completed,
    )
}
