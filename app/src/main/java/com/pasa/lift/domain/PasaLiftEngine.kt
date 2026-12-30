package com.pasa.lift.domain

class PasaLiftEngine(
    catalog: ExerciseCatalog = ExerciseCatalog(),
    profile: UserProfile = UserProfile(),
) {
    val catalog: ExerciseCatalog = catalog
    var profile: UserProfile = profile
        private set
    var diary: Diary = Diary()
        private set
    var program: ProgramBlock? = null
        private set
    var currentWeekIndex: Int = 0
        private set
    var currentSessionIndex: Int = 0
        private set
    var easierNextWeek: Boolean = false
        private set

    fun snapshot(): AppSnapshot = AppSnapshot(
        catalog = catalog.all(),
        profile = profile,
        diary = diary,
        program = program,
        currentWeekIndex = currentWeekIndex,
        currentSessionIndex = currentSessionIndex,
        easierNextWeek = easierNextWeek,
    )

    fun load(snapshot: AppSnapshot) {
        catalog.replaceAll(snapshot.catalog)
        profile = snapshot.profile
        diary = snapshot.diary
        program = snapshot.program
        currentWeekIndex = snapshot.currentWeekIndex
        currentSessionIndex = snapshot.currentSessionIndex
        easierNextWeek = snapshot.easierNextWeek
    }

    fun updateProfile(next: UserProfile): DomainResult<UserProfile> {
        val days = ProfileRules.validateDays(next.trainingDaysPerWeek)
        if (days is DomainResult.Err) return days
        profile = next
        return DomainResult.Ok(profile)
    }

    fun generateProgram(): DomainResult<ProgramBlock> {
        return when (val result = WeekAssembler.assembleBlock(catalog, profile)) {
            is DomainResult.Ok -> {
                program = result.value
                currentWeekIndex = 0
                currentSessionIndex = 0
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun currentWeek(): TrainingWeek? {
        val weeks = program?.weeks ?: return null
        return weeks.getOrNull(currentWeekIndex) ?: weeks.firstOrNull()
    }

    fun replaceExercise(sessionIndex: Int, exerciseIndex: Int, replacementId: String): DomainResult<TrainingWeek> {
        val week = currentWeek() ?: return DomainResult.Err("Программа ещё не собрана.")
        val replacement = catalog.withProfile(profile).firstOrNull { it.id == replacementId }
            ?: return DomainResult.Err("Упражнение не найдено.")
        val current = week.sessions.getOrNull(sessionIndex)?.exercises?.getOrNull(exerciseIndex)
            ?: return DomainResult.Err("Упражнение не найдено.")
        return when (val result = WeekAssembler.replaceExercise(week, sessionIndex, exerciseIndex, replacement, catalog, profile)) {
            is DomainResult.Ok -> {
                saveManualSubstitution(current.exerciseId, replacement.id)
                replaceCurrentWeek(result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun removeSet(sessionIndex: Int, exerciseIndex: Int, setIndex: Int): DomainResult<TrainingWeek> {
        val week = currentWeek() ?: return DomainResult.Err("Программа ещё не собрана.")
        return when (val result = WeekAssembler.removeSet(week, sessionIndex, exerciseIndex, setIndex, catalog)) {
            is DomainResult.Ok -> {
                replaceCurrentWeek(result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun shiftDay(sessionIndex: Int, newWeekday: Int): DomainResult<TrainingWeek> {
        val week = currentWeek() ?: return DomainResult.Err("Программа ещё не собрана.")
        return when (val result = WeekAssembler.shiftDay(week, sessionIndex, newWeekday, catalog)) {
            is DomainResult.Ok -> {
                replaceCurrentWeek(result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun recordWorkout(workout: WorkoutLog): RecoveryState {
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = RecoveryState(profile, diary, program, currentSessionIndex, easierNextWeek, currentWeekIndex = currentWeekIndex),
            workout = workout,
        )
        applyRecovery(recovered)
        return recovered
    }

    fun missCurrentSession(): RecoveryState {
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = RecoveryState(profile, diary, program, currentSessionIndex, easierNextWeek, currentWeekIndex = currentWeekIndex),
            workout = WorkoutLog(
                id = "miss_${System.currentTimeMillis()}",
                weekIndex = currentWeekIndex,
                sessionIndex = currentSessionIndex,
                completed = false,
                exercises = emptyList(),
            ),
        )
        applyRecovery(recovered)
        return recovered
    }

    private fun applyRecovery(recovered: RecoveryState) {
        profile = recovered.profile
        diary = recovered.diary
        program = recovered.program
        currentSessionIndex = recovered.currentSessionIndex
        currentWeekIndex = recovered.currentWeekIndex
        easierNextWeek = recovered.easierNextWeek
        val week = currentWeek()
        if (week != null && currentSessionIndex >= week.sessions.size) {
            val weeks = program?.weeks.orEmpty()
            if (currentWeekIndex + 1 < weeks.size) {
                currentWeekIndex += 1
                currentSessionIndex = 0
            }
        }
    }

    private fun replaceCurrentWeek(week: TrainingWeek) {
        val current = program ?: return
        val weeks = current.weeks.toMutableList()
        val index = currentWeekIndex.coerceIn(0, (weeks.size - 1).coerceAtLeast(0))
        if (weeks.isEmpty()) return
        weeks[index] = week
        program = current.copy(weeks = weeks)
    }

    private fun saveManualSubstitution(fromId: String, toId: String) {
        if (fromId == toId) return
        val next = profile.manualSubstitutions.filterNot { it.fromExerciseId == fromId } +
            ManualSubstitution(fromId, toId)
        profile = profile.copy(manualSubstitutions = next)
    }
}
