package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CategoryAndDiaryInputTest {
    @Test
    fun catalogLoadsCategoriesFromJson() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        assertEquals(ExerciseCategory.PRESS, bench.primaryCategory())
        assertEquals(InfluenceLevel.HIGH, bench.influenceIn(ExerciseCategory.PRESS))
        val deadlift = ExerciseCatalog().require(MandatoryExercises.DEADLIFT_CONVENTIONAL)
        assertEquals(InfluenceLevel.HIGH, deadlift.influenceIn(ExerciseCategory.POSTERIOR))
        assertEquals(InfluenceLevel.MEDIUM, deadlift.influenceIn(ExerciseCategory.PULL))
    }

    @Test
    fun generatedWeekRespectsCategoryLimits() {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 160.0) }
        val profile = UserProfile(
            trainingDaysPerWeek = 3,
            bodyWeightKg = 82.0,
            priorityExerciseIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            estimates = estimates,
        )
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertTrue(result is DomainResult.Ok)
        val week = (result as DomainResult.Ok).value
        val report = ConstraintChecker.check(week, ExerciseCatalog())
        assertTrue(report.ok, report.violations.joinToString())
        (2..6).forEach { days ->
            val assembled = WeekAssembler.assembleWeek(
                ExerciseCatalog(),
                profile.copy(trainingDaysPerWeek = days),
                1,
                1,
            )
            assertTrue(assembled is DomainResult.Ok)
            val generated = (assembled as DomainResult.Ok).value
            val dayReport = ConstraintChecker.check(generated, ExerciseCatalog())
            assertTrue(dayReport.ok, "days=$days ${dayReport.violations}")
            generated.sessions.forEach { session ->
                assertTrue(session.exercises.size <= 5)
            }
        }
    }

    @Test
    fun sessionRejectsTwoHighInfluenceExercises() {
        val catalog = ExerciseCatalog()
        val bench = catalog.require(MandatoryExercises.BENCH)
        val dips = catalog.require(MandatoryExercises.DIPS)
        val violations = CategoryRules.checkSession(listOf(bench, dips))
        assertTrue(violations.isNotEmpty())
        val mixed = CategoryRules.checkSession(
            listOf(catalog.require(MandatoryExercises.SQUAT_LOW_BAR), catalog.require(MandatoryExercises.LEG_PRESS)),
        )
        assertTrue(mixed.isEmpty())
    }

    @Test
    fun harderTopSetLowersFollowingBackoff() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        val planned = listOf(
            PlannedSet(SetKind.WARMUP, reps = 8, weightKg = 60.0),
            PlannedSet(SetKind.TOP, reps = 4, targetRpe = 8.0, weightKg = 100.0),
            PlannedSet(SetKind.BACKOFF, reps = 4, targetRpe = 7.0, weightKg = 90.0),
            PlannedSet(SetKind.BACKOFF, reps = 4, targetRpe = 7.0, weightKg = 90.0),
        )
        val logged = listOf(
            LoggedSet(SetKind.WARMUP, weightKg = 60.0, reps = 8),
            LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 9.0),
            LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
            LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
        )
        val adjusted = SessionSetAdjuster.afterInput(bench, 80.0, planned, logged)
        assertEquals(3, adjusted.size)
        assertTrue((adjusted.last().weightKg ?: 0.0) < 100.0)
    }

    @Test
    fun calibrationShowsMaxAndUpdatesFollowingSets() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        val planned = SetPlanner.strengthSets(
            exercise = bench,
            predictedMaxKg = null,
            bodyWeightKg = 80.0,
            weekInBlock = 1,
            priority = true,
            secondExposure = false,
            calibration = true,
        )
        assertTrue(planned.any { it.kind == SetKind.CALIBRATION })
        assertTrue(planned.count { it.kind != SetKind.WARMUP } > 1)
        val logged = planned.map { set ->
            LoggedSet(
                kind = set.kind,
                weightKg = if (set.kind == SetKind.CALIBRATION) 80.0 else set.weightKg,
                reps = set.reps,
                rpe = if (set.kind == SetKind.CALIBRATION) 8.0 else null,
            )
        }
        val predicted = PredictedDailyMax.estimate(80.0, 7, 8.0)
        assertNotNull(predicted)
        val adjusted = SessionSetAdjuster.afterInput(bench, 80.0, planned, logged)
        val following = adjusted.filter { it.kind == SetKind.BACKOFF }
        assertTrue(following.isNotEmpty())
        assertTrue(following.all { (it.weightKg ?: 0.0) > 0.0 })
        val expected = PredictedDailyMax.workingWeightKg(predicted!!, 7, 7.0)
        assertEquals(expected, following.first().weightKg)
    }

    @Test
    fun actualRpeChangesNextSetWeightAndReps() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        val planned = listOf(
            PlannedSet(SetKind.TOP, reps = 4, targetRpe = 8.0, weightKg = 100.0),
            PlannedSet(SetKind.BACKOFF, reps = 4, targetRpe = 7.0, weightKg = 90.0),
            PlannedSet(SetKind.BACKOFF, reps = 4, targetRpe = 7.0, weightKg = 90.0),
        )
        val hard = SessionSetAdjuster.afterInput(
            bench,
            80.0,
            planned,
            listOf(
                LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 9.5),
                LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
                LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
            ),
        )
        val easy = SessionSetAdjuster.afterInput(
            bench,
            80.0,
            planned,
            listOf(
                LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 6.5),
                LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
                LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
            ),
        )
        val hardBackoff = hard.first { it.kind == SetKind.BACKOFF }
        val easyBackoff = easy.first { it.kind == SetKind.BACKOFF }
        assertTrue(
            (hardBackoff.weightKg ?: 0.0) < (easyBackoff.weightKg ?: 0.0) ||
                hardBackoff.reps != easyBackoff.reps,
        )
        assertTrue(hardBackoff.reps in 1..20)
        assertTrue(easyBackoff.reps in 1..20)
        assertTrue(hardBackoff.rpe == null)
        assertTrue(easyBackoff.rpe == null)
    }

    @Test
    fun severalNamedProgramsCanExistTogether() {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        val engine = PasaLiftEngine(
            profile = UserProfile(
                trainingDaysPerWeek = 3,
                bodyWeightKg = 80.0,
                priorityExerciseIds = listOf(MandatoryExercises.BENCH),
                estimates = estimates,
            ),
        )
        val first = engine.generateProgram("Сила")
        val second = engine.generateProgram("Объём")
        assertTrue(first is DomainResult.Ok)
        assertTrue(second is DomainResult.Ok)
        assertEquals(2, engine.programs.size)
        val empty = engine.generateProgram("  ")
        assertTrue(empty is DomainResult.Err)
        val duplicate = engine.generateProgram("сила")
        assertTrue(duplicate is DomainResult.Err)
        engine.selectProgram((first as DomainResult.Ok).value.id)
        assertEquals("Сила", engine.snapshot().activeProgram?.name)
        val renamed = engine.renameProgram((first as DomainResult.Ok).value.id, "Пик")
        assertTrue(renamed is DomainResult.Ok)
        assertEquals("Пик", engine.programs.first { it.id == (first as DomainResult.Ok).value.id }.name)
        val emptyRename = engine.renameProgram((first as DomainResult.Ok).value.id, "  ")
        assertTrue(emptyRename is DomainResult.Err)
        val duplicateRename = engine.renameProgram((first as DomainResult.Ok).value.id, "объём")
        assertTrue(duplicateRename is DomainResult.Err)
    }

    @Test
    fun unfinishedWorkoutDraftSurvivesReload() {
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
        val programId = engine.activeProgramId!!
        engine.saveWorkoutDraft(
            WorkoutDraft(
                programId = programId,
                weekIndex = 0,
                sessionIndex = 0,
                note = "черновик",
                extraName = "жим лёжа",
                exercises = listOf(
                    LoggedExercise(
                        MandatoryExercises.BENCH,
                        listOf(LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 8.0, completed = true)),
                    ),
                ),
            ),
        )
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertTrue(restored is DomainResult.Ok)
        val draft = (restored as DomainResult.Ok).value.workoutDrafts.single()
        assertEquals("черновик", draft.note)
        assertEquals(100.0, draft.exercises.single().sets.single().weightKg)
        engine.recordWorkout(
            WorkoutLog(
                id = "done",
                weekIndex = 0,
                sessionIndex = 0,
                completed = true,
                exercises = listOf(
                    LoggedExercise(
                        MandatoryExercises.BENCH,
                        listOf(LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 8.0, completed = true)),
                    ),
                ),
            ),
        )
        assertTrue(engine.workoutDrafts.isEmpty())
    }
}
