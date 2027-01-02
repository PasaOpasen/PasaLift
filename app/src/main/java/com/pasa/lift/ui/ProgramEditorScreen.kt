package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.PredictedMaxRules
import com.pasa.lift.domain.ProfileRules
import com.pasa.lift.domain.ProgramEditorRules
import com.pasa.lift.domain.ProgramRules

@Composable
fun ProgramEditorScreen(
    viewModel: PasaLiftViewModel,
    modifier: Modifier = Modifier,
    onCreated: () -> Unit,
) {
    val state = viewModel.state
    val profile = state.snapshot.profile
    var name by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(profile.trainingDaysPerWeek.coerceIn(2, 6)) }
    var weeks by remember {
        mutableIntStateOf(
            if (ProgramRules.isAllowedWeeks(profile.programWeeks)) {
                profile.programWeeks
            } else {
                ProgramRules.DEFAULT_WEEKS
            },
        )
    }
    var priorities by remember { mutableStateOf(profile.priorityExerciseIds) }
    var excluded by remember { mutableStateOf(emptySet<String>()) }
    val draftProfile = profile.copy(priorityExerciseIds = priorities)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Имя программы") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Text("Длина программы")
        ScrollRow {
            ProgramRules.ALLOWED_WEEKS.forEach { value ->
                ScrollChip(
                    selected = weeks == value,
                    onClick = { weeks = value },
                    label = "$value нед.",
                )
            }
        }
        Text("Дни в неделю")
        ScrollRow {
            (2..6).forEach { value ->
                ScrollChip(
                    selected = days == value,
                    onClick = { days = value },
                    label = "$value",
                )
            }
        }
        Text("Развитие силы: 1, 2 или 3 упражнения из разных групп.")
        Text("В одной группе можно взять только одно упражнение с высоким влиянием.")
        CategoryRules.displayOrder.forEach { category ->
            val group = state.exercises.filter { exercise ->
                exercise.categories.any { it.category == category } ||
                    (exercise.categories.isEmpty() && exercise.primaryCategory() == category)
            }
            if (group.isEmpty()) return@forEach
            Text(Labels.category(category), style = MaterialTheme.typography.titleMedium)
            group.forEach { exercise ->
                val selected = exercise.id in priorities
                val included = ProgramEditorRules.canInclude(exercise, profile) && exercise.id !in excluded
                val reason = when {
                    !included && ProgramEditorRules.catalogBlockReason(exercise, profile) != null ->
                        ProgramEditorRules.catalogBlockReason(exercise, profile)
                    !included -> "выключено в программе"
                    else -> ProfileRules.priorityBlockReason(
                        viewModel.currentEngine().catalog,
                        draftProfile,
                        exercise.id,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                    ScrollRow {
                        ScrollChip(
                            selected = selected,
                            onClick = {
                                priorities = if (selected) {
                                    priorities.filterNot { it == exercise.id }
                                } else if (priorities.size < 3) {
                                    priorities + exercise.id
                                } else {
                                    viewModel.showMessage("Можно выбрать не больше трёх упражнений для развития силы.")
                                    priorities
                                }
                            },
                            enabled = selected || (included && reason == null),
                            label = if (reason == null) exercise.name else "${exercise.name} · $reason",
                        )
                    }
                    OneLineText(CategoryRules.describe(exercise), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Упражнения программы", style = MaterialTheme.typography.titleMedium)
        CategoryRules.displayOrder.forEach { category ->
            val group = state.exercises.filter { exercise ->
                exercise.categories.any { it.category == category } ||
                    (exercise.categories.isEmpty() && exercise.primaryCategory() == category)
            }
            if (group.isEmpty()) return@forEach
            Text(Labels.category(category), style = MaterialTheme.typography.titleSmall)
            group.forEach { exercise ->
                val blockReason = ProgramEditorRules.catalogBlockReason(exercise, profile)
                val included = blockReason == null && exercise.id !in excluded
                val max = PredictedMaxRules.predictedMaxKg(exercise, profile)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                    ScrollRow {
                        OneLineText(exercise.name, style = MaterialTheme.typography.titleSmall)
                        Switch(
                            checked = included,
                            enabled = blockReason == null,
                            onCheckedChange = { enabled ->
                                excluded = if (enabled) excluded - exercise.id else excluded + exercise.id
                                if (!enabled) {
                                    priorities = priorities.filterNot { it == exercise.id }
                                }
                            },
                        )
                    }
                    if (max != null) {
                        OneLineText("Максимум: ${Labels.formatKg(max)} кг", style = MaterialTheme.typography.bodySmall)
                    }
                    blockReason?.let { OneLineText(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        Button(
            onClick = {
                val before = viewModel.state.snapshot.programs.map { it.id }.toSet()
                viewModel.generateProgram(name, days, weeks, priorities, excluded)
                if (viewModel.state.snapshot.programs.any { it.id !in before }) {
                    onCreated()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Создать программу", maxLines = 1, softWrap = false)
        }
    }
}
