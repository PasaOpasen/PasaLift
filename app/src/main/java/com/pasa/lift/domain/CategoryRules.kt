package com.pasa.lift.domain

object CategoryRules {
    val displayOrder = listOf(
        ExerciseCategory.PRESS,
        ExerciseCategory.PULL,
        ExerciseCategory.POSTERIOR,
        ExerciseCategory.SQUAT,
        ExerciseCategory.OTHER,
    )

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
            val members = exercises.filter { exercise -> exercise.influenceIn(category) != null }
            if (members.size > 2) {
                violations += "В один день нельзя ставить больше двух упражнений категории ${label(category)}."
            }
            val high = members.count { it.influenceIn(category) == InfluenceLevel.HIGH }
            if (high > 1) {
                violations += "В один день нельзя ставить два упражнения с высоким влиянием в категории ${label(category)}."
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
}
