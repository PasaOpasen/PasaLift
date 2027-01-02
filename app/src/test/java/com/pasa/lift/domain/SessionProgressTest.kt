package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SessionProgressTest {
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

    private fun completeCurrent(engine: PasaLiftEngine, id: String) {
        engine.recordWorkout(
            WorkoutLog(
                id = id,
                weekIndex = engine.currentWeekIndex,
                sessionIndex = engine.currentSessionIndex,
                completed = true,
                exercises = listOf(
                    LoggedExercise(
                        MandatoryExercises.BENCH,
                        listOf(LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 8.0, completed = true)),
                    ),
                ),
                programId = engine.activeProgramId,
            ),
        )
    }

    @Test
    fun firstDayCanBeCompleted() {
        val engine = readyEngine()
        val program = engine.snapshot().activeProgram!!
        assertTrue(SessionProgress.previousCompleted(program, engine.diary, 0, 0))
        assertIs<DomainResult.Ok<Unit>>(
            SessionProgress.canComplete(program, engine.diary, 0, 0),
        )
    }

    @Test
    fun laterDayNeedsPreviousCompleted() {
        val engine = readyEngine()
        val program = engine.snapshot().activeProgram!!
        assertFalse(SessionProgress.previousCompleted(program, engine.diary, 0, 1))
        val blocked = SessionProgress.canComplete(program, engine.diary, 0, 1)
        assertIs<DomainResult.Err>(blocked)
        completeCurrent(engine, "d1")
        val after = engine.snapshot().activeProgram!!
        assertEquals(1, engine.currentSessionIndex)
        assertTrue(SessionProgress.isCompleted(engine.diary, after.id, 0, 0))
        assertTrue(SessionProgress.previousCompleted(after, engine.diary, 0, 1))
        assertIs<DomainResult.Ok<Unit>>(
            SessionProgress.canComplete(after, engine.diary, 0, 1),
        )
    }

    @Test
    fun missedDayDoesNotCountAsCompleted() {
        val engine = readyEngine()
        engine.missCurrentSession()
        val program = engine.snapshot().activeProgram!!
        assertEquals(0, engine.currentSessionIndex)
        assertFalse(SessionProgress.isCompleted(engine.diary, program.id, 0, 0))
        assertFalse(SessionProgress.previousCompleted(program, engine.diary, 0, 1))
        val skipped = engine.recordWorkout(
            WorkoutLog(
                id = "skip-ahead",
                weekIndex = 0,
                sessionIndex = 1,
                completed = true,
                exercises = emptyList(),
                programId = engine.activeProgramId,
            ),
        )
        assertEquals(0, engine.currentSessionIndex)
        assertTrue(skipped.messages.any { it.contains("предыдущий") || it.contains("текущий") })
        assertTrue(engine.diary.workouts.none { it.id == "skip-ahead" })
    }

    @Test
    fun weekIsCompletedOnlyWhenEveryDayIsCompleted() {
        val engine = readyEngine()
        val program = engine.snapshot().activeProgram!!
        assertFalse(SessionProgress.isWeekCompleted(program, engine.diary, 0))
        completeCurrent(engine, "d1")
        completeCurrent(engine, "d2")
        completeCurrent(engine, "d3")
        val after = engine.snapshot().activeProgram!!
        assertTrue(SessionProgress.isWeekCompleted(after, engine.diary, 0))
        assertEquals(1, engine.currentWeekIndex)
    }

    @Test
    fun laterWeekCanBeEditedWhileCurrentDayIsOpen() {
        val engine = readyEngine()
        val later = engine.week(1) ?: error("нет второй недели")
        val session = later.sessions.first()
        val exercise = session.exercises.first()
        val before = exercise.sets.size
        val removed = engine.removeSet(1, 0, 0, exercise.sets.lastIndex)
        assertIs<DomainResult.Ok<TrainingWeek>>(removed)
        assertEquals(before - 1, engine.week(1)!!.sessions.first().exercises.first().sets.size)
        val moved = engine.moveExercise(1, 0, 0, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(moved)
        assertEquals(0, engine.currentWeekIndex)
        assertEquals(0, engine.currentSessionIndex)
    }

    @Test
    fun cannotCompleteFutureDayWhileCurrentIsOpen() {
        val engine = readyEngine()
        val blocked = engine.recordWorkout(
            WorkoutLog(
                id = "future",
                weekIndex = 0,
                sessionIndex = 1,
                completed = true,
                exercises = emptyList(),
                programId = engine.activeProgramId,
            ),
        )
        assertEquals(0, engine.currentSessionIndex)
        assertTrue(blocked.messages.isNotEmpty())
        assertTrue(engine.diary.workouts.isEmpty())
    }
}
