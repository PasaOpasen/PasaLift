package com.pasa.lift.domain

data class ConstraintReport(
    val violations: List<String>,
) {
    val ok: Boolean get() = violations.isEmpty()
}

object ConstraintChecker {
    fun check(week: TrainingWeek, catalog: ExerciseCatalog? = null): ConstraintReport {
        val violations = mutableListOf<String>()
        violations += heavyFloorPulls(week)
        violations += squatAndDeadliftSpacing(week)
        violations += hingeAfterHeavyFloorPull(week)
        violations += consecutiveFailurePressDays(week)
        violations += patternCoverage(week)
        violations += restPresent(week)
        violations += warmupMarked(week)
        violations += volumeCeilings(week)
        violations += sessionSizeAndOrder(week, catalog)
        violations += categoryCeilings(week, catalog)
        violations += programGroupCeilings(week, catalog)
        return ConstraintReport(violations)
    }

    fun isHeavySquat(exercise: PlannedExercise): Boolean {
        return exercise.pattern == MovementPattern.SQUAT && isHeavyStrengthWork(exercise)
    }

    fun isHeavyFloorPull(exercise: PlannedExercise): Boolean {
        return exercise.pattern == MovementPattern.FLOOR_PULL && isHeavyStrengthWork(exercise)
    }

    private fun isHeavyStrengthWork(exercise: PlannedExercise): Boolean {
        if (exercise.role != ExerciseRole.HEAVY && exercise.role != ExerciseRole.PRIORITY) return false
        return exercise.sets.any { set ->
            set.kind == SetKind.CALIBRATION ||
                (set.kind == SetKind.TOP && (set.targetRpe ?: 0.0) >= 7.5)
        }
    }

    private fun heavyFloorPulls(week: TrainingWeek): List<String> {
        val count = week.sessions.sumOf { session -> session.exercises.count(::isHeavyFloorPull) }
        return if (count > 1) {
            listOf("В одну неделю нельзя ставить две предельно тяжёлые тяги с пола.")
        } else {
            emptyList()
        }
    }

    private fun squatAndDeadliftSpacing(week: TrainingWeek): List<String> {
        val squatDays = week.sessions.filter { session -> session.exercises.any(::isHeavySquat) }
        val pullDays = week.sessions.filter { session -> session.exercises.any(::isHeavyFloorPull) }
        val violations = mutableListOf<String>()
        for (squat in squatDays) {
            for (pull in pullDays) {
                val hours = kotlin.math.abs(WeekTemplates.hoursBetween(squat.weekday, pull.weekday))
                if (hours < 72) {
                    violations += "Тяжёлый присед и тяжёлая тяга с пола должны быть разнесены не меньше чем на 72 часа."
                }
            }
        }
        return violations.distinct()
    }

    private fun hingeAfterHeavyFloorPull(week: TrainingWeek): List<String> {
        val violations = mutableListOf<String>()
        week.sessions.forEachIndexed { index, session ->
            if (session.exercises.none(::isHeavyFloorPull)) return@forEachIndexed
            val next = week.sessions.getOrNull(index + 1) ?: return@forEachIndexed
            if (next.weekday - session.weekday == 1) {
                val heavyHinge = next.exercises.any {
                    it.pattern == MovementPattern.HINGE &&
                        (it.role == ExerciseRole.HEAVY || it.role == ExerciseRole.PRIORITY)
                }
                val heavyRow = next.exercises.any {
                    it.pattern == MovementPattern.HORIZONTAL_PULL &&
                        (it.role == ExerciseRole.HEAVY || it.role == ExerciseRole.PRIORITY)
                }
                if (heavyHinge || heavyRow) {
                    violations += "После тяжёлой тяги с пола на следующий день нельзя ставить тяжёлую румынскую тягу или тяжёлую тягу к поясу."
                }
            }
        }
        return violations
    }

    private fun consecutiveFailurePressDays(week: TrainingWeek): List<String> {
        val pressFailureDays = week.sessions.map { session ->
            session.weekday to session.exercises.any { exercise ->
                exercise.pattern == MovementPattern.PRESS &&
                    exercise.sets.any { (it.targetRpe ?: 0.0) >= 9.0 }
            }
        }
        for (i in 0 until pressFailureDays.lastIndex) {
            val current = pressFailureDays[i]
            val next = pressFailureDays[i + 1]
            if (current.second && next.second && next.first - current.first == 1) {
                return listOf("Два отказных жимовых дня подряд ставить нельзя.")
            }
        }
        return emptyList()
    }

    private fun patternCoverage(week: TrainingWeek): List<String> {
        if (week.calibrationOnly) return emptyList()
        val required = listOf(
            MovementPattern.SQUAT,
            MovementPattern.FLOOR_PULL,
            MovementPattern.HINGE,
            MovementPattern.PRESS,
            MovementPattern.VERTICAL_PULL,
            MovementPattern.HORIZONTAL_PULL,
        )
        val present = week.sessions.flatMap { it.exercises }.map { it.pattern }.toSet()
        return required.filterNot { it in present }.map {
            "Паттерн $it не закрыт работой на этой неделе."
        }
    }

    private fun restPresent(week: TrainingWeek): List<String> {
        val missing = week.sessions.flatMap { it.exercises }.any { it.rest.prescribedSeconds <= 0 }
        return if (missing) listOf("У каждого упражнения должен быть указан отдых.") else emptyList()
    }

    private fun warmupMarked(week: TrainingWeek): List<String> {
        val violations = mutableListOf<String>()
        week.sessions.flatMap { it.exercises }.forEach { exercise ->
            val warmup = exercise.sets.count { it.kind == SetKind.WARMUP }
            val min = ProgramRules.warmupMinSets(exercise.mode)
            if (warmup < min) {
                violations += "Разминка «${exercise.name}» короче обязательного минимума."
            }
        }
        return violations.distinct()
    }

    private fun volumeCeilings(week: TrainingWeek): List<String> {
        val byExercise = week.sessions.flatMap { it.exercises }
            .groupBy { it.exerciseId }
            .mapValues { (_, items) ->
                items.sumOf { exercise -> exercise.sets.count { it.countsTowardWorkingVolume } }
            }
        val violations = mutableListOf<String>()
        byExercise.forEach { (id, sets) ->
            val roles = week.sessions.flatMap { it.exercises }.filter { it.exerciseId == id }.map { it.role }
            val priority = roles.any { it == ExerciseRole.PRIORITY || it == ExerciseRole.HEAVY }
            if (priority && sets > 12) {
                violations += "У приоритетного движения больше 12 рабочих подходов."
            }
            if (!priority && sets > 8 && roles.none { it == ExerciseRole.CORE }) {
                violations += "У поддерживающего движения больше 8 рабочих подходов."
            }
        }
        return violations
    }

    private fun sessionSizeAndOrder(week: TrainingWeek, catalog: ExerciseCatalog?): List<String> {
        val violations = mutableListOf<String>()
        week.sessions.forEach { session ->
            if (session.exercises.size > ProgramRules.MAX_EXERCISES_PER_SESSION) {
                violations += "В одной тренировке не больше 5 упражнений."
            }
            if (catalog != null) {
                val costs = session.exercises.map { planned ->
                    catalog.get(planned.exerciseId)?.fatigueCost ?: FatigueCost.MEDIUM
                }
                val ordered = costs.sortedByDescending { it.ordinal }
                if (costs != ordered) {
                    violations += "Упражнения тренировки должны идти от тяжёлых к простым."
                }
            }
        }
        return violations.distinct()
    }

    private fun categoryCeilings(week: TrainingWeek, catalog: ExerciseCatalog?): List<String> {
        if (catalog == null) return emptyList()
        return week.sessions.flatMap { session ->
            val exercises = session.exercises.mapNotNull { planned -> catalog.get(planned.exerciseId) }
            CategoryRules.checkSession(exercises)
        }.distinct()
    }

    private fun programGroupCeilings(week: TrainingWeek, catalog: ExerciseCatalog?): List<String> {
        if (catalog == null) return emptyList()
        val exercises = week.sessions.flatMap { session ->
            session.exercises.mapNotNull { planned -> catalog.get(planned.exerciseId) }
        }
        return CategoryRules.checkProgram(exercises)
    }
}
