package com.pasa.lift.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogRevealTest {
    @Test
    fun keepsListStillWhenCardFits() {
        assertEquals(
            0,
            CatalogReveal.scrollDeltaPx(
                itemOffset = 80,
                itemSize = 240,
                viewportStart = 0,
                viewportEnd = 800,
            ),
        )
    }

    @Test
    fun scrollsJustEnoughWhenBottomIsCut() {
        assertEquals(
            40,
            CatalogReveal.scrollDeltaPx(
                itemOffset = 600,
                itemSize = 240,
                viewportStart = 0,
                viewportEnd = 800,
            ),
        )
    }

    @Test
    fun keepsHeaderVisibleWhenCardIsTallerThanScreen() {
        assertEquals(
            120,
            CatalogReveal.scrollDeltaPx(
                itemOffset = 120,
                itemSize = 900,
                viewportStart = 0,
                viewportEnd = 800,
            ),
        )
    }

    @Test
    fun scrollsUpWhenTopIsCut() {
        assertEquals(
            -30,
            CatalogReveal.scrollDeltaPx(
                itemOffset = -30,
                itemSize = 200,
                viewportStart = 0,
                viewportEnd = 800,
            ),
        )
    }
}
