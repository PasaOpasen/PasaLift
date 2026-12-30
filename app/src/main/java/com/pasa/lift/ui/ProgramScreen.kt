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
import com.pasa.lift.domain.ExerciseAvailability
import com.pasa.lift.domain.ProgramRules
import com.pasa.lift.domain.TrainingWeek

@Composable
fun ProgramScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val program = state.snapshot.program
    var replaceKey by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Программа", style = MaterialTheme.typography.headlineSmall)
        if (program == null) {
            Text("Сначала заполните профиль и соберите программу.")
            Button(onClick = { viewModel.generateProgram() }) { Text("Собрать программу") }
            return@Column
        }
        Text("Вся программа: ${program.weeks.size} нед. Каждая ${ProgramRules.DELOAD_EVERY}-я неделя легче.")
        program.weeks.forEachIndexed { weekIndex, week ->
            WeekBlock(
                viewModel = viewModel,
                state = state,
                weekIndex = weekIndex,
                week = week,
                current = weekIndex == state.snapshot.currentWeekIndex,
                replaceKey = replaceKey,
                onReplaceKey = { replaceKey = it },
            )
        }
    }
}

@Composable
private fun WeekBlock(
    viewModel: PasaLiftViewModel,
    state: LiftUiState,
    weekIndex: Int,
    week: TrainingWeek,
    current: Boolean,
    replaceKey: Triple<Int, Int, Int>?,
    onReplaceKey: (Triple<Int, Int, Int>?) -> Unit,
) {
    val title = buildString {
        append("Неделя ${week.weekNumber}")
        if (current) append(" · текущая")
        if (ProgramRules.isDeloadWeek(week.weekNumber)) append(" · легче")
    }
    Text(title, style = MaterialTheme.typography.titleMedium)
    if (week.calibrationOnly) {
        Text("Пока нет личного рекорда приоритетов, неделя собрана как калибровочная.")
    }
    week.messages.forEach { Text(it, color = MaterialTheme.colorScheme.secondary) }
    week.sessions.forEachIndexed { sessionIndex, session ->
        Text("День ${sessionIndex + 1} · ${Labels.weekday(session.weekday)}", style = MaterialTheme.typography.titleSmall)
        if (current) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Labels.weekdays.forEachIndexed { weekday, label ->
                    FilterChip(
                        selected = session.weekday == weekday,
                        onClick = { viewModel.shiftDay(weekIndex, sessionIndex, weekday) },
                        label = { Text(label) },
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
                editable = current,
                replaceKey = replaceKey,
                onReplaceKey = onReplaceKey,
            )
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
    exercise: com.pasa.lift.domain.PlannedExercise,
    groups: String,
    editable: Boolean,
    replaceKey: Triple<Int, Int, Int>?,
    onReplaceKey: (Triple<Int, Int, Int>?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Text(exercise.name, style = MaterialTheme.typography.titleSmall)
        if (groups.isNotBlank()) Text(groups)
        Text("${Labels.role(exercise.role)} · ${Labels.mode(exercise.mode)} · отдых ${Labels.rest(exercise.rest.prescribedSeconds)}")
        exercise.substitutedFromName?.let { Text("Замена вместо «$it»") }
        exercise.sets.forEachIndexed { setIndex, set ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(Labels.plannedSet(set), modifier = Modifier.weight(1f))
                if (editable) {
                    TextButton(onClick = { viewModel.removeSet(weekIndex, sessionIndex, exerciseIndex, setIndex) }) {
                        Text("Убрать")
                    }
                }
            }
        }
        if (editable) {
            TextButton(onClick = { onReplaceKey(Triple(weekIndex, sessionIndex, exerciseIndex)) }) {
                Text("Заменить упражнение")
            }
        }
        if (replaceKey == Triple(weekIndex, sessionIndex, exerciseIndex)) {
            state.exercises.filter {
                it.pattern == exercise.pattern &&
                    ExerciseAvailability.isAvailable(it, state.snapshot.profile)
            }.forEach { candidate ->
                TextButton(onClick = {
                    viewModel.replaceExercise(weekIndex, sessionIndex, exerciseIndex, candidate.id)
                    onReplaceKey(null)
                }) { Text(candidate.name) }
            }
        }
    }
}
