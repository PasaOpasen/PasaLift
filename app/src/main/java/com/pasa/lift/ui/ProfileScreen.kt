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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(viewModel: PasaLiftViewModel, modifier: Modifier = Modifier) {
    val state = viewModel.state
    val profile = state.snapshot.profile
    val context = LocalContext.current
    var body by remember(profile.bodyWeightKg) { mutableStateOf(profile.bodyWeightKg?.let(Labels::formatKg).orEmpty()) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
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
            pendingRestore = text
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Вес тела")
        Text(
            "Нужен для подтягиваний и отжиманий на брусьях. У этих упражнений рабочий вес — вес тела плюс отягощение. Без веса тела нельзя посчитать нагрузку и предполагаемый максимум.",
            style = MaterialTheme.typography.bodySmall,
        )
        WeightInputField(
            value = body,
            requireProgramStep = false,
            onValue = {
                body = it
                viewModel.setBodyWeight(body)
            },
        )
        if (body.isNotBlank() && !com.pasa.lift.domain.WeightMath.isIncompleteKg(body)) {
            val parsed = com.pasa.lift.domain.WeightMath.parseKg(body)
            if (parsed == null || parsed < 0.0) {
                Text("Вес должен быть числом не меньше 0.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Длина, дни недели и упражнения для развития силы задаются при создании программы.")
        Button(onClick = { createBackup.launch("PasaLift-backup.txt") }, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить резервную копию", maxLines = 1, softWrap = false)
        }
        Button(onClick = { openBackup.launch(arrayOf("text/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Восстановить из копии", maxLines = 1, softWrap = false)
        }
    }
    pendingRestore?.let { text ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Восстановить из копии?") },
            text = { Text("Текущие профиль, каталог, программы и дневник будут заменены. Сломанный файл ничего не изменит.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    viewModel.importBackup(text)
                    pendingRestore = null
                }) { Text("Восстановить") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingRestore = null }) { Text("Отмена") }
            },
        )
    }
}
