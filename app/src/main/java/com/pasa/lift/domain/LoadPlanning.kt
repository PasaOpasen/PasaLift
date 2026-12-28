package com.pasa.lift.domain

object RestPlanner {
    fun forWarmup(heavy: Boolean): RestPrescription {
        val min = 90
        val max = 120
        return RestPrescription(min, max, if (heavy) max else min)
    }

    fun forExercise(mode: TrainingMode, role: ExerciseRole, heavyWeight: Boolean): RestPrescription {
        val (min, max) = when {
            mode == TrainingMode.STRENGTH || role == ExerciseRole.HEAVY || role == ExerciseRole.PRIORITY -> 300 to 300
            mode == TrainingMode.VARIATION -> 180 to 240
            mode == TrainingMode.VOLUME -> 120 to 180
            else -> 60 to 120
        }
        return RestPrescription(min, max, if (heavyWeight) max else min)
    }
}

object WarmupPlanner {
    fun forStrength(
        workingWeightKg: Double,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): List<PlannedSet> {
        if (workingWeightKg <= 0.0) return emptyList()
        val light = workingWeightKg < 60.0
        if (light) {
            val warmup = prescribedLoad(workingWeightKg * 0.5, accounting, bodyWeightKg)
            return listOf(
                PlannedSet(
                    kind = SetKind.WARMUP,
                    reps = 8,
                    repsMin = 8,
                    repsMax = 10,
                    weightKg = warmup.first,
                    addedWeightKg = warmup.second,
                ),
            )
        }

        val scheme = listOf(8, 6, 4, 2, 1)
        val start = if (accounting == WeightAccounting.EXTERNAL && workingWeightKg >= 80.0) {
            20.0.coerceAtMost(workingWeightKg * 0.5)
        } else {
            workingWeightKg * 0.5
        }
        val sets = mutableListOf<PlannedSet>()
        var current = WeightMath.roundNearest(start).coerceAtLeast(WeightMath.STEP_KG)
        scheme.forEachIndexed { index, reps ->
            if (current >= workingWeightKg - WeightMath.STEP_KG) return@forEachIndexed
            val load = prescribedLoad(current, accounting, bodyWeightKg)
            sets += PlannedSet(
                kind = SetKind.WARMUP,
                reps = reps,
                weightKg = load.first,
                addedWeightKg = load.second,
            )
            val remaining = workingWeightKg - current
            val step = when {
                remaining > 40.0 -> 20.0
                remaining > 20.0 -> 15.0
                else -> 10.0
            }
            current = WeightMath.roundNearest(current + step)
            if (index == scheme.lastIndex) return@forEachIndexed
        }
        return sets.ifEmpty {
            val load = prescribedLoad(workingWeightKg * 0.5, accounting, bodyWeightKg)
            listOf(
                PlannedSet(
                    kind = SetKind.WARMUP,
                    reps = 8,
                    weightKg = load.first,
                    addedWeightKg = load.second,
                ),
            )
        }
    }

    fun shortWarmup(
        workingWeightKg: Double?,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): List<PlannedSet> {
        if (workingWeightKg == null || workingWeightKg < 40.0) return emptyList()
        val load = prescribedLoad(workingWeightKg * 0.5, accounting, bodyWeightKg)
        return listOf(
            PlannedSet(
                kind = SetKind.WARMUP,
                reps = 6,
                weightKg = load.first,
                addedWeightKg = load.second,
            ),
        )
    }

    private fun prescribedLoad(
        systemKg: Double,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): Pair<Double?, Double?> {
        val rounded = WeightMath.roundNearest(systemKg).coerceAtLeast(0.0)
        return when (accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: 0.0
                val added = WeightMath.roundDown((rounded - body).coerceAtLeast(0.0))
                body to added
            }
            WeightAccounting.BODYWEIGHT_ONLY -> (bodyWeightKg ?: rounded) to 0.0
            else -> rounded to null
        }
    }
}

object TopSetBackoff {
    fun backoffWeightKg(topWeightKg: Double, predictedMaxKg: Double?, reps: Int, topRpe: Double): Double {
        val byPercent = WeightMath.roundDown(topWeightKg * 0.93)
        val byRpe = predictedMaxKg?.let {
            PredictedDailyMax.workingWeightKg(it, reps, (topRpe - 1.0).coerceAtLeast(6.5))
        }
        val candidate = listOfNotNull(byRpe, byPercent).minOrNull() ?: byPercent
        return candidate.coerceAtMost(topWeightKg - WeightMath.STEP_KG).coerceAtLeast(WeightMath.STEP_KG)
    }

    fun adjustAfterTopSet(
        plannedBackoff: List<PlannedSet>,
        targetRpe: Double,
        actualRpe: Double,
        predictedMaxKg: Double,
    ): List<PlannedSet> {
        val delta = actualRpe - targetRpe
        return when {
            delta >= 1.0 -> plannedBackoff.dropLast(1)
            delta <= -1.0 -> plannedBackoff.map { set ->
                val reps = set.reps ?: return@map set
                val rpe = ((set.targetRpe ?: (targetRpe - 1.0)) + 0.5).coerceAtMost(8.5)
                val weight = PredictedDailyMax.workingWeightKg(predictedMaxKg, reps, rpe) ?: set.weightKg
                set.copy(targetRpe = rpe.coerceAtMost(targetRpe), weightKg = weight)
            }
            else -> plannedBackoff.map { set ->
                val reps = set.reps ?: return@map set
                val rpe = set.targetRpe ?: (targetRpe - 1.0)
                set.copy(weightKg = PredictedDailyMax.workingWeightKg(predictedMaxKg, reps, rpe) ?: set.weightKg)
            }
        }
    }
}

object SetPlanner {
    fun strengthSets(
        exercise: Exercise,
        predictedMaxKg: Double?,
        bodyWeightKg: Double?,
        weekInBlock: Int,
        priority: Boolean,
        secondExposure: Boolean,
        calibration: Boolean,
    ): List<PlannedSet> {
        val deload = weekInBlock == 4
        val topReps = if (priority) 4 else 5
        val topRpe = when {
            deload -> 7.0
            secondExposure -> 7.0
            priority -> 8.0
            else -> 7.5
        }
        if (calibration || predictedMaxKg == null) {
            val warmup = WarmupPlanner.forStrength(
                workingWeightKg = bodyWeightKg ?: 40.0,
                accounting = exercise.accounting,
                bodyWeightKg = bodyWeightKg,
            )
            return warmup + PlannedSet(
                kind = SetKind.CALIBRATION,
                reps = 7,
                repsMin = 6,
                repsMax = 8,
                targetRpe = 8.0,
            )
        }

        val topWeight = PredictedDailyMax.workingWeightKg(predictedMaxKg, topReps, topRpe)
            ?: return emptyList()
        val systemWeight = topWeight
        val warmup = WarmupPlanner.forStrength(systemWeight, exercise.accounting, bodyWeightKg)
        val top = plannedLoadSet(SetKind.TOP, topReps, topRpe, topWeight, exercise, bodyWeightKg)
        val backoffCount = when {
            deload -> 1
            priority && !secondExposure -> 3
            else -> 2
        }
        val backoffWeight = TopSetBackoff.backoffWeightKg(topWeight, predictedMaxKg, topReps, topRpe)
        val backoffRpe = (topRpe - 1.0).coerceAtLeast(6.5)
        val backoff = List(backoffCount) {
            plannedLoadSet(SetKind.BACKOFF, topReps, backoffRpe, backoffWeight, exercise, bodyWeightKg)
        }
        return warmup + top + backoff
    }

    fun variationSets(
        exercise: Exercise,
        workingWeightKg: Double?,
        bodyWeightKg: Double?,
        weekInBlock: Int,
        heavyVariation: Boolean,
    ): List<PlannedSet> {
        val deload = weekInBlock == 4
        val sets = if (deload) 2 else if (heavyVariation) 4 else 3
        val reps = 6
        val rpe = if (deload) 7.0 else 7.5
        val warmup = WarmupPlanner.shortWarmup(workingWeightKg, exercise.accounting, bodyWeightKg)
        val working = List(sets) {
            plannedLoadSet(SetKind.WORKING, reps, rpe, workingWeightKg, exercise, bodyWeightKg, repsMin = 5, repsMax = 8)
        }
        return warmup + working
    }

    fun volumeSets(
        exercise: Exercise,
        workingWeightKg: Double?,
        bodyWeightKg: Double?,
        weekInBlock: Int,
    ): List<PlannedSet> {
        val deload = weekInBlock == 4
        val sets = if (deload) 2 else 3
        val warmup = WarmupPlanner.shortWarmup(workingWeightKg, exercise.accounting, bodyWeightKg)
        val working = List(sets) {
            plannedLoadSet(
                kind = SetKind.WORKING,
                reps = 8,
                rpe = if (deload) 7.0 else 8.0,
                systemWeight = workingWeightKg,
                exercise = exercise,
                bodyWeightKg = bodyWeightKg,
                repsMin = 6,
                repsMax = 10,
            )
        }
        return warmup + working
    }

    fun coreSets(weekInBlock: Int): List<PlannedSet> {
        val sets = if (weekInBlock == 4) 2 else 3
        return List(sets) {
            PlannedSet(kind = SetKind.WORKING, reps = 10, repsMin = 8, repsMax = 12)
        }
    }

    private fun plannedLoadSet(
        kind: SetKind,
        reps: Int,
        rpe: Double,
        systemWeight: Double?,
        exercise: Exercise,
        bodyWeightKg: Double?,
        repsMin: Int? = null,
        repsMax: Int? = null,
    ): PlannedSet {
        val load = splitLoad(systemWeight, exercise.accounting, bodyWeightKg)
        return PlannedSet(
            kind = kind,
            reps = reps,
            repsMin = repsMin,
            repsMax = repsMax,
            targetRpe = rpe,
            weightKg = load.first,
            addedWeightKg = load.second,
        )
    }

    private fun splitLoad(
        systemWeight: Double?,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): Pair<Double?, Double?> {
        if (systemWeight == null) return null to null
        return when (accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: return systemWeight to 0.0
                body to WeightMath.roundDown((systemWeight - body).coerceAtLeast(0.0))
            }
            WeightAccounting.BODYWEIGHT_ONLY -> (bodyWeightKg ?: systemWeight) to 0.0
            else -> systemWeight to null
        }
    }
}
