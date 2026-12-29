package com.pasa.lift.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.ExerciseCategory
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.LoggedSet
import com.pasa.lift.domain.PlannedExercise
import com.pasa.lift.domain.SessionSetAdjuster
import com.pasa.lift.domain.SetKind

private data class SetDraft(
    val kind: SetKind,
    val weightText: String,
    val repsText: String,
    val rpeText: String,
    val usesAddedLoad: Boolean,
)

@Composable
fun DiaryScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val program = state.snapshot.program
    val week = program?.weeks?.getOrNull(state.snapshot.currentWeekIndex) ?: program?.weeks?.firstOrNull()
    val session = week?.sessions?.getOrNull(state.snapshot.currentSessionIndex)
    var note by remember { mutableStateOf("") }
    var drafts by remember(session, state.snapshot.currentSessionIndex) {
        mutableStateOf(session?.exercises?.associate { exercise ->
            exercise.exerciseId to exercise.sets.map { planned ->
                SetDraft(
                    kind = planned.kind,
                    weightText = (planned.addedWeightKg ?: planned.weightKg)?.let(Labels::formatKg).orEmpty(),
                    repsText = planned.reps?.toString().orEmpty(),
                    rpeText = "",
                    usesAddedLoad = planned.addedWeightKg != null,
                )
            }
        }.orEmpty())
    }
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
            groupedExercises(session.exercises, state.exercises).forEach { (category, items) ->
                Text(Labels.category(category), style = MaterialTheme.typography.titleMedium)
                items.forEach { exercise ->
                    val catalogExercise = state.exercises.firstOrNull { it.id == exercise.exerciseId }
                    Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                    val sets = drafts[exercise.exerciseId].orEmpty()
                    sets.forEachIndexed { index, draft ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(Labels.setKind(draft.kind), modifier = Modifier.width(88.dp))
                            CompactField(
                                value = draft.weightText,
                                label = "кг",
                                onValueChange = { value ->
                                    drafts = updateDraft(drafts, exercise, index) { it.copy(weightText = filterDecimal(value, 2)) }
                                    drafts = maybeRecalculate(drafts, exercise, index, catalogExercise, state.snapshot.profile.bodyWeightKg)
                                },
                            )
                            CompactField(
                                value = draft.repsText,
                                label = "повт.",
                                onValueChange = { value ->
                                    drafts = updateDraft(drafts, exercise, index) { it.copy(repsText = value.filter { char -> char.isDigit() }) }
                                    drafts = maybeRecalculate(drafts, exercise, index, catalogExercise, state.snapshot.profile.bodyWeightKg)
                                },
                            )
                            if (draft.kind != SetKind.WARMUP) {
                                CompactField(
                                    value = draft.rpeText,
                                    label = if (draft.kind == SetKind.TOP) "RPE" else "RPE?",
                                    onValueChange = { value ->
                                        drafts = updateDraft(drafts, exercise, index) { it.copy(rpeText = filterDecimal(value, 1)) }
                                        drafts = maybeRecalculate(drafts, exercise, index, catalogExercise, state.snapshot.profile.bodyWeightKg)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Text("Работа вне плана")
            OutlinedTextField(extraName, { extraName = it }, label = { Text("Имя упражнения из каталога") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraWeight, { extraWeight = it }, label = { Text("Вес, кг") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraReps, { extraReps = it }, label = { Text("Повторы") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(extraRpe, { extraRpe = filterDecimal(it, 1) }, label = { Text("RPE") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val logged = session.exercises.map { exercise ->
                        LoggedExercise(exercise.exerciseId, drafts[exercise.exerciseId].orEmpty().map { it.toLoggedSet() })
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

@Composable
private fun CompactField(value: String, label: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.width(96.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

private fun updateDraft(
    drafts: Map<String, List<SetDraft>>,
    exercise: PlannedExercise,
    index: Int,
    transform: (SetDraft) -> SetDraft,
): Map<String, List<SetDraft>> {
    val sets = drafts[exercise.exerciseId].orEmpty().toMutableList()
    if (index !in sets.indices) return drafts
    sets[index] = transform(sets[index])
    return drafts + (exercise.exerciseId to sets)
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
    val anchor = sets.indexOfFirst { it.kind == SetKind.TOP || it.kind == SetKind.CALIBRATION }
        .takeIf { it >= 0 }
        ?: sets.indexOfFirst { it.kind != SetKind.WARMUP }
    if (index != anchor) return drafts
    if (edited.kind == SetKind.WARMUP) return drafts
    return recalculate(drafts, exercise, catalogExercise, bodyWeightKg)
}

private fun filterDecimal(value: String, maxFractionDigits: Int): String {
    val normalized = value.replace('.', ',')
    val filtered = buildString {
        var separatorSeen = false
        normalized.forEach { char ->
            when {
                char.isDigit() -> append(char)
                char == ',' && !separatorSeen -> {
                    append(char)
                    separatorSeen = true
                }
            }
        }
    }
    val parts = filtered.split(',')
    return if (parts.size == 1) {
        filtered
    } else {
        parts[0] + "," + parts[1].take(maxFractionDigits)
    }
}

private fun parseDecimal(text: String): Double? {
    val normalized = text.replace(',', '.')
    if (normalized.isEmpty() || normalized.endsWith('.')) return null
    return normalized.toDoubleOrNull()
}

private fun recalculate(
    drafts: Map<String, List<SetDraft>>,
    exercise: PlannedExercise,
    catalogExercise: com.pasa.lift.domain.Exercise?,
    bodyWeightKg: Double?,
): Map<String, List<SetDraft>> {
    val source = catalogExercise ?: return drafts
    val logged = drafts[exercise.exerciseId].orEmpty().map { it.toLoggedSet() }
    val adjusted = SessionSetAdjuster.afterInput(source, bodyWeightKg, exercise.sets, logged)
    val draftsNow = drafts[exercise.exerciseId].orEmpty()
    val next = adjusted.mapIndexed { index, set ->
        val previous = draftsNow.getOrNull(index) ?: return drafts
        if (index == adjusted.indexOfFirst { it.kind == SetKind.TOP || it.kind == SetKind.CALIBRATION } || previous.kind == SetKind.WARMUP) {
            previous
        } else {
            previous.copy(
                weightText = (set.addedWeightKg ?: set.weightKg)?.let(Labels::formatKg).orEmpty(),
                repsText = set.reps?.toString().orEmpty(),
            )
        }
    }
    return drafts + (exercise.exerciseId to next)
}

private fun SetDraft.toLoggedSet(): LoggedSet {
    val number = parseDecimal(weightText) ?: weightText.replace(',', '.').toDoubleOrNull()
    return LoggedSet(
        kind = kind,
        weightKg = if (usesAddedLoad) null else number,
        addedWeightKg = if (usesAddedLoad) number else null,
        reps = repsText.toIntOrNull(),
        rpe = parseDecimal(rpeText) ?: rpeText.replace(',', '.').trimEnd('.').toDoubleOrNull(),
    )
}

private fun groupedExercises(
    planned: List<PlannedExercise>,
    catalog: List<com.pasa.lift.domain.Exercise>,
): List<Pair<ExerciseCategory, List<PlannedExercise>>> {
    return com.pasa.lift.domain.CategoryRules.displayOrder.mapNotNull { category ->
        val items = planned.filter { exercise ->
            val source = catalog.firstOrNull { it.id == exercise.exerciseId }
            (source?.primaryCategory() ?: com.pasa.lift.domain.CategoryRules.defaultCategory(exercise.pattern)) == category
        }
        if (items.isEmpty()) null else category to items
    }
}
