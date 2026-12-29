package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.EquipmentAvailability

@Composable
fun ProgramScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val program = state.snapshot.program
    val week = program?.weeks?.getOrNull(state.snapshot.currentWeekIndex) ?: program?.weeks?.firstOrNull()
    var replaceKey by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Программа", style = MaterialTheme.typography.headlineSmall)
        if (week == null) {
            Text("Сначала заполните профиль и соберите программу.")
            Button(onClick = { viewModel.generateProgram() }) { Text("Собрать программу") }
            return@Column
        }
        Text("Блок ${week.blockIndex}, неделя ${week.weekInBlock} из 4")
        if (week.calibrationOnly) {
            Text("Пока нет калибровки приоритетов, неделя собрана как калибровочная.")
        }
        week.messages.forEach { Text(it, color = MaterialTheme.colorScheme.secondary) }
        week.sessions.forEachIndexed { sessionIndex, session ->
            Text("День ${sessionIndex + 1} · ${Labels.weekday(session.weekday)}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Labels.weekdays.forEachIndexed { weekday, label ->
                    FilterChip(
                        selected = session.weekday == weekday,
                        onClick = { viewModel.shiftDay(sessionIndex, weekday) },
                        label = { Text(label) },
                    )
                }
            }
            CategoryRules.displayOrder.forEach { category ->
                val grouped = session.exercises.mapIndexed { index, planned -> index to planned }.filter { (_, planned) ->
                    val source = state.exercises.firstOrNull { it.id == planned.exerciseId }
                    (source?.primaryCategory() ?: CategoryRules.defaultCategory(planned.pattern)) == category
                }
                if (grouped.isEmpty()) return@forEach
                Text(Labels.category(category))
                grouped.forEach { (exerciseIndex, exercise) ->
                    ProgramExercise(viewModel, state, sessionIndex, exerciseIndex, exercise, replaceKey) { replaceKey = it }
                }
            }
        }
    }
}

@Composable
private fun ProgramExercise(
    viewModel: PasaLiftViewModel,
    state: LiftUiState,
    sessionIndex: Int,
    exerciseIndex: Int,
    exercise: com.pasa.lift.domain.PlannedExercise,
    replaceKey: Pair<Int, Int>?,
    onReplaceKey: (Pair<Int, Int>?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Text(exercise.name, style = MaterialTheme.typography.titleSmall)
        Text("${Labels.role(exercise.role)} · ${Labels.mode(exercise.mode)} · отдых ${Labels.rest(exercise.rest.prescribedSeconds)}")
        exercise.substitutedFromName?.let { Text("Замена вместо «$it»") }
        exercise.sets.forEachIndexed { setIndex, set ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(Labels.plannedSet(set), modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.removeSet(sessionIndex, exerciseIndex, setIndex) }) {
                    Text("Убрать")
                }
            }
        }
        TextButton(onClick = { onReplaceKey(sessionIndex to exerciseIndex) }) {
            Text("Заменить упражнение")
        }
        if (replaceKey == sessionIndex to exerciseIndex) {
            state.exercises.filter {
                it.pattern == exercise.pattern &&
                    EquipmentAvailability.isAvailable(it, state.snapshot.profile)
            }.forEach { candidate ->
                TextButton(onClick = {
                    viewModel.replaceExercise(sessionIndex, exerciseIndex, candidate.id)
                    onReplaceKey(null)
                }) { Text(candidate.name) }
            }
        }
    }
}
