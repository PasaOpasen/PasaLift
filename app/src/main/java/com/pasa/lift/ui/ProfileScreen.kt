package com.pasa.lift.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.Equipment
import com.pasa.lift.domain.TrainingMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val profile = state.snapshot.profile
    val context = LocalContext.current
    var body by remember(profile.bodyWeightKg) { mutableStateOf(profile.bodyWeightKg?.let(Labels::formatKg).orEmpty()) }
    val calibration = remember { mutableStateMapOf<String, Triple<String, String, String>>() }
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Профиль", style = MaterialTheme.typography.headlineSmall)
        Text("Дни в неделю")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { days ->
                FilterChip(
                    selected = profile.trainingDaysPerWeek == days,
                    onClick = { viewModel.setDays(days) },
                    label = { Text("$days") },
                )
            }
        }
        OutlinedTextField(
            value = body,
            onValueChange = {
                body = it
                viewModel.setBodyWeight(it)
            },
            label = { Text("Вес тела, кг") },
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Оборудование")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val available = profile.availableEquipment ?: Equipment.entries.toSet()
            Equipment.entries.forEach { item ->
                FilterChip(
                    selected = item in available,
                    onClick = { viewModel.toggleEquipment(item, item !in available) },
                    label = { Text(Labels.equipment(item)) },
                )
            }
        }
        Text("Приоритеты: выберите 1, 2 или 3 упражнения силы или вариации.")
        state.exercises.filter { !it.disabled && (it.currentMode == TrainingMode.STRENGTH || it.currentMode == TrainingMode.VARIATION) }
            .forEach { exercise ->
                FilterChip(
                    selected = exercise.id in profile.priorityExerciseIds,
                    onClick = { viewModel.togglePriority(exercise.id) },
                    label = { Text(exercise.name) },
                )
            }
        Text("Калибровка приоритетов")
        profile.priorityExerciseIds.forEach { id ->
            val exercise = state.exercises.firstOrNull { it.id == id } ?: return@forEach
            val current = calibration[id] ?: Triple("", "", "")
            Text(exercise.name)
            profile.estimates[id]?.let {
                Text("Текущий ПДМ: ${Labels.formatKg(it.predictedMaxKg)} кг")
            }
            OutlinedTextField(
                value = current.first,
                onValueChange = { calibration[id] = current.copy(first = it) },
                label = { Text("Вес или отягощение, кг") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = current.second,
                onValueChange = { calibration[id] = current.copy(second = it) },
                label = { Text("Повторы") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = current.third,
                onValueChange = { calibration[id] = current.copy(third = it) },
                label = { Text("RPE") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { viewModel.calibrate(id, current.first, current.second, current.third) }) {
                Text("Сохранить калибровку")
            }
        }
        Button(onClick = { viewModel.generateProgram() }, modifier = Modifier.fillMaxWidth()) {
            Text("Собрать программу")
        }
        Button(onClick = { createBackup.launch("PasaLift-backup.txt") }, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить резервную копию")
        }
        Button(onClick = { openBackup.launch(arrayOf("text/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Восстановить из копии")
        }
    }
}
