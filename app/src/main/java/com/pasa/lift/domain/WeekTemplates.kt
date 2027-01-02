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

    fun sanitizeWeekdays(days: Int, selected: List<Int>): List<Int> {
        val unique = selected.filter { it in 0..6 }.distinct().sorted()
        return if (unique.size == days) unique else weekdays(days)
    }

    fun validateWeekdays(days: Int, selected: List<Int>): DomainResult<List<Int>> {
        val unique = selected.filter { it in 0..6 }.distinct().sorted()
        if (unique.size != days) {
            return DomainResult.Err("Выберите ровно $days дня недели.")
        }
        return DomainResult.Ok(unique)
    }

    fun hoursBetween(fromWeekday: Int, toWeekday: Int): Int = (toWeekday - fromWeekday) * 24

    fun slotsFor(days: Int, layout: WeekLayout = WeekLayout.DEFAULT): List<List<SessionSlot>> {
        val resolved = if (ProgramSchemes.layoutAvailable(layout, SchemeContext(days, 4, MovementPattern.entries.toSet(), true, emptyList(), layout))) {
            layout
        } else {
            WeekLayout.DEFAULT
        }
        return when (days) {
            2 -> twoDays()
            3 -> threeDays(resolved)
            4 -> fourDays(resolved)
            5 -> fiveDays()
            6 -> sixDays()
            else -> error("Число дней должно быть от 2 до 6")
        }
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
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
        ),
        listOf(
            slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
            slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
            slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
        ),
    )

    private fun threeDays(layout: WeekLayout) = when (layout) {
        WeekLayout.SMART_PROG_TWICE -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        WeekLayout.SPLIT_MAIN_LIFTS -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
                slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        WeekLayout.FULL_BODY_SHORT -> listOf(
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        WeekLayout.CLASSIC_THREE -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        WeekLayout.INTENSITY_CONTRAST -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        else -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
            ),
        )
    }

    private fun fourDays(layout: WeekLayout) = when (layout) {
        WeekLayout.ONE_MAIN_LIFT -> listOf(
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
                slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
            ),
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
                slot(MovementPattern.SQUAT, ExerciseRole.VARIATION, MandatoryExercises.SQUAT_HIGH_BAR),
            ),
        )
        WeekLayout.BENCH_FOCUS -> listOf(
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.HEAVY, MandatoryExercises.BENCH),
                slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
                slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.LEG_PRESS),
            ),
            listOf(
                slot(MovementPattern.FLOOR_PULL, ExerciseRole.HEAVY, MandatoryExercises.DEADLIFT_CONVENTIONAL),
                slot(MovementPattern.HORIZONTAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.BARBELL_ROW),
            ),
            listOf(
                slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            ),
            listOf(
                slot(MovementPattern.SQUAT, ExerciseRole.HEAVY, MandatoryExercises.SQUAT_LOW_BAR),
                slot(MovementPattern.HINGE, ExerciseRole.VARIATION, MandatoryExercises.RDL),
            ),
        )
        else -> fourDaysDefault()
    }

    private fun fourDaysDefault() = listOf(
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
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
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
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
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
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VARIATION, MandatoryExercises.PULLUP_PRONATED),
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.DIPS),
        ),
        listOf(
            slot(MovementPattern.PRESS, ExerciseRole.VARIATION, MandatoryExercises.BENCH_PAUSE),
            slot(MovementPattern.VERTICAL_PULL, ExerciseRole.VOLUME, MandatoryExercises.LAT_PULLDOWN),
            slot(MovementPattern.SQUAT, ExerciseRole.VOLUME, MandatoryExercises.SQUAT_HACK),
        ),
    )
}
