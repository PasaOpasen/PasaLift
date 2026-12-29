package com.pasa.lift.domain

object WeekAssembler {
    fun assembleBlock(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int = 1,
    ): DomainResult<ProgramBlock> {
        val missing = ProfileRules.missingForGeneration(profile, catalog)
        if (missing.isNotEmpty()) {
            return DomainResult.Err(missing.joinToString(" "))
        }
        val weeks = (1..4).map { weekInBlock ->
            assembleWeek(catalog, profile, blockIndex, weekInBlock).let { result ->
                when (result) {
                    is DomainResult.Ok -> result.value
                    is DomainResult.Err -> return result
                }
            }
        }
        return DomainResult.Ok(ProgramBlock(blockIndex, weeks), weeks.flatMap { it.messages }.distinct())
    }

    fun assembleWeek(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean = false,
    ): DomainResult<TrainingWeek> {
        val missing = ProfileRules.missingForGeneration(profile, catalog)
        if (missing.isNotEmpty()) {
            return DomainResult.Err(missing.joinToString(" "))
        }
        val days = profile.trainingDaysPerWeek
        val priorities = PriorityResolver.resolve(catalog, profile)
        val calibration = ProfileRules.prioritiesNeedCalibration(profile)
        val weekdays = WeekTemplates.weekdays(days)
        val slots = overlayPriorities(WeekTemplates.slotsFor(days), catalog, profile, priorities)
        val messages = priorities.messages.toMutableList()
        val sessions = mutableListOf<TrainingSession>()
        var heavyFloorPullPlaced = false

        slots.forEachIndexed { index, sessionSlots ->
            val planned = mutableListOf<PlannedExercise>()
            sessionSlots.forEach { slot ->
                val preferred = catalog.get(slot.preferredExerciseId) ?: return@forEach
                val outcome = SubstitutionEngine.resolve(
                    requested = preferred,
                    catalog = catalog,
                    profile = profile,
                    role = slot.role,
                    weekHasHeavyFloorPull = heavyFloorPullPlaced,
                )
                outcome.message?.let(messages::add)
                val exercise = outcome.exercise ?: return@forEach
                if (planned.any { it.exerciseId == exercise.id }) return@forEach
                val plannedExercise = planExercise(
                    catalog = catalog,
                    profile = profile,
                    exercise = exercise,
                    slot = slot,
                    weekInBlock = if (easierRepeat) 4 else weekInBlock,
                    calibration = calibration && exercise.id in profile.priorityExerciseIds,
                    substitutedFrom = outcome.substitutedFrom,
                )
                planned += plannedExercise
                if (ConstraintChecker.isHeavyFloorPull(plannedExercise)) {
                    heavyFloorPullPlaced = true
                }
            }
            appendCustomAndCore(catalog, profile, planned, weekInBlock)
            sessions += TrainingSession(index = index, weekday = weekdays[index], exercises = planned)
        }

        var week = TrainingWeek(
            blockIndex = blockIndex,
            weekInBlock = weekInBlock,
            sessions = sessions,
            messages = messages.distinct(),
            calibrationOnly = calibration,
        )
        week = repair(week, catalog, profile)
        week = capVolumeAgainstThreeDayBaseline(week, catalog, profile, blockIndex, weekInBlock, easierRepeat)
        val report = ConstraintChecker.check(week, catalog)
        if (!report.ok) {
            week = week.copy(messages = (week.messages + report.violations).distinct())
        }
        return DomainResult.Ok(week, week.messages)
    }

    fun recheckAfterEdit(week: TrainingWeek, catalog: ExerciseCatalog? = null): TrainingWeek {
        val report = ConstraintChecker.check(week, catalog)
        return week.copy(messages = (week.messages + report.violations).distinct())
    }

    fun replaceExercise(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        replacement: Exercise,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val current = session.exercises.getOrNull(exerciseIndex) ?: return DomainResult.Err("Упражнение не найдено.")
        if (replacement.pattern != current.pattern) {
            return DomainResult.Err("Замена должна оставаться в том же паттерне.")
        }
        if (!EquipmentAvailability.isAvailable(replacement, profile)) {
            return DomainResult.Err("Это упражнение сейчас недоступно.")
        }
        val planned = planExercise(
            catalog = catalog,
            profile = profile,
            exercise = replacement,
            slot = SessionSlot(replacement.pattern, current.role, replacement.id),
            weekInBlock = week.weekInBlock,
            calibration = false,
            substitutedFrom = catalog.get(current.exerciseId),
        )
        val updatedSessions = week.sessions.toMutableList()
        val exercises = session.exercises.toMutableList()
        exercises[exerciseIndex] = planned
        updatedSessions[sessionIndex] = session.copy(exercises = exercises)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = updatedSessions), catalog))
    }

    fun removeSet(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        setIndex: Int,
        catalog: ExerciseCatalog? = null,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val exercise = session.exercises.getOrNull(exerciseIndex) ?: return DomainResult.Err("Упражнение не найдено.")
        if (setIndex !in exercise.sets.indices) return DomainResult.Err("Подход не найден.")
        val sets = exercise.sets.toMutableList().also { it.removeAt(setIndex) }
        val exercises = session.exercises.toMutableList()
        exercises[exerciseIndex] = exercise.copy(sets = sets)
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(exercises = exercises)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions), catalog))
    }

    fun shiftDay(week: TrainingWeek, sessionIndex: Int, newWeekday: Int, catalog: ExerciseCatalog? = null): DomainResult<TrainingWeek> {
        if (newWeekday !in 0..6) return DomainResult.Err("День недели указан неверно.")
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(weekday = newWeekday)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions.sortedBy { it.weekday }), catalog))
    }

    private fun overlayPriorities(
        base: List<List<SessionSlot>>,
        catalog: ExerciseCatalog,
        profile: UserProfile,
        priorities: ResolvedPriorities,
    ): List<List<SessionSlot>> {
        val exercises = catalog.withProfile(profile).associateBy { it.id }
        val sessions = base.map { it.toMutableList() }.toMutableList()
        val strength = priorities.strengthIds.mapNotNull { exercises[it] }
        strength.forEachIndexed { priorityIndex, exercise ->
            val heavyIndex = sessions.indexOfFirst { slots -> slots.any { it.pattern == exercise.pattern && it.role == ExerciseRole.HEAVY } }
                .takeIf { it >= 0 }
                ?: sessions.indexOfFirst { slots -> slots.any { it.pattern == exercise.pattern } }.takeIf { it >= 0 }
                ?: 0
            replacePatternSlot(sessions[heavyIndex], exercise, ExerciseRole.PRIORITY)
            val secondIndex = sessions.indices.firstOrNull { it != heavyIndex && sessions[it].none { slot -> slot.pattern == exercise.pattern && slot.role == ExerciseRole.HEAVY } }
                ?: ((heavyIndex + 1) % sessions.size)
            val safeSecondIndex = sessions.indices.firstOrNull { index ->
                index != heavyIndex &&
                    sessions[index].none { slot ->
                        slot.pattern == MovementPattern.FLOOR_PULL && slot.role == ExerciseRole.HEAVY
                    } &&
                    sessions[index].none { slot ->
                        slot.pattern == MovementPattern.SQUAT && slot.role == ExerciseRole.HEAVY
                    }
            } ?: secondIndex
            if (sessions[safeSecondIndex].none { it.preferredExerciseId == exercise.id }) {
                val secondSlot = SessionSlot(
                    exercise.pattern,
                    ExerciseRole.PRIORITY,
                    exercise.id,
                    secondPriorityExposure = true,
                )
                val samePattern = sessions[safeSecondIndex].indexOfFirst { it.pattern == exercise.pattern }
                if (samePattern >= 0) {
                    sessions[safeSecondIndex][samePattern] = secondSlot
                } else {
                    sessions[safeSecondIndex].add(0, secondSlot)
                }
            }
            if (priorityIndex == 0 && exercise.pattern == MovementPattern.SQUAT) {
                // keep squat priority on the earliest heavy lower day
            }
        }
        priorities.variationIds.mapNotNull { exercises[it] }.forEach { exercise ->
            val index = sessions.indexOfFirst { slots -> slots.any { it.pattern == exercise.pattern } }.takeIf { it >= 0 } ?: 0
            if (sessions[index].none { it.preferredExerciseId == exercise.id }) {
                sessions[index] += SessionSlot(exercise.pattern, ExerciseRole.VARIATION, exercise.id)
            }
        }
        return sessions
    }

    private fun replacePatternSlot(
        slots: MutableList<SessionSlot>,
        exercise: Exercise,
        role: ExerciseRole,
    ) {
        val index = slots.indexOfFirst { it.pattern == exercise.pattern }
        val slot = SessionSlot(exercise.pattern, role, exercise.id)
        if (index >= 0) slots[index] = slot else slots.add(0, slot)
    }

    private fun planExercise(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exercise: Exercise,
        slot: SessionSlot,
        weekInBlock: Int,
        calibration: Boolean,
        substitutedFrom: Exercise?,
    ): PlannedExercise {
        val current = catalog.withProfile(profile).first { it.id == exercise.id }
        val mode = when (slot.role) {
            ExerciseRole.PRIORITY, ExerciseRole.HEAVY -> {
                if (current.currentMode == TrainingMode.STRENGTH || slot.role == ExerciseRole.PRIORITY) {
                    TrainingMode.STRENGTH
                } else {
                    current.currentMode
                }
            }
            ExerciseRole.VARIATION -> if (current.currentMode == TrainingMode.STRENGTH) TrainingMode.VARIATION else current.currentMode
            ExerciseRole.VOLUME -> TrainingMode.VOLUME
            ExerciseRole.CORE -> TrainingMode.CORE_SKILL
            ExerciseRole.ACCESSORY -> current.currentMode
        }
        val estimate = profile.estimates[current.id]?.predictedMaxKg
        val working = profile.workingWeightsKg[current.id] ?: estimate?.let { max ->
            PredictedDailyMax.workingWeightKg(max, 6, 7.5)
        }
        val sets = when (mode) {
            TrainingMode.STRENGTH -> SetPlanner.strengthSets(
                exercise = current,
                predictedMaxKg = estimate,
                bodyWeightKg = profile.bodyWeightKg,
                weekInBlock = weekInBlock,
                priority = slot.role == ExerciseRole.PRIORITY,
                secondExposure = slot.secondPriorityExposure,
                calibration = calibration || (estimate == null && slot.role == ExerciseRole.PRIORITY),
            )
            TrainingMode.VARIATION -> SetPlanner.variationSets(
                exercise = current,
                workingWeightKg = working,
                bodyWeightKg = profile.bodyWeightKg,
                weekInBlock = weekInBlock,
                heavyVariation = slot.role == ExerciseRole.VARIATION && current.fatigueCost != FatigueCost.LOW,
            )
            TrainingMode.VOLUME -> SetPlanner.volumeSets(current, working, profile.bodyWeightKg, weekInBlock)
            TrainingMode.CORE_SKILL -> SetPlanner.coreSets(weekInBlock)
        }
        val heavyWeight = (sets.firstOrNull { it.kind != SetKind.WARMUP }?.weightKg ?: 0.0) >= 100.0
        val rest = if (sets.any { it.kind == SetKind.WARMUP } && mode == TrainingMode.STRENGTH) {
            RestPlanner.forExercise(mode, slot.role, heavyWeight)
        } else {
            RestPlanner.forExercise(mode, slot.role, heavyWeight)
        }
        return PlannedExercise(
            exerciseId = current.id,
            name = current.name,
            pattern = current.pattern,
            mode = mode,
            role = slot.role,
            rest = rest,
            sets = sets,
            substitutedFromId = substitutedFrom?.id,
            substitutedFromName = substitutedFrom?.name,
        )
    }

    private fun appendCustomAndCore(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        planned: MutableList<PlannedExercise>,
        weekInBlock: Int,
    ) {
        val extras = catalog.withProfile(profile).filter { exercise ->
            !exercise.mandatory &&
                !exercise.disabled &&
                EquipmentAvailability.isAvailable(exercise, profile) &&
                planned.none { it.exerciseId == exercise.id }
        }
        extras.take(1).forEach { exercise ->
            val slot = SessionSlot(
                pattern = exercise.pattern,
                role = if (exercise.pattern == MovementPattern.CORE) ExerciseRole.CORE else ExerciseRole.ACCESSORY,
                preferredExerciseId = exercise.id,
            )
            planned += planExercise(catalog, profile, exercise, slot, weekInBlock, calibration = false, substitutedFrom = null)
        }
    }

    private fun repair(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): TrainingWeek {
        var sessions = week.sessions
        val heavyPullSessions = sessions.filter { session -> session.exercises.any(ConstraintChecker::isHeavyFloorPull) }
        if (heavyPullSessions.size > 1) {
            val keep = heavyPullSessions.first().index
            sessions = sessions.map { session ->
                if (session.index == keep) session else session.copy(
                    exercises = session.exercises.map { exercise ->
                        if (ConstraintChecker.isHeavyFloorPull(exercise)) {
                            exercise.copy(
                                role = ExerciseRole.VARIATION,
                                mode = TrainingMode.VARIATION,
                                sets = exercise.sets.filter { it.kind != SetKind.TOP && it.kind != SetKind.BACKOFF }.ifEmpty {
                                    exercise.sets.map { it.copy(kind = if (it.kind == SetKind.WARMUP) SetKind.WARMUP else SetKind.WORKING) }
                                },
                            )
                        } else {
                            exercise
                        }
                    },
                )
            }
        }
        sessions = repairHeavySpacing(sessions)
        sessions = repairCategoryLimits(sessions, catalog)
        sessions = sessions.map { session ->
            session.copy(
                exercises = session.exercises.map { exercise ->
                    val working = exercise.sets.count { it.countsTowardWorkingVolume }
                    val limit = if (exercise.role == ExerciseRole.PRIORITY || exercise.role == ExerciseRole.HEAVY) 12 else 8
                    if (working <= limit) {
                        exercise
                    } else {
                        val kept = mutableListOf<PlannedSet>()
                        var counted = 0
                        exercise.sets.forEach { set ->
                            if (!set.countsTowardWorkingVolume) {
                                kept += set
                            } else if (counted < limit) {
                                kept += set
                                counted++
                            }
                        }
                        exercise.copy(sets = kept)
                    }
                },
            )
        }
        return week.copy(sessions = sessions)
    }

    private fun repairCategoryLimits(
        sessions: List<TrainingSession>,
        catalog: ExerciseCatalog,
    ): List<TrainingSession> {
        val keptBySession = sessions.map { session ->
            val kept = mutableListOf<PlannedExercise>()
            val overflow = mutableListOf<PlannedExercise>()
            session.exercises.forEach { planned ->
                val trial = (kept + planned).mapNotNull { catalog.get(it.exerciseId) }
                if (CategoryRules.checkSession(trial).isEmpty()) {
                    kept += planned
                } else {
                    overflow += planned
                }
            }
            kept to overflow
        }
        val placed = keptBySession.map { it.first.toMutableList() }
        keptBySession.forEachIndexed { fromIndex, (_, overflow) ->
            overflow.forEach { planned ->
                val target = placed.indices.firstOrNull { index ->
                    index != fromIndex &&
                        placed[index].none { it.exerciseId == planned.exerciseId } &&
                        CategoryRules.checkSession(
                            (placed[index] + planned).mapNotNull { catalog.get(it.exerciseId) },
                        ).isEmpty()
                }
                if (target != null) {
                    placed[target] += planned
                }
            }
        }
        return sessions.mapIndexed { index, session ->
            session.copy(exercises = placed[index])
        }
    }

    private fun repairHeavySpacing(sessions: List<TrainingSession>): List<TrainingSession> {
        val squatDays = sessions.filter { session -> session.exercises.any(ConstraintChecker::isHeavySquat) }
        val pullDays = sessions.filter { session -> session.exercises.any(ConstraintChecker::isHeavyFloorPull) }
        val tooClose = squatDays.any { squat ->
            pullDays.any { pull ->
                kotlin.math.abs(WeekTemplates.hoursBetween(squat.weekday, pull.weekday)) < 72
            }
        }
        if (!tooClose) return sessions
        return sessions.map { session ->
            session.copy(
                exercises = session.exercises.map { exercise ->
                    val closeToPull = pullDays.any { pull ->
                        kotlin.math.abs(WeekTemplates.hoursBetween(session.weekday, pull.weekday)) < 72
                    }
                    if (ConstraintChecker.isHeavySquat(exercise) && closeToPull && session.index != squatDays.first().index) {
                        exercise.copy(
                            role = ExerciseRole.VARIATION,
                            mode = TrainingMode.VARIATION,
                            sets = exercise.sets.map { set ->
                                if (set.kind == SetKind.TOP || set.kind == SetKind.BACKOFF) {
                                    set.copy(kind = SetKind.WORKING, targetRpe = 7.0)
                                } else {
                                    set
                                }
                            },
                        )
                    } else {
                        exercise
                    }
                },
            )
        }
    }

    private fun capVolumeAgainstThreeDayBaseline(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean,
    ): TrainingWeek {
        if (profile.trainingDaysPerWeek <= 3) return week
        val baselineProfile = profile.copy(trainingDaysPerWeek = 3)
        val baseline = assembleWeekWithoutCap(catalog, baselineProfile, blockIndex, weekInBlock, easierRepeat)
        if (week.workingSetCount <= baseline.workingSetCount) return week
        var remainingToRemove = week.workingSetCount - baseline.workingSetCount
        val sessions = week.sessions.map { session ->
            session.copy(
                exercises = session.exercises.map { exercise ->
                    if (remainingToRemove <= 0) return@map exercise
                    if (exercise.role == ExerciseRole.PRIORITY) return@map exercise
                    val sets = exercise.sets.toMutableList()
                    var index = sets.lastIndex
                    while (index >= 0 && remainingToRemove > 0) {
                        if (sets[index].countsTowardWorkingVolume && sets.count { it.countsTowardWorkingVolume } > 2) {
                            sets.removeAt(index)
                            remainingToRemove--
                        }
                        index--
                    }
                    exercise.copy(sets = sets)
                },
            )
        }
        return week.copy(sessions = sessions)
    }

    private fun assembleWeekWithoutCap(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean,
    ): TrainingWeek {
        val days = profile.trainingDaysPerWeek
        val priorities = PriorityResolver.resolve(catalog, profile)
        val calibration = ProfileRules.prioritiesNeedCalibration(profile)
        val weekdays = WeekTemplates.weekdays(days)
        val slots = overlayPriorities(WeekTemplates.slotsFor(days), catalog, profile, priorities)
        val sessions = slots.mapIndexed { index, sessionSlots ->
            val planned = sessionSlots.mapNotNull { slot ->
                val preferred = catalog.get(slot.preferredExerciseId) ?: return@mapNotNull null
                val outcome = SubstitutionEngine.resolve(preferred, catalog, profile, slot.role, false)
                val exercise = outcome.exercise ?: return@mapNotNull null
                planExercise(catalog, profile, exercise, slot, if (easierRepeat) 4 else weekInBlock, calibration && exercise.id in profile.priorityExerciseIds, outcome.substitutedFrom)
            }
            TrainingSession(index, weekdays[index], planned)
        }
        return repair(
            TrainingWeek(blockIndex, weekInBlock, sessions, calibrationOnly = calibration),
            catalog,
            profile,
        )
    }
}
