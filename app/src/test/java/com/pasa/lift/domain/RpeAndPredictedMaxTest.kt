package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RpeAndPredictedMaxTest {
    @Test
    fun weightTextAcceptsSeparatorsAndRequiresProgramStep() {
        assertEquals(82.5, WeightMath.parseKg("82.5"))
        assertEquals(82.5, WeightMath.parseKg("82,5"))
        assertEquals(82.5, WeightMath.parseKg("82 5"))
        assertEquals(0.0, WeightMath.parseKg("0"))
        assertTrue(WeightMath.validateInputKg("100") is DomainResult.Ok)
        assertTrue(WeightMath.validateInputKg("2,5") is DomainResult.Ok)
        assertTrue(WeightMath.validateInputKg("2.25") is DomainResult.Err)
        assertTrue(WeightMath.validateInputKg("-2.5") is DomainResult.Err)
        assertTrue(WeightMath.validateInputKg("") is DomainResult.Err)
        assertFalse(SetCompletion.canMarkCompleted(LoggedSet(SetKind.WORKING, reps = 5)))
        assertTrue(SetCompletion.canMarkCompleted(LoggedSet(SetKind.WORKING, weightKg = 100.0, reps = 5)))
        assertTrue(SetCompletion.canMarkCompleted(LoggedSet(SetKind.WORKING, addedWeightKg = 0.0, reps = 5)))
    }

    @Test
    fun correctedCellIsUsed() {
        assertEquals(0.83, RpeTable.fraction(5, 8.5))
        assertEquals(0.81, RpeTable.fraction(5, 8.0))
        assertNull(RpeTable.fraction(11, 8.0))
        assertNull(RpeTable.fraction(5, 5.5))
    }

    @Test
    fun exampleDailyMaxMatchesRequirement() {
        val predicted = PredictedDailyMax.estimate(160.0, 5, 8.0)
        assertNotNull(predicted)
        assertEquals(197.5, predicted, 0.1)
    }

    @Test
    fun workingWeightUsesOwnExerciseMaxAndRoundsDown() {
        val squat = PredictedDailyMax.workingWeightKg(200.0, 5, 8.0)
        val hack = PredictedDailyMax.workingWeightKg(140.0, 5, 8.0)
        assertNotNull(squat)
        assertNotNull(hack)
        assertTrue(squat != hack)
        assertTrue(WeightMath.isOnProgramStep(squat))
        assertTrue(WeightMath.isOnProgramStep(hack))
        val exact = 200.0 * 0.81
        val roundedDown = WeightMath.roundDownProgram(exact)
        assertTrue(squat == roundedDown || squat == WeightMath.roundNearestProgram(exact))
    }

    @Test
    fun riseIsCappedAndDropIsAcceptedImmediately() {
        val benchUp = PredictedDailyMax.applySessionUpdate(100.0, 110.0, MovementPattern.PRESS)
        assertEquals(102.5, benchUp)
        val squatUp = PredictedDailyMax.applySessionUpdate(180.0, 190.0, MovementPattern.SQUAT)
        assertEquals(185.0, squatUp)
        val drop = PredictedDailyMax.applySessionUpdate(180.0, 170.0, MovementPattern.SQUAT)
        assertEquals(170.0, drop)
        val smallRise = PredictedDailyMax.applySessionUpdate(100.0, 101.25, MovementPattern.PRESS)
        assertEquals(101.25, smallRise)
    }

    @Test
    fun tableIsNotUsedOutsideRange() {
        assertNull(PredictedDailyMax.workingWeightKg(180.0, 12, 8.0))
        assertNotNull(PredictedDailyMax.estimate(100.0, 5, 6.0))
        assertNull(PredictedDailyMax.estimate(100.0, 5, 5.5))
    }

    @Test
    fun calibrationRoundsDownToQuarterStep() {
        val predicted = PredictedDailyMax.estimateFromRecord(161.3, 5, 8.0)
        assertNotNull(predicted)
        assertTrue(WeightMath.isOnStep(predicted))
        assertEquals(WeightMath.roundDown(161.3), 161.25)
    }
}
