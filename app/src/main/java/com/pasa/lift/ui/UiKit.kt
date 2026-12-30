package com.pasa.lift.ui

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.WeightMath
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ScrollRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun OneLineText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

@Composable
fun ScrollChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
        },
    )
}

@Composable
fun WeightPickerButton(
    value: String,
    enabled: Boolean = true,
    stepKg: Double = WeightMath.PROGRAM_STEP_KG,
    allowZero: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val current = parseDecimal(value)
    TextButton(onClick = { if (enabled) open = true }, enabled = enabled) {
        Text(
            current?.let { "${Labels.formatKg(it)} кг" } ?: "кг",
            maxLines = 1,
            softWrap = false,
        )
    }
    if (open) {
        val choices = WeightMath.pickerChoices(step = stepKg, allowZero = allowZero, currentKg = current)
        val selected = current?.let { kg ->
            val nearest = WeightMath.nearestPickerValue(kg, choices)
            choices.indexOfFirst { kotlin.math.abs(it - nearest) < 1e-6 }.coerceAtLeast(0)
        } ?: choices.indexOfFirst { it >= WeightMath.PICKER_MIN_KG }.coerceAtLeast(0)
        CyclicPickerDialog(
            title = "Вес, кг",
            labels = choices.map { Labels.formatKg(it) },
            selectedIndex = selected,
            onDismiss = { open = false },
            onConfirm = { index ->
                choices.getOrNull(index)?.let { onSelect(Labels.formatKg(it)) }
                open = false
            },
        )
    }
}

@Composable
fun RepsPickerButton(
    reps: Int?,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { if (enabled) open = true }, enabled = enabled) {
        Text(reps?.let { "$it повт." } ?: "повт.", maxLines = 1, softWrap = false)
    }
    if (open) {
        CyclicPickerDialog(
            title = "Повторы",
            labels = (1..20).map { it.toString() },
            selectedIndex = ((reps ?: 1) - 1).coerceIn(0, 19),
            onDismiss = { open = false },
            onConfirm = { index ->
                onSelect(index + 1)
                open = false
            },
        )
    }
}

@Composable
fun RpePickerButton(
    rpe: Double?,
    enabled: Boolean = true,
    allowClear: Boolean = false,
    targetRpe: Double? = null,
    onSelect: (Double?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val choices = RpeScale.choices()
    TextButton(onClick = { if (enabled) open = true }, enabled = enabled) {
        Text(
            when {
                rpe != null -> "RPE ${Labels.formatRpe(rpe)}"
                targetRpe != null -> "RPE · цель ${Labels.formatRpe(targetRpe)}"
                else -> "RPE"
            },
            maxLines = 1,
            softWrap = false,
        )
    }
    if (open) {
        val labels = buildList {
            if (allowClear) add("без RPE")
            choices.forEach { add(RpeScale.display(it.rpe)) }
        }
        val selected = when {
            rpe == null && allowClear -> 0
            rpe == null -> 0
            else -> {
                val index = choices.indexOfFirst { kotlin.math.abs(it.rpe - rpe) < 1e-6 }.coerceAtLeast(0)
                if (allowClear) index + 1 else index
            }
        }
        CyclicPickerDialog(
            title = "RPE",
            labels = labels,
            selectedIndex = selected,
            onDismiss = { open = false },
            onConfirm = { index ->
                if (allowClear && index == 0) {
                    onSelect(null)
                } else {
                    val choiceIndex = if (allowClear) index - 1 else index
                    onSelect(choices.getOrNull(choiceIndex)?.rpe)
                }
                open = false
            },
        )
    }
}

@Composable
fun CyclicPickerDialog(
    title: String,
    labels: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var current by remember { mutableIntStateOf(selectedIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            CyclicWheel(
                labels = labels,
                selectedIndex = current,
                onSelectedIndex = { current = it },
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(current) }) { Text("Выбрать") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun CyclicWheel(
    labels: List<String>,
    selectedIndex: Int,
    onSelectedIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return
    val itemHeight = 44.dp
    val visible = 5
    val loops = 400
    val count = labels.size
    val start = loops / 2 * count + selectedIndex.coerceIn(0, count - 1)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - visible / 2).coerceAtLeast(0))
    val fling = rememberSnapFlingBehavior(lazyListState = listState)
    LaunchedEffect(listState, labels) {
        snapshotFlow {
            val center = listState.firstVisibleItemIndex + visible / 2
            ((center % count) + count) % count
        }.distinctUntilChanged().collect { onSelectedIndex(it) }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(itemHeight * visible),
        contentAlignment = Alignment.Center,
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight * (visible / 2)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(count * loops) { index ->
                val label = labels[index % count]
                val selected = index == listState.firstVisibleItemIndex + visible / 2
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

fun filterDecimal(value: String, maxFractionDigits: Int = 2): String {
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
    return if (parts.size == 1) filtered else parts[0] + "," + parts[1].take(maxFractionDigits)
}

fun parseDecimal(text: String): Double? {
    val normalized = text.replace(',', '.')
    if (normalized.isEmpty() || normalized.endsWith('.')) return null
    return normalized.toDoubleOrNull()
}
