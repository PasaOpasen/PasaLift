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
    fun forMode(
        mode: TrainingMode,
        workingWeightKg: Double?,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): List<PlannedSet> {
        val minSets = ProgramRules.warmupMinSets(mode)
        val work = workingWeightKg ?: defaultWorking(accounting, bodyWeightKg)
        return buildWarmup(minSets, work, accounting, bodyWeightKg, includeEmptyBar = mode == TrainingMode.STRENGTH)
    }

    fun forStrength(
        workingWeightKg: Double,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): List<PlannedSet> {
        return forMode(TrainingMode.STRENGTH, workingWeightKg, accounting, bodyWeightKg)
    }

    fun shortWarmup(
        workingWeightKg: Double?,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
        mode: TrainingMode = TrainingMode.VOLUME,
    ): List<PlannedSet> {
        return forMode(mode, workingWeightKg, accounting, bodyWeightKg)
    }

    private fun defaultWorking(accounting: WeightAccounting, bodyWeightKg: Double?): Double {
        return when (accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD, WeightAccounting.BODYWEIGHT_ONLY -> bodyWeightKg ?: 40.0
            else -> 40.0
        }
    }

    private fun buildWarmup(
        minSets: Int,
        workingWeightKg: Double,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
        includeEmptyBar: Boolean,
    ): List<PlannedSet> {
        val repsScheme = listOf(8, 6, 4, 2, 1, 1)
        val weights = warmupWeights(minSets, workingWeightKg, accounting, includeEmptyBar)
        return weights.mapIndexed { index, system ->
            val load = prescribedLoad(system, accounting, bodyWeightKg)
            PlannedSet(
                kind = SetKind.WARMUP,
                reps = repsScheme.getOrElse(index) { 1 },
                weightKg = load.first,
                addedWeightKg = load.second,
            )
        }
    }

    private fun warmupWeights(
        minSets: Int,
        workingWeightKg: Double,
        accounting: WeightAccounting,
        includeEmptyBar: Boolean,
    ): List<Double> {
        val work = workingWeightKg.coerceAtLeast(WeightMath.PROGRAM_STEP_KG)
        val start = when {
            includeEmptyBar && accounting == WeightAccounting.EXTERNAL -> WeightMath.EMPTY_BAR_KG.coerceAtMost(work)
            accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD || accounting == WeightAccounting.BODYWEIGHT_ONLY -> 0.0
            else -> WeightMath.roundDownProgram(work * 0.4).coerceAtLeast(WeightMath.PROGRAM_STEP_KG)
        }
        val last = WeightMath.roundDownProgram((work - WeightMath.PROGRAM_STEP_KG).coerceAtLeast(start))
        if (minSets <= 1) return listOf(start)
        val span = (last - start).coerceAtLeast(0.0)
        return (0 until minSets).map { index ->
            val raw = if (span < WeightMath.PROGRAM_STEP_KG) {
                start
            } else {
                start + span * index / (minSets - 1)
            }
            val rounded = if (accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD || accounting == WeightAccounting.BODYWEIGHT_ONLY) {
                WeightMath.roundDownProgram(raw).coerceAtLeast(0.0)
            } else {
                WeightMath.roundDownProgram(raw).coerceAtLeast(WeightMath.PROGRAM_STEP_KG)
            }
            rounded.coerceAtMost(last.coerceAtLeast(start))
        }.let { values ->
            if (includeEmptyBar && accounting == WeightAccounting.EXTERNAL) {
                listOf(WeightMath.EMPTY_BAR_KG.coerceAtMost(work)) + values.drop(1)
            } else {
                values
            }
        }
    }

    private fun prescribedLoad(
        systemKg: Double,
        accounting: WeightAccounting,
        bodyWeightKg: Double?,
    ): Pair<Double?, Double?> {
        val rounded = if (systemKg <= 0.0) 0.0 else WeightMath.roundDownProgram(systemKg)
        return when (accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: 0.0
                val added = WeightMath.roundDownProgram((rounded - body).coerceAtLeast(0.0)).let {
                    if (rounded <= body) 0.0 else it
                }
                body to added
            }
            WeightAccounting.BODYWEIGHT_ONLY -> (bodyWeightKg ?: rounded) to 0.0
            else -> rounded to null
        }
    }
}

object TopSetBackoff {
    fun backoffWeightKg(topWeightKg: Double, predictedMaxKg: Double?, reps: Int, topRpe: Double): Double {
        val byPercent = WeightMath.roundDownProgram(topWeightKg * 0.93)
        val byRpe = predictedMaxKg?.let {
            PredictedDailyMax.workingWeightKg(it, reps, (topRpe - 1.0).coerceAtLeast(6.5))
        }
        val candidate = listOfNotNull(byRpe, byPercent).minOrNull() ?: byPercent
        return candidate.coerceAtMost(topWeightKg - WeightMath.PROGRAM_STEP_KG).coerceAtLeast(WeightMath.PROGRAM_STEP_KG)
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
        lightSecond: Boolean = false,
        lightFirst: Boolean = false,
        intensityBias: IntensityBias? = null,
        deadliftWaveHeavy: Boolean? = null,
    ): List<PlannedSet> {
        val deload = weekInBlock == 4
        val lighterSecond = secondExposure || lightSecond || lightFirst
        val topReps = ProgramReps.clamp(
            exercise,
            when {
                deadliftWaveHeavy == true -> 3
                deadliftWaveHeavy == false -> 6
                priority -> 4
                else -> 5
            },
        )
        val topRpe = when {
            deload -> 7.0
            lighterSecond -> 7.0
            intensityBias == IntensityBias.LIGHT -> 7.0
            intensityBias == IntensityBias.HEAVY -> 8.0
            intensityBias == IntensityBias.MEDIUM -> 7.5
            deadliftWaveHeavy == true -> 8.0
            deadliftWaveHeavy == false -> 7.5
            priority -> 8.0
            else -> 7.5
        }
        if (calibration || predictedMaxKg == null) {
            val warmup = WarmupPlanner.forStrength(
                workingWeightKg = bodyWeightKg ?: 40.0,
                accounting = exercise.accounting,
                bodyWeightKg = bodyWeightKg,
            )
            val calibrationWindow = ProgramReps.window(exercise, 6, 8)
            val calibrationSet = PlannedSet(
                kind = SetKind.CALIBRATION,
                reps = ProgramReps.clamp(exercise, 7),
                repsMin = calibrationWindow.first,
                repsMax = calibrationWindow.second,
                targetRpe = 8.0,
            )
            val followCount = if (deload) 1 else 2
            val following = List(followCount) {
                PlannedSet(
                    kind = SetKind.BACKOFF,
                    reps = ProgramReps.clamp(exercise, 7),
                    repsMin = calibrationWindow.first,
                    repsMax = calibrationWindow.second,
                    targetRpe = 7.0,
                )
            }
            return warmup + calibrationSet + following
        }

        val topWeight = PredictedDailyMax.workingWeightKg(predictedMaxKg, topReps, topRpe)
            ?: return emptyList()
        val warmup = WarmupPlanner.forStrength(topWeight, exercise.accounting, bodyWeightKg)
        val strengthWindow = ProgramReps.window(exercise, exercise.programRepsMin, exercise.programRepsMax)
        val top = plannedLoadSet(
            SetKind.TOP,
            topReps,
            topRpe,
            topWeight,
            exercise,
            bodyWeightKg,
            repsMin = strengthWindow.first,
            repsMax = strengthWindow.second,
        )
        val backoffCount = when {
            deload -> 1
            lighterSecond || intensityBias == IntensityBias.LIGHT -> 2
            deadliftWaveHeavy == false -> 3
            priority && !lighterSecond -> 3
            else -> 2
        }
        val backoffWeight = TopSetBackoff.backoffWeightKg(topWeight, predictedMaxKg, topReps, topRpe)
        val backoffRpe = (topRpe - 1.0).coerceAtLeast(6.5)
        val backoff = List(backoffCount) {
            plannedLoadSet(
                SetKind.BACKOFF,
                topReps,
                backoffRpe,
                backoffWeight,
                exercise,
                bodyWeightKg,
                repsMin = strengthWindow.first,
                repsMax = strengthWindow.second,
            )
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
        val window = ProgramReps.window(exercise, 5, 8)
        val reps = ProgramReps.clamp(exercise, 6)
        val rpe = if (deload) 7.0 else 7.5
        val warmup = WarmupPlanner.forMode(TrainingMode.VARIATION, workingWeightKg, exercise.accounting, bodyWeightKg)
        val working = List(sets) {
            plannedLoadSet(
                SetKind.WORKING,
                reps,
                rpe,
                workingWeightKg,
                exercise,
                bodyWeightKg,
                repsMin = window.first,
                repsMax = window.second,
            )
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
        val warmup = WarmupPlanner.forMode(TrainingMode.VOLUME, workingWeightKg, exercise.accounting, bodyWeightKg)
        val window = ProgramReps.window(exercise, 6, 10)
        val working = List(sets) {
            plannedLoadSet(
                kind = SetKind.WORKING,
                reps = ProgramReps.clamp(exercise, 8),
                rpe = if (deload) 7.0 else 8.0,
                systemWeight = workingWeightKg,
                exercise = exercise,
                bodyWeightKg = bodyWeightKg,
                repsMin = window.first,
                repsMax = window.second,
            )
        }
        return warmup + working
    }

    fun coreSets(weekInBlock: Int, exercise: Exercise, bodyWeightKg: Double?): List<PlannedSet> {
        val sets = if (weekInBlock == 4) 2 else 3
        val warmup = WarmupPlanner.forMode(TrainingMode.CORE_SKILL, null, exercise.accounting, bodyWeightKg)
        val working = List(sets) {
            val window = ProgramReps.window(exercise, 8, 12)
            PlannedSet(
                kind = SetKind.WORKING,
                reps = ProgramReps.clamp(exercise, 10),
                repsMin = window.first,
                repsMax = window.second,
            )
        }
        return warmup + working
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
        val rounded = WeightMath.roundDownProgram(systemWeight)
        return when (accounting) {
            WeightAccounting.BODYWEIGHT_PLUS_LOAD -> {
                val body = bodyWeightKg ?: return rounded to 0.0
                body to WeightMath.roundDownProgram((rounded - body).coerceAtLeast(0.0))
            }
            WeightAccounting.BODYWEIGHT_ONLY -> (bodyWeightKg ?: rounded) to 0.0
            else -> rounded to null
        }
    }
}
