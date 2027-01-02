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
    var programs: List<TrainingProgram> = emptyList()
        private set
    var activeProgramId: String? = null
        private set
    var workoutDrafts: List<WorkoutDraft> = emptyList()
        private set

    val program: ProgramBlock?
        get() = activeProgram()?.block

    val currentWeekIndex: Int
        get() = activeProgram()?.currentWeekIndex ?: 0

    val currentSessionIndex: Int
        get() = activeProgram()?.currentSessionIndex ?: 0

    val easierNextWeek: Boolean
        get() = activeProgram()?.easierNextWeek ?: false

    fun snapshot(): AppSnapshot = AppSnapshot(
        catalog = catalog.all(),
        profile = profile,
        diary = diary,
        programs = programs,
        activeProgramId = activeProgramId,
        workoutDrafts = workoutDrafts,
    )

    fun load(snapshot: AppSnapshot) {
        catalog.replaceAll(snapshot.catalog)
        profile = ModeRules.sanitize(catalog, snapshot.profile)
        diary = snapshot.diary
        programs = snapshot.programs.ifEmpty {
            snapshot.program?.let { block ->
                listOf(
                    TrainingProgram(
                        id = "legacy",
                        name = "Программа",
                        block = block,
                        currentWeekIndex = snapshot.currentWeekIndex,
                        currentSessionIndex = snapshot.currentSessionIndex,
                        easierNextWeek = snapshot.easierNextWeek,
                    ),
                )
            }.orEmpty()
        }
        activeProgramId = snapshot.activeProgramId ?: programs.firstOrNull()?.id
        workoutDrafts = snapshot.workoutDrafts.filter { draft -> programs.any { it.id == draft.programId } }
    }

    fun updateProfile(next: UserProfile): DomainResult<UserProfile> {
        val days = ProfileRules.validateDays(next.trainingDaysPerWeek)
        if (days is DomainResult.Err) return days
        profile = next
        return DomainResult.Ok(profile)
    }

    fun generateProgram(name: String): DomainResult<TrainingProgram> {
        val validated = ProgramNames.validate(name, programs)
        if (validated is DomainResult.Err) return validated
        val programName = (validated as DomainResult.Ok).value
        return when (val result = WeekAssembler.assembleBlock(catalog, profile)) {
            is DomainResult.Ok -> {
                val created = TrainingProgram(
                    id = "p_${System.currentTimeMillis()}_${programs.size}",
                    name = programName,
                    block = result.value,
                )
                programs = programs + created
                activeProgramId = created.id
                DomainResult.Ok(created, result.messages)
            }
            is DomainResult.Err -> result
        }
    }

    fun selectProgram(id: String): DomainResult<TrainingProgram> {
        val found = programs.firstOrNull { it.id == id } ?: return DomainResult.Err("Программа не найдена.")
        activeProgramId = found.id
        return DomainResult.Ok(found)
    }

    fun deleteProgram(id: String, confirmed: Boolean): DomainResult<Unit> {
        if (!confirmed) return DomainResult.Err("Удаление программы требует подтверждения.")
        if (programs.none { it.id == id }) return DomainResult.Err("Программа не найдена.")
        programs = programs.filterNot { it.id == id }
        workoutDrafts = workoutDrafts.filterNot { it.programId == id }
        if (activeProgramId == id) {
            activeProgramId = programs.firstOrNull()?.id
        }
        return DomainResult.Ok(Unit)
    }

    fun renameProgram(id: String, name: String): DomainResult<TrainingProgram> {
        val current = programs.firstOrNull { it.id == id } ?: return DomainResult.Err("Программа не найдена.")
        val validated = ProgramNames.validate(name, programs, ignoreId = id)
        if (validated is DomainResult.Err) return validated
        val renamed = current.copy(name = (validated as DomainResult.Ok).value)
        programs = programs.map { if (it.id == id) renamed else it }
        return DomainResult.Ok(renamed)
    }

    fun workoutDraft(programId: String? = activeProgramId): WorkoutDraft? {
        val id = programId ?: return null
        return workoutDrafts.firstOrNull { it.programId == id }
    }

    fun saveWorkoutDraft(draft: WorkoutDraft) {
        if (programs.none { it.id == draft.programId }) return
        workoutDrafts = workoutDrafts.filterNot { it.programId == draft.programId } + draft
    }

    fun clearWorkoutDraft(programId: String? = activeProgramId) {
        val id = programId ?: return
        workoutDrafts = workoutDrafts.filterNot { it.programId == id }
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
            state = recoveryState(),
            workout = workout.copy(programId = workout.programId ?: activeProgramId),
        )
        applyRecovery(recovered)
        clearWorkoutDraft(workout.programId ?: activeProgramId)
        return recovered
    }

    fun missCurrentSession(): RecoveryState {
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = recoveryState(),
            workout = WorkoutLog(
                id = "miss_${System.currentTimeMillis()}",
                weekIndex = currentWeekIndex,
                sessionIndex = currentSessionIndex,
                completed = false,
                exercises = emptyList(),
                programId = activeProgramId,
            ),
        )
        applyRecovery(recovered)
        clearWorkoutDraft()
        return recovered
    }

    private fun recoveryState() = RecoveryState(
        profile = profile,
        diary = diary,
        program = program,
        currentSessionIndex = currentSessionIndex,
        easierNextWeek = easierNextWeek,
        currentWeekIndex = currentWeekIndex,
    )

    private fun applyRecovery(recovered: RecoveryState) {
        profile = recovered.profile
        diary = recovered.diary
        var weekIndex = recovered.currentWeekIndex
        var sessionIndex = recovered.currentSessionIndex
        val weeks = recovered.program?.weeks.orEmpty()
        val week = weeks.getOrNull(weekIndex) ?: weeks.firstOrNull()
        if (week != null && sessionIndex >= week.sessions.size) {
            if (weekIndex + 1 < weeks.size) {
                weekIndex += 1
                sessionIndex = 0
            }
        }
        updateActive { current ->
            current.copy(
                block = recovered.program ?: current.block,
                currentWeekIndex = weekIndex,
                currentSessionIndex = sessionIndex,
                easierNextWeek = recovered.easierNextWeek,
            )
        }
    }

    private fun replaceCurrentWeek(week: TrainingWeek) {
        updateActive { current ->
            val weeks = current.block.weeks.toMutableList()
            val index = current.currentWeekIndex.coerceIn(0, (weeks.size - 1).coerceAtLeast(0))
            if (weeks.isEmpty()) return@updateActive current
            weeks[index] = week
            current.copy(block = current.block.copy(weeks = weeks))
        }
    }

    private fun updateActive(transform: (TrainingProgram) -> TrainingProgram) {
        val current = activeProgram() ?: return
        programs = programs.map { if (it.id == current.id) transform(current) else it }
    }

    private fun activeProgram(): TrainingProgram? {
        return programs.firstOrNull { it.id == activeProgramId } ?: programs.firstOrNull()
    }

    private fun saveManualSubstitution(fromId: String, toId: String) {
        if (fromId == toId) return
        val next = profile.manualSubstitutions.filterNot { it.fromExerciseId == fromId } +
            ManualSubstitution(fromId, toId)
        profile = profile.copy(manualSubstitutions = next)
    }
}
