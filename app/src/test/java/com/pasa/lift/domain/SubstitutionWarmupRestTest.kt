package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SubstitutionWarmupRestTest {
    @Test
    fun disabledTrapBarKeepsFloorPullWhenPossible() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(disabledExerciseIds = setOf(MandatoryExercises.TRAP_BAR))
        val trap = catalog.require(MandatoryExercises.TRAP_BAR)
        val outcome = SubstitutionEngine.resolve(trap, catalog, profile, ExerciseRole.VARIATION, weekHasHeavyFloorPull = false)
        assertNotNull(outcome.exercise)
        assertEquals(MovementPattern.FLOOR_PULL, outcome.exercise!!.pattern)
    }

    @Test
    fun disabledTrapBarOnHeavyDayFallsBackToRomanianDeadlift() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(disabledExerciseIds = setOf(MandatoryExercises.TRAP_BAR))
        val trap = catalog.require(MandatoryExercises.TRAP_BAR)
        val outcome = SubstitutionEngine.resolve(trap, catalog, profile, ExerciseRole.HEAVY, weekHasHeavyFloorPull = true)
        assertEquals(MandatoryExercises.RDL, outcome.exercise?.id)
    }

    @Test
    fun disabledPullupGoesToPulldown() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(
            disabledExerciseIds = setOf(
                MandatoryExercises.PULLUP_PRONATED,
                MandatoryExercises.PULLUP_SUPINATED,
                MandatoryExercises.PULLUP_NEUTRAL,
            ),
        )
        val pullup = catalog.require(MandatoryExercises.PULLUP_PRONATED)
        val outcome = SubstitutionEngine.resolve(pullup, catalog, profile, ExerciseRole.PRIORITY, false)
        assertEquals(MandatoryExercises.LAT_PULLDOWN, outcome.exercise?.id)
    }

    @Test
    fun disabledTBarGoesToRomanianDeadlift() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(disabledExerciseIds = setOf(MandatoryExercises.RDL_TBAR))
        val tbar = catalog.require(MandatoryExercises.RDL_TBAR)
        val outcome = SubstitutionEngine.resolve(tbar, catalog, profile, ExerciseRole.VARIATION, false)
        assertEquals(MandatoryExercises.RDL, outcome.exercise?.id)
    }

    @Test
    fun disabledExerciseIsSubstitutedInsidePattern() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(
            disabledExerciseIds = setOf(MandatoryExercises.SQUAT_LOW_BAR),
            estimates = mapOf(MandatoryExercises.SQUAT_LOW_BAR to LiftEstimate(MandatoryExercises.SQUAT_LOW_BAR, 150.0)),
        )
        val squat = catalog.require(MandatoryExercises.SQUAT_LOW_BAR)
        val outcome = SubstitutionEngine.resolve(squat, catalog, profile, ExerciseRole.HEAVY, false)
        assertNotNull(outcome.exercise)
        assertEquals(MovementPattern.SQUAT, outcome.exercise.pattern)
        assertTrue(outcome.exercise.id != MandatoryExercises.SQUAT_LOW_BAR)
        assertTrue(outcome.message.orEmpty().contains("выключено"))
    }

    @Test
    fun missingLowBarMaxSubstitutesAnotherSquatAndExplainsTemplateChoice() {
        val estimates = MandatoryExercises.all()
            .filterNot { it.id == MandatoryExercises.SQUAT_LOW_BAR }
            .associate { it.id to LiftEstimate(it.id, 150.0) }
        val profile = UserProfile(
            trainingDaysPerWeek = 3,
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(MandatoryExercises.BENCH),
            estimates = estimates,
        )
        val generation = ProgramEditorRules.generationProfile(
            catalog = ExerciseCatalog(),
            profile = profile,
            days = 3,
            weeks = 4,
            priorityIds = listOf(MandatoryExercises.BENCH),
            excludedExerciseIds = emptySet(),
        )
        val assembled = WeekAssembler.assembleWeek(ExerciseCatalog(), generation, 1, 1)
        assertTrue(assembled is DomainResult.Ok)
        val week = (assembled as DomainResult.Ok).value
        val squatIds = week.sessions.flatMap { session -> session.exercises.map { it.exerciseId } }
        assertTrue(MandatoryExercises.SQUAT_LOW_BAR !in squatIds)
        assertTrue(week.messages.any { message ->
            message.contains("приседания с низким грифом") && message.contains("нет максимума")
        })
        val squat = ExerciseCatalog().require(MandatoryExercises.SQUAT_LOW_BAR)
        val outcome = SubstitutionEngine.resolve(squat, ExerciseCatalog(), generation, ExerciseRole.HEAVY, false)
        assertEquals("нет максимума", PredictedMaxRules.missingMaxReason(squat, generation))
        assertTrue(outcome.message.orEmpty().contains("нет максимума"))
    }

    @Test
    fun manualSubstitutionWinsWhenStillValid() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(
            manualSubstitutions = listOf(
                ManualSubstitution(MandatoryExercises.SQUAT_HACK, MandatoryExercises.LEG_PRESS),
            ),
        )
        val hack = catalog.require(MandatoryExercises.SQUAT_HACK)
        val outcome = SubstitutionEngine.resolve(hack, catalog, profile, ExerciseRole.VOLUME, false)
        assertEquals(MandatoryExercises.LEG_PRESS, outcome.exercise?.id)
    }

    @Test
    fun strengthWarmupIsMarkedAndExcludedFromVolume() {
        val sets = WarmupPlanner.forStrength(160.0, WeightAccounting.EXTERNAL, 80.0)
        assertTrue(sets.size >= 4)
        assertEquals(WeightMath.EMPTY_BAR_KG, sets.first().weightKg)
        assertTrue(sets.all { it.kind == SetKind.WARMUP })
        assertTrue(sets.none { it.countsTowardWorkingVolume })
        val light = WarmupPlanner.forStrength(40.0, WeightAccounting.EXTERNAL, 80.0)
        assertTrue(light.size >= 4)
        assertEquals(SetKind.WARMUP, light.first().kind)
        val variation = WarmupPlanner.forMode(TrainingMode.VARIATION, 80.0, WeightAccounting.EXTERNAL, 80.0)
        assertTrue(variation.size >= 3)
        val volume = WarmupPlanner.forMode(TrainingMode.VOLUME, 80.0, WeightAccounting.EXTERNAL, 80.0)
        assertTrue(volume.size >= 2)
    }

    @Test
    fun restIsWrittenForEveryMode() {
        val strength = RestPlanner.forExercise(TrainingMode.STRENGTH, ExerciseRole.PRIORITY, heavyWeight = true)
        val variation = RestPlanner.forExercise(TrainingMode.VARIATION, ExerciseRole.VARIATION, false)
        val volume = RestPlanner.forExercise(TrainingMode.VOLUME, ExerciseRole.VOLUME, false)
        val core = RestPlanner.forExercise(TrainingMode.CORE_SKILL, ExerciseRole.CORE, false)
        val warmup = RestPlanner.forWarmup(true)
        assertEquals(300, strength.prescribedSeconds)
        assertTrue(variation.prescribedSeconds in 180..240)
        assertTrue(volume.prescribedSeconds in 120..180)
        assertTrue(core.prescribedSeconds in 60..120)
        assertTrue(warmup.prescribedSeconds in 90..120)
    }
}
