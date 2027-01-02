package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WeekAssemblyTest {
    private fun readyProfile(days: Int = 3, priorities: List<String> = listOf(MandatoryExercises.SQUAT_LOW_BAR)): UserProfile {
        val estimates = MandatoryExercises.all().associate { exercise ->
            exercise.id to LiftEstimate(exercise.id, 160.0)
        }
        return UserProfile(
            trainingDaysPerWeek = days,
            bodyWeightKg = 82.0,
            priorityExerciseIds = priorities,
            estimates = estimates,
        )
    }

    @Test
    fun generatorRefusesHeavyProgramWithoutProfile() {
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), UserProfile(), 1, 1)
        assertIs<DomainResult.Err>(result)
    }

    @Test
    fun threeDayWeekCoversPatternsAndKeepsConstraints() {
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val week = result.value
        assertEquals(3, week.sessions.size)
        val report = ConstraintChecker.check(week)
        assertTrue(report.ok, report.violations.joinToString())
        assertTrue(week.sessions.all { session -> session.exercises.all { it.rest.prescribedSeconds > 0 } })
        val strength = week.sessions.flatMap { it.exercises }.filter { it.mode == TrainingMode.STRENGTH }
        assertTrue(strength.isNotEmpty())
        assertTrue(strength.all { exercise -> exercise.sets.any { it.kind == SetKind.WARMUP } })
    }

    @Test
    fun templatesExistForTwoToSixDays() {
        (2..6).forEach { days ->
            val result = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(days), 1, 1)
            assertIs<DomainResult.Ok<TrainingWeek>>(result)
            assertEquals(days, result.value.sessions.size)
            val report = ConstraintChecker.check(result.value, ExerciseCatalog())
            assertTrue(report.ok, "days=$days ${report.violations}")
            assertTrue(
                result.value.sessions.flatMap { it.exercises }.any { it.pattern == MovementPattern.HINGE },
                "days=$days hinge missing",
            )
        }
    }

    @Test
    fun extraDaysDoNotIncreaseWeeklyVolume() {
        val three = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(3), 1, 1)
        val six = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(6), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(three)
        assertIs<DomainResult.Ok<TrainingWeek>>(six)
        assertTrue(six.value.workingSetCount <= three.value.workingSetCount)
    }

    @Test
    fun deloadWeekIsLighter() {
        val normal = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        val deload = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 4)
        assertIs<DomainResult.Ok<TrainingWeek>>(normal)
        assertIs<DomainResult.Ok<TrainingWeek>>(deload)
        assertTrue(deload.value.workingSetCount < normal.value.workingSetCount)
        val topRpe = deload.value.sessions.flatMap { it.exercises }.flatMap { it.sets }
            .filter { it.kind == SetKind.TOP }
            .mapNotNull { it.targetRpe }
        assertTrue(topRpe.all { it <= 7.0 })
    }

    @Test
    fun onePriorityGetsTwoExposures() {
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val exposures = result.value.sessions.count { session ->
            session.exercises.any { it.exerciseId == MandatoryExercises.SQUAT_LOW_BAR }
        }
        assertTrue(exposures >= 2)
    }

    @Test
    fun sameGroupPrioritiesBecomeVariations() {
        val resolved = PriorityResolver.resolve(
            ExerciseCatalog(),
            readyProfile(
                priorities = listOf(
                    MandatoryExercises.SQUAT_LOW_BAR,
                    MandatoryExercises.SQUAT_HIGH_BAR,
                    MandatoryExercises.SQUAT_HATFIELD,
                ),
            ),
        )
        assertEquals(1, resolved.strengthIds.size)
        assertEquals(2, resolved.variationIds.size)
        assertTrue(resolved.messages.isNotEmpty())
    }

    @Test
    fun disabledPullupDoesNotInsertForeignPattern() {
        val profile = readyProfile().copy(
            disabledExerciseIds = setOf(
                MandatoryExercises.PULLUP_PRONATED,
                MandatoryExercises.PULLUP_SUPINATED,
                MandatoryExercises.PULLUP_NEUTRAL,
            ),
        )
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val pullups = result.value.sessions.flatMap { it.exercises }.filter {
            it.exerciseId.startsWith("pullup")
        }
        assertTrue(pullups.isEmpty())
        assertTrue(result.value.sessions.flatMap { it.exercises }.any { it.exerciseId == MandatoryExercises.LAT_PULLDOWN })
    }

    @Test
    fun programIsBuiltForAllowedWeekCounts() {
        ProgramRules.ALLOWED_WEEKS.forEach { weeks ->
            val result = WeekAssembler.assembleBlock(ExerciseCatalog(), readyProfile().copy(programWeeks = weeks))
            assertIs<DomainResult.Ok<ProgramBlock>>(result)
            assertEquals(weeks, result.value.weeks.size)
        }
    }

    @Test
    fun sessionHasAtMostFiveExercisesSortedByHeaviness() {
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val catalog = ExerciseCatalog()
        result.value.sessions.forEach { session ->
            assertTrue(session.exercises.size <= 5)
            val costs = session.exercises.map { catalog.require(it.exerciseId).fatigueCost.ordinal }
            assertEquals(costs.sortedDescending(), costs)
        }
    }

    @Test
    fun manualEditRechecksConstraints() {
        val assembled = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(assembled)
        val edited = WeekAssembler.shiftDay(assembled.value, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(edited)
        assertTrue(edited.value.messages.isNotEmpty() || ConstraintChecker.check(edited.value).ok)
    }

    @Test
    fun exerciseOrderCanMoveInsideSessionAndSurvivesLaterEdit() {
        val assembled = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(assembled)
        val session = assembled.value.sessions.first()
        assertTrue(session.exercises.size >= 2)
        val first = session.exercises[0].exerciseId
        val second = session.exercises[1].exerciseId
        val moved = WeekAssembler.moveExercise(assembled.value, 0, 0, 1, ExerciseCatalog())
        assertIs<DomainResult.Ok<TrainingWeek>>(moved)
        assertEquals(second, moved.value.sessions.first().exercises[0].exerciseId)
        assertEquals(first, moved.value.sessions.first().exercises[1].exerciseId)
        val afterRemove = WeekAssembler.removeSet(
            moved.value,
            0,
            0,
            moved.value.sessions.first().exercises[0].sets.lastIndex,
            ExerciseCatalog(),
        )
        assertIs<DomainResult.Ok<TrainingWeek>>(afterRemove)
        assertEquals(second, afterRemove.value.sessions.first().exercises[0].exerciseId)
        assertEquals(first, afterRemove.value.sessions.first().exercises[1].exerciseId)
        val edge = WeekAssembler.moveExercise(moved.value, 0, 0, -1, ExerciseCatalog())
        assertIs<DomainResult.Err>(edge)
    }

    @Test
    fun calibrationWeekWhenPriorityHasNoMax() {
        val profile = UserProfile(
            trainingDaysPerWeek = 3,
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(MandatoryExercises.BENCH),
        )
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        assertTrue(result.value.calibrationOnly)
        assertTrue(
            result.value.sessions.flatMap { it.exercises }
                .any { exercise -> exercise.sets.any { it.kind == SetKind.CALIBRATION } },
        )
        result.value.sessions.flatMap { it.exercises }.forEach { exercise ->
            val working = exercise.sets.count { it.countsTowardWorkingVolume }
            assertTrue(working > 1, "${exercise.name} has $working working sets")
        }
        val calibrated = result.value.sessions.flatMap { it.exercises }
            .first { exercise -> exercise.sets.any { it.kind == SetKind.CALIBRATION } }
        assertTrue(calibrated.sets.count { it.kind != SetKind.WARMUP } > 1)
    }

    @Test
    fun threePrioritiesDoNotStackSquatBenchAndDeadlift() {
        val profile = readyProfile(
            priorities = listOf(
                MandatoryExercises.SQUAT_LOW_BAR,
                MandatoryExercises.BENCH,
                MandatoryExercises.DEADLIFT_CONVENTIONAL,
            ),
        )
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        result.value.sessions.forEach { session ->
            val mains = session.exercises.map { it.pattern }.filter {
                it == MovementPattern.SQUAT || it == MovementPattern.PRESS || it == MovementPattern.FLOOR_PULL
            }.toSet()
            assertFalse(
                MovementPattern.SQUAT in mains &&
                    MovementPattern.PRESS in mains &&
                    MovementPattern.FLOOR_PULL in mains,
                session.exercises.joinToString { it.name },
            )
        }
        listOf(
            MandatoryExercises.SQUAT_LOW_BAR,
            MandatoryExercises.BENCH,
            MandatoryExercises.DEADLIFT_CONVENTIONAL,
        ).forEach { id ->
            val sets = result.value.sessions.flatMap { it.exercises }
                .filter { it.exerciseId == id }
                .sumOf { exercise -> exercise.sets.count { it.countsTowardWorkingVolume } }
            assertTrue(sets >= 6, "$id sets=$sets")
        }
        assertTrue(ConstraintChecker.check(result.value, ExerciseCatalog()).ok, result.value.messages.joinToString())
    }

    @Test
    fun splitDeadliftPriorityGetsTwoExposuresAndEnoughSets() {
        val profile = readyProfile(priorities = listOf(MandatoryExercises.DEADLIFT_CONVENTIONAL))
            .copy(weekLayout = WeekLayout.SPLIT_MAIN_LIFTS)
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val exposures = result.value.sessions.count { session ->
            session.exercises.any { it.exerciseId == MandatoryExercises.DEADLIFT_CONVENTIONAL }
        }
        val sets = result.value.sessions.flatMap { it.exercises }
            .filter { it.exerciseId == MandatoryExercises.DEADLIFT_CONVENTIONAL }
            .sumOf { exercise -> exercise.sets.count { it.countsTowardWorkingVolume } }
        assertTrue(exposures >= 2, "exposures=$exposures")
        assertTrue(sets >= 6, "sets=$sets")
        result.value.sessions.forEach { session ->
            val heavy = session.exercises.filter {
                it.role == ExerciseRole.HEAVY || it.role == ExerciseRole.PRIORITY
            }.map { it.pattern }.filter {
                it == MovementPattern.SQUAT || it == MovementPattern.PRESS || it == MovementPattern.FLOOR_PULL
            }.toSet()
            assertTrue(heavy.size <= 1, session.exercises.joinToString { it.name })
        }
        assertTrue(ConstraintChecker.check(result.value, ExerciseCatalog()).ok, result.value.messages.joinToString())
    }

    @Test
    fun pullupsStaySupportingUntilSelectedAsPriority() {
        val supporting = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(supporting)
        val pullups = supporting.value.sessions.flatMap { it.exercises }
            .filter { it.exerciseId == MandatoryExercises.PULLUP_PRONATED }
        assertTrue(pullups.isNotEmpty())
        assertTrue(pullups.all { it.role != ExerciseRole.PRIORITY }, pullups.joinToString { it.role.name })
        val selected = WeekAssembler.assembleWeek(
            ExerciseCatalog(),
            readyProfile(priorities = listOf(MandatoryExercises.PULLUP_PRONATED)),
            1,
            1,
        )
        assertIs<DomainResult.Ok<TrainingWeek>>(selected)
        assertTrue(
            selected.value.sessions.flatMap { it.exercises }
                .any { it.exerciseId == MandatoryExercises.PULLUP_PRONATED && it.role == ExerciseRole.PRIORITY },
        )
    }

    @Test
    fun extraDaysKeepAccessoryWorkingSets() {
        listOf(4, 5).forEach { days ->
            val result = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(days), 1, 1)
            assertIs<DomainResult.Ok<TrainingWeek>>(result)
            result.value.sessions.flatMap { it.exercises }
                .filter { it.role != ExerciseRole.PRIORITY && it.exerciseId != MandatoryExercises.SQUAT_LOW_BAR }
                .forEach { exercise ->
                    val working = exercise.sets.count { it.countsTowardWorkingVolume }
                    assertTrue(working >= 3, "days=$days ${exercise.name} sets=$working")
                }
        }
        val three = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(3), 1, 1)
        val six = WeekAssembler.assembleWeek(ExerciseCatalog(), readyProfile(6), 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(three)
        assertIs<DomainResult.Ok<TrainingWeek>>(six)
        assertTrue(six.value.workingSetCount <= three.value.workingSetCount)
    }
}
