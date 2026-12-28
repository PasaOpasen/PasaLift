package com.pasa.lift.domain

data class SessionSlot(
    val pattern: MovementPattern,
    val role: ExerciseRole,
    val preferredExerciseId: String,
    val secondPriorityExposure: Boolean = false,
)

object WeekTemplates {
    fun weekdays(days: Int): List<Int> = when (days) {
        2 -> listOf(0, 3)
        3 -> listOf(0, 3, 5)
        4 -> listOf(0, 1, 3, 4)
        5 -> listOf(0, 1, 2, 4, 5)
        6 -> listOf(0, 1, 2, 3, 4, 5)
        else -> error("Число дней должно быть от 2 до 6")
    }

    fun hoursBetween(fromWeekday: Int, toWeekday: Int): Int = (toWeekday - fromWeekday) * 24

    fun slotsFor(days: Int): List<List<SessionSlot>> = when (days) {
        2 -> twoDays()
        3 -> threeDays()
        4 -> fourDays()
        5 -> fiveDays()
        6 -> sixDays()
        else -> error("Число дней должно быть от 2 до 6")
    }

    private fun slot(
        pattern: MovementPattern,
        role: ExerciseRole,
        preferred: String,
        second: Boolean = false,
    ) = SessionSlot(pattern, role, preferred, second)

    private fun twoDays() = listOf(
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
            slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.PRIORITY, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
        ),
    )

    private fun threeDays() = listOf(
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
            slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.PRIORITY, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
        ),
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
        ),
    )

    private fun fourDays() = listOf(
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_NEUTRAL),
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
        ),
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
        ),
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.PRIORITY, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
        ),
    )

    private fun fiveDays() = listOf(
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
        ),
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.PRIORITY, MandatoryExercises.PULLUP_PRONATED),
        ),
        listOf(
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
        ),
        listOf(
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
            slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.SQUAT_HACK),
        ),
    )

    private fun sixDays() = listOf(
        listOf(
            slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
            slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
        ),
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_SUPINATED),
        ),
        listOf(
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
        ),
        listOf(
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.PRIORITY, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
        ),
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
            slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.SQUAT_HACK),
        ),
    )
}
