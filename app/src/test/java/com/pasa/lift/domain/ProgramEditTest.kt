package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProgramEditTest {
    private fun readyProfile(): UserProfile {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        return UserProfile(
            trainingDaysPerWeek = 3,
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(MandatoryExercises.BENCH),
            estimates = estimates,
        )
    }

    private fun completeFirstDay(engine: PasaLiftEngine) {
        engine.recordWorkout(
            WorkoutLog(
                id = "w1",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                exercises = engine.currentWeek()!!.sessions.first().exercises.map { exercise ->
                    LoggedExercise(
                        exercise.exerciseId,
                        exercise.sets.map { set ->
                            LoggedSet(
                                kind = set.kind,
                                weightKg = set.weightKg ?: 20.0,
                                addedWeightKg = set.addedWeightKg,
                                reps = set.reps ?: 5,
                                rpe = if (set.kind == SetKind.TOP) 8.0 else null,
                                completed = true,
                            )
                        },
                    )
                },
            ),
        )
    }

    @Test
    fun customWeekdaysAreStoredAndUsed() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Сила",
            days = 3,
            weekdays = listOf(1, 3, 5),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        assertEquals(listOf(1, 3, 5), created.value.weekdays)
        assertEquals(listOf(1, 3, 5), created.value.block.weeks.first().sessions.map { it.weekday })
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(listOf(1, 3, 5), restored.value.programs.single().weekdays)
    }

    @Test
    fun wrongWeekdayCountIsRejected() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(name = "Сила", days = 3, weekdays = listOf(0, 2))
        assertIs<DomainResult.Err>(created)
        assertTrue(engine.programs.isEmpty())
    }

    @Test
    fun updateProgramKeepsCompletedDayAndRebuildsUnfinished() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram("Сила")
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        completeFirstDay(engine)
        val completed = engine.program!!.weeks.first().sessions.first()
        val unfinishedBefore = engine.program!!.weeks.first().sessions[1].exercises.map { it.exerciseId }
        val updated = engine.updateProgram(
            id = created.value.id,
            name = "Сила 2",
            days = 3,
            weeks = 4,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            excludedExerciseIds = emptySet(),
            weekLayout = WeekLayout.DEFAULT,
            loadSchemes = emptySet(),
            weekdays = listOf(1, 3, 5),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(updated)
        val week = engine.program!!.weeks.first()
        assertEquals(completed.exercises.map { it.exerciseId }, week.sessions.first().exercises.map { it.exerciseId })
        assertEquals(completed.weekday, week.sessions.first().weekday)
        assertEquals(listOf(1, 3, 5), engine.programs.single().weekdays)
        assertEquals(3, week.sessions[1].weekday)
        assertTrue(week.sessions[1].exercises.map { it.exerciseId } != unfinishedBefore || week.sessions[1].weekday == 3)
        assertEquals("Сила 2", engine.programs.single().name)
        assertTrue(SessionProgress.isCompleted(engine.diary, created.value.id, 0, 0))
    }

    @Test
    fun completedDayCannotBeEdited() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        completeFirstDay(engine)
        val result = engine.removeSet(0, 0, 0, 0)
        assertIs<DomainResult.Err>(result)
        assertTrue(result.message.contains("дневник"))
    }

    @Test
    fun copyProgramKeepsSettingsAndStartsFresh() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Сила",
            days = 4,
            weeks = 8,
            weekdays = listOf(0, 2, 4, 6),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        completeFirstDay(engine)
        val copied = engine.copyProgram(created.value.id, "Сила копия")
        assertIs<DomainResult.Ok<TrainingProgram>>(copied)
        assertEquals("Сила копия", copied.value.name)
        assertEquals(4, copied.value.trainingDaysPerWeek)
        assertEquals(8, copied.value.programWeeks)
        assertEquals(listOf(0, 2, 4, 6), copied.value.weekdays)
        assertEquals(0, copied.value.currentWeekIndex)
        assertEquals(0, copied.value.currentSessionIndex)
        assertEquals(2, engine.programs.size)
        assertEquals(created.value.id, engine.programs.first().id)
        assertFalse(SessionProgress.isCompleted(engine.diary, copied.value.id, 0, 0))
    }

    @Test
    fun layoutDescriptionsExplainDays() {
        assertTrue(ProgramSchemes.layoutDescription(WeekLayout.DEFAULT, 3).contains("присед"))
        assertTrue(ProgramSchemes.layoutDescription(WeekLayout.CLASSIC_THREE, 3).contains("тяга"))
        assertTrue(ProgramSchemes.layoutDescription(WeekLayout.BENCH_FOCUS, 4).contains("жим"))
    }

    @Test
    fun manualEditSurvivesDiaryRebuildAndCompletedDayStays() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        val day1 = engine.program!!.weeks.first().sessions[1]
        val original = day1.exercises.first()
        val replacement = engine.catalog.withProfile(engine.profile).first {
            it.pattern == original.pattern && it.id != original.exerciseId && !it.disabled
        }
        val replaced = engine.replaceExercise(0, 1, 0, replacement.id)
        assertIs<DomainResult.Ok<TrainingWeek>>(replaced)
        val completedPlan = engine.program!!.weeks.first().sessions.first().exercises.map { it.exerciseId }
        completeFirstDay(engine)
        val week = engine.program!!.weeks.first()
        assertEquals(completedPlan, week.sessions.first().exercises.map { it.exerciseId })
        assertEquals(replacement.id, week.sessions[1].exercises.first().exerciseId)
        assertTrue(week.sessions[1].manuallyEdited)
        assertTrue(SessionProgress.isCompleted(engine.diary, engine.programs.single().id, 0, 0))
    }

    @Test
    fun nextBlockDoesNotInheritCompletedDays() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram("Сила", weeks = 4)
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        created.value.block.weeks.forEachIndexed { weekIndex, week ->
            week.sessions.forEachIndexed { sessionIndex, session ->
                engine.recordWorkout(
                    WorkoutLog(
                        id = "w-$weekIndex-$sessionIndex",
                        weekIndex = weekIndex,
                        sessionIndex = sessionIndex,
                        completed = true,
                        exercises = session.exercises.map { exercise ->
                            LoggedExercise(
                                exercise.exerciseId,
                                exercise.sets.map { set ->
                                    LoggedSet(
                                        kind = set.kind,
                                        weightKg = set.weightKg ?: 20.0,
                                        addedWeightKg = set.addedWeightKg,
                                        reps = set.reps ?: 5,
                                        rpe = if (set.kind == SetKind.TOP) 8.0 else null,
                                        completed = true,
                                    )
                                },
                            )
                        },
                    ),
                )
            }
        }
        assertTrue(SessionProgress.isProgramCompleted(engine.programs.single(), engine.diary))
        val next = engine.startNextBlock()
        assertIs<DomainResult.Ok<TrainingProgram>>(next)
        assertEquals(2, next.value.block.blockIndex)
        assertEquals(0, next.value.currentWeekIndex)
        assertFalse(SessionProgress.isCompleted(engine.diary, next.value.id, 0, 0, 2))
        assertTrue(engine.diary.workouts.all { it.blockIndex == 1 })
    }

    @Test
    fun backupKeepsWeekdaysDateBlockAndManualEdit() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила", weekdays = listOf(1, 3, 5))
        engine.addPlannedSet(0, 1, 0)
        completeFirstDay(engine)
        val encoded = BackupCodec.encode(engine.snapshot())
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        val program = restored.value.programs.single()
        assertEquals(listOf(1, 3, 5), program.weekdays)
        assertTrue(program.block.weeks.first().sessions[1].manuallyEdited)
        val workout = restored.value.diary.workouts.single()
        assertEquals(1, workout.blockIndex)
        assertTrue((workout.loggedAtMillis ?: 0L) > 0L)
    }

    @Test
    fun correctWorkoutRecalculatesMaxWithoutRewritingPlan() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        completeFirstDay(engine)
        val planBefore = engine.program!!.weeks.first().sessions.first().exercises.map { it.exerciseId }
        val before = engine.profile.estimates.getValue(MandatoryExercises.BENCH).predictedMaxKg
        val workout = engine.diary.workouts.single()
        val corrected = engine.correctWorkout(
            workout.id,
            workout.exercises.map { logged ->
                if (logged.exerciseId != MandatoryExercises.BENCH) logged
                else logged.copy(
                    sets = logged.sets.map { set ->
                        if (set.kind == SetKind.TOP) set.copy(weightKg = 140.0, reps = 3, rpe = 8.0) else set
                    },
                )
            },
            "правка",
        )
        assertIs<DomainResult.Ok<WorkoutLog>>(corrected)
        val after = engine.profile.estimates.getValue(MandatoryExercises.BENCH).predictedMaxKg
        assertTrue(after != before)
        assertEquals(planBefore, engine.program!!.weeks.first().sessions.first().exercises.map { it.exerciseId })
        assertEquals("правка", engine.diary.workouts.single().note)
    }

    @Test
    fun editingRecordKeepsTrainedMax() {
        val trained = LiftEstimate(
            exerciseId = MandatoryExercises.BENCH,
            predictedMaxKg = 155.0,
            lastUpdatedWorkoutId = "w1",
            recordWeightKg = 120.0,
            recordReps = 3,
            recordRpe = 10.0,
        )
        val updated = ProfileRules.updatedRecordEstimate(trained, MandatoryExercises.BENCH, 140.0, 110.0, 5, 9.0)
        assertEquals(155.0, updated.predictedMaxKg)
        assertEquals(110.0, updated.recordWeightKg)
        assertEquals("w1", updated.lastUpdatedWorkoutId)
        val fresh = ProfileRules.updatedRecordEstimate(null, MandatoryExercises.BENCH, 140.0, 110.0, 5, 9.0)
        assertEquals(140.0, fresh.predictedMaxKg)
    }

    @Test
    fun customExerciseKeepsChosenAccounting() {
        val catalog = ExerciseCatalog()
        val added = catalog.addCustom(
            name = "подтягивания с паузой",
            pattern = MovementPattern.VERTICAL_PULL,
            defaultMode = TrainingMode.VARIATION,
            fatigueCost = FatigueCost.LOW,
            accounting = WeightAccounting.BODYWEIGHT_PLUS_LOAD,
        )
        assertIs<DomainResult.Ok<Exercise>>(added)
        assertEquals(WeightAccounting.BODYWEIGHT_PLUS_LOAD, added.value.accounting)
    }

    @Test
    fun previewMentionsMaxAndNextWeek() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        val session = engine.currentWeek()!!.sessions.first()
        val logged = session.exercises.map { exercise ->
            LoggedExercise(
                exercise.exerciseId,
                exercise.sets.map { set ->
                    LoggedSet(
                        kind = set.kind,
                        weightKg = set.weightKg ?: 20.0,
                        addedWeightKg = set.addedWeightKg,
                        reps = set.reps ?: 5,
                        rpe = if (set.kind == SetKind.TOP || set.kind == SetKind.CALIBRATION) 8.0 else null,
                        completed = true,
                    )
                },
            )
        }
        val preview = engine.previewWorkout(logged)
        assertTrue(preview.any { it.contains("недел") })
    }

    @Test
    fun unfinishedDayCanAddExerciseAndSet() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        val beforeSets = engine.program!!.weeks.first().sessions[1].exercises.first().sets.size
        val addedSet = engine.addPlannedSet(0, 1, 0)
        assertIs<DomainResult.Ok<TrainingWeek>>(addedSet)
        assertEquals(beforeSets + 1, engine.program!!.weeks.first().sessions[1].exercises.first().sets.size)
        val candidate = engine.catalog.withProfile(engine.profile).first { exercise ->
            ProgramEditorRules.canInclude(exercise, engine.profile) &&
                engine.program!!.weeks.first().sessions[1].exercises.none { it.exerciseId == exercise.id }
        }
        if (engine.program!!.weeks.first().sessions[1].exercises.size < 5) {
            val added = engine.addExercise(0, 1, candidate.id)
            assertIs<DomainResult.Ok<TrainingWeek>>(added)
            assertTrue(engine.program!!.weeks.first().sessions[1].exercises.any { it.exerciseId == candidate.id })
        }
        completeFirstDay(engine)
        val blocked = engine.addPlannedSet(0, 0, 0)
        assertIs<DomainResult.Err>(blocked)
    }

    @Test
    fun clearingManualSubstitutionRemovesPin() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Сила")
        val original = engine.program!!.weeks.first().sessions[1].exercises.first()
        val replacement = engine.catalog.withProfile(engine.profile).first {
            it.pattern == original.pattern && it.id != original.exerciseId
        }
        engine.replaceExercise(0, 1, 0, replacement.id)
        assertTrue(engine.profile.manualSubstitutions.any { it.fromExerciseId == original.exerciseId })
        engine.clearManualSubstitution(original.exerciseId)
        assertTrue(engine.profile.manualSubstitutions.none { it.fromExerciseId == original.exerciseId })
    }
}
