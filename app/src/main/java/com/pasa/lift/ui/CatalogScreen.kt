package com.pasa.lift.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryLoad
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.DomainResult
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.FatigueCost
import com.pasa.lift.domain.InfluenceLevel
import com.pasa.lift.domain.LiftEstimate
import com.pasa.lift.domain.ModeRules
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.WeightAccounting
import com.pasa.lift.domain.WeightMath
import kotlinx.coroutines.delay

private enum class CatalogFilter(val label: String) {
    ALL("все"),
    NO_MAX("без максимума"),
    DISABLED("выключенные"),
    CUSTOM("свои"),
}

private data class RecordDraft(
    val weight: String = "",
    val reps: Int? = null,
    val rpe: Double = RpeScale.DEFAULT,
)

@Composable
fun CatalogScreen(
    viewModel: PasaLiftViewModel,
    modifier: Modifier = Modifier,
    focusExerciseId: String? = null,
) {
    val state = viewModel.state
    var newName by remember { mutableStateOf("") }
    var newPattern by remember { mutableStateOf(MovementPattern.CORE) }
    var newMode by remember { mutableStateOf(TrainingMode.CORE_SKILL) }
    var newAccounting by remember { mutableStateOf(WeightAccounting.EXTERNAL) }
    var filter by remember { mutableStateOf(CatalogFilter.ALL) }
    var renameTarget by remember { mutableStateOf<Exercise?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Exercise?>(null) }
    val drafts = remember { mutableStateMapOf<String, RecordDraft>() }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val listState = rememberLazyListState()
    LaunchedEffect(focusExerciseId, state.exercises) {
        val id = focusExerciseId ?: return@LaunchedEffect
        expanded[id] = true
        var index = 2
        CategoryRules.displayOrder.forEach { category ->
            val group = CategoryRules.exercisesInPrimaryGroup(state.exercises, category)
            if (group.isEmpty()) return@forEach
            index += 1
            val found = group.indexOfFirst { it.id == id }
            if (found >= 0) {
                listState.animateScrollToItem(index + found)
                return@LaunchedEffect
            }
            index += group.size
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "intro") {
            Text("Здесь можно на глобальном уровне включить доступные для программы упражнения и зафиксировать свои рекорды.")
        }
        item(key = "filter") {
            ScrollRow {
                CatalogFilter.entries.forEach { item ->
                    ScrollChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = item.label,
                    )
                }
            }
        }
        CategoryRules.displayOrder.forEach { category ->
            val group = CategoryRules.exercisesInPrimaryGroup(state.exercises, category).filter { exercise ->
                val estimate = state.snapshot.profile.estimates[exercise.id]
                when (filter) {
                    CatalogFilter.ALL -> true
                    CatalogFilter.NO_MAX -> estimate?.predictedMaxKg == null
                    CatalogFilter.DISABLED -> exercise.disabled
                    CatalogFilter.CUSTOM -> !exercise.mandatory
                }
            }
            if (group.isEmpty()) return@forEach
            item(key = "category-${category.name}") {
                Text(Labels.category(category), style = MaterialTheme.typography.titleMedium)
            }
            group.forEach { exercise ->
                val itemKey = exercise.id
                item(key = itemKey) {
                    val estimate = state.snapshot.profile.estimates[exercise.id]
                    val draft = drafts[exercise.id] ?: RecordDraft(
                        weight = estimate?.recordWeightKg?.let(Labels::formatKg).orEmpty(),
                        reps = estimate?.recordReps,
                        rpe = estimate?.recordRpe ?: RpeScale.DEFAULT,
                    )
                    CatalogExercise(
                        exercise = exercise,
                        estimate = estimate,
                        draft = draft,
                        bodyWeightKg = state.snapshot.profile.bodyWeightKg,
                        expanded = expanded[exercise.id] == true,
                        itemKey = itemKey,
                        listState = listState,
                        onToggle = { expanded[exercise.id] = expanded[exercise.id] != true },
                        onDisabled = { disabled -> viewModel.setDisabled(exercise.id, disabled) },
                        onMode = { mode -> viewModel.changeMode(exercise.id, mode) },
                        onRename = {
                            renameTarget = exercise
                            renameValue = exercise.name
                        },
                        onDelete = { deleteTarget = exercise },
                        onDraft = { next ->
                            drafts[exercise.id] = next
                            viewModel.updatePersonalRecord(
                                exercise.id,
                                next.weight,
                                next.reps?.toString().orEmpty(),
                                next.rpe,
                            )
                        },
                        onCategories = { categories -> viewModel.updateCustomCategories(exercise.id, categories) },
                        onProgramReps = { min, max -> viewModel.setProgramReps(exercise.id, min, max) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        item(key = "add-title") {
            Text("Добавить своё упражнение", style = MaterialTheme.typography.titleMedium)
        }
        item(key = "add-name") {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Имя") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        item(key = "add-pattern") {
            ScrollRow {
                MovementPattern.entries.forEach { pattern ->
                    ScrollChip(
                        selected = newPattern == pattern,
                        onClick = {
                            newPattern = pattern
                            val preview = Exercise(
                                id = "new",
                                name = "новое",
                                pattern = pattern,
                                defaultMode = newMode,
                                currentMode = newMode,
                                fatigueCost = FatigueCost.LOW,
                                accounting = WeightAccounting.EXTERNAL,
                                mandatory = false,
                            )
                            if (!ModeRules.allows(preview, newMode)) {
                                newMode = ModeRules.resolvedMode(preview, newMode)
                            }
                        },
                        label = Labels.pattern(pattern),
                    )
                }
            }
        }
        item(key = "add-accounting") {
            ScrollRow {
                listOf(
                    WeightAccounting.EXTERNAL,
                    WeightAccounting.BODYWEIGHT_ONLY,
                    WeightAccounting.BODYWEIGHT_PLUS_LOAD,
                    WeightAccounting.TIME,
                ).forEach { accounting ->
                    ScrollChip(
                        selected = newAccounting == accounting,
                        onClick = { newAccounting = accounting },
                        label = Labels.accounting(accounting),
                    )
                }
            }
        }
        item(key = "add-mode") {
            ModePickerButton(
                current = newMode,
                allowed = ModeRules.allowedModes(
                    Exercise(
                        id = "new",
                        name = newName.ifBlank { "новое" },
                        pattern = newPattern,
                        defaultMode = newMode,
                        currentMode = newMode,
                        fatigueCost = FatigueCost.LOW,
                        accounting = WeightAccounting.EXTERNAL,
                        mandatory = false,
                    ),
                ),
                onSelect = { newMode = it },
            )
        }
        item(key = "add-button") {
            Button(onClick = {
                viewModel.addCustom(newName, newPattern, newMode, newAccounting)
                newName = ""
            }) { Text("Добавить", maxLines = 1, softWrap = false) }
        }
    }

    renameTarget?.let { exercise ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Переименовать") },
            text = {
                OutlinedTextField(value = renameValue, onValueChange = { renameValue = it }, label = { Text("Новое имя") })
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameCustom(exercise.id, renameValue)
                    renameTarget = null
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Отмена") } },
        )
    }
    deleteTarget?.let { exercise ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Удалить упражнение?") },
            text = { Text("«${exercise.name}» будет удалено из каталога.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteCustom(exercise.id, confirmed = true)
                    deleteTarget = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun CatalogExercise(
    exercise: Exercise,
    estimate: LiftEstimate?,
    draft: RecordDraft,
    bodyWeightKg: Double?,
    expanded: Boolean,
    itemKey: String,
    listState: LazyListState,
    onToggle: () -> Unit,
    onDisabled: (Boolean) -> Unit,
    onMode: (TrainingMode) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDraft: (RecordDraft) -> Unit,
    onCategories: (List<CategoryLoad>) -> Unit,
    onProgramReps: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val liveMax = liveEstimate(exercise, draft, bodyWeightKg)
    val recordText = recordSummary(draft, estimate)
    val shownMax = liveMax ?: estimate?.predictedMaxKg
    LaunchedEffect(expanded, itemKey) {
        if (!expanded) return@LaunchedEffect
        var lastSize = -1
        var stableFrames = 0
        repeat(16) {
            delay(40)
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return@repeat
            if (item.size == lastSize) {
                stableFrames += 1
            } else {
                stableFrames = 0
                lastSize = item.size
            }
            if (stableFrames >= 2 && lastSize > 0) {
                val delta = CatalogReveal.scrollDeltaPx(
                    itemOffset = item.offset,
                    itemSize = item.size,
                    viewportStart = layout.viewportStartOffset,
                    viewportEnd = layout.viewportEndOffset,
                )
                if (delta != 0) {
                    listState.animateScrollBy(delta.toFloat())
                }
                return@LaunchedEffect
            }
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        ScrollRow {
            ExpandIconButton(expanded = expanded, onClick = onToggle)
            OneLineText(exercise.name, style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = !exercise.disabled,
                onCheckedChange = { enabled -> onDisabled(!enabled) },
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OneLineText(CategoryRules.describe(exercise), style = MaterialTheme.typography.bodySmall)
            OneLineText(
                "Рабочие подходы: ${exercise.programRepsMin}–${exercise.programRepsMax} повторов",
                style = MaterialTheme.typography.bodySmall,
            )
            if (recordText != null) {
                OneLineText(recordText, style = MaterialTheme.typography.bodySmall)
            }
            val recordMax = liveMax
            if (recordMax != null) {
                OneLineText("Максимум рекорда: ${Labels.formatKg(recordMax)} кг", style = MaterialTheme.typography.bodySmall)
            }
            val trained = estimate?.lastUpdatedWorkoutId != null
            if (trained && estimate?.predictedMaxKg != null) {
                OneLineText("Текущий максимум: ${Labels.formatKg(estimate.predictedMaxKg)} кг", style = MaterialTheme.typography.bodySmall)
            } else if (recordMax == null && shownMax != null) {
                OneLineText("Максимум: ${Labels.formatKg(shownMax)} кг", style = MaterialTheme.typography.bodySmall)
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                ModePickerButton(
                    current = exercise.currentMode,
                    allowed = ModeRules.allowedModes(exercise),
                    onSelect = onMode,
                )
                Text("Повторы рабочих подходов", style = MaterialTheme.typography.bodySmall)
                ScrollRow {
                    Text("от", style = MaterialTheme.typography.bodySmall)
                    RepsPickerButton(exercise.programRepsMin) { min ->
                        onProgramReps(min, exercise.programRepsMax)
                    }
                    Text("до", style = MaterialTheme.typography.bodySmall)
                    RepsPickerButton(exercise.programRepsMax) { max ->
                        onProgramReps(exercise.programRepsMin, max)
                    }
                }
                ScrollRow {
                    WeightInputField(draft.weight) { onDraft(draft.copy(weight = it)) }
                    RepsPickerButton(draft.reps) { onDraft(draft.copy(reps = it)) }
                    RpePickerButton(draft.rpe) { value -> onDraft(draft.copy(rpe = value ?: RpeScale.DEFAULT)) }
                }
                Labels.weightError(draft.weight)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (!exercise.mandatory) {
                    CategoryRules.displayOrder.forEach { category ->
                        val current = exercise.categories.firstOrNull { it.category == category }
                        ScrollRow {
                            ScrollChip(
                                selected = current == null,
                                onClick = { onCategories(exercise.categories.filterNot { it.category == category }) },
                                label = "${Labels.category(category)}: нет",
                            )
                            InfluenceLevel.entries.forEach { influence ->
                                ScrollChip(
                                    selected = current?.influence == influence,
                                    onClick = {
                                        val next = exercise.categories.filterNot { it.category == category } +
                                            CategoryLoad(category, influence)
                                        onCategories(next)
                                    },
                                    label = "${Labels.category(category)}: ${Labels.influence(influence)}",
                                )
                            }
                        }
                    }
                    ScrollRow {
                        TextButton(onClick = onRename) { Text("Переименовать", maxLines = 1, softWrap = false) }
                        DeleteIconButton(onClick = onDelete)
                    }
                }
            }
        }
    }
}

private fun recordSummary(draft: RecordDraft, estimate: LiftEstimate?): String? {
    val weight = draft.weight.ifBlank { estimate?.recordWeightKg?.let(Labels::formatKg).orEmpty() }
    val reps = draft.reps ?: estimate?.recordReps
    if (weight.isBlank() || reps == null) return null
    return "Рекорд: $weight кг × $reps · RPE ${Labels.formatRpe(draft.rpe)}"
}

private fun liveEstimate(exercise: Exercise, draft: RecordDraft, bodyWeightKg: Double?): Double? {
    val parsed = WeightMath.validateInputKg(draft.weight)
    val weight = (parsed as? DomainResult.Ok)?.value ?: return null
    val reps = draft.reps ?: return null
    val rounded = WeightMath.roundDown(weight)
    val system = PredictedDailyMax.systemWeightKg(exercise, rounded, bodyWeightKg) ?: return null
    return PredictedDailyMax.estimate(system, reps, draft.rpe)
}
