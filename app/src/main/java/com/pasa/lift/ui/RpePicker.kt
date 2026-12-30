package com.pasa.lift.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pasa.lift.domain.RpeScale

@Composable
fun RpePicker(
    selected: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false,
) {
    ScrollRow(modifier) {
        if (allowClear) {
            ScrollChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = "без RPE",
            )
        }
        RpeScale.choices().forEach { choice ->
            ScrollChip(
                selected = selected != null && kotlin.math.abs(selected - choice.rpe) < 1e-6,
                onClick = { onSelect(choice.rpe) },
                label = RpeScale.display(choice.rpe),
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
    RpePickerButton(rpe = selected, allowClear = allowClear, onSelect = onSelect)
}
