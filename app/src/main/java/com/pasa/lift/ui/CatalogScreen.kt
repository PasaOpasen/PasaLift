package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import com.pasa.lift.domain.ExerciseCategory
import com.pasa.lift.domain.InfluenceLevel
import com.pasa.lift.domain.LiftEstimate
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.WeightMath

private data class RecordDraft(
    val weight: String = "",
    val reps: String = "",
    val rpe: Double = RpeScale.DEFAULT,
)

@OptIn(ExperimentalLayoutApi::class)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Каталог", style = MaterialTheme.typography.headlineSmall)
        Text("Рядом с упражнением видны группы, влияние и личный рекорд.")
        Text("Обязательное упражнение можно выключить. Удалить его нельзя.")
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
                    reps = estimate?.recordReps?.toString().orEmpty(),
                    rpe = estimate?.recordRpe ?: RpeScale.DEFAULT,
                )
                CatalogExercise(
                    exercise = exercise,
                    estimate = estimate,
                    draft = draft,
                    onDisabled = { disabled -> viewModel.setDisabled(exercise.id, disabled) },
                    onMode = { mode -> viewModel.changeMode(exercise.id, mode) },
                    onRename = {
                        renameTarget = exercise
                        renameValue = exercise.name
                    },
                    onDelete = { deleteTarget = exercise },
                    onDraft = { next ->
                        drafts[exercise.id] = next
                        viewModel.updatePersonalRecord(exercise.id, next.weight, next.reps, next.rpe)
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
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MovementPattern.entries.forEach { pattern ->
                FilterChip(
                    selected = newPattern == pattern,
                    onClick = { newPattern = pattern },
                    label = { Text(Labels.pattern(pattern)) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TrainingMode.entries.filter { newPattern != MovementPattern.CORE || it != TrainingMode.STRENGTH }.forEach { mode ->
                FilterChip(
                    selected = newMode == mode,
                    onClick = { newMode = mode },
                    label = { Text(Labels.mode(mode)) },
                )
            }
        }
        Button(onClick = {
            viewModel.addCustom(newName, newPattern, newMode)
            newName = ""
        }) { Text("Добавить") }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogExercise(
    exercise: Exercise,
    estimate: LiftEstimate?,
    draft: RecordDraft,
    onDisabled: (Boolean) -> Unit,
    onMode: (TrainingMode) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDraft: (RecordDraft) -> Unit,
    onCategories: (List<CategoryLoad>) -> Unit,
) {
    val liveMax = liveEstimate(draft)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                Text(CategoryRules.describe(exercise))
                Text("${Labels.pattern(exercise.pattern)} · ${Labels.mode(exercise.currentMode)} · ${Labels.fatigue(exercise.fatigueCost)}")
            }
            Switch(
                checked = !exercise.disabled,
                onCheckedChange = { enabled -> onDisabled(!enabled) },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TrainingMode.entries.filter { mode ->
                exercise.pattern != MovementPattern.CORE || mode != TrainingMode.STRENGTH
            }.forEach { mode ->
                FilterChip(
                    selected = exercise.currentMode == mode,
                    onClick = { onMode(mode) },
                    label = { Text(Labels.mode(mode)) },
                )
            }
        }
        Text("Личный рекорд")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = draft.weight,
                onValueChange = { onDraft(draft.copy(weight = it)) },
                label = { Text("Вес, кг") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            OutlinedTextField(
                value = draft.reps,
                onValueChange = { onDraft(draft.copy(reps = it.filter { char -> char.isDigit() })) },
                label = { Text("Повторы") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
        }
        Text("RPE")
        RpePicker(selected = draft.rpe, onSelect = { value -> onDraft(draft.copy(rpe = value ?: RpeScale.DEFAULT)) })
        val shownMax = liveMax ?: estimate?.predictedMaxKg
        if (shownMax != null) {
            Text("Оценочный максимум: ${Labels.formatKg(shownMax)} кг")
        }
        if (!exercise.mandatory) {
            Text("Группы своего упражнения")
            CategoryRules.displayOrder.forEach { category ->
                val current = exercise.categories.firstOrNull { it.category == category }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = current == null,
                        onClick = { onCategories(exercise.categories.filterNot { it.category == category }) },
                        label = { Text("${Labels.category(category)}: нет") },
                    )
                    InfluenceLevel.entries.forEach { influence ->
                        FilterChip(
                            selected = current?.influence == influence,
                            onClick = {
                                val next = exercise.categories.filterNot { it.category == category } +
                                    CategoryLoad(category, influence)
                                onCategories(next)
                            },
                            label = { Text("${Labels.category(category)}: ${Labels.influence(influence)}") },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRename) { Text("Переименовать") }
                TextButton(onClick = onDelete) { Text("Удалить") }
            }
        }
    }
}

private fun liveEstimate(draft: RecordDraft): Double? {
    val weight = draft.weight.replace(',', '.').toDoubleOrNull() ?: return null
    val reps = draft.reps.toIntOrNull() ?: return null
    val rounded = WeightMath.roundDown(weight)
    return PredictedDailyMax.estimate(rounded, reps, draft.rpe)
}
