package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RpeAndPredictedMaxTest {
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
        assertTrue(WeightMath.isOnStep(squat))
        val exact = 200.0 * 0.81
        assertTrue(squat <= exact + 1e-9)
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
        assertNull(PredictedDailyMax.estimate(100.0, 5, 6.0))
    }
}
