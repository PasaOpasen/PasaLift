package com.pasa.lift.ui

import com.pasa.lift.domain.ExerciseCategory
import com.pasa.lift.domain.ExerciseRole
import com.pasa.lift.domain.FatigueCost
import com.pasa.lift.domain.InfluenceLevel
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PlannedSet
import com.pasa.lift.domain.SetKind
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.WeightAccounting

object Labels {
    val weekdays = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

    fun weekday(index: Int): String = weekdays.getOrElse(index) { "день" }

    fun category(category: ExerciseCategory): String = com.pasa.lift.domain.CategoryRules.label(category)

    fun influence(influence: InfluenceLevel): String = com.pasa.lift.domain.CategoryRules.influenceLabel(influence)

    fun pattern(pattern: MovementPattern): String = when (pattern) {
        MovementPattern.SQUAT -> "присед"
        MovementPattern.FLOOR_PULL -> "тяга с пола"
        MovementPattern.HINGE -> "наклон и задняя цепь"
        MovementPattern.PRESS -> "жим"
        MovementPattern.VERTICAL_PULL -> "вертикальная тяга"
        MovementPattern.HORIZONTAL_PULL -> "горизонтальная тяга"
        MovementPattern.CORE -> "корпус"
        MovementPattern.OTHER -> "другое"
    }

    fun mode(mode: TrainingMode): String = when (mode) {
        TrainingMode.STRENGTH -> "сила"
        TrainingMode.VARIATION -> "вариация"
        TrainingMode.VOLUME -> "объём"
        TrainingMode.CORE_SKILL -> "другое"
    }

    fun modeDescription(mode: TrainingMode): String = when (mode) {
        TrainingMode.STRENGTH -> "верхний подход и расчёт максимума"
        TrainingMode.VARIATION -> "соседнее движение, 4–8 повторов"
        TrainingMode.VOLUME -> "6–12 повторов, рост по запасу"
        TrainingMode.CORE_SKILL -> "повторы или время с запасом"
    }

    fun modeChoice(mode: TrainingMode): String = "${mode(mode)} (${modeDescription(mode)})"

    fun role(role: ExerciseRole): String = when (role) {
        ExerciseRole.HEAVY -> "тяжёлое"
        ExerciseRole.VARIATION -> "вариация"
        ExerciseRole.VOLUME -> "объём"
        ExerciseRole.ACCESSORY -> "дополнительно"
        ExerciseRole.CORE -> "другое"
        ExerciseRole.PRIORITY -> "приоритет"
    }

    fun setKind(kind: SetKind): String = when (kind) {
        SetKind.WARMUP -> "разминка"
        SetKind.TOP -> "верхний"
        SetKind.BACKOFF -> "backoff"
        SetKind.WORKING -> "рабочий"
        SetKind.CALIBRATION -> "калибровка"
    }

    fun fatigue(cost: FatigueCost): String = when (cost) {
        FatigueCost.LOW -> "простое"
        FatigueCost.MEDIUM -> "среднее"
        FatigueCost.HIGH -> "тяжёлое"
    }

    fun accounting(accounting: WeightAccounting): String = when (accounting) {
        WeightAccounting.EXTERNAL -> "внешний вес"
        WeightAccounting.BODYWEIGHT_PLUS_LOAD -> "вес тела плюс отягощение"
        WeightAccounting.BODYWEIGHT_ONLY -> "только свой вес"
        WeightAccounting.TIME -> "время"
        WeightAccounting.SIMPLE -> "простой учёт"
    }

    fun plannedSet(set: PlannedSet): String {
        val parts = mutableListOf(setKind(set.kind))
        set.reps?.let { parts += "$it повт." }
        if (set.repsMin != null && set.repsMax != null && set.reps == null) {
            parts += "${set.repsMin}–${set.repsMax} повт."
        }
        set.weightKg?.let { parts += "${formatKg(it)} кг" }
        set.addedWeightKg?.let { parts += "+${formatKg(it)} кг" }
        set.targetRpe?.let { parts += "RPE ${formatRpe(it)}" }
        set.durationSeconds?.let { parts += "$it с" }
        return parts.joinToString(" · ")
    }

    fun rest(seconds: Int): String {
        val minutes = seconds / 60.0
        return if (minutes == minutes.toInt().toDouble()) {
            "${minutes.toInt()} мин"
        } else {
            String.format("%.1f мин", minutes).replace('.', ',')
        }
    }

    fun formatKg(value: Double): String {
        return if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString().replace('.', ',')
    }

    fun formatRpe(value: Double): String {
        return if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString().replace('.', ',')
    }
}
