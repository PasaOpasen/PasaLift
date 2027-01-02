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
                        trainingDaysPerWeek = profile.trainingDaysPerWeek,
                        programWeeks = profile.programWeeks,
                        priorityExerciseIds = profile.priorityExerciseIds,
                    ),
                )
            }.orEmpty()
        }.map { program ->
            program.copy(
                trainingDaysPerWeek = if (program.trainingDaysPerWeek in 2..6) {
                    program.trainingDaysPerWeek
                } else {
                    profile.trainingDaysPerWeek
                },
                programWeeks = ProgramEditorRules.storedWeeks(program, profile.programWeeks),
                priorityExerciseIds = program.priorityExerciseIds.ifEmpty { profile.priorityExerciseIds },
            )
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

    fun generateProgram(
        name: String,
        days: Int = profile.trainingDaysPerWeek,
        weeks: Int = profile.programWeeks,
        priorityIds: List<String> = profile.priorityExerciseIds,
        excludedExerciseIds: Set<String> = emptySet(),
        weekLayout: WeekLayout = WeekLayout.DEFAULT,
        loadSchemes: Set<LoadScheme> = emptySet(),
    ): DomainResult<TrainingProgram> {
        val validated = ProgramNames.validate(name, programs)
        if (validated is DomainResult.Err) return validated
        val programName = (validated as DomainResult.Ok).value
        val daysCheck = ProfileRules.validateDays(days)
        if (daysCheck is DomainResult.Err) return daysCheck
        val weeksCheck = ProfileRules.validateProgramWeeks(weeks)
        if (weeksCheck is DomainResult.Err) return weeksCheck
        if (priorityIds.any { it in excludedExerciseIds }) {
            return DomainResult.Err("Выключенное в программе упражнение нельзя сделать приоритетом.")
        }
        if (priorityIds.isNotEmpty()) {
            when (val priorities = ProfileRules.setPriorities(catalog, profile, priorityIds)) {
                is DomainResult.Err -> return priorities
                is DomainResult.Ok -> Unit
            }
        }
        val generation = ProgramEditorRules.generationProfile(
            catalog = catalog,
            profile = profile,
            days = days,
            weeks = weeks,
            priorityIds = priorityIds,
            excludedExerciseIds = excludedExerciseIds,
            weekLayout = weekLayout,
            loadSchemes = loadSchemes,
        )
        return when (val result = WeekAssembler.assembleBlock(catalog, generation)) {
            is DomainResult.Ok -> {
                val created = TrainingProgram(
                    id = "p_${System.currentTimeMillis()}_${programs.size}",
                    name = programName,
                    block = result.value,
                    trainingDaysPerWeek = days,
                    programWeeks = weeks,
                    priorityExerciseIds = priorityIds,
                    excludedExerciseIds = excludedExerciseIds,
                    weekLayout = generation.weekLayout,
                    loadSchemes = generation.loadSchemes,
                )
                programs = programs + created
                activeProgramId = created.id
                profile = profile.copy(
                    trainingDaysPerWeek = days,
                    programWeeks = weeks,
                    priorityExerciseIds = priorityIds,
                )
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

    fun week(weekIndex: Int): TrainingWeek? = program?.weeks?.getOrNull(weekIndex)

    fun replaceExercise(
        weekIndex: Int,
        sessionIndex: Int,
        exerciseIndex: Int,
        replacementId: String,
    ): DomainResult<TrainingWeek> {
        val week = week(weekIndex) ?: return DomainResult.Err("Неделя не найдена.")
        val replacement = catalog.withProfile(profile).firstOrNull { it.id == replacementId }
            ?: return DomainResult.Err("Упражнение не найдено.")
        val current = week.sessions.getOrNull(sessionIndex)?.exercises?.getOrNull(exerciseIndex)
            ?: return DomainResult.Err("Упражнение не найдено.")
        return when (
            val result = WeekAssembler.replaceExercise(
                week,
                sessionIndex,
                exerciseIndex,
                replacement,
                catalog,
                generationProfile(),
            )
        ) {
            is DomainResult.Ok -> {
                saveManualSubstitution(current.exerciseId, replacement.id)
                replaceWeek(weekIndex, result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun removeSet(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int, setIndex: Int): DomainResult<TrainingWeek> {
        val week = week(weekIndex) ?: return DomainResult.Err("Неделя не найдена.")
        return when (val result = WeekAssembler.removeSet(week, sessionIndex, exerciseIndex, setIndex, catalog)) {
            is DomainResult.Ok -> {
                replaceWeek(weekIndex, result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun moveExercise(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int, direction: Int): DomainResult<TrainingWeek> {
        val week = week(weekIndex) ?: return DomainResult.Err("Неделя не найдена.")
        return when (val result = WeekAssembler.moveExercise(week, sessionIndex, exerciseIndex, direction, catalog)) {
            is DomainResult.Ok -> {
                replaceWeek(weekIndex, result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun shiftDay(weekIndex: Int, sessionIndex: Int, newWeekday: Int): DomainResult<TrainingWeek> {
        val week = week(weekIndex) ?: return DomainResult.Err("Неделя не найдена.")
        return when (val result = WeekAssembler.shiftDay(week, sessionIndex, newWeekday, catalog)) {
            is DomainResult.Ok -> {
                replaceWeek(weekIndex, result.value)
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun recordWorkout(workout: WorkoutLog): RecoveryState {
        val programId = workout.programId ?: activeProgramId
        if (workout.completed) {
            when (
                val allowed = SessionProgress.canComplete(
                    program = programs.firstOrNull { it.id == programId } ?: activeProgram(),
                    diary = diary,
                    weekIndex = workout.weekIndex,
                    sessionIndex = workout.sessionIndex,
                )
            ) {
                is DomainResult.Err -> return recoveryState().copy(messages = listOf(allowed.message))
                is DomainResult.Ok -> Unit
            }
        }
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = recoveryState(programId),
            workout = workout.copy(programId = programId),
        )
        applyRecovery(recovered)
        clearWorkoutDraft(programId)
        return recovered
    }

    fun missCurrentSession(): RecoveryState {
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = recoveryState(activeProgramId),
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

    private fun recoveryState(programId: String? = activeProgramId) = RecoveryState(
        profile = generationProfile(programId),
        diary = diary,
        program = programs.firstOrNull { it.id == programId }?.block ?: program,
        currentSessionIndex = programs.firstOrNull { it.id == programId }?.currentSessionIndex ?: currentSessionIndex,
        easierNextWeek = programs.firstOrNull { it.id == programId }?.easierNextWeek ?: easierNextWeek,
        currentWeekIndex = programs.firstOrNull { it.id == programId }?.currentWeekIndex ?: currentWeekIndex,
    )

    private fun applyRecovery(recovered: RecoveryState) {
        profile = recovered.profile.copy(
            trainingDaysPerWeek = profile.trainingDaysPerWeek,
            programWeeks = profile.programWeeks,
            priorityExerciseIds = profile.priorityExerciseIds,
            disabledExerciseIds = profile.disabledExerciseIds,
        )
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

    private fun replaceWeek(weekIndex: Int, week: TrainingWeek) {
        updateActive { current ->
            val weeks = current.block.weeks.toMutableList()
            if (weekIndex !in weeks.indices) return@updateActive current
            weeks[weekIndex] = week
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

    fun generationProfile(programId: String? = activeProgramId): UserProfile {
        val program = programs.firstOrNull { it.id == programId } ?: activeProgram()
        return if (program == null) {
            ProgramEditorRules.generationProfile(
                catalog = catalog,
                profile = profile,
                days = profile.trainingDaysPerWeek,
                weeks = profile.programWeeks,
                priorityIds = profile.priorityExerciseIds,
                excludedExerciseIds = emptySet(),
            )
        } else {
            ProgramEditorRules.profileForProgram(catalog, profile, program)
        }
    }

    private fun saveManualSubstitution(fromId: String, toId: String) {
        if (fromId == toId) return
        val next = profile.manualSubstitutions.filterNot { it.fromExerciseId == fromId } +
            ManualSubstitution(fromId, toId)
        profile = profile.copy(manualSubstitutions = next)
    }
}
