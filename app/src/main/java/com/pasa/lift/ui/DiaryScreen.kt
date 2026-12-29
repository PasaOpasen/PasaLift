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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.LoggedSet
import com.pasa.lift.domain.SetKind
import com.pasa.lift.domain.TrainingMode

@Composable
fun DiaryScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val program = state.snapshot.program
    val week = program?.weeks?.getOrNull(state.snapshot.currentWeekIndex) ?: program?.weeks?.firstOrNull()
    val session = week?.sessions?.getOrNull(state.snapshot.currentSessionIndex)
    var note by remember { mutableStateOf("") }
    val drafts = remember(session, state.snapshot.currentSessionIndex) { mutableStateMapOf<String, MutableList<LoggedSet>>() }
    var extraName by remember { mutableStateOf("") }
    var extraWeight by remember { mutableStateOf("") }
    var extraReps by remember { mutableStateOf("") }
    var extraRpe by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Дневник", style = MaterialTheme.typography.headlineSmall)
        if (session == null) {
            Text("Нет текущей тренировки. Соберите программу на экране профиля.")
        } else {
            Text("Текущий день: ${Labels.weekday(session.weekday)}")
            session.exercises.forEach { exercise ->
                Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                val sets = drafts.getOrPut(exercise.exerciseId) {
                    exercise.sets.map { planned ->
                        LoggedSet(
                            kind = planned.kind,
                            weightKg = planned.weightKg,
                            addedWeightKg = planned.addedWeightKg,
                            reps = planned.reps,
                        )
                    }.toMutableList()
                }
                sets.forEachIndexed { index, logged ->
                    Text(Labels.setKind(logged.kind))
                    OutlinedTextField(
                        value = (logged.addedWeightKg ?: logged.weightKg)?.let(Labels::formatKg).orEmpty(),
                        onValueChange = { raw ->
                            val value = raw.replace(',', '.').toDoubleOrNull()
                            sets[index] = if (logged.addedWeightKg != null || exercise.mode == TrainingMode.STRENGTH && logged.weightKg == state.snapshot.profile.bodyWeightKg) {
                                logged.copy(addedWeightKg = value)
                            } else {
                                logged.copy(weightKg = value)
                            }
                        },
                        label = { Text("Вес, кг") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = logged.reps?.toString().orEmpty(),
                        onValueChange = { raw -> sets[index] = logged.copy(reps = raw.toIntOrNull()) },
                        label = { Text("Повторы") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (logged.kind != SetKind.WARMUP) {
                        OutlinedTextField(
                            value = logged.rpe?.let(Labels::formatRpe).orEmpty(),
                            onValueChange = { raw -> sets[index] = logged.copy(rpe = raw.replace(',', '.').toDoubleOrNull()) },
                            label = { Text(if (logged.kind == SetKind.TOP) "RPE обязательно" else "RPE, если есть") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Text("Работа вне плана")
            OutlinedTextField(extraName, { extraName = it }, label = { Text("Имя упражнения из каталога") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraWeight, { extraWeight = it }, label = { Text("Вес, кг") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraReps, { extraReps = it }, label = { Text("Повторы") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraRpe, { extraRpe = it }, label = { Text("RPE") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val logged = session.exercises.map { exercise ->
                        LoggedExercise(exercise.exerciseId, drafts[exercise.exerciseId].orEmpty())
                    }.toMutableList()
                    val extra = state.exercises.firstOrNull { it.name.equals(extraName.trim(), ignoreCase = true) }
                    if (extra != null) {
                        logged += LoggedExercise(
                            extra.id,
                            listOf(
                                LoggedSet(
                                    kind = SetKind.TOP,
                                    weightKg = extraWeight.replace(',', '.').toDoubleOrNull(),
                                    reps = extraReps.toIntOrNull(),
                                    rpe = extraRpe.replace(',', '.').toDoubleOrNull(),
                                ),
                            ),
                            planned = false,
                        )
                    }
                    viewModel.completeWorkout(note, logged)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Записать тренировку") }
            Button(onClick = { viewModel.missWorkout() }, modifier = Modifier.fillMaxWidth()) {
                Text("Пропустить тренировку")
            }
        }
        Text("История", style = MaterialTheme.typography.titleMedium)
        if (state.snapshot.diary.workouts.isEmpty()) {
            Text("Записей пока нет.")
        }
        state.snapshot.diary.workouts.asReversed().forEach { workout ->
            val status = if (workout.completed) "выполнена" else "пропущена"
            Text("Тренировка $status" + (workout.note?.let { " · $it" } ?: ""))
        }
    }
}
