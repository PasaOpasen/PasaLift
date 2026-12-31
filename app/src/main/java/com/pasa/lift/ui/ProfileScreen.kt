package com.pasa.lift.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.ProfileRules
import com.pasa.lift.domain.ProgramRules
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.WeightMath

@Composable
fun ProfileScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val profile = state.snapshot.profile
    val context = LocalContext.current
    var body by remember(profile.bodyWeightKg) { mutableStateOf(profile.bodyWeightKg?.let(Labels::formatKg).orEmpty()) }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(viewModel.exportBackup().toByteArray())
            }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            viewModel.importBackup(text)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Профиль", style = MaterialTheme.typography.headlineSmall)
        Text("RPE — оценка тяжести подхода от 6 до 10. Чем выше число, тем меньше запас до отказа.")
        RpeScale.choices().forEach { choice ->
            OneLineText(RpeScale.display(choice.rpe))
        }
        Text("Дни в неделю")
        ScrollRow {
            (2..6).forEach { days ->
                ScrollChip(
                    selected = profile.trainingDaysPerWeek == days,
                    onClick = { viewModel.setDays(days) },
                    label = "$days",
                )
            }
        }
        Text("Длина новой программы")
        ScrollRow {
            ProgramRules.ALLOWED_WEEKS.forEach { weeks ->
                ScrollChip(
                    selected = profile.programWeeks == weeks,
                    onClick = { viewModel.setProgramWeeks(weeks) },
                    label = "$weeks нед.",
                )
            }
        }
        OutlinedTextField(
            value = body,
            onValueChange = {
                body = WeightMath.filterKgInput(it)
                viewModel.setBodyWeight(body)
            },
            label = { Text("Вес тела, кг") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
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
                val selected = exercise.id in profile.priorityExerciseIds
                val reason = ProfileRules.priorityBlockReason(
                    viewModel.currentEngine().catalog,
                    profile,
                    exercise.id,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                    ScrollRow {
                        ScrollChip(
                            selected = selected,
                            onClick = { viewModel.togglePriority(exercise.id) },
                            enabled = selected || reason == null,
                            label = if (reason == null) exercise.name else "${exercise.name} · $reason",
                        )
                    }
                    OneLineText(CategoryRules.describe(exercise), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onClick = { createBackup.launch("PasaLift-backup.txt") }, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить резервную копию", maxLines = 1, softWrap = false)
        }
        Button(onClick = { openBackup.launch(arrayOf("text/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Восстановить из копии", maxLines = 1, softWrap = false)
        }
    }
}
