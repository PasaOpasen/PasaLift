package com.pasa.lift.domain

object ProfileRules {
    fun validateDays(days: Int): DomainResult<Int> {
        return if (days in 2..6) {
            DomainResult.Ok(days)
        } else {
            DomainResult.Err("Число тренировочных дней должно быть от 2 до 6.")
        }
    }

    fun changeMode(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exerciseId: String,
        mode: TrainingMode,
    ): DomainResult<UserProfile> {
        val exercise = catalog.get(exerciseId) ?: return DomainResult.Err("Упражнение не найдено.")
        if (exercise.pattern == MovementPattern.CORE && mode == TrainingMode.STRENGTH) {
            return DomainResult.Err("Упражнение корпуса нельзя сделать силовым приоритетом.")
        }
        val overrides = profile.modeOverrides.toMutableMap()
        overrides[exerciseId] = mode
        var next = profile.copy(modeOverrides = overrides)
        if (exerciseId in next.priorityExerciseIds && mode != TrainingMode.STRENGTH && mode != TrainingMode.VARIATION) {
            next = next.copy(priorityExerciseIds = next.priorityExerciseIds.filterNot { it == exerciseId })
        }
        return DomainResult.Ok(next)
    }

    fun setDisabled(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exerciseId: String,
        disabled: Boolean,
    ): DomainResult<UserProfile> {
        catalog.get(exerciseId) ?: return DomainResult.Err("Упражнение не найдено.")
        val disabledIds = profile.disabledExerciseIds.toMutableSet()
        if (disabled) disabledIds += exerciseId else disabledIds -= exerciseId
        val priorities = if (disabled) {
            profile.priorityExerciseIds.filterNot { it == exerciseId }
        } else {
            profile.priorityExerciseIds
        }
        return DomainResult.Ok(
            profile.copy(
                disabledExerciseIds = disabledIds,
                priorityExerciseIds = priorities,
            ),
        )
    }

    fun setPriorities(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        priorityIds: List<String>,
    ): DomainResult<UserProfile> {
        if (priorityIds.size !in 1..3) {
            return DomainResult.Err("Нужно выбрать 1, 2 или 3 приоритетных упражнения.")
        }
        if (priorityIds.distinct().size != priorityIds.size) {
            return DomainResult.Err("Приоритетные упражнения не должны повторяться.")
        }
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        for (id in priorityIds) {
            val exercise = resolved[id] ?: return DomainResult.Err("Упражнение не найдено.")
            if (exercise.disabled) {
                return DomainResult.Err("Выключенное упражнение нельзя сделать приоритетом.")
            }
            if (exercise.currentMode != TrainingMode.STRENGTH && exercise.currentMode != TrainingMode.VARIATION) {
                return DomainResult.Err("Приоритетом можно сделать только упражнение в режиме силы или вариации.")
            }
            if (exercise.pattern == MovementPattern.CORE) {
                return DomainResult.Err("Упражнение корпуса нельзя сделать приоритетом силы.")
            }
        }
        return DomainResult.Ok(profile.copy(priorityExerciseIds = priorityIds))
    }

    fun missingForGeneration(profile: UserProfile, catalog: ExerciseCatalog): List<String> {
        val missing = mutableListOf<String>()
        if (profile.trainingDaysPerWeek !in 2..6) {
            missing += "Нужно указать число тренировочных дней от 2 до 6."
        }
        val usesBodyweight = catalog.withProfile(profile).any {
            !it.disabled && it.accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD
        }
        if (usesBodyweight && (profile.bodyWeightKg == null || profile.bodyWeightKg <= 0.0)) {
            missing += "Нужен текущий вес тела для подтягиваний и брусьев."
        }
        if (profile.priorityExerciseIds.isEmpty()) {
            missing += "Нужно выбрать хотя бы одно приоритетное упражнение."
        }
        return missing
    }

    fun prioritiesNeedCalibration(profile: UserProfile): Boolean {
        return profile.priorityExerciseIds.any { id ->
            profile.estimates[id]?.predictedMaxKg == null && profile.workingWeightsKg[id] == null
        }
    }
}

data class ResolvedPriorities(
    val strengthIds: List<String>,
    val variationIds: List<String>,
    val messages: List<String>,
)

object PriorityResolver {
    fun resolve(catalog: ExerciseCatalog, profile: UserProfile): ResolvedPriorities {
        val exercises = catalog.withProfile(profile).associateBy { it.id }
        val messages = mutableListOf<String>()
        val strength = mutableListOf<String>()
        val variation = mutableListOf<String>()
        val usedPatterns = mutableSetOf<MovementPattern>()

        val selected = profile.priorityExerciseIds.mapNotNull { exercises[it] }
            .filter { !it.disabled }

        if (selected.size == 3 && selected.map { it.pattern }.distinct().size == 1) {
            val kept = selected.first()
            strength += kept.id
            selected.drop(1).forEach { extra ->
                variation += extra.id
                messages += "Три приоритета из одного паттерна: ${extra.name} переведён в вариацию, основным остаётся ${kept.name}."
            }
            return ResolvedPriorities(strength, variation, messages)
        }

        selected.forEach { exercise ->
            if (selected.size >= 2 && exercise.pattern in usedPatterns) {
                variation += exercise.id
                messages += "${exercise.name} оставлен тяжёлой вариацией: второй отказный приоритет того же паттерна не ставится."
            } else {
                strength += exercise.id
                usedPatterns += exercise.pattern
            }
        }
        return ResolvedPriorities(strength, variation, messages)
    }
}
