package com.pasa.lift.domain

object ProfileRules {
    fun validateDays(days: Int): DomainResult<Int> {
        return if (days in 2..6) {
            DomainResult.Ok(days)
        } else {
            DomainResult.Err("Число тренировочных дней должно быть от 2 до 6.")
        }
    }

    fun validateProgramWeeks(weeks: Int): DomainResult<Int> {
        return if (ProgramRules.isAllowedWeeks(weeks)) {
            DomainResult.Ok(weeks)
        } else {
            DomainResult.Err("Длина программы должна быть 4, 6, 8, 12 или 16 недель.")
        }
    }

    fun changeMode(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exerciseId: String,
        mode: TrainingMode,
    ): DomainResult<UserProfile> {
        val exercise = catalog.get(exerciseId) ?: return DomainResult.Err("Упражнение не найдено.")
        ModeRules.rejectionMessage(exercise, mode)?.let { message ->
            return DomainResult.Err(message)
        }
        val overrides = profile.modeOverrides.toMutableMap()
        overrides[exerciseId] = mode
        var next = profile.copy(modeOverrides = overrides)
        if (exerciseId in next.priorityExerciseIds && mode == TrainingMode.CORE_SKILL) {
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
            return DomainResult.Err("Нужно выбрать 1, 2 или 3 упражнения для развития силы.")
        }
        if (priorityIds.distinct().size != priorityIds.size) {
            return DomainResult.Err("Приоритетные упражнения не должны повторяться.")
        }
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        val selected = mutableListOf<Exercise>()
        for (id in priorityIds) {
            val exercise = resolved[id] ?: return DomainResult.Err("Упражнение не найдено.")
            if (exercise.disabled) {
                return DomainResult.Err("Выключенное упражнение нельзя сделать приоритетом.")
            }
            ProgramEditorRules.catalogBlockReason(exercise, profile)?.let { reason ->
                return DomainResult.Err("Упражнение нельзя сделать приоритетом: $reason.")
            }
            if (exercise.currentMode == TrainingMode.CORE_SKILL) {
                return DomainResult.Err("Упражнение в режиме «другое» нельзя сделать приоритетом силы.")
            }
            if (exercise.pattern == MovementPattern.CORE) {
                return DomainResult.Err("Упражнение корпуса нельзя сделать приоритетом силы.")
            }
            if (!ModeRules.allows(exercise, TrainingMode.STRENGTH)) {
                return DomainResult.Err("Это упражнение нельзя вести в режиме силы.")
            }
            selected += exercise
        }
        val groupErrors = CategoryRules.checkStrengthPriorities(selected)
        if (groupErrors.isNotEmpty()) {
            return DomainResult.Err(groupErrors.first())
        }
        return DomainResult.Ok(profile.copy(priorityExerciseIds = priorityIds))
    }

    fun priorityBlockReason(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exerciseId: String,
    ): String? {
        val resolved = catalog.withProfile(profile)
        val exercise = resolved.firstOrNull { it.id == exerciseId } ?: return "нет в каталоге"
        if (exerciseId in profile.priorityExerciseIds) return null
        ProgramEditorRules.catalogBlockReason(exercise, profile)?.let { return it }
        if (exercise.currentMode == TrainingMode.CORE_SKILL) return "режим «другое»"
        if (exercise.pattern == MovementPattern.CORE) return "корпус"
        if (!ModeRules.allows(exercise, TrainingMode.STRENGTH)) return "нельзя в режиме силы"
        if (profile.priorityExerciseIds.size >= 3) return "уже выбрано 3"
        val selected = profile.priorityExerciseIds.mapNotNull { id -> resolved.firstOrNull { it.id == id } }
        if (selected.isEmpty()) return null
        val errors = CategoryRules.checkStrengthPriorities(selected + exercise)
        return errors.firstOrNull()?.let { message ->
            when {
                message.contains("разных групп") -> "другая группа"
                message.contains("высоким влиянием") -> "высокое влияние уже занято"
                else -> message
            }
        }
    }

    fun missingForGeneration(profile: UserProfile, catalog: ExerciseCatalog): List<String> {
        val missing = mutableListOf<String>()
        if (profile.trainingDaysPerWeek !in 2..6) {
            missing += "Нужно указать число тренировочных дней от 2 до 6."
        }
        if (!ProgramRules.isAllowedWeeks(profile.programWeeks)) {
            missing += "Нужно выбрать длину программы: 4, 6, 8, 12 или 16 недель."
        }
        val usesBodyweight = catalog.withProfile(profile).any {
            !it.disabled && it.accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD
        }
        if (usesBodyweight && (profile.bodyWeightKg == null || profile.bodyWeightKg <= 0.0)) {
            missing += "Нужен текущий вес тела для подтягиваний и брусьев."
        }
        if (profile.priorityExerciseIds.isEmpty()) {
            missing += "Нужно выбрать хотя бы одно упражнение для развития силы."
        }
        return missing
    }

    fun updatedRecordEstimate(
        current: LiftEstimate?,
        exerciseId: String,
        recordMaxKg: Double,
        weightKg: Double,
        reps: Int,
        rpe: Double,
    ): LiftEstimate {
        val trained = current?.lastUpdatedWorkoutId != null
        return LiftEstimate(
            exerciseId = exerciseId,
            predictedMaxKg = if (trained) current!!.predictedMaxKg else recordMaxKg,
            lastUpdatedWorkoutId = current?.lastUpdatedWorkoutId,
            consecutiveDrops = current?.consecutiveDrops ?: 0,
            recordWeightKg = weightKg,
            recordReps = reps,
            recordRpe = rpe,
        )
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
        val usedGroups = mutableSetOf<ExerciseCategory>()
        val usedHighGroups = mutableSetOf<ExerciseCategory>()

        val selected = profile.priorityExerciseIds.mapNotNull { exercises[it] }
            .filter { ModeRules.canBeStrengthPriority(it) }

        selected.forEach { exercise ->
            val group = exercise.primaryCategory()
            val highGroups = exercise.categories.filter { it.influence == InfluenceLevel.HIGH }.map { it.category }
            val sameGroup = group in usedGroups
            val secondHigh = highGroups.any { it in usedHighGroups }
            if (sameGroup || secondHigh) {
                variation += exercise.id
                messages += "${exercise.name} оставлен вариацией: для силы в одной группе берётся одно упражнение."
            } else {
                strength += exercise.id
                usedGroups += group
                usedHighGroups += highGroups
            }
        }
        return ResolvedPriorities(strength, variation, messages)
    }
}
