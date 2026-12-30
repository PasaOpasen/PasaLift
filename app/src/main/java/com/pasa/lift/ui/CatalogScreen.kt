package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.pasa.lift.domain.CategoryLoad
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.InfluenceLevel
import com.pasa.lift.domain.LiftEstimate
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.WeightMath

private data class RecordDraft(
    val weight: String = "",
    val reps: Int? = null,
    val rpe: Double = RpeScale.DEFAULT,
)

@Composable
fun CatalogScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    var newName by remember { mutableStateOf("") }
    var newPattern by remember { mutableStateOf(MovementPattern.CORE) }
    var newMode by remember { mutableStateOf(TrainingMode.CORE_SKILL) }
    var renameTarget by remember { mutableStateOf<Exercise?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Exercise?>(null) }
    val drafts = remember { mutableStateMapOf<String, RecordDraft>() }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Каталог", style = MaterialTheme.typography.headlineSmall)
        CategoryRules.displayOrder.forEach { category ->
            val group = state.exercises.filter { exercise ->
                exercise.categories.any { it.category == category } ||
                    (exercise.categories.isEmpty() && exercise.primaryCategory() == category)
            }
            if (group.isEmpty()) return@forEach
            Text(Labels.category(category), style = MaterialTheme.typography.titleMedium)
            group.forEach { exercise ->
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
                    expanded = expanded[exercise.id] == true,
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
                )
            }
        }
        Text("Добавить своё упражнение", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("Имя") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        ScrollRow {
            MovementPattern.entries.forEach { pattern ->
                ScrollChip(
                    selected = newPattern == pattern,
                    onClick = { newPattern = pattern },
                    label = Labels.pattern(pattern),
                )
            }
        }
        ScrollRow {
            TrainingMode.entries.filter { newPattern != MovementPattern.CORE || it != TrainingMode.STRENGTH }.forEach { mode ->
                ScrollChip(
                    selected = newMode == mode,
                    onClick = { newMode = mode },
                    label = Labels.mode(mode),
                )
            }
        }
        Button(onClick = {
            viewModel.addCustom(newName, newPattern, newMode)
            newName = ""
        }) { Text("Добавить", maxLines = 1, softWrap = false) }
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
    expanded: Boolean,
    onToggle: () -> Unit,
    onDisabled: (Boolean) -> Unit,
    onMode: (TrainingMode) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDraft: (RecordDraft) -> Unit,
    onCategories: (List<CategoryLoad>) -> Unit,
) {
    val liveMax = liveEstimate(draft)
    val recordText = recordSummary(draft, estimate)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        ScrollRow {
            TextButton(onClick = onToggle) {
                Text(if (expanded) "Свернуть" else "Открыть", maxLines = 1, softWrap = false)
            }
            OneLineText(exercise.name, style = MaterialTheme.typography.titleMedium)
        }
        OneLineText(CategoryRules.describe(exercise), style = MaterialTheme.typography.bodySmall)
        if (recordText != null) {
            OneLineText(recordText, style = MaterialTheme.typography.bodySmall)
        }
        if (!expanded) return
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OneLineText(if (exercise.disabled) "выключено" else "включено", modifier = Modifier.weight(1f))
            Switch(
                checked = !exercise.disabled,
                onCheckedChange = { enabled -> onDisabled(!enabled) },
            )
        }
        ScrollRow {
            TrainingMode.entries.filter { mode ->
                exercise.pattern != MovementPattern.CORE || mode != TrainingMode.STRENGTH
            }.forEach { mode ->
                ScrollChip(
                    selected = exercise.currentMode == mode,
                    onClick = { onMode(mode) },
                    label = Labels.mode(mode),
                )
            }
        }
        ScrollRow {
            WeightPickerButton(
                value = draft.weight,
                stepKg = WeightMath.CALIBRATION_STEP_KG,
                allowZero = exercise.accounting == com.pasa.lift.domain.WeightAccounting.BODYWEIGHT_PLUS_LOAD,
            ) { onDraft(draft.copy(weight = it)) }
            RepsPickerButton(draft.reps) { onDraft(draft.copy(reps = it)) }
            RpePickerButton(draft.rpe) { value -> onDraft(draft.copy(rpe = value ?: RpeScale.DEFAULT)) }
        }
        val shownMax = liveMax ?: estimate?.predictedMaxKg
        if (shownMax != null) {
            OneLineText("Максимум: ${Labels.formatKg(shownMax)} кг")
        }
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
                TextButton(onClick = onDelete) { Text("Удалить", maxLines = 1, softWrap = false) }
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

private fun liveEstimate(draft: RecordDraft): Double? {
    val weight = draft.weight.replace(',', '.').toDoubleOrNull() ?: return null
    val reps = draft.reps ?: return null
    val rounded = WeightMath.roundDown(weight)
    return PredictedDailyMax.estimate(rounded, reps, draft.rpe)
}
