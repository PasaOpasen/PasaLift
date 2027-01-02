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

    fun date(millis: Long?): String {
        if (millis == null || millis <= 0L) return ""
        val date = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return "${date.dayOfMonth}.${date.monthValue}.${date.year}"
    }

    fun weightError(raw: String): String? {
        if (raw.isBlank() || com.pasa.lift.domain.WeightMath.isIncompleteKg(raw)) return null
        val parsed = com.pasa.lift.domain.WeightMath.validateInputKg(raw)
        return (parsed as? com.pasa.lift.domain.DomainResult.Err)?.message
    }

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
        val parts = mutableListOf(setKind(set.kind), plannedReps(set), plannedWeight(set), plannedRpe(set))
        return parts.filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun plannedReps(set: PlannedSet): String {
        set.reps?.let { return "$it" }
        if (set.repsMin != null && set.repsMax != null) {
            return "${set.repsMin}–${set.repsMax}"
        }
        set.durationSeconds?.let { return "$it с" }
        return ""
    }

    fun plannedWeight(set: PlannedSet): String {
        set.addedWeightKg?.let { return "+${formatKg(it)}" }
        set.weightKg?.let { return formatKg(it) }
        return ""
    }

    fun plannedRpe(set: PlannedSet): String {
        return set.targetRpe?.let { "RPE ${formatRpe(it)}" }.orEmpty()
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

    fun rpeButton(rpe: Double?, targetRpe: Double?, compact: Boolean): String {
        return when {
            rpe != null -> "RPE ${formatRpe(rpe)}"
            targetRpe != null && compact -> "цель RPE ${formatRpe(targetRpe)}"
            targetRpe != null -> "RPE · цель ${formatRpe(targetRpe)}"
            else -> "RPE"
        }
    }
}
