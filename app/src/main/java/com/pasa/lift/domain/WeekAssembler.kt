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
        val weekCount = profile.programWeeks
        val weeks = (1..weekCount).map { weekNumber ->
            assembleWeek(
                catalog = catalog,
                profile = profile,
                blockIndex = blockIndex,
                weekInBlock = ProgramRules.weekInBlock(weekNumber),
                weekNumber = weekNumber,
            ).let { result ->
                when (result) {
                    is DomainResult.Ok -> result.value
                    is DomainResult.Err -> return result
                }
            }
        }
        return DomainResult.Ok(ProgramBlock(blockIndex, weeks, weekCount), weeks.flatMap { it.messages }.distinct())
    }

    fun assembleWeek(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean = false,
        weekNumber: Int = weekInBlock,
    ): DomainResult<TrainingWeek> {
        val missing = ProfileRules.missingForGeneration(profile, catalog)
        if (missing.isNotEmpty()) {
            return DomainResult.Err(missing.joinToString(" "))
        }
        val days = profile.trainingDaysPerWeek
        val profile = sanitizeSchemes(catalog, profile)
        val priorities = PriorityResolver.resolve(catalog, profile)
        val calibration = ProfileRules.prioritiesNeedCalibration(profile)
        val weekdays = WeekTemplates.sanitizeWeekdays(days, profile.weekdays)
        val slots = overlayPriorities(WeekTemplates.slotsFor(days, profile.weekLayout), catalog, profile, priorities)
        val messages = priorities.messages.toMutableList()
        val sessions = mutableListOf<TrainingSession>()
        var heavyFloorPullPlaced = false
        val effectiveWeekInBlock = if (easierRepeat) 4 else weekInBlock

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
                    weekInBlock = effectiveWeekInBlock,
                    calibration = calibration && exercise.id in profile.priorityExerciseIds,
                    substitutedFrom = outcome.substitutedFrom,
                    schemes = profile.loadSchemes,
                )
                planned += plannedExercise
                if (ConstraintChecker.isHeavyFloorPull(plannedExercise)) {
                    heavyFloorPullPlaced = true
                }
            }
            appendCustomAndCore(catalog, profile, planned, effectiveWeekInBlock)
            sessions += TrainingSession(index = index, weekday = weekdays[index], exercises = planned)
        }

        var week = TrainingWeek(
            blockIndex = blockIndex,
            weekInBlock = weekInBlock,
            sessions = sessions,
            messages = messages.distinct(),
            calibrationOnly = calibration,
            weekNumber = weekNumber,
        )
        week = applyLoadSchemes(week, catalog, profile)
        week = repair(week, catalog, profile)
        week = capVolumeAgainstThreeDayBaseline(week, catalog, profile, blockIndex, weekInBlock, easierRepeat, weekNumber)
        week = ensurePriorityVolume(week, catalog, profile)
        val report = ConstraintChecker.check(week, catalog)
        if (!report.ok) {
            week = week.copy(messages = (week.messages + report.violations).distinct())
        }
        return DomainResult.Ok(week, week.messages)
    }

    fun recheckAfterEdit(
        week: TrainingWeek,
        catalog: ExerciseCatalog? = null,
        preserveOrder: Boolean = false,
    ): TrainingWeek {
        val checked = if (preserveOrder) {
            week
        } else {
            week.copy(
                sessions = week.sessions.map { session ->
                    session.copy(exercises = sortByHeaviness(session.exercises, catalog))
                },
            )
        }
        val report = ConstraintChecker.check(checked, catalog)
        return checked.copy(messages = (checked.messages + report.violations).distinct())
    }

    fun moveExercise(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        direction: Int,
        catalog: ExerciseCatalog? = null,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        if (exerciseIndex !in session.exercises.indices) return DomainResult.Err("Упражнение не найдено.")
        val target = exerciseIndex + direction
        if (target !in session.exercises.indices) {
            return DomainResult.Err("Упражнение уже стоит с краю.")
        }
        val exercises = session.exercises.toMutableList()
        val moved = exercises.removeAt(exerciseIndex)
        exercises.add(target, moved)
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(exercises = exercises, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions), catalog, preserveOrder = true))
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
        if (!ExerciseAvailability.isAvailable(replacement, profile)) {
            return DomainResult.Err("Это упражнение сейчас выключено.")
        }
        val planned = planExercise(
            catalog = catalog,
            profile = profile,
            exercise = replacement,
            slot = SessionSlot(replacement.pattern, current.role, replacement.id),
            weekInBlock = week.weekInBlock,
            calibration = false,
            substitutedFrom = catalog.get(current.exerciseId),
            schemes = profile.loadSchemes,
        )
        val updatedSessions = week.sessions.toMutableList()
        val exercises = session.exercises.toMutableList()
        exercises[exerciseIndex] = planned
        updatedSessions[sessionIndex] = session.copy(exercises = exercises, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = updatedSessions), catalog, preserveOrder = true))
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
        sessions[sessionIndex] = session.copy(exercises = exercises, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions), catalog, preserveOrder = true))
    }

    fun addExercise(
        week: TrainingWeek,
        sessionIndex: Int,
        exercise: Exercise,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        if (session.exercises.any { it.exerciseId == exercise.id }) {
            return DomainResult.Err("Это упражнение уже стоит в дне.")
        }
        if (session.exercises.size >= ProgramRules.MAX_EXERCISES_PER_SESSION) {
            return DomainResult.Err("В тренировке не больше ${ProgramRules.MAX_EXERCISES_PER_SESSION} упражнений.")
        }
        ProgramEditorRules.catalogBlockReason(exercise, profile)?.let { reason ->
            return DomainResult.Err("Это упражнение нельзя поставить: $reason.")
        }
        val planned = planExercise(
            catalog = catalog,
            profile = profile,
            exercise = exercise,
            slot = SessionSlot(exercise.pattern, ExerciseRole.ACCESSORY, exercise.id),
            weekInBlock = week.weekInBlock,
            calibration = false,
            substitutedFrom = null,
            schemes = profile.loadSchemes,
        )
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(exercises = session.exercises + planned, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions), catalog, preserveOrder = true))
    }

    fun addPlannedSet(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        catalog: ExerciseCatalog? = null,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val exercise = session.exercises.getOrNull(exerciseIndex) ?: return DomainResult.Err("Упражнение не найдено.")
        val last = exercise.sets.lastOrNull()
        val added = PlannedSet(
            kind = SetKind.WORKING,
            reps = last?.reps ?: 5,
            targetRpe = last?.targetRpe,
            weightKg = last?.weightKg,
            addedWeightKg = last?.addedWeightKg,
        )
        return replaceSets(week, sessionIndex, exerciseIndex, exercise.sets + added, catalog)
    }

    fun updatePlannedSet(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        setIndex: Int,
        reps: Int?,
        targetRpe: Double?,
        weightKg: Double?,
        addedWeightKg: Double?,
        catalog: ExerciseCatalog? = null,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val exercise = session.exercises.getOrNull(exerciseIndex) ?: return DomainResult.Err("Упражнение не найдено.")
        val set = exercise.sets.getOrNull(setIndex) ?: return DomainResult.Err("Подход не найден.")
        val sets = exercise.sets.toMutableList()
        sets[setIndex] = set.copy(reps = reps, targetRpe = targetRpe, weightKg = weightKg, addedWeightKg = addedWeightKg)
        return replaceSets(week, sessionIndex, exerciseIndex, sets, catalog)
    }

    private fun replaceSets(
        week: TrainingWeek,
        sessionIndex: Int,
        exerciseIndex: Int,
        sets: List<PlannedSet>,
        catalog: ExerciseCatalog?,
    ): DomainResult<TrainingWeek> {
        val session = week.sessions[sessionIndex]
        val exercises = session.exercises.toMutableList()
        exercises[exerciseIndex] = exercises[exerciseIndex].copy(sets = sets)
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(exercises = exercises, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions), catalog, preserveOrder = true))
    }

    fun shiftDay(week: TrainingWeek, sessionIndex: Int, newWeekday: Int, catalog: ExerciseCatalog? = null): DomainResult<TrainingWeek> {
        if (newWeekday !in 0..6) return DomainResult.Err("День недели указан неверно.")
        val session = week.sessions.getOrNull(sessionIndex) ?: return DomainResult.Err("День не найден.")
        val sessions = week.sessions.toMutableList()
        sessions[sessionIndex] = session.copy(weekday = newWeekday, manuallyEdited = true)
        return DomainResult.Ok(recheckAfterEdit(week.copy(sessions = sessions.sortedBy { it.weekday }), catalog, preserveOrder = true))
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
        strength.forEach { exercise ->
            val heavyIndex = sessions.indexOfFirst { slots -> slots.any { it.pattern == exercise.pattern && it.role == ExerciseRole.HEAVY } }
                .takeIf { it >= 0 }
                ?: sessions.indexOfFirst { slots -> slots.any { it.pattern == exercise.pattern } }.takeIf { it >= 0 }
                ?: 0
            replacePatternSlot(sessions[heavyIndex], exercise, ExerciseRole.PRIORITY)
            val secondIndex = findSecondExposureIndex(sessions, heavyIndex, exercise) ?: return@forEach
            if (sessions[secondIndex].any { it.preferredExerciseId == exercise.id }) return@forEach
            val secondRole = secondExposureRole(sessions[secondIndex], exercise, profile.weekLayout)
            val secondSlot = SessionSlot(
                exercise.pattern,
                secondRole,
                exercise.id,
                secondPriorityExposure = secondRole == ExerciseRole.PRIORITY,
            )
            val samePattern = sessions[secondIndex].indexOfFirst { it.pattern == exercise.pattern }
            if (samePattern >= 0) {
                sessions[secondIndex][samePattern] = secondSlot
            } else {
                val replaceIndex = replaceableMainIndex(sessions, secondIndex, exercise)
                if (replaceIndex >= 0) {
                    sessions[secondIndex][replaceIndex] = secondSlot
                } else if (
                    mainPatternCount(sessions[secondIndex]) < 2 &&
                    sessions[secondIndex].size < ProgramRules.MAX_EXERCISES_PER_SESSION
                ) {
                    sessions[secondIndex].add(0, secondSlot)
                }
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

    private fun findSecondExposureIndex(
        sessions: List<MutableList<SessionSlot>>,
        heavyIndex: Int,
        exercise: Exercise,
    ): Int? {
        val candidates = sessions.indices.filter { index ->
            index != heavyIndex && canHostSecondExposure(sessions, index, exercise)
        }
        if (candidates.isEmpty()) return null
        return candidates.minWith(
            compareBy<Int> { index ->
                if (sessions[index].any { it.pattern == exercise.pattern }) 0 else 1
            }.thenBy { index ->
                mainPatternCount(sessions[index])
            }.thenBy { index ->
                if (wouldStackThreeMains(sessions[index], exercise)) 1 else 0
            },
        )
    }

    private fun canHostSecondExposure(
        sessions: List<MutableList<SessionSlot>>,
        sessionIndex: Int,
        exercise: Exercise,
    ): Boolean {
        val slots = sessions[sessionIndex]
        if (slots.any { it.preferredExerciseId == exercise.id }) return true
        if (exercise.pattern == MovementPattern.SQUAT && slots.any { isOccupiedMain(it, MovementPattern.FLOOR_PULL) }) {
            return false
        }
        if (exercise.pattern == MovementPattern.FLOOR_PULL && slots.any { isOccupiedMain(it, MovementPattern.SQUAT) }) {
            return false
        }
        if (slots.any { it.pattern == exercise.pattern }) return true
        if (replaceableMainIndex(sessions, sessionIndex, exercise) >= 0) return true
        return mainPatternCount(slots) < 2 && slots.size < ProgramRules.MAX_EXERCISES_PER_SESSION
    }

    private fun secondExposureRole(
        slots: List<SessionSlot>,
        exercise: Exercise,
        layout: WeekLayout,
    ): ExerciseRole {
        val otherHeavyMain = slots.any { slot ->
            slot.pattern != exercise.pattern &&
                isMainPattern(slot.pattern) &&
                (slot.role == ExerciseRole.HEAVY || slot.role == ExerciseRole.PRIORITY)
        }
        val splitHeavyDays = layout == WeekLayout.SPLIT_MAIN_LIFTS || layout == WeekLayout.ONE_MAIN_LIFT
        return if (splitHeavyDays && otherHeavyMain) ExerciseRole.VARIATION else ExerciseRole.PRIORITY
    }

    private fun replaceableMainIndex(
        sessions: List<MutableList<SessionSlot>>,
        sessionIndex: Int,
        exercise: Exercise,
    ): Int {
        return replaceableMainIndexIn(sessions[sessionIndex], exercise) { pattern ->
            sessions.indices.any { index ->
                index != sessionIndex && sessions[index].any { it.pattern == pattern }
            }
        }
    }

    private fun replaceableMainIndexIn(
        slots: List<SessionSlot>,
        exercise: Exercise,
        sessionsHavePattern: (MovementPattern) -> Boolean,
    ): Int {
        return slots.indexOfFirst { slot ->
            isMainPattern(slot.pattern) &&
                slot.pattern != exercise.pattern &&
                slot.role != ExerciseRole.PRIORITY &&
                slot.role != ExerciseRole.HEAVY &&
                sessionsHavePattern(slot.pattern)
        }
    }

    private fun mainPatternCount(slots: List<SessionSlot>): Int = slots.count { isMainPattern(it.pattern) }

    private fun wouldStackThreeMains(slots: List<SessionSlot>, exercise: Exercise): Boolean {
        val patterns = slots.map { it.pattern }.filter(::isMainPattern).toMutableSet()
        patterns += exercise.pattern
        return MovementPattern.SQUAT in patterns &&
            MovementPattern.PRESS in patterns &&
            MovementPattern.FLOOR_PULL in patterns
    }

    private fun isOccupiedMain(slot: SessionSlot, pattern: MovementPattern): Boolean {
        return slot.pattern == pattern && (slot.role == ExerciseRole.HEAVY || slot.role == ExerciseRole.PRIORITY)
    }

    private fun isMainPattern(pattern: MovementPattern): Boolean {
        return pattern == MovementPattern.SQUAT ||
            pattern == MovementPattern.PRESS ||
            pattern == MovementPattern.FLOOR_PULL
    }

    private fun planExercise(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        exercise: Exercise,
        slot: SessionSlot,
        weekInBlock: Int,
        calibration: Boolean,
        substitutedFrom: Exercise?,
        schemes: Set<LoadScheme> = profile.loadSchemes,
    ): PlannedExercise {
        val current = catalog.withProfile(profile).first { it.id == exercise.id }
        val requestedMode = when (slot.role) {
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
        val mode = ModeRules.resolvedMode(current, requestedMode)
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
                secondExposure = slot.secondPriorityExposure && LoadScheme.LIGHT_FIRST !in schemes,
                calibration = calibration || (estimate == null && slot.role == ExerciseRole.PRIORITY),
                lightSecond = LoadScheme.LIGHT_SECOND in schemes && slot.secondPriorityExposure,
                intensityBias = ProgramSchemes.intensityBias(schemes, weekInBlock),
                deadliftWaveHeavy = if (current.pattern == MovementPattern.FLOOR_PULL) {
                    ProgramSchemes.deadliftWaveHeavy(schemes, weekInBlock)
                } else {
                    null
                },
            )
            TrainingMode.VARIATION -> SetPlanner.variationSets(
                exercise = current,
                workingWeightKg = working,
                bodyWeightKg = profile.bodyWeightKg,
                weekInBlock = weekInBlock,
                heavyVariation = slot.role == ExerciseRole.VARIATION && current.fatigueCost != FatigueCost.LOW,
            )
            TrainingMode.VOLUME -> SetPlanner.volumeSets(current, working, profile.bodyWeightKg, weekInBlock)
            TrainingMode.CORE_SKILL -> SetPlanner.coreSets(weekInBlock, current, profile.bodyWeightKg)
        }
        val heavyWeight = (sets.firstOrNull { it.kind != SetKind.WARMUP }?.weightKg ?: 0.0) >= 100.0
        val rest = RestPlanner.forExercise(mode, slot.role, heavyWeight)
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
        if (planned.size >= ProgramRules.MAX_EXERCISES_PER_SESSION) return
        val extras = catalog.withProfile(profile).filter { exercise ->
            !exercise.mandatory &&
                !exercise.disabled &&
                planned.none { it.exerciseId == exercise.id }
        }
        extras.take(1).forEach { exercise ->
            if (planned.size >= ProgramRules.MAX_EXERCISES_PER_SESSION) return
            val slot = SessionSlot(
                pattern = exercise.pattern,
                role = if (exercise.pattern == MovementPattern.CORE) ExerciseRole.CORE else ExerciseRole.ACCESSORY,
                preferredExerciseId = exercise.id,
            )
            planned += planExercise(
                catalog,
                profile,
                exercise,
                slot,
                weekInBlock,
                calibration = false,
                substitutedFrom = null,
                schemes = profile.loadSchemes,
            )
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
                                sets = exercise.sets.map { set ->
                                    if (set.kind == SetKind.WARMUP) {
                                        set
                                    } else {
                                        set.copy(kind = SetKind.WORKING, targetRpe = set.targetRpe ?: 7.0)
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
        sessions = repairHeavySpacing(sessions, profile)
        sessions = repairCategoryLimits(sessions, catalog, profile)
        sessions = repairProgramGroupLimits(sessions, catalog, profile)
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
        sessions = sessions.map { session ->
            val trimmed = trimSession(session, catalog, profile)
            trimmed.copy(exercises = sortByHeaviness(trimmed.exercises, catalog, profile))
        }
        return week.copy(sessions = sessions)
    }

    private fun repairCategoryLimits(
        sessions: List<TrainingSession>,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): List<TrainingSession> {
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        val keptBySession = sessions.map { session ->
            val kept = mutableListOf<PlannedExercise>()
            val overflow = mutableListOf<PlannedExercise>()
            session.exercises.forEach { planned ->
                val trial = (kept + planned).mapNotNull { resolved[it.exerciseId] }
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
                        placed[index].size < ProgramRules.MAX_EXERCISES_PER_SESSION &&
                        placed[index].none { it.exerciseId == planned.exerciseId } &&
                        CategoryRules.checkSession(
                            (placed[index] + planned).mapNotNull { resolved[it.exerciseId] },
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

    private fun repairProgramGroupLimits(
        sessions: List<TrainingSession>,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): List<TrainingSession> {
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        val current = sessions.map { it.exercises.toMutableList() }
        fun programExercises(): List<Exercise> {
            return current.flatten().mapNotNull { resolved[it.exerciseId] }.distinctBy { it.id }
        }
        while (CategoryRules.checkProgram(programExercises()).isNotEmpty()) {
            val overloaded = CategoryRules.displayOrder.firstOrNull { category ->
                programExercises().count { it.countsInGroup(category) } > ProgramRules.MAX_PROGRAM_EXERCISES_PER_GROUP
            } ?: break
            val candidates = current.flatMapIndexed { sessionIndex, exercises ->
                exercises.mapIndexedNotNull { exerciseIndex, planned ->
                    val source = resolved[planned.exerciseId] ?: return@mapIndexedNotNull null
                    if (!source.countsInGroup(overloaded)) return@mapIndexedNotNull null
                    if (planned.role == ExerciseRole.PRIORITY) return@mapIndexedNotNull null
                    Triple(sessionIndex, exerciseIndex, planned)
                }
            }.sortedWith(
                compareBy<Triple<Int, Int, PlannedExercise>> { (_, _, planned) ->
                    when (planned.role) {
                        ExerciseRole.VOLUME, ExerciseRole.ACCESSORY, ExerciseRole.CORE -> 0
                        ExerciseRole.VARIATION -> 1
                        else -> 2
                    }
                }.thenBy { (_, _, planned) ->
                    resolved[planned.exerciseId]?.fatigueCost?.ordinal ?: 1
                },
            )
            val drop = candidates.firstOrNull() ?: break
            current[drop.first].removeAt(drop.second)
        }
        return sessions.mapIndexed { index, session -> session.copy(exercises = current[index]) }
    }

    private fun trimSession(
        session: TrainingSession,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): TrainingSession {
        if (session.exercises.size <= ProgramRules.MAX_EXERCISES_PER_SESSION) return session
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        val kept = session.exercises.sortedWith(
            compareByDescending<PlannedExercise> { planned ->
                when (planned.role) {
                    ExerciseRole.PRIORITY, ExerciseRole.HEAVY -> 3
                    ExerciseRole.VARIATION -> 2
                    ExerciseRole.VOLUME -> 1
                    else -> 0
                }
            }.thenByDescending { resolved[it.exerciseId]?.fatigueCost?.ordinal ?: 1 },
        ).take(ProgramRules.MAX_EXERCISES_PER_SESSION)
        return session.copy(exercises = kept)
    }

    private fun sortByHeaviness(
        exercises: List<PlannedExercise>,
        catalog: ExerciseCatalog?,
        profile: UserProfile? = null,
    ): List<PlannedExercise> {
        val resolved = when {
            catalog == null -> emptyMap()
            profile != null -> catalog.withProfile(profile).associateBy { it.id }
            else -> catalog.all().associateBy { it.id }
        }
        return exercises.sortedWith(
            compareByDescending<PlannedExercise> { resolved[it.exerciseId]?.fatigueCost?.ordinal ?: FatigueCost.MEDIUM.ordinal }
                .thenByDescending { planned ->
                    when (planned.role) {
                        ExerciseRole.PRIORITY, ExerciseRole.HEAVY -> 2
                        ExerciseRole.VARIATION -> 1
                        else -> 0
                    }
                },
        )
    }

    private fun repairHeavySpacing(
        sessions: List<TrainingSession>,
        profile: UserProfile,
    ): List<TrainingSession> {
        var current = sessions
        repeat(sessions.size) {
            val conflict = spacingConflict(current) ?: return current
            val movedPull = moveHeavyWork(current, conflict.second, ConstraintChecker::isHeavyFloorPull) { target ->
                current.filter { session -> session.exercises.any(ConstraintChecker::isHeavySquat) }.all { squat ->
                    target.index == squat.index ||
                        kotlin.math.abs(WeekTemplates.hoursBetween(target.weekday, squat.weekday)) >= 72
                } &&
                    target.exercises.none(ConstraintChecker::isHeavyFloorPull) &&
                    target.exercises.none(ConstraintChecker::isHeavySquat)
            }
            if (movedPull != null) {
                current = movedPull
                return@repeat
            }
            val movedSquat = moveHeavyWork(current, conflict.first, ConstraintChecker::isHeavySquat) { target ->
                current.filter { session -> session.exercises.any(ConstraintChecker::isHeavyFloorPull) }.all { pull ->
                    target.index == pull.index ||
                        kotlin.math.abs(WeekTemplates.hoursBetween(target.weekday, pull.weekday)) >= 72
                } &&
                    target.exercises.none(ConstraintChecker::isHeavySquat) &&
                    target.exercises.none(ConstraintChecker::isHeavyFloorPull)
            }
            if (movedSquat != null) {
                current = movedSquat
                return@repeat
            }
            current = demoteSpacingConflict(current, conflict.first, conflict.second, profile)
        }
        return current
    }

    private fun spacingConflict(sessions: List<TrainingSession>): Pair<TrainingSession, TrainingSession>? {
        val squatDays = sessions.filter { session -> session.exercises.any(ConstraintChecker::isHeavySquat) }
        val pullDays = sessions.filter { session -> session.exercises.any(ConstraintChecker::isHeavyFloorPull) }
        squatDays.forEach { squat ->
            pullDays.forEach { pull ->
                if (kotlin.math.abs(WeekTemplates.hoursBetween(squat.weekday, pull.weekday)) < 72) {
                    return squat to pull
                }
            }
        }
        return null
    }

    private fun moveHeavyWork(
        sessions: List<TrainingSession>,
        from: TrainingSession,
        isHeavy: (PlannedExercise) -> Boolean,
        canHost: (TrainingSession) -> Boolean,
    ): List<TrainingSession>? {
        val exercise = from.exercises.firstOrNull(isHeavy) ?: return null
        val target = sessions.firstOrNull { session ->
            session.index != from.index &&
                session.exercises.size < ProgramRules.MAX_EXERCISES_PER_SESSION &&
                session.exercises.none { it.exerciseId == exercise.exerciseId } &&
                canHost(session)
        } ?: return null
        return sessions.map { session ->
            when (session.index) {
                from.index -> session.copy(exercises = session.exercises.filterNot { it.exerciseId == exercise.exerciseId })
                target.index -> session.copy(exercises = session.exercises + exercise)
                else -> session
            }
        }
    }

    private fun demoteSpacingConflict(
        sessions: List<TrainingSession>,
        squatSession: TrainingSession,
        pullSession: TrainingSession,
        profile: UserProfile,
    ): List<TrainingSession> {
        val squat = squatSession.exercises.first(ConstraintChecker::isHeavySquat)
        val pull = pullSession.exercises.first(ConstraintChecker::isHeavyFloorPull)
        val squatPriority = squat.exerciseId in profile.priorityExerciseIds
        val pullPriority = pull.exerciseId in profile.priorityExerciseIds
        val demotePull = when {
            squatPriority && !pullPriority -> true
            pullPriority && !squatPriority -> false
            else -> true
        }
        val sessionIndex = if (demotePull) pullSession.index else squatSession.index
        val exerciseId = if (demotePull) pull.exerciseId else squat.exerciseId
        return sessions.map { session ->
            if (session.index != sessionIndex) {
                session
            } else {
                session.copy(
                    exercises = session.exercises.map { exercise ->
                        if (exercise.exerciseId != exerciseId) {
                            exercise
                        } else {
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
                        }
                    },
                )
            }
        }
    }

    private fun capVolumeAgainstThreeDayBaseline(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean,
        weekNumber: Int,
    ): TrainingWeek {
        if (profile.trainingDaysPerWeek <= 3) return week
        val baselineProfile = profile.copy(trainingDaysPerWeek = 3)
        val baseline = assembleWeekWithoutCap(catalog, baselineProfile, blockIndex, weekInBlock, easierRepeat, weekNumber)
        if (week.workingSetCount <= baseline.workingSetCount) return week
        val minSets = if (weekInBlock == 4 || easierRepeat) 2 else 3
        var remainingToRemove = week.workingSetCount - baseline.workingSetCount
        val sessions = week.sessions.map { session ->
            session.copy(
                exercises = session.exercises.map { exercise ->
                    if (remainingToRemove <= 0) return@map exercise
                    if (exercise.role == ExerciseRole.PRIORITY || exercise.exerciseId in profile.priorityExerciseIds) {
                        return@map exercise
                    }
                    val sets = exercise.sets.toMutableList()
                    var index = sets.lastIndex
                    while (index >= 0 && remainingToRemove > 0) {
                        if (sets[index].countsTowardWorkingVolume && sets.count { it.countsTowardWorkingVolume } > minSets) {
                            sets.removeAt(index)
                            remainingToRemove--
                        }
                        index--
                    }
                    exercise.copy(sets = sets)
                },
            )
        }
        var capped = week.copy(sessions = sessions)
        if (capped.workingSetCount <= baseline.workingSetCount) return capped
        capped = dropExtraAccessories(capped, catalog, profile, baseline.workingSetCount)
        return capped
    }

    private fun dropExtraAccessories(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
        baselineSets: Int,
    ): TrainingWeek {
        val resolved = catalog.withProfile(profile).associateBy { it.id }
        val current = week.sessions.map { it.exercises.toMutableList() }
        fun patternCount(pattern: MovementPattern): Int {
            return current.flatten().count { it.pattern == pattern }
        }
        while (current.flatten().sumOf { exercise -> exercise.sets.count { it.countsTowardWorkingVolume } } > baselineSets) {
            val drop = current.flatMapIndexed { sessionIndex, exercises ->
                exercises.mapIndexedNotNull { exerciseIndex, planned ->
                    if (planned.exerciseId in profile.priorityExerciseIds) return@mapIndexedNotNull null
                    if (planned.role == ExerciseRole.PRIORITY || planned.role == ExerciseRole.HEAVY) return@mapIndexedNotNull null
                    if (patternCount(planned.pattern) <= 1) return@mapIndexedNotNull null
                    Triple(sessionIndex, exerciseIndex, planned)
                }
            }.minWithOrNull(
                compareBy<Triple<Int, Int, PlannedExercise>> { (_, _, planned) ->
                    when (planned.role) {
                        ExerciseRole.VOLUME, ExerciseRole.ACCESSORY, ExerciseRole.CORE -> 0
                        ExerciseRole.VARIATION -> 1
                        else -> 2
                    }
                }.thenBy { (_, _, planned) ->
                    resolved[planned.exerciseId]?.fatigueCost?.ordinal ?: 1
                },
            ) ?: break
            current[drop.first].removeAt(drop.second)
        }
        return week.copy(
            sessions = week.sessions.mapIndexed { index, session ->
                session.copy(exercises = sortByHeaviness(current[index], catalog, profile))
            },
        )
    }

    private fun ensurePriorityVolume(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): TrainingWeek {
        if (week.weekInBlock == 4 || week.calibrationOnly) return week
        val sessions = week.sessions.map { session -> session.exercises.toMutableList() }
        profile.priorityExerciseIds.forEach { id ->
            val exposures = sessions.flatMapIndexed { sessionIndex, exercises ->
                exercises.mapIndexedNotNull { exerciseIndex, planned ->
                    if (planned.exerciseId == id) Triple(sessionIndex, exerciseIndex, planned) else null
                }
            }
            if (exposures.isEmpty()) return@forEach
            var total = exposures.sumOf { (_, _, planned) -> planned.sets.count { it.countsTowardWorkingVolume } }
            if (total >= 6) return@forEach
            val target = exposures.maxBy { (_, _, planned) ->
                when (planned.role) {
                    ExerciseRole.PRIORITY, ExerciseRole.HEAVY -> 2
                    else -> 1
                }
            }
            val planned = sessions[target.first][target.second]
            val source = planned.sets.lastOrNull { it.countsTowardWorkingVolume } ?: return@forEach
            val sets = planned.sets.toMutableList()
            while (total < 6 && sets.count { it.countsTowardWorkingVolume } < 12) {
                sets += source.copy(kind = SetKind.BACKOFF)
                total++
            }
            sessions[target.first][target.second] = planned.copy(sets = sets)
        }
        return week.copy(
            sessions = week.sessions.mapIndexed { index, session ->
                session.copy(exercises = sortByHeaviness(sessions[index], catalog, profile))
            },
        )
    }

    private fun assembleWeekWithoutCap(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        blockIndex: Int,
        weekInBlock: Int,
        easierRepeat: Boolean,
        weekNumber: Int,
    ): TrainingWeek {
        val days = profile.trainingDaysPerWeek
        val profile = sanitizeSchemes(catalog, profile)
        val priorities = PriorityResolver.resolve(catalog, profile)
        val calibration = ProfileRules.prioritiesNeedCalibration(profile)
        val weekdays = WeekTemplates.sanitizeWeekdays(days, profile.weekdays)
        val slots = overlayPriorities(WeekTemplates.slotsFor(days, profile.weekLayout), catalog, profile, priorities)
        val sessions = slots.mapIndexed { index, sessionSlots ->
            val planned = sessionSlots.mapNotNull { slot ->
                val preferred = catalog.get(slot.preferredExerciseId) ?: return@mapNotNull null
                val outcome = SubstitutionEngine.resolve(preferred, catalog, profile, slot.role, false)
                val exercise = outcome.exercise ?: return@mapNotNull null
                planExercise(
                    catalog,
                    profile,
                    exercise,
                    slot,
                    if (easierRepeat) 4 else weekInBlock,
                    calibration && exercise.id in profile.priorityExerciseIds,
                    outcome.substitutedFrom,
                    profile.loadSchemes,
                )
            }
            TrainingSession(index, weekdays[index], planned)
        }
        return repair(
            applyLoadSchemes(
                TrainingWeek(blockIndex, weekInBlock, sessions, calibrationOnly = calibration, weekNumber = weekNumber),
                catalog,
                profile,
            ),
            catalog,
            profile,
        )
    }

    private fun applyLoadSchemes(
        week: TrainingWeek,
        catalog: ExerciseCatalog,
        profile: UserProfile,
    ): TrainingWeek {
        if (LoadScheme.HEAVY_LIGHT !in profile.loadSchemes &&
            LoadScheme.LIGHT_SECOND !in profile.loadSchemes &&
            LoadScheme.LIGHT_FIRST !in profile.loadSchemes
        ) {
            return week
        }
        val counts = week.sessions.flatMap { it.exercises }.groupingBy { it.exerciseId }.eachCount()
        val seenPattern = mutableSetOf<MovementPattern>()
        val seenExercise = mutableSetOf<String>()
        val sessions = week.sessions.map { session ->
            session.copy(
                exercises = session.exercises.map { planned ->
                    val track = planned.pattern == MovementPattern.SQUAT ||
                        planned.pattern == MovementPattern.PRESS ||
                        planned.pattern == MovementPattern.FLOOR_PULL
                    val firstPattern = planned.pattern !in seenPattern
                    val firstExercise = planned.exerciseId !in seenExercise
                    seenPattern += planned.pattern
                    seenExercise += planned.exerciseId
                    val priority = planned.exerciseId in profile.priorityExerciseIds
                    val repeated = (counts[planned.exerciseId] ?: 0) > 1
                    val promote = LoadScheme.LIGHT_FIRST in profile.loadSchemes && priority && !firstExercise && repeated
                    val lighten = when {
                        LoadScheme.HEAVY_LIGHT in profile.loadSchemes && track && !firstPattern -> true
                        LoadScheme.LIGHT_SECOND in profile.loadSchemes && priority && !firstExercise -> true
                        LoadScheme.LIGHT_FIRST in profile.loadSchemes && priority && firstExercise && repeated -> true
                        else -> false
                    }
                    val exercise = catalog.get(planned.exerciseId) ?: return@map planned
                    when {
                        promote -> planExercise(
                            catalog = catalog,
                            profile = profile,
                            exercise = exercise,
                            slot = SessionSlot(planned.pattern, ExerciseRole.PRIORITY, planned.exerciseId),
                            weekInBlock = week.weekInBlock,
                            calibration = false,
                            substitutedFrom = planned.substitutedFromId?.let(catalog::get),
                            schemes = profile.loadSchemes,
                        )
                        lighten && planned.role != ExerciseRole.VARIATION -> planExercise(
                            catalog = catalog,
                            profile = profile,
                            exercise = exercise,
                            slot = SessionSlot(
                                planned.pattern,
                                ExerciseRole.VARIATION,
                                planned.exerciseId,
                                secondPriorityExposure = LoadScheme.LIGHT_FIRST !in profile.loadSchemes,
                            ),
                            weekInBlock = week.weekInBlock,
                            calibration = false,
                            substitutedFrom = planned.substitutedFromId?.let(catalog::get),
                            schemes = profile.loadSchemes,
                        )
                        else -> planned
                    }
                },
            )
        }
        return week.copy(sessions = sessions)
    }

    private fun sanitizeSchemes(catalog: ExerciseCatalog, profile: UserProfile): UserProfile {
        val context = ProgramSchemes.context(
            catalog = catalog,
            profile = profile,
            days = profile.trainingDaysPerWeek,
            weeks = profile.programWeeks,
            priorityIds = profile.priorityExerciseIds,
            excludedExerciseIds = emptySet(),
            layout = profile.weekLayout,
        )
        val layout = ProgramSchemes.sanitizeLayout(profile.weekLayout, context)
        val schemes = ProgramSchemes.sanitizeSchemes(profile.loadSchemes, context.copy(layout = layout))
        return profile.copy(weekLayout = layout, loadSchemes = schemes)
    }
}
