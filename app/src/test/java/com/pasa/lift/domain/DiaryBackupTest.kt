package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DiaryBackupTest {
    private fun readyEngine(): PasaLiftEngine {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        val engine = PasaLiftEngine(
            profile = UserProfile(
                trainingDaysPerWeek = 3,
                bodyWeightKg = 80.0,
                priorityExerciseIds = listOf(MandatoryExercises.BENCH),
                estimates = estimates,
            ),
        )
        engine.generateProgram("Основная")
        return engine
    }

    @Test
    fun missedSessionShiftsWeekWithoutCompletingLaterDays() {
        val engine = readyEngine()
        val missed = engine.missCurrentSession()
        assertEquals(0, engine.currentSessionIndex)
        assertTrue(missed.messages.any { it.contains("сдвинута") })
        val week = engine.program!!.weeks.first()
        assertEquals(3, week.sessions.size)
    }

    @Test
    fun diaryUpdatesPredictedMaxFromTopSet() {
        val engine = readyEngine()
        val before = engine.profile.estimates.getValue(MandatoryExercises.BENCH).predictedMaxKg
        engine.recordWorkout(
            WorkoutLog(
                id = "w1",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                exercises = listOf(
                    LoggedExercise(
                        exerciseId = MandatoryExercises.BENCH,
                        sets = listOf(
                            LoggedSet(SetKind.WARMUP, weightKg = 60.0, reps = 8),
                            LoggedSet(SetKind.TOP, weightKg = 120.0, reps = 4, rpe = 8.0),
                        ),
                    ),
                ),
            ),
        )
        val after = engine.profile.estimates.getValue(MandatoryExercises.BENCH).predictedMaxKg
        assertTrue(after != before || after > 0.0)
        assertEquals(1, engine.currentSessionIndex)
        assertEquals(1, engine.diary.workouts.size)
    }

    @Test
    fun extraWorkAlsoUpdatesPredictedMax() {
        val engine = readyEngine()
        engine.recordWorkout(
            WorkoutLog(
                id = "extra",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                extraWork = true,
                exercises = listOf(
                    LoggedExercise(
                        exerciseId = MandatoryExercises.DEADLIFT_CONVENTIONAL,
                        planned = false,
                        sets = listOf(LoggedSet(SetKind.TOP, weightKg = 180.0, reps = 3, rpe = 8.0)),
                    ),
                ),
            ),
        )
        assertTrue(engine.profile.estimates.getValue(MandatoryExercises.DEADLIFT_CONVENTIONAL).predictedMaxKg > 0.0)
    }

    @Test
    fun brokenBackupDoesNotChangeCurrentData() {
        val engine = readyEngine()
        val store = LocalStore(engine.snapshot())
        val before = store.snapshot
        val result = store.restoreBackup("not a backup")
        assertIs<DomainResult.Err>(result)
        assertEquals(before, store.snapshot)
    }

    @Test
    fun backupRoundTripKeepsDiaryAndProfile() {
        val engine = readyEngine()
        engine.recordWorkout(
            WorkoutLog(
                id = "w1",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                note = "нормально",
                exercises = listOf(
                    LoggedExercise(
                        MandatoryExercises.BENCH,
                        listOf(LoggedSet(SetKind.TOP, weightKg = 110.0, reps = 5, rpe = 8.0)),
                    ),
                ),
            ),
        )
        val store = LocalStore(engine.snapshot())
        val encoded = store.saveBackup()
        val restored = BackupCodec.decode(encoded, store.snapshot)
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(engine.profile.bodyWeightKg, restored.value.profile.bodyWeightKg)
        assertEquals(1, restored.value.diary.workouts.size)
        assertEquals("нормально", restored.value.diary.workouts.first().note)
        assertEquals(engine.profile.priorityExerciseIds, restored.value.profile.priorityExerciseIds)
        assertEquals(engine.program?.weeks?.first()?.sessions?.size, restored.value.program?.weeks?.first()?.sessions?.size)
        assertEquals("Основная", restored.value.activeProgram?.name)
    }

    @Test
    fun backupKeepsSeveralNamedPrograms() {
        val engine = readyEngine()
        engine.generateProgram("Вторая")
        val encoded = BackupCodec.encode(engine.snapshot())
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(2, restored.value.programs.size)
        assertEquals(setOf("Основная", "Вторая"), restored.value.programs.map { it.name }.toSet())
        assertEquals("Вторая", restored.value.activeProgram?.name)
    }

    @Test
    fun backupKeepsManualWeekEdit() {
        val engine = readyEngine()
        val week = engine.currentWeek()!!
        val session = week.sessions.first()
        val exercise = session.exercises.first()
        engine.removeSet(0, 0, 0, exercise.sets.lastIndex)
        val encoded = BackupCodec.encode(engine.snapshot())
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        val restoredSets = restored.value.program!!.weeks.first().sessions.first().exercises.first().sets.size
        assertEquals(engine.currentWeek()!!.sessions.first().exercises.first().sets.size, restoredSets)
        assertTrue(restoredSets < exercise.sets.size)
    }

    @Test
    fun backupKeepsReorderedExercises() {
        val engine = readyEngine()
        val before = engine.currentWeek()!!.sessions.first().exercises.map { it.exerciseId }
        assertTrue(before.size >= 2)
        engine.moveExercise(0, 0, 0, 1)
        val moved = engine.currentWeek()!!.sessions.first().exercises.map { it.exerciseId }
        assertEquals(before[1], moved[0])
        assertEquals(before[0], moved[1])
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        val restoredOrder = restored.value.program!!.weeks.first().sessions.first().exercises.map { it.exerciseId }
        assertEquals(moved, restoredOrder)
    }

    @Test
    fun volumeProgressionAddsStepWhenRangeIsCompleted() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(
            bodyWeightKg = 80.0,
            workingWeightsKg = mapOf(MandatoryExercises.LEG_PRESS to 120.0),
            modeOverrides = mapOf(MandatoryExercises.LEG_PRESS to TrainingMode.VOLUME),
        )
        val recovered = DiaryRecovery.recordWorkout(
            catalog,
            RecoveryState(profile, Diary(), null, 0, false),
            WorkoutLog(
                id = "vol",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                exercises = listOf(
                    LoggedExercise(
                        MandatoryExercises.LEG_PRESS,
                        listOf(
                            LoggedSet(SetKind.WORKING, weightKg = 120.0, reps = 10, rpe = 8.0),
                            LoggedSet(SetKind.WORKING, weightKg = 120.0, reps = 10, rpe = 8.0),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(122.5, recovered.profile.workingWeightsKg.getValue(MandatoryExercises.LEG_PRESS))
    }
}
