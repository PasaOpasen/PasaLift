package com.pasa.lift.ui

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.LoggedSet
import com.pasa.lift.domain.PlannedExercise
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.SessionSetAdjuster
import com.pasa.lift.domain.SetKind

private data class SetDraft(
    val kind: SetKind,
    val weightText: String,
    val repsText: String,
    val rpe: Double?,
    val usesAddedLoad: Boolean,
    val completed: Boolean = false,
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
                    rpe = if (planned.kind == SetKind.WARMUP) null else planned.targetRpe,
                    usesAddedLoad = planned.addedWeightKg != null,
                )
            }
        }.orEmpty())
    }
    var extraName by remember { mutableStateOf("") }
    var extraWeight by remember { mutableStateOf("") }
    var extraReps by remember { mutableStateOf("") }
    var extraRpe by remember { mutableStateOf(RpeScale.DEFAULT) }
    var extraSets by remember { mutableStateOf(listOf<SetDraft>()) }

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
                val catalogExercise = state.exercises.firstOrNull { it.id == exercise.exerciseId }
                Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                catalogExercise?.let { Text(com.pasa.lift.domain.CategoryRules.describe(it)) }
                val sets = drafts[exercise.exerciseId].orEmpty()
                sets.forEachIndexed { index, draft ->
                    DiarySetRow(
                        draft = draft,
                        onChange = { next ->
                            if (draft.completed) return@DiarySetRow
                            drafts = updateDraft(drafts, exercise.exerciseId, index) { next }
                            drafts = maybeRecalculate(drafts, exercise, index, catalogExercise, state.snapshot.profile.bodyWeightKg)
                        },
                        onToggle = { checked ->
                            drafts = updateDraft(drafts, exercise.exerciseId, index) { it.copy(completed = checked) }
                        },
                        onDelete = {
                            if (!draft.completed) {
                                drafts = drafts + (exercise.exerciseId to sets.filterIndexed { setIndex, _ -> setIndex != index })
                            }
                        },
                    )
                }
                TextButton(onClick = {
                    val last = sets.lastOrNull()
                    val added = SetDraft(
                        kind = SetKind.WORKING,
                        weightText = last?.weightText.orEmpty(),
                        repsText = last?.repsText.orEmpty(),
                        rpe = last?.rpe,
                        usesAddedLoad = last?.usesAddedLoad ?: false,
                    )
                    drafts = drafts + (exercise.exerciseId to (sets + added))
                }) { Text("Добавить подход") }
            }
            Text("Работа вне плана")
            OutlinedTextField(extraName, { extraName = it }, label = { Text("Имя упражнения из каталога") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactField(extraWeight, "кг") { extraWeight = filterDecimal(it, 2) }
                CompactField(extraReps, "повт.") { extraReps = it.filter { char -> char.isDigit() } }
                RpeDropdown(selected = extraRpe, onSelect = { extraRpe = it ?: RpeScale.DEFAULT })
            }
            Button(onClick = {
                extraSets = extraSets + SetDraft(
                    kind = SetKind.TOP,
                    weightText = extraWeight,
                    repsText = extraReps,
                    rpe = extraRpe,
                    usesAddedLoad = false,
                )
            }) { Text("Добавить подход вне плана") }
            extraSets.forEachIndexed { index, draft ->
                DiarySetRow(
                    draft = draft,
                    onChange = { next ->
                        if (!draft.completed) extraSets = extraSets.toMutableList().also { it[index] = next }
                    },
                    onToggle = { checked ->
                        extraSets = extraSets.toMutableList().also { it[index] = draft.copy(completed = checked) }
                    },
                    onDelete = {
                        if (!draft.completed) extraSets = extraSets.filterIndexed { setIndex, _ -> setIndex != index }
                    },
                )
            }
            OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val logged = session.exercises.map { exercise ->
                        LoggedExercise(exercise.exerciseId, drafts[exercise.exerciseId].orEmpty().map { it.toLoggedSet() })
                    }.toMutableList()
                    val extra = state.exercises.firstOrNull { it.name.equals(extraName.trim(), ignoreCase = true) }
                    if (extra != null && extraSets.isNotEmpty()) {
                        logged += LoggedExercise(extra.id, extraSets.map { it.toLoggedSet() }, planned = false)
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
private fun DiarySetRow(
    draft: SetDraft,
    onChange: (SetDraft) -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = draft.completed, onCheckedChange = onToggle)
            Text(Labels.setKind(draft.kind), modifier = Modifier.width(72.dp))
            CompactField(
                value = draft.weightText,
                label = "кг",
                enabled = !draft.completed,
                onValueChange = { onChange(draft.copy(weightText = filterDecimal(it, 2))) },
            )
            CompactField(
                value = draft.repsText,
                label = "повт.",
                enabled = !draft.completed,
                onValueChange = { onChange(draft.copy(repsText = it.filter { char -> char.isDigit() })) },
            )
            if (!draft.completed) {
                TextButton(onClick = onDelete) { Text("Удалить") }
            }
        }
        if (draft.kind != SetKind.WARMUP) {
            if (draft.completed) {
                Text(draft.rpe?.let { "RPE ${Labels.formatRpe(it)}" } ?: "RPE не указан")
            } else {
                RpeDropdown(
                    selected = draft.rpe,
                    onSelect = { onChange(draft.copy(rpe = it)) },
                    allowClear = draft.kind != SetKind.TOP && draft.kind != SetKind.CALIBRATION,
                )
            }
        }
    }
}

@Composable
private fun CompactField(
    value: String,
    label: String,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.width(88.dp),
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
        if (previous.completed || index == adjusted.indexOfFirst { it.kind == SetKind.TOP || it.kind == SetKind.CALIBRATION } || previous.kind == SetKind.WARMUP) {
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
        rpe = rpe,
        completed = completed,
    )
}
