package com.pasa.lift.domain

object SessionSetAdjuster {
    fun afterInput(
        exercise: Exercise,
        bodyWeightKg: Double?,
        planned: List<PlannedSet>,
        logged: List<LoggedSet>,
    ): List<LoggedSet> {
        if (logged.isEmpty()) return logged
        val result = logged.toMutableList()
        var index = 0
        while (index < result.lastIndex) {
            val current = result[index]
            if (current.kind == SetKind.WARMUP || current.rpe == null || current.reps == null) {
                index++
                continue
            }
            val observed = observedMax(exercise, bodyWeightKg, current)
            val following = result.drop(index + 1)
            val adjusted = adjustFollowing(
                exercise = exercise,
                bodyWeightKg = bodyWeightKg,
                planned = planned,
                sourceIndex = index,
                source = current,
                following = following,
                predictedMaxKg = observed,
            )
            for (offset in adjusted.indices) {
                result[index + 1 + offset] = adjusted[offset]
            }
            if (adjusted.size < following.size) {
                while (result.size > index + 1 + adjusted.size) {
                    result.removeAt(result.lastIndex)
                }
            }
            index++
        }
        return result
    }

    private fun adjustFollowing(
        exercise: Exercise,
        bodyWeightKg: Double?,
        planned: List<PlannedSet>,
        sourceIndex: Int,
        source: LoggedSet,
        following: List<LoggedSet>,
        predictedMaxKg: Double?,
    ): List<LoggedSet> {
        if (following.isEmpty()) return following
        val sourcePlan = planned.getOrNull(sourceIndex)
        val targetRpe = sourcePlan?.targetRpe ?: source.rpe ?: 8.0
        val actualRpe = source.rpe ?: return following
        val working = following.mapIndexed { offset, set ->
            val plan = planned.getOrNull(sourceIndex + 1 + offset)
            if (set.completed || set.kind == SetKind.WARMUP) {
                set
            } else {
                prescribeNext(
                    exercise = exercise,
                    bodyWeightKg = bodyWeightKg,
                    source = source,
                    next = set,
                    plan = plan,
                    predictedMaxKg = predictedMaxKg,
                    fallbackRpe = (targetRpe - 1.0).coerceAtLeast(6.5),
                )
            }
        }
        if ((source.kind == SetKind.TOP || source.kind == SetKind.CALIBRATION) && actualRpe - targetRpe >= 1.0) {
            val lastBackoff = working.indexOfLast { it.kind == SetKind.BACKOFF && !it.completed }
            if (lastBackoff >= 0) {
                return working.filterIndexed { index, _ -> index != lastBackoff }
            }
        }
        if ((source.kind == SetKind.TOP || source.kind == SetKind.CALIBRATION) && targetRpe - actualRpe >= 1.0 && predictedMaxKg != null) {
            return working.mapIndexed { offset, set ->
                if (set.completed || set.kind != SetKind.BACKOFF) {
                    set
                } else {
                    prescribeNext(
                        exercise = exercise,
                        bodyWeightKg = bodyWeightKg,
                        source = source,
                        next = following[offset],
                        plan = planned.getOrNull(sourceIndex + 1 + offset),
                        predictedMaxKg = predictedMaxKg,
                        fallbackRpe = ((set.rpe ?: (targetRpe - 1.0)) + 0.5).coerceAtMost(8.5),
                    )
                }
            }
        }
        return working
    }

    private fun prescribeNext(
        exercise: Exercise,
        bodyWeightKg: Double?,
        source: LoggedSet,
        next: LoggedSet,
        plan: PlannedSet?,
        predictedMaxKg: Double?,
        fallbackRpe: Double,
    ): LoggedSet {
        val targetRpe = plan?.targetRpe ?: fallbackRpe
        val plannedReps = ProgramReps.clamp(exercise, plan?.reps ?: next.reps ?: source.reps ?: 5)
        val tableReps = plannedReps.coerceAtMost(10)
        val nextWeight = if (predictedMaxKg != null && RpeTable.usableForWorkingWeight(tableReps, targetRpe)) {
            PredictedDailyMax.workingWeightKg(predictedMaxKg, tableReps, targetRpe)
        } else {
            null
        }
        if (exercise.accounting == WeightAccounting.BODYWEIGHT_ONLY || nextWeight == null || predictedMaxKg == null) {
            return adjustRepsOnly(source, next, plannedReps, targetRpe, predictedMaxKg, exercise, bodyWeightKg)
        }
        val split = split(nextWeight, exercise, bodyWeightKg)
        val currentExternal = next.addedWeightKg ?: next.weightKg
        val nextExternal = split.second ?: split.first
        val weightMoved = currentExternal == null || nextExternal == null ||
            kotlin.math.abs(currentExternal - nextExternal) >= WeightMath.PROGRAM_STEP_KG - 1e-6
        val reps = if (weightMoved) {
            plannedReps
        } else {
            PredictedDailyMax.repsForWeight(predictedMaxKg, nextWeight, targetRpe) ?: plannedReps
        }
        return next.copy(
            reps = ProgramReps.clamp(exercise, reps),
            weightKg = split.first,
            addedWeightKg = split.second,
        )
    }

    private fun adjustRepsOnly(
        source: LoggedSet,
        next: LoggedSet,
        plannedReps: Int,
        targetRpe: Double,
        predictedMaxKg: Double?,
        exercise: Exercise,
        bodyWeightKg: Double?,
    ): LoggedSet {
        val lockedWeight = next.addedWeightKg ?: next.weightKg
            ?: source.addedWeightKg ?: source.weightKg
        val system = lockedWeight?.let { PredictedDailyMax.systemWeightKg(exercise, it, bodyWeightKg) }
        val tableReps = if (predictedMaxKg != null && system != null) {
            PredictedDailyMax.repsForWeight(predictedMaxKg, system, targetRpe)
        } else {
            null
        }
        val actualRpe = source.rpe ?: targetRpe
        val shifted = ProgramReps.clamp(
            exercise,
            plannedReps + kotlin.math.round((targetRpe - actualRpe) * 2.0).toInt(),
        )
        val reps = tableReps ?: shifted
        val feelWeight = feelAdjustedWeight(source, next, targetRpe)
        return next.copy(
            reps = ProgramReps.clamp(exercise, reps),
            weightKg = feelWeight.first ?: next.weightKg,
            addedWeightKg = feelWeight.second ?: next.addedWeightKg,
        )
    }

    private fun feelAdjustedWeight(
        source: LoggedSet,
        next: LoggedSet,
        targetRpe: Double,
    ): Pair<Double?, Double?> {
        val actual = source.rpe ?: return next.weightKg to next.addedWeightKg
        val delta = actual - targetRpe
        val step = when {
            delta >= 1.0 -> -WeightMath.PROGRAM_STEP_KG
            delta <= -1.0 -> WeightMath.PROGRAM_STEP_KG
            else -> 0.0
        }
        if (step == 0.0) return next.weightKg to next.addedWeightKg
        val current = next.addedWeightKg ?: next.weightKg ?: return next.weightKg to next.addedWeightKg
        val updated = WeightMath.roundDownProgram((current + step).coerceAtLeast(0.0))
        return if (next.addedWeightKg != null) next.weightKg to updated else updated to next.addedWeightKg
    }

    private fun observedMax(
        exercise: Exercise,
        bodyWeightKg: Double?,
        set: LoggedSet,
    ): Double? {
        val rpe = set.rpe ?: return null
        val reps = set.reps ?: return null
        val external = set.addedWeightKg ?: set.weightKg ?: return null
        val system = PredictedDailyMax.systemWeightKg(exercise, external, bodyWeightKg) ?: return null
        return PredictedDailyMax.estimate(system, reps, rpe)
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
