package com.pasa.lift.ui

import com.pasa.lift.domain.PlannedSet
import com.pasa.lift.domain.SetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetRowLayoutTest {
    @Test
    fun plannedSetColumnsStayIndependentOfKindAndRpeText() {
        val warmup = PlannedSet(kind = SetKind.WARMUP, reps = 8, weightKg = 20.0)
        val top = PlannedSet(kind = SetKind.TOP, reps = 4, weightKg = 120.0, targetRpe = 8.0)
        val calibration = PlannedSet(kind = SetKind.CALIBRATION, reps = 6, addedWeightKg = 0.0, targetRpe = 8.5)
        assertEquals("разминка", Labels.setKind(warmup.kind))
        assertEquals("8", Labels.plannedReps(warmup))
        assertEquals("20", Labels.plannedWeight(warmup))
        assertEquals("", Labels.plannedRpe(warmup))
        assertEquals("верхний", Labels.setKind(top.kind))
        assertEquals("4", Labels.plannedReps(top))
        assertEquals("120", Labels.plannedWeight(top))
        assertEquals("RPE 8", Labels.plannedRpe(top))
        assertEquals("калибровка", Labels.setKind(calibration.kind))
        assertEquals("+0", Labels.plannedWeight(calibration))
        assertEquals("RPE 8,5", Labels.plannedRpe(calibration))
    }

    @Test
    fun setRowSlotsHaveStableWidths() {
        assertTrue(SetKindWidth.value >= 78f)
        assertTrue(SetRpeWidth.value >= 100f)
        assertEquals("цель RPE 7", Labels.rpeButton(null, 7.0, compact = true))
        assertEquals("цель RPE 8,5", Labels.rpeButton(null, 8.5, compact = true))
        assertEquals("RPE 7", Labels.rpeButton(7.0, 8.0, compact = true))
        assertTrue(SetRepsWidth.value >= 44f)
        assertEquals(52f, CompactWeightFieldWidth.value)
        assertEquals(28f, SetCheckWidth.value)
        assertEquals(28f, SetDeleteWidth.value)
    }
}
