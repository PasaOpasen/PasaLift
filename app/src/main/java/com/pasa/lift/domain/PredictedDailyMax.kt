package com.pasa.lift.domain

object PredictedDailyMax {
    fun estimate(weightKg: Double, reps: Int, rpe: Double): Double? {
        if (rpe < 6.0 || rpe > 10.0) return null
        val fraction = RpeTable.fraction(reps, rpe) ?: return null
        if (weightKg <= 0.0) return null
        return WeightMath.roundDown(weightKg / fraction)
    }

    fun estimateFromLogged(
        exercise: Exercise,
        bodyWeightKg: Double?,
        set: LoggedSet,
    ): Double? {
        val rpe = set.rpe ?: return null
        val reps = set.reps ?: return null
        val external = set.addedWeightKg ?: set.weightKg ?: return null
        val system = systemWeightKg(exercise, external, bodyWeightKg) ?: return null
        return estimate(system, reps, rpe)
    }

    fun estimateFromRecord(weightKg: Double, reps: Int, rpe: Double = RpeScale.DEFAULT): Double? {
        val roundedWeight = WeightMath.roundDown(weightKg)
        return estimate(roundedWeight, reps, rpe)
    }

    fun repsForWeight(predictedMaxKg: Double, weightKg: Double, targetRpe: Double): Int? {
        if (predictedMaxKg <= 0.0 || weightKg <= 0.0) return null
        return RpeTable.nearestReps(targetRpe, weightKg / predictedMaxKg)
    }

    fun workingWeightKg(predictedMaxKg: Double, reps: Int, targetRpe: Double): Double? {
        if (!RpeTable.usableForWorkingWeight(reps, targetRpe)) return null
        val fraction = RpeTable.fraction(reps, targetRpe) ?: return null
        val exact = predictedMaxKg * fraction
        val roundedDown = WeightMath.roundDownProgram(exact)
        val nearest = WeightMath.roundNearestProgram(exact)
        val chosen = if (isTooLight(predictedMaxKg, reps, targetRpe, roundedDown)) {
            nearest
        } else {
            roundedDown
        }
        return chosen.coerceAtLeast(WeightMath.PROGRAM_STEP_KG)
    }

    fun applySessionUpdate(
        currentMaxKg: Double?,
        observedMaxKg: Double,
        pattern: MovementPattern,
    ): Double {
        if (currentMaxKg == null) return observedMaxKg
        if (observedMaxKg < currentMaxKg) return observedMaxKg
        val cap = riseCapKg(pattern)
        val rise = observedMaxKg - currentMaxKg
        return if (rise <= cap) observedMaxKg else currentMaxKg + cap
    }

    fun riseCapKg(pattern: MovementPattern): Double {
        return when (pattern) {
            MovementPattern.PRESS -> 2.5
            MovementPattern.SQUAT,
            MovementPattern.FLOOR_PULL,
            MovementPattern.HINGE,
            MovementPattern.VERTICAL_PULL,
            MovementPattern.HORIZONTAL_PULL,
            -> 5.0
            MovementPattern.CORE,
            MovementPattern.OTHER,
            -> 2.5
        }
    }

    fun systemWeightKg(
        exercise: Exercise,
        externalOrAddedKg: Double,
        bodyWeightKg: Double?,
    ): Double? {
        return when (exercise.accounting) {
            WeightAccounting.EXTERNAL,
            WeightAccounting.SIMPLE,
            -> externalOrAddedKg
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: return null
                body + externalOrAddedKg
            }
            WeightAccounting.BODYWEIGHT_ONLY -> bodyWeightKg
            WeightAccounting.TIME -> null
        }
    }

    private fun isTooLight(
        predictedMaxKg: Double,
        reps: Int,
        targetRpe: Double,
        roundedDownKg: Double,
    ): Boolean {
        if (predictedMaxKg <= 0.0) return false
        val actualFraction = roundedDownKg / predictedMaxKg
        val implied = RpeTable.nearestRpe(reps, actualFraction) ?: return false
        return targetRpe - implied >= 0.5 - 1e-9
    }
}
