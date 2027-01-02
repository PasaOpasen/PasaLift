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
        Text("Длина, дни недели и упражнения для развития силы задаются при создании программы.")
        Button(onClick = { createBackup.launch("PasaLift-backup.txt") }, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить резервную копию", maxLines = 1, softWrap = false)
        }
        Button(onClick = { openBackup.launch(arrayOf("text/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Восстановить из копии", maxLines = 1, softWrap = false)
        }
    }
}
