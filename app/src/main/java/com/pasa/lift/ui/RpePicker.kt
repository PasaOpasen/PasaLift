package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.RpeScale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RpePicker(
    selected: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (allowClear) {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("без RPE") },
            )
        }
        RpeScale.choices().forEach { choice ->
            FilterChip(
                selected = selected != null && kotlin.math.abs(selected - choice.rpe) < 1e-6,
                onClick = { onSelect(choice.rpe) },
                label = { Text(RpeScale.display(choice.rpe)) },
            )
        }
    }
}

@Composable
fun RpeDropdown(
    selected: Double?,
    onSelect: (Double?) -> Unit,
    allowClear: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(selected?.let(RpeScale::display) ?: "RPE")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowClear) {
                DropdownMenuItem(
                    text = { Text("без RPE") },
                    onClick = {
                        onSelect(null)
                        open = false
                    },
                )
            }
            RpeScale.choices().forEach { choice ->
                DropdownMenuItem(
                    text = { Text(RpeScale.display(choice.rpe)) },
                    onClick = {
                        onSelect(choice.rpe)
                        open = false
                    },
                )
            }
        }
    }
}
