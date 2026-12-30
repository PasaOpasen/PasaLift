package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
