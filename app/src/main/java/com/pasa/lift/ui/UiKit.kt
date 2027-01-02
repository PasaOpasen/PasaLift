package com.pasa.lift.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.DomainResult
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.TrainingMode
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
fun CompactIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    icon: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides size) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.height(size).width(size)) {
            icon()
        }
    }
}

@Composable
fun DeleteIconButton(onClick: () -> Unit, enabled: Boolean = true, compact: Boolean = false) {
    CompactIconButton(
        onClick = onClick,
        contentDescription = "Удалить",
        enabled = enabled,
        size = if (compact) 28.dp else 36.dp,
    ) {
        Icon(Icons.Filled.Delete, contentDescription = "Удалить")
    }
}

@Composable
fun MoveUpIconButton(onClick: () -> Unit, enabled: Boolean = true) {
    CompactIconButton(onClick = onClick, contentDescription = "Выше", enabled = enabled) {
        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Выше")
    }
}

@Composable
fun MoveDownIconButton(onClick: () -> Unit, enabled: Boolean = true) {
    CompactIconButton(onClick = onClick, contentDescription = "Ниже", enabled = enabled) {
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Ниже")
    }
}

@Composable
fun CompactCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 28.dp) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
fun CreateIconButton(onClick: () -> Unit) {
    CompactIconButton(onClick = onClick, contentDescription = "Создать") {
        Icon(Icons.Filled.Add, contentDescription = "Создать")
    }
}

@Composable
fun ExpandIconButton(expanded: Boolean, onClick: () -> Unit) {
    CompactIconButton(
        onClick = onClick,
        contentDescription = if (expanded) "Свернуть" else "Открыть",
    ) {
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "Свернуть" else "Открыть",
        )
    }
}

val WeightFieldWidth = 76.dp
val CompactWeightFieldWidth = 52.dp
val SetCheckWidth = 28.dp
val SetKindWidth = 78.dp
val SetRepsWidth = 44.dp
val SetRpeWidth = 100.dp
val SetDeleteWidth = 28.dp
val SetRemoveWidth = 64.dp

@Composable
fun ModePickerButton(
    current: TrainingMode,
    allowed: List<TrainingMode>,
    onSelect: (TrainingMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ScrollRow {
        OneLineText("Режим тренировки:")
        Box {
            TextButton(onClick = { open = true }) {
                Text(Labels.mode(current), maxLines = 1, softWrap = false)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                allowed.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                Labels.modeChoice(mode),
                                maxLines = 2,
                            )
                        },
                        onClick = {
                            onSelect(mode)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun WeightInputField(
    value: String,
    enabled: Boolean = true,
    label: String = "кг",
    requireProgramStep: Boolean = true,
    onValue: (String) -> Unit,
) {
    val invalid = value.isNotBlank() &&
        !WeightMath.isIncompleteKg(value) &&
        if (requireProgramStep) {
            WeightMath.validateInputKg(value) is DomainResult.Err
        } else {
            val parsed = WeightMath.parseKg(value)
            parsed == null || parsed < 0.0
        }
    OutlinedTextField(
        value = value,
        onValueChange = { onValue(WeightMath.filterKgInput(it)) },
        enabled = enabled,
        singleLine = true,
        isError = invalid,
        label = { Text(label, maxLines = 1, softWrap = false) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.width(WeightFieldWidth),
    )
}

@Composable
fun CompactWeightInputField(
    value: String,
    enabled: Boolean = true,
    placeholder: String = "кг",
    onValue: (String) -> Unit,
) {
    val invalid = value.isNotBlank() &&
        !WeightMath.isIncompleteKg(value) &&
        WeightMath.validateInputKg(value) is DomainResult.Err
    val border = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    BasicTextField(
        value = value,
        onValueChange = { onValue(WeightMath.filterKgInput(it)) },
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .width(CompactWeightFieldWidth)
            .height(32.dp)
            .border(1.dp, border, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                inner()
            }
        },
    )
}

@Composable
fun RepsPickerButton(
    reps: Int?,
    enabled: Boolean = true,
    compact: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides if (compact) 28.dp else 48.dp,
    ) {
        TextButton(
            onClick = { if (enabled) open = true },
            enabled = enabled,
            contentPadding = if (compact) PaddingValues(horizontal = 4.dp, vertical = 0.dp) else PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = if (compact) Modifier.height(32.dp).width(SetRepsWidth) else Modifier,
        ) {
            Text(
                if (compact) reps?.toString() ?: "повт." else reps?.let { "$it повт." } ?: "повт.",
                maxLines = 1,
                softWrap = false,
                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge,
            )
        }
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
    compact: Boolean = false,
    onSelect: (Double?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val choices = RpeScale.choices()
    CompositionLocalProvider(
        LocalMinimumInteractiveComponentSize provides if (compact) 28.dp else 48.dp,
    ) {
        TextButton(
            onClick = { if (enabled) open = true },
            enabled = enabled,
            contentPadding = if (compact) PaddingValues(horizontal = 4.dp, vertical = 0.dp) else PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = if (compact) Modifier.height(32.dp).width(SetRpeWidth) else Modifier,
        ) {
            Text(
                Labels.rpeButton(rpe, targetRpe, compact),
                maxLines = 1,
                softWrap = false,
                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge,
            )
        }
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
    val currentLabel = labels.getOrNull(current).orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (currentLabel.isBlank()) title else "$title · $currentLabel",
                maxLines = 2,
            )
        },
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
    val itemHeight = 36.dp
    val visible = 3
    val loops = 400
    val count = labels.size
    val start = loops / 2 * count + selectedIndex.coerceIn(0, count - 1)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - visible / 2).coerceAtLeast(0))
    val fling = rememberSnapFlingBehavior(lazyListState = listState)
    var highlighted by remember { mutableIntStateOf(selectedIndex.coerceIn(0, count - 1)) }
    LaunchedEffect(listState, labels) {
        snapshotFlow { centeredIndex(listState, count) }
            .distinctUntilChanged()
            .collect { index ->
                highlighted = index
                onSelectedIndex(index)
            }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(itemHeight * visible),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small),
        )
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight * (visible / 2)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(count * loops) { index ->
                val label = labels[index % count]
                val selected = index % count == highlighted
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private fun centeredIndex(listState: LazyListState, count: Int): Int {
    val layout = listState.layoutInfo
    if (layout.visibleItemsInfo.isEmpty() || count <= 0) return 0
    val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
    val closest = layout.visibleItemsInfo.minBy { item ->
        kotlin.math.abs((item.offset + item.size / 2) - viewportCenter)
    }
    return ((closest.index % count) + count) % count
}

fun filterDecimal(value: String, maxFractionDigits: Int = 2): String {
    val filtered = WeightMath.filterKgInput(value)
    val separator = filtered.indexOfFirst { it == '.' || it == ',' || it == ' ' }
    if (separator < 0) return filtered
    return filtered.take(separator + 1) + filtered.drop(separator + 1).filter { it.isDigit() }.take(maxFractionDigits)
}

fun parseDecimal(text: String): Double? = WeightMath.parseKg(text)
