package com.pasa.lift.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.LoadScheme
import com.pasa.lift.domain.PredictedMaxRules
import com.pasa.lift.domain.ProfileRules
import com.pasa.lift.domain.ProgramEditorRules
import com.pasa.lift.domain.ProgramRules
import com.pasa.lift.domain.ProgramSchemes
import com.pasa.lift.domain.UserProfile
import com.pasa.lift.domain.TrainingProgram
import com.pasa.lift.domain.WeekLayout
import com.pasa.lift.domain.WeekTemplates

class ProgramEditorDraft(
    profile: UserProfile,
    program: TrainingProgram? = null,
) {
    val editingId: String? = program?.id
    var name by mutableStateOf(program?.name.orEmpty())
    var days by mutableIntStateOf((program?.trainingDaysPerWeek ?: profile.trainingDaysPerWeek).coerceIn(2, 6))
    var weeks by mutableIntStateOf(
        when {
            program != null && ProgramRules.isAllowedWeeks(program.programWeeks) -> program.programWeeks
            ProgramRules.isAllowedWeeks(profile.programWeeks) -> profile.programWeeks
            else -> ProgramRules.DEFAULT_WEEKS
        },
    )
    var priorities by mutableStateOf(program?.priorityExerciseIds ?: profile.priorityExerciseIds)
    var excluded by mutableStateOf(program?.excludedExerciseIds ?: emptySet())
    var weekLayout by mutableStateOf(program?.weekLayout ?: WeekLayout.DEFAULT)
    var loadSchemes by mutableStateOf(program?.loadSchemes ?: emptySet())
    var weekdays by mutableStateOf(
        WeekTemplates.sanitizeWeekdays(
            (program?.trainingDaysPerWeek ?: profile.trainingDaysPerWeek).coerceIn(2, 6),
            program?.weekdays.orEmpty(),
        ),
    )
}

@Composable
fun ProgramEditorScreen(
    viewModel: PasaLiftViewModel,
    draft: ProgramEditorDraft,
    modifier: Modifier = Modifier,
    onCreated: () -> Unit,
    onOpenExercise: (String) -> Unit,
) {
    val state = viewModel.state
    val profile = state.snapshot.profile
    var name by draft::name
    var days by draft::days
    var weeks by draft::weeks
    var priorities by draft::priorities
    var excluded by draft::excluded
    var weekLayout by draft::weekLayout
    var loadSchemes by draft::loadSchemes
    var weekdays by draft::weekdays
    val editing = draft.editingId != null
    val draftProfile = profile.copy(priorityExerciseIds = priorities)
    val schemeContext = ProgramSchemes.context(
        catalog = viewModel.currentEngine().catalog,
        profile = profile,
        days = days,
        weeks = weeks,
        priorityIds = priorities,
        excludedExerciseIds = excluded,
        layout = weekLayout,
    )
    val availableLayouts = ProgramSchemes.availableLayouts(schemeContext)
    val availableSchemes = ProgramSchemes.availableSchemes(schemeContext, loadSchemes)
    LaunchedEffect(days, weeks, priorities, excluded, weekLayout, loadSchemes) {
        val layout = ProgramSchemes.sanitizeLayout(weekLayout, schemeContext)
        val schemes = ProgramSchemes.sanitizeSchemes(loadSchemes, schemeContext.copy(layout = layout))
        if (layout != weekLayout) weekLayout = layout
        if (schemes != loadSchemes) loadSchemes = schemes
        if (weekdays.size != days) {
            weekdays = WeekTemplates.weekdays(days)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "name") {
            EditorSection(title = "Имя") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя программы") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
        }
        item(key = "weeks") {
            EditorSection(title = "Длина программы", subtitle = "4, 6, 8, 12 или 16 недель") {
                ScrollRow {
                    ProgramRules.ALLOWED_WEEKS.forEach { value ->
                        ScrollChip(
                            selected = weeks == value,
                            onClick = { weeks = value },
                            label = "$value нед.",
                        )
                    }
                }
            }
        }
        item(key = "days") {
            EditorSection(title = "Дни в неделю", subtitle = "Обычно 3 дня, можно от 2 до 6") {
                ScrollRow {
                    (2..6).forEach { value ->
                        ScrollChip(
                            selected = days == value,
                            onClick = {
                                days = value
                                weekdays = WeekTemplates.weekdays(value)
                            },
                            label = "$value",
                        )
                    }
                }
            }
        }
        item(key = "weekdays") {
            EditorSection(
                title = "Дни недели",
                subtitle = "Выберите ровно $days дня. По умолчанию стоят обычные дни шаблона.",
            ) {
                ScrollRow {
                    Labels.weekdays.forEachIndexed { weekday, label ->
                        val selected = weekday in weekdays
                        ScrollChip(
                            selected = selected,
                            onClick = {
                                weekdays = if (selected) {
                                    weekdays - weekday
                                } else if (weekdays.size < days) {
                                    (weekdays + weekday).sorted()
                                } else {
                                    viewModel.showMessage("Можно выбрать ровно $days дня недели.")
                                    weekdays
                                }
                            },
                            label = label,
                        )
                    }
                }
            }
        }
        if (availableLayouts.size > 1) {
            item(key = "layout") {
                EditorSection(
                    title = "Раскладка недели",
                    subtitle = "Показаны только варианты, которые подходят к дням и упражнениям.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableLayouts.forEach { layout ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                ScrollChip(
                                    selected = weekLayout == layout,
                                    onClick = { weekLayout = layout },
                                    label = ProgramSchemes.layoutLabel(layout),
                                )
                                Text(
                                    ProgramSchemes.layoutDescription(layout, days),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "layout-default") {
                EditorSection(title = "Раскладка недели") {
                    Text(
                        ProgramSchemes.layoutDescription(WeekLayout.DEFAULT, days),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item(key = "priority-title") {
            EditorSection(
                title = "Развитие силы",
                subtitle = "1, 2 или 3 упражнения из разных групп. В одной группе только одно с высоким влиянием.",
            ) {}
        }
        CategoryRules.displayOrder.forEach { category ->
            val group = exercisesInCategory(state.exercises, category)
            if (group.isEmpty()) return@forEach
            item(key = "priority-${category.name}") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(Labels.category(category), style = MaterialTheme.typography.titleSmall)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        splitIntoRows(group, 3).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                row.forEach { exercise ->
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
                            }
                        }
                    }
                }
            }
        }
        item(key = "exercises-title") {
            EditorSection(
                title = "Упражнения программы",
                subtitle = "Выключенное в каталоге или без максимума выбрать нельзя.",
            ) {}
        }
        CategoryRules.displayOrder.forEach { category ->
            val group = exercisesInCategory(state.exercises, category)
            if (group.isEmpty()) return@forEach
            item(key = "exercise-${category.name}") {
                Text(Labels.category(category), style = MaterialTheme.typography.titleSmall)
            }
            group.forEach { exercise ->
                item(key = "exercise-${category.name}-${exercise.id}") {
                    EditorExerciseRow(
                        exercise = exercise,
                        profile = profile,
                        excluded = excluded,
                        onOpen = { onOpenExercise(exercise.id) },
                        onToggle = { enabled ->
                            excluded = if (enabled) excluded - exercise.id else excluded + exercise.id
                            if (!enabled) {
                                priorities = priorities.filterNot { it == exercise.id }
                            }
                        },
                    )
                }
            }
        }
        if (availableSchemes.isNotEmpty() || loadSchemes.isNotEmpty()) {
            item(key = "schemes") {
                EditorSection(
                    title = "Схемы нагрузки",
                    subtitle = "Можно включить несколько. Неподходящие варианты скрыты.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableSchemes.forEach { scheme ->
                            val selected = scheme in loadSchemes
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                ScrollChip(
                                    selected = selected,
                                    onClick = {
                                        loadSchemes = if (selected) loadSchemes - scheme else loadSchemes + scheme
                                    },
                                    label = ProgramSchemes.schemeLabel(scheme),
                                )
                                Text(
                                    ProgramSchemes.schemeDescription(scheme),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (editing) {
            item(key = "edit-note") {
                Text(
                    "Уже выполненные дни останутся как в дневнике. Пересоберутся только ещё не сделанные дни.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item(key = "create") {
            Button(
                onClick = {
                    if (weekdays.size != days) {
                        viewModel.showMessage("Выберите ровно $days дня недели.")
                        return@Button
                    }
                    if (editing) {
                        val id = draft.editingId ?: return@Button
                        if (viewModel.updateProgram(id, name, days, weeks, priorities, excluded, weekLayout, loadSchemes, weekdays)) {
                            onCreated()
                        }
                    } else if (viewModel.generateProgram(name, days, weeks, priorities, excluded, weekLayout, loadSchemes, weekdays)) {
                        onCreated()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (editing) "Сохранить программу" else "Создать программу", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun EditorSection(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            content()
        }
    }
}

@Composable
private fun EditorExerciseRow(
    exercise: Exercise,
    profile: UserProfile,
    excluded: Set<String>,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val blockReason = ProgramEditorRules.catalogBlockReason(exercise, profile)
    val included = blockReason == null && exercise.id !in excluded
    val max = PredictedMaxRules.predictedMaxKg(exercise, profile)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen),
            ) {
                OneLineText(exercise.name, style = MaterialTheme.typography.bodyLarge)
                val detail = when {
                    blockReason != null -> blockReason
                    max != null -> "Максимум: ${Labels.formatKg(max)} кг"
                    else -> CategoryRules.describe(exercise)
                }
                OneLineText(detail, style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = included,
                enabled = blockReason == null,
                onCheckedChange = onToggle,
            )
        }
    }
}

private fun exercisesInCategory(
    exercises: List<Exercise>,
    category: com.pasa.lift.domain.ExerciseCategory,
): List<Exercise> {
    return CategoryRules.exercisesInPrimaryGroup(exercises, category)
}

private fun splitIntoRows(exercises: List<Exercise>, rows: Int): List<List<Exercise>> {
    if (exercises.isEmpty()) return emptyList()
    val rowCount = minOf(rows, exercises.size)
    return List(rowCount) { row ->
        exercises.filterIndexed { index, _ -> index % rowCount == row }
    }
}
