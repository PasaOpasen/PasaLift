package com.pasa.lift.domain

object ProgramRebuild {
    fun lastCompletedWeekIndex(program: TrainingProgram, diary: Diary): Int {
        return program.block.weeks.indices.lastOrNull { weekIndex ->
            program.block.weeks[weekIndex].sessions.indices.any { sessionIndex ->
                SessionProgress.isCompleted(diary, program.id, weekIndex, sessionIndex, program.block.blockIndex)
            }
        } ?: -1
    }

    fun completedSessionCount(program: TrainingProgram, diary: Diary, weekIndex: Int): Int {
        val week = program.block.weeks.getOrNull(weekIndex) ?: return 0
        return week.sessions.indices.count { sessionIndex ->
            SessionProgress.isCompleted(diary, program.id, weekIndex, sessionIndex, program.block.blockIndex)
        }
    }

    fun mergeKeepingCompleted(
        current: TrainingProgram,
        assembled: ProgramBlock,
        diary: Diary,
        weekdays: List<Int>,
    ): DomainResult<ProgramBlock> {
        val lastCompletedWeek = lastCompletedWeekIndex(current, diary)
        if (assembled.weeks.size <= lastCompletedWeek) {
            return DomainResult.Err("Нельзя сделать программу короче уже выполненных недель.")
        }
        val weeks = assembled.weeks.mapIndexed { weekIndex, freshWeek ->
            val oldWeek = current.block.weeks.getOrNull(weekIndex) ?: return@mapIndexed freshWeek
            val completedCount = completedSessionCount(current, diary, weekIndex)
            if (completedCount > freshWeek.sessions.size) {
                return DomainResult.Err("Нельзя уменьшить число дней: в неделе уже выполнено больше тренировок.")
            }
            if (completedCount == 0) {
                return@mapIndexed freshWeek
            }
            val sessions = freshWeek.sessions.mapIndexed { sessionIndex, freshSession ->
                val oldSession = oldWeek.sessions.getOrNull(sessionIndex)
                if (oldSession != null && SessionProgress.isCompleted(diary, current.id, weekIndex, sessionIndex, current.block.blockIndex)) {
                    oldSession.copy(index = sessionIndex)
                } else {
                    freshSession.copy(
                        index = sessionIndex,
                        weekday = weekdays.getOrElse(sessionIndex) { freshSession.weekday },
                    )
                }
            }
            freshWeek.copy(sessions = sessions)
        }
        return DomainResult.Ok(ProgramBlock(assembled.blockIndex, weeks, assembled.weekCount))
    }

    fun keepCompletedAndEdited(
        current: TrainingWeek,
        rebuilt: TrainingWeek,
        diary: Diary,
        programId: String,
        weekIndex: Int,
        blockIndex: Int = 1,
    ): TrainingWeek {
        val sessions = rebuilt.sessions.mapIndexed { sessionIndex, freshSession ->
            val oldSession = current.sessions.getOrNull(sessionIndex) ?: return@mapIndexed freshSession
            when {
                SessionProgress.isCompleted(diary, programId, weekIndex, sessionIndex, blockIndex) ->
                    oldSession.copy(index = sessionIndex)
                oldSession.manuallyEdited ->
                    oldSession.copy(index = sessionIndex)
                else -> freshSession
            }
        }
        return rebuilt.copy(sessions = sessions, messages = (rebuilt.messages + current.messages).distinct())
    }
}
