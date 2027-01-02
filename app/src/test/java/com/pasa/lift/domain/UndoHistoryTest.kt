package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UndoHistoryTest {
    private fun snapshot(weight: Double) = AppSnapshot(
        catalog = emptyList(),
        profile = UserProfile(bodyWeightKg = weight),
        diary = Diary(),
    )

    @Test
    fun keepsOnlyFiveLastSnapshots() {
        val history = UndoHistory()
        repeat(6) { index ->
            history.push(snapshot(80.0 + index))
        }
        assertEquals(5, history.size)
        assertEquals(85.0, history.pop()?.profile?.bodyWeightKg)
    }

    @Test
    fun draftEditsOfSameSessionCountAsOneAction() {
        val history = UndoHistory()
        history.pushDraft(snapshot(80.0), "p:0:0")
        history.pushDraft(snapshot(81.0), "p:0:0")
        assertEquals(1, history.size)
        assertEquals(80.0, history.pop()?.profile?.bodyWeightKg)
        assertFalse(history.canUndo)
    }

    @Test
    fun emptyHistoryCannotUndo() {
        val history = UndoHistory()
        assertFalse(history.canUndo)
        assertNull(history.pop())
        history.push(snapshot(80.0))
        assertTrue(history.canUndo)
    }
}
