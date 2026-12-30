package com.pasa.lift.domain

object SessionSetAdjuster {
    fun afterInput(
        exercise: Exercise,
        bodyWeightKg: Double?,
        planned: List<PlannedSet>,
        logged: List<LoggedSet>,
    ): List<LoggedSet> {
        val anchorIndex = logged.indexOfFirst { it.kind == SetKind.TOP || it.kind == SetKind.CALIBRATION }
            .takeIf { it >= 0 }
            ?: logged.indexOfFirst { it.kind != SetKind.WARMUP && it.rpe != null }
        if (anchorIndex < 0) return logged
        val anchor = logged[anchorIndex]
        val rpe = anchor.rpe ?: return logged
        val reps = anchor.reps ?: return logged
        val external = anchor.addedWeightKg ?: anchor.weightKg ?: return logged
        val system = PredictedDailyMax.systemWeightKg(exercise, external, bodyWeightKg) ?: return logged
        val observed = PredictedDailyMax.estimate(system, reps, rpe) ?: return logged
        val targetRpe = planned.getOrNull(anchorIndex)?.targetRpe ?: planned.firstOrNull { it.kind == SetKind.TOP }?.targetRpe ?: 8.0
        val following = logged.drop(anchorIndex + 1).toMutableList()
        if (following.isEmpty()) return logged

        val adjusted = if (anchor.kind == SetKind.TOP || exercise.currentMode == TrainingMode.STRENGTH) {
            adjustStrength(following, targetRpe, rpe, observed, exercise, bodyWeightKg)
        } else {
            adjustByFeel(following, targetRpe, rpe, exercise, bodyWeightKg)
        }
        return logged.take(anchorIndex + 1) + adjusted
    }

    private fun adjustStrength(
        following: List<LoggedSet>,
        targetRpe: Double,
        actualRpe: Double,
        predictedMaxKg: Double,
        exercise: Exercise,
        bodyWeightKg: Double?,
    ): List<LoggedSet> {
        val planned = following.map { set ->
            val external = set.addedWeightKg ?: set.weightKg
            val system = external?.let { PredictedDailyMax.systemWeightKg(exercise, it, bodyWeightKg) }
            PlannedSet(
                kind = set.kind,
                reps = set.reps,
                targetRpe = set.rpe ?: (targetRpe - 1.0).coerceAtLeast(6.5),
                weightKg = system,
            )
        }
        val adjusted = TopSetBackoff.adjustAfterTopSet(planned, targetRpe, actualRpe, predictedMaxKg)
        return adjusted.mapIndexed { index, set ->
            val original = following.getOrNull(index) ?: following.last()
            val system = set.weightKg
            val split = split(system, exercise, bodyWeightKg)
            original.copy(
                kind = set.kind,
                reps = set.reps ?: original.reps,
                weightKg = split.first,
                addedWeightKg = split.second,
            )
        }
    }

    private fun adjustByFeel(
        following: List<LoggedSet>,
        targetRpe: Double,
        actualRpe: Double,
        exercise: Exercise,
        bodyWeightKg: Double?,
    ): List<LoggedSet> {
        val delta = actualRpe - targetRpe
        val step = when {
            delta >= 1.0 -> -WeightMath.PROGRAM_STEP_KG
            delta <= -1.0 -> WeightMath.PROGRAM_STEP_KG
            else -> 0.0
        }
        if (step == 0.0) return following
        return following.map { set ->
            val current = set.addedWeightKg ?: set.weightKg ?: return@map set
            val next = WeightMath.roundDownProgram((current + step).coerceAtLeast(0.0))
            if (set.addedWeightKg != null) set.copy(addedWeightKg = next) else set.copy(weightKg = next)
        }
    }

    private fun split(
        systemWeight: Double?,
        exercise: Exercise,
        bodyWeightKg: Double?,
    ): Pair<Double?, Double?> {
        if (systemWeight == null) return null to null
        return when (exercise.accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: return systemWeight to 0.0
                body to WeightMath.roundDownProgram((systemWeight - body).coerceAtLeast(0.0))
            }
            WeightAccounting.BODYWEIGHT_ONLY -> (bodyWeightKg ?: systemWeight) to 0.0
            else -> systemWeight to null
        }
    }
}
