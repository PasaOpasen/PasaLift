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
    var currentSessionIndex: Int = 0
        private set
    var easierNextWeek: Boolean = false
        private set

    fun snapshot(): AppSnapshot = AppSnapshot(
        catalog = catalog.all(),
        profile = profile,
        diary = diary,
        program = program,
        currentSessionIndex = currentSessionIndex,
    )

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
                currentSessionIndex = 0
                result
            }
            is DomainResult.Err -> result
        }
    }

    fun recordWorkout(workout: WorkoutLog): RecoveryState {
        val recovered = DiaryRecovery.recordWorkout(
            catalog = catalog,
            state = RecoveryState(profile, diary, program, currentSessionIndex, easierNextWeek),
            workout = workout,
        )
        profile = recovered.profile
        diary = recovered.diary
        program = recovered.program
        currentSessionIndex = recovered.currentSessionIndex
        easierNextWeek = recovered.easierNextWeek
        return recovered
    }

    fun missCurrentSession(): RecoveryState {
        val recovered = WeekShift.missSession(
            RecoveryState(profile, diary, program, currentSessionIndex, easierNextWeek),
        )
        return recovered
    }
}
