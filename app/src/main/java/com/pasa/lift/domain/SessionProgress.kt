package com.pasa.lift.domain

object SessionProgress {
    fun isCompleted(
        diary: Diary,
        programId: String?,
        weekIndex: Int,
        sessionIndex: Int,
    ): Boolean {
        return diary.workouts.any { workout ->
            workout.completed &&
                workout.weekIndex == weekIndex &&
                workout.sessionIndex == sessionIndex &&
                sameProgram(workout.programId, programId)
        }
    }

    fun isWeekCompleted(
        program: TrainingProgram,
        diary: Diary,
        weekIndex: Int,
    ): Boolean {
        val week = program.block.weeks.getOrNull(weekIndex) ?: return false
        if (week.sessions.isEmpty()) return false
        return week.sessions.indices.all { sessionIndex ->
            isCompleted(diary, program.id, weekIndex, sessionIndex)
        }
    }

    fun previousCompleted(
        program: TrainingProgram,
        diary: Diary,
        weekIndex: Int,
        sessionIndex: Int,
    ): Boolean {
        val weeks = program.block.weeks
        if (weekIndex !in weeks.indices) return false
        if (sessionIndex !in weeks[weekIndex].sessions.indices) return false
        for (week in 0 until weekIndex) {
            weeks[week].sessions.indices.forEach { session ->
                if (!isCompleted(diary, program.id, week, session)) return false
            }
        }
        for (session in 0 until sessionIndex) {
            if (!isCompleted(diary, program.id, weekIndex, session)) return false
        }
        return true
    }

    fun canComplete(
        program: TrainingProgram?,
        diary: Diary,
        weekIndex: Int,
        sessionIndex: Int,
    ): DomainResult<Unit> {
        val current = program ?: return DomainResult.Err("Сначала соберите программу.")
        if (weekIndex != current.currentWeekIndex || sessionIndex != current.currentSessionIndex) {
            return DomainResult.Err("Сначала выполните текущий день программы.")
        }
        if (!previousCompleted(current, diary, weekIndex, sessionIndex)) {
            return DomainResult.Err(previousIncompleteMessage())
        }
        return DomainResult.Ok(Unit)
    }

    fun previousIncompleteMessage(): String =
        "Нельзя выполнить день, пока предыдущий день не считается выполненным."

    private fun sameProgram(workoutProgramId: String?, programId: String?): Boolean {
        if (programId == null) return workoutProgramId == null
        return workoutProgramId == null || workoutProgramId == programId
    }
}
