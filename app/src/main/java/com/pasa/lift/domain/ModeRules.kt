package com.pasa.lift.domain

object ModeRules {
    private val strengthForbiddenIds = setOf(
        MandatoryExercises.LAT_PULLDOWN,
        MandatoryExercises.LEG_PRESS,
        MandatoryExercises.SQUAT_HACK,
    )

    private val volumeForbiddenIds = setOf(
        MandatoryExercises.DEADLIFT_CONVENTIONAL,
        MandatoryExercises.DEADLIFT_SUMO,
        MandatoryExercises.TRAP_BAR,
        MandatoryExercises.SQUAT_LOW_BAR,
        MandatoryExercises.BENCH,
    )

    fun allows(exercise: Exercise, mode: TrainingMode): Boolean {
        if (mode == TrainingMode.STRENGTH && forbidsStrength(exercise)) return false
        if (mode == TrainingMode.VOLUME && exercise.id in volumeForbiddenIds) return false
        return true
    }

    fun allowedModes(exercise: Exercise): List<TrainingMode> {
        return TrainingMode.entries.filter { allows(exercise, it) }
    }

    fun resolvedMode(exercise: Exercise, requested: TrainingMode?): TrainingMode {
        val candidate = requested ?: exercise.defaultMode
        if (allows(exercise, candidate)) return candidate
        if (allows(exercise, exercise.defaultMode)) return exercise.defaultMode
        return allowedModes(exercise).first()
    }

    fun rejectionMessage(exercise: Exercise, mode: TrainingMode): String? {
        if (allows(exercise, mode)) return null
        return when (mode) {
            TrainingMode.STRENGTH -> "Это упражнение нельзя вести в режиме силы."
            TrainingMode.VOLUME -> "Это упражнение нельзя вести в режиме объёма."
            else -> "Этот режим для упражнения недоступен."
        }
    }

    fun canBeStrengthPriority(exercise: Exercise): Boolean {
        return !exercise.disabled &&
            exercise.pattern != MovementPattern.CORE &&
            exercise.currentMode != TrainingMode.CORE_SKILL &&
            allows(exercise, TrainingMode.STRENGTH)
    }

    fun sanitize(catalog: ExerciseCatalog, profile: UserProfile): UserProfile {
        val overrides = profile.modeOverrides.mapNotNull { (id, mode) ->
            val exercise = catalog.get(id) ?: return@mapNotNull null
            val resolved = resolvedMode(exercise, mode)
            if (resolved == exercise.defaultMode) null else id to resolved
        }.toMap()
        val next = profile.copy(modeOverrides = overrides)
        val allowedPriorities = profile.priorityExerciseIds.filter { id ->
            val exercise = catalog.withProfile(next).firstOrNull { it.id == id } ?: return@filter false
            canBeStrengthPriority(exercise)
        }
        return next.copy(priorityExerciseIds = allowedPriorities)
    }

    private fun forbidsStrength(exercise: Exercise): Boolean {
        return exercise.pattern == MovementPattern.CORE || exercise.id in strengthForbiddenIds
    }
}
