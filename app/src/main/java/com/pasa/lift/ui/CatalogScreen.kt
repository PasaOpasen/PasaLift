package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.CategoryRules
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.TrainingMode

@Composable
fun CatalogScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    var newName by remember { mutableStateOf("") }
    var newPattern by remember { mutableStateOf(MovementPattern.CORE) }
    var newMode by remember { mutableStateOf(TrainingMode.CORE_SKILL) }
    var renameTarget by remember { mutableStateOf<Exercise?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Exercise?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Каталог", style = MaterialTheme.typography.headlineSmall)
        Text("Обязательное упражнение можно выключить. Удалить его нельзя.")
        CategoryRules.displayOrder.forEach { category ->
            val group = state.exercises.filter { it.primaryCategory() == category }
            if (group.isEmpty()) return@forEach
            Text(Labels.category(category), style = MaterialTheme.typography.titleMedium)
            group.forEach { exercise ->
                CatalogExercise(
                    exercise = exercise,
                    onDisabled = { disabled -> viewModel.setDisabled(exercise.id, disabled) },
                    onMode = { mode -> viewModel.changeMode(exercise.id, mode) },
                    onRename = {
                        renameTarget = exercise
                        renameValue = exercise.name
                    },
                    onDelete = { deleteTarget = exercise },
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
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MovementPattern.entries.forEach { pattern ->
                FilterChip(
                    selected = newPattern == pattern,
                    onClick = { newPattern = pattern },
                    label = { Text(Labels.pattern(pattern)) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

@Composable
private fun CatalogExercise(
    exercise: Exercise,
    onDisabled: (Boolean) -> Unit,
    onMode: (TrainingMode) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                Text("${Labels.pattern(exercise.pattern)} · ${Labels.mode(exercise.currentMode)}")
            }
            Switch(
                checked = !exercise.disabled,
                onCheckedChange = { enabled -> onDisabled(!enabled) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        if (!exercise.mandatory) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRename) { Text("Переименовать") }
                TextButton(onClick = onDelete) { Text("Удалить") }
            }
        }
    }
}
