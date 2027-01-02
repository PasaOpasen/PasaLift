package com.pasa.lift.domain

data class RecoveryState(
    val profile: UserProfile,
    val diary: Diary,
    val program: ProgramBlock?,
    val currentSessionIndex: Int,
    val easierNextWeek: Boolean,
    val messages: List<String> = emptyList(),
    val currentWeekIndex: Int = 0,
    val programId: String? = null,
    val blockIndex: Int = 1,
)

object WeekShift {
    fun missSession(state: RecoveryState): RecoveryState {
        val week = currentWeek(state) ?: return state.copy(messages = listOf("Нет текущей недели."))
        if (state.currentSessionIndex >= week.sessions.size) {
            return state.copy(messages = listOf("Все дни этой недели уже закрыты."))
        }
        return state.copy(
            messages = listOf("Тренировка пропущена. Неделя сдвинута, следующие дни не считаются выполненными."),
        )
    }

    fun completeSession(state: RecoveryState): RecoveryState {
        val week = currentWeek(state) ?: return state
        val next = (state.currentSessionIndex + 1).coerceAtMost(week.sessions.size)
        return state.copy(currentSessionIndex = next)
    }

    fun currentWeek(state: RecoveryState): TrainingWeek? {
        val program = state.program ?: return null
        return program.weeks.getOrNull(state.currentWeekIndex) ?: program.weeks.firstOrNull()
    }
}

object DiaryRecovery {
    fun recordWorkout(
        catalog: ExerciseCatalog,
        state: RecoveryState,
        workout: WorkoutLog,
    ): RecoveryState {
        if (!workout.completed) {
            return WeekShift.missSession(state).copy(
                diary = state.diary.copy(workouts = state.diary.workouts + workout),
            )
        }
        var profile = state.profile
        val messages = mutableListOf<String>()
        var easier = state.easierNextWeek
        workout.exercises.forEach { logged ->
            val exercise = catalog.withProfile(profile).firstOrNull { it.id == logged.exerciseId } ?: return@forEach
            profile = updateStrengthEstimate(profile, exercise, logged, workout.id, messages)
            profile = updateNonStrengthProgress(profile, exercise, logged)
            if (needsEasierWeek(state.profile, profile, exercise, logged)) {
                easier = true
                messages += "Нагрузка следующей недели не повышается: восстановление просело."
            }
        }
        val diary = state.diary.copy(workouts = state.diary.workouts + workout)
        val shifted = WeekShift.completeSession(state.copy(profile = profile, diary = diary, easierNextWeek = easier))
        val rebuilt = rebuildProgram(catalog, shifted, easier)
        return rebuilt.copy(messages = (messages + rebuilt.messages).distinct())
    }

    fun rebuildProgram(
        catalog: ExerciseCatalog,
        state: RecoveryState,
        easierRepeat: Boolean,
    ): RecoveryState {
        val program = state.program ?: return state
        val currentIndex = state.currentWeekIndex.coerceIn(0, (program.weeks.size - 1).coerceAtLeast(0))
        val current = program.weeks.getOrNull(currentIndex) ?: return state
        val rebuiltCurrent = WeekAssembler.assembleWeek(
            catalog = catalog,
            profile = state.profile,
            blockIndex = program.blockIndex,
            weekInBlock = current.weekInBlock,
            easierRepeat = easierRepeat,
            weekNumber = current.weekNumber,
        )
        val nextIndex = currentIndex + 1
        val nextWeek = program.weeks.getOrNull(nextIndex)
        val rebuiltNext = nextWeek?.let {
            WeekAssembler.assembleWeek(
                catalog = catalog,
                profile = state.profile,
                blockIndex = program.blockIndex,
                weekInBlock = it.weekInBlock,
                easierRepeat = easierRepeat,
                weekNumber = it.weekNumber,
            )
        }
        val weeks = program.weeks.toMutableList()
        if (rebuiltCurrent is DomainResult.Ok) {
            weeks[currentIndex] = ProgramRebuild.keepCompletedAndEdited(
                current = current,
                rebuilt = rebuiltCurrent.value,
                diary = state.diary,
                programId = state.programId.orEmpty(),
                weekIndex = currentIndex,
                blockIndex = state.blockIndex,
            )
        }
        if (nextIndex < weeks.size && rebuiltNext is DomainResult.Ok) {
            val oldNext = nextWeek ?: rebuiltNext.value
            weeks[nextIndex] = ProgramRebuild.keepCompletedAndEdited(
                current = oldNext,
                rebuilt = rebuiltNext.value,
                diary = state.diary,
                programId = state.programId.orEmpty(),
                weekIndex = nextIndex,
                blockIndex = state.blockIndex,
            )
        }
        return state.copy(program = program.copy(weeks = weeks), easierNextWeek = easierRepeat)
    }

    fun replayEstimates(catalog: ExerciseCatalog, profile: UserProfile, diary: Diary): UserProfile {
        val seeded = profile.estimates.mapValues { (_, estimate) ->
            estimate.copy(
                predictedMaxKg = recordMax(catalog, profile, estimate) ?: estimate.predictedMaxKg,
                consecutiveDrops = 0,
                lastUpdatedWorkoutId = null,
            )
        }
        var next = profile.copy(estimates = seeded, workingWeightsKg = emptyMap())
        diary.workouts.filter { it.completed }.forEach { workout ->
            workout.exercises.forEach { logged ->
                val exercise = catalog.withProfile(next).firstOrNull { it.id == logged.exerciseId } ?: return@forEach
                next = updateStrengthEstimate(next, exercise, logged, workout.id, mutableListOf())
                next = updateNonStrengthProgress(next, exercise, logged)
            }
        }
        return next
    }

    fun previewProfile(catalog: ExerciseCatalog, profile: UserProfile, logged: LoggedExercise): UserProfile {
        val exercise = catalog.withProfile(profile).firstOrNull { it.id == logged.exerciseId } ?: return profile
        val next = updateStrengthEstimate(profile, exercise, logged, "preview", mutableListOf())
        return updateNonStrengthProgress(next, exercise, logged)
    }

    fun previewChanges(catalog: ExerciseCatalog, profile: UserProfile, logged: List<LoggedExercise>): List<String> {
        val lines = mutableListOf<String>()
        var next = profile
        logged.forEach { item ->
            val exercise = catalog.withProfile(next).firstOrNull { it.id == item.exerciseId } ?: return@forEach
            val before = next.estimates[exercise.id]?.predictedMaxKg
            next = updateStrengthEstimate(next, exercise, item, "preview", mutableListOf())
            val after = next.estimates[exercise.id]?.predictedMaxKg
            if (before != null && after != null && kotlin.math.abs(before - after) > 0.01) {
                lines += "Максимум «${exercise.name}»: ${formatPreviewKg(before)} → ${formatPreviewKg(after)} кг"
            } else if (before == null && after != null) {
                lines += "Появится максимум «${exercise.name}»: ${formatPreviewKg(after)} кг"
            }
        }
        if (lines.isEmpty()) {
            lines += "Предполагаемые максимумы не изменятся."
        }
        return lines
    }

    private fun recordMax(catalog: ExerciseCatalog, profile: UserProfile, estimate: LiftEstimate): Double? {
        val exercise = catalog.withProfile(profile).firstOrNull { it.id == estimate.exerciseId } ?: return null
        val weight = estimate.recordWeightKg ?: return null
        val reps = estimate.recordReps ?: return null
        val system = PredictedDailyMax.systemWeightKg(exercise, weight, profile.bodyWeightKg) ?: return null
        return PredictedDailyMax.estimate(system, reps, estimate.recordRpe)
    }

    private fun formatPreviewKg(value: Double): String {
        return if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString().replace('.', ',')
    }

    private fun updateStrengthEstimate(
        profile: UserProfile,
        exercise: Exercise,
        logged: LoggedExercise,
        workoutId: String,
        messages: MutableList<String>,
    ): UserProfile {
        if (exercise.currentMode != TrainingMode.STRENGTH) return profile
        val top = logged.sets.firstOrNull { it.kind == SetKind.TOP || it.kind == SetKind.CALIBRATION }
            ?: logged.sets.firstOrNull { it.kind != SetKind.WARMUP && it.rpe != null }
            ?: return profile
        val rpe = top.rpe ?: return profile
        val reps = top.reps ?: return profile
        val system = PredictedDailyMax.systemWeightKg(
            exercise = exercise,
            externalOrAddedKg = top.addedWeightKg ?: top.weightKg ?: return profile,
            bodyWeightKg = profile.bodyWeightKg,
        ) ?: return profile
        val observed = PredictedDailyMax.estimate(system, reps, rpe) ?: return profile
        val current = profile.estimates[exercise.id]
        val updatedMax = PredictedDailyMax.applySessionUpdate(current?.predictedMaxKg, observed, exercise.pattern)
        val drops = if (current != null && updatedMax < current.predictedMaxKg) current.consecutiveDrops + 1 else 0
        if (current != null && updatedMax > current.predictedMaxKg) {
            messages += "ПДМ «${exercise.name}» обновлён умеренно."
        }
        val estimates = profile.estimates.toMutableMap()
        estimates[exercise.id] = LiftEstimate(
            exerciseId = exercise.id,
            predictedMaxKg = updatedMax,
            lastUpdatedWorkoutId = workoutId,
            consecutiveDrops = drops,
            recordWeightKg = current?.recordWeightKg,
            recordReps = current?.recordReps,
            recordRpe = current?.recordRpe ?: RpeScale.DEFAULT,
        )
        return profile.copy(estimates = estimates)
    }

    private fun updateNonStrengthProgress(
        profile: UserProfile,
        exercise: Exercise,
        logged: LoggedExercise,
    ): UserProfile {
        val working = logged.sets.filter { it.kind == SetKind.WORKING }
        if (working.isEmpty()) return profile
        val currentWeight = profile.workingWeightsKg[exercise.id] ?: working.first().weightKg ?: return profile
        val progressed = when (exercise.currentMode) {
            TrainingMode.VOLUME -> working.all { set ->
                val top = 10
                (set.reps ?: 0) >= top && ((set.rpe ?: 8.0) <= 8.0 || set.reserveFelt == true)
            }
            TrainingMode.CORE_SKILL -> working.all { it.reserveFelt == true }
            TrainingMode.VARIATION -> working.all { set ->
                (set.reps ?: 0) >= 8 && ((set.rpe ?: 8.0) <= 8.0 || set.reserveFelt == true)
            }
            TrainingMode.STRENGTH -> false
        }
        if (!progressed) return profile
        val weights = profile.workingWeightsKg.toMutableMap()
        weights[exercise.id] = WeightMath.roundDownProgram(currentWeight + WeightMath.PROGRAM_STEP_KG)
        return profile.copy(workingWeightsKg = weights)
    }

    fun needsEasierWeek(
        before: UserProfile,
        after: UserProfile,
        exercise: Exercise,
        logged: LoggedExercise,
    ): Boolean {
        val previous = before.estimates[exercise.id] ?: return false
        val updated = after.estimates[exercise.id] ?: return false
        if (updated.consecutiveDrops >= 2) return true
        val top = logged.sets.firstOrNull { it.kind == SetKind.TOP } ?: return false
        val previousWeight = before.workingWeightsKg[exercise.id]
        val sameWeight = previousWeight != null && top.weightKg != null && kotlin.math.abs(previousWeight - top.weightKg) < 0.01
        return sameWeight && (top.rpe ?: 0.0) >= 9.0 && previous.predictedMaxKg > 0.0
    }
}
