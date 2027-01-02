package com.pasa.lift.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pasa.lift.domain.RpeScale

@Composable
fun InfoScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("RPE — оценка тяжести подхода от 6 до 10. Чем выше число, тем меньше запас до отказа.")
        Text("RPE обязателен на верхнем подходе силового упражнения. На остальных подходах его можно не указывать.")
        Text("Калибровка — первый рабочий подход, пока у упражнения нет максимума. После веса, повторов и RPE сразу виден предполагаемый максимум, и следующие подходы считаются от него.")
        Text("Разминка стоит перед рабочими подходами. Её не нужно оценивать по RPE, и она не входит в рабочий объём.")
        Text("Пропуск сдвигает неделю. Пропущенный день не считается выполненным и не повышает нагрузку.")
        Text("Каждая четвёртая неделя легче: меньше объём, верхние подходы не тяжелее RPE 7.")
        RpeScale.choices().forEach { choice ->
            OneLineText(RpeScale.display(choice.rpe))
        }
    }
}
