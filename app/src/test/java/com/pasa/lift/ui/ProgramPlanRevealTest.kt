package com.pasa.lift.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramPlanRevealTest {
    @Test
    fun weeksAreOpenUntilUserCollapsesThem() {
        assertTrue(ProgramPlanReveal.weekOpen(null, completed = false))
        assertTrue(ProgramPlanReveal.weekOpen(true, completed = false))
        assertFalse(ProgramPlanReveal.weekOpen(false, completed = false))
    }

    @Test
    fun completedWeeksCollapseUntilUserOpensThem() {
        assertFalse(ProgramPlanReveal.weekOpen(null, completed = true))
        assertTrue(ProgramPlanReveal.weekOpen(true, completed = true))
        assertFalse(ProgramPlanReveal.weekOpen(false, completed = true))
    }

    @Test
    fun completedDaysCollapseUntilUserOpensThem() {
        assertFalse(ProgramPlanReveal.dayOpen(null, completed = true))
        assertTrue(ProgramPlanReveal.dayOpen(true, completed = true))
        assertTrue(ProgramPlanReveal.dayOpen(null, completed = false))
        assertFalse(ProgramPlanReveal.dayOpen(false, completed = false))
    }
}
