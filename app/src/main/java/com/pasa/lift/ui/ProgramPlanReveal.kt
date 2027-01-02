package com.pasa.lift.ui

object ProgramPlanReveal {
    fun weekOpen(stored: Boolean?, completed: Boolean): Boolean = stored ?: !completed

    fun dayOpen(stored: Boolean?, completed: Boolean): Boolean = stored ?: !completed
}
