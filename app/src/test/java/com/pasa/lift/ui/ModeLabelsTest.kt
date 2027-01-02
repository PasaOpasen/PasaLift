package com.pasa.lift.ui

import com.pasa.lift.domain.TrainingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ModeLabelsTest {
    @Test
    fun modeChoicesIncludeShortDescriptions() {
        assertEquals("сила (верхний подход и расчёт максимума)", Labels.modeChoice(TrainingMode.STRENGTH))
        assertEquals("вариация (соседнее движение, 4–8 повторов)", Labels.modeChoice(TrainingMode.VARIATION))
        assertEquals("объём (6–12 повторов, рост по запасу)", Labels.modeChoice(TrainingMode.VOLUME))
        assertEquals("другое (повторы или время с запасом)", Labels.modeChoice(TrainingMode.CORE_SKILL))
    }
}
