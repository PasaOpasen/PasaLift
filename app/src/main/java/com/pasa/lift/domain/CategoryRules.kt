package com.pasa.lift.domain

object CategoryRules {
    val displayOrder = listOf(
        ExerciseCategory.PRESS,
        ExerciseCategory.PULL,
        ExerciseCategory.POSTERIOR,
        ExerciseCategory.SQUAT,
        ExerciseCategory.OTHER,
    )

    fun exercisesInPrimaryGroup(exercises: List<Exercise>, category: ExerciseCategory): List<Exercise> {
        return exercises.filter { exercise -> exercise.primaryCategory() == category }
    }

    fun defaultCategory(pattern: MovementPattern): ExerciseCategory = when (pattern) {
        MovementPattern.PRESS -> ExerciseCategory.PRESS
        MovementPattern.VERTICAL_PULL, MovementPattern.HORIZONTAL_PULL -> ExerciseCategory.PULL
        MovementPattern.FLOOR_PULL, MovementPattern.HINGE -> ExerciseCategory.POSTERIOR
        MovementPattern.SQUAT -> ExerciseCategory.SQUAT
        MovementPattern.CORE, MovementPattern.OTHER -> ExerciseCategory.OTHER
    }

    fun defaultLoads(pattern: MovementPattern, fatigue: FatigueCost): List<CategoryLoad> {
        val influence = when (fatigue) {
            FatigueCost.HIGH -> InfluenceLevel.HIGH
            FatigueCost.MEDIUM -> InfluenceLevel.MEDIUM
            FatigueCost.LOW -> InfluenceLevel.LOW
        }
        return listOf(CategoryLoad(defaultCategory(pattern), influence))
    }

    fun checkSession(exercises: List<Exercise>): List<String> {
        val violations = mutableListOf<String>()
        displayOrder.forEach { category ->
            val members = exercises.filter { it.countsInGroup(category) }
            if (members.size > 2) {
                violations += "В один день нельзя ставить больше двух упражнений группы ${label(category)} с влиянием не ниже среднего."
            }
            val high = members.count { it.influenceIn(category) == InfluenceLevel.HIGH }
            if (high > 1) {
                violations += "В один день нельзя ставить два упражнения с высоким влиянием в группе ${label(category)}."
            }
        }
        return violations
    }

    fun checkProgram(exercises: List<Exercise>): List<String> {
        val unique = exercises.distinctBy { it.id }
        val violations = mutableListOf<String>()
        displayOrder.forEach { category ->
            val count = unique.count { it.countsInGroup(category) }
            if (count > ProgramRules.MAX_PROGRAM_EXERCISES_PER_GROUP) {
                violations += "В программу нельзя брать больше четырёх упражнений группы ${label(category)} со средним или высоким влиянием."
            }
        }
        return violations
    }

    fun checkStrengthPriorities(exercises: List<Exercise>): List<String> {
        val violations = mutableListOf<String>()
        if (exercises.size !in 1..3) {
            violations += "Для развития силы нужно выбрать 1, 2 или 3 упражнения."
        }
        val groups = exercises.map { it.primaryCategory() }
        if (groups.distinct().size != groups.size) {
            violations += "Для развития силы упражнения должны быть из разных групп."
        }
        displayOrder.forEach { category ->
            val high = exercises.count { it.influenceIn(category) == InfluenceLevel.HIGH }
            if (high > 1) {
                violations += "Для развития силы можно выбрать только одно упражнение с высоким влиянием в группе ${label(category)}."
            }
        }
        return violations
    }

    fun label(category: ExerciseCategory): String = when (category) {
        ExerciseCategory.PRESS -> "жимовые"
        ExerciseCategory.PULL -> "тяги"
        ExerciseCategory.POSTERIOR -> "задняя цепь"
        ExerciseCategory.SQUAT -> "приседы"
        ExerciseCategory.OTHER -> "прочее"
    }

    fun influenceLabel(influence: InfluenceLevel): String = when (influence) {
        InfluenceLevel.LOW -> "малое"
        InfluenceLevel.MEDIUM -> "среднее"
        InfluenceLevel.HIGH -> "высокое"
    }

    fun describe(exercise: Exercise): String {
        if (exercise.categories.isEmpty()) return label(exercise.primaryCategory())
        return exercise.categories.joinToString(" · ") { load ->
            "${label(load.category)}: ${influenceLabel(load.influence)}"
        }
    }
}
