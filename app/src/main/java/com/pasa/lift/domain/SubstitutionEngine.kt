package com.pasa.lift.domain

data class SubstitutionOutcome(
    val exercise: Exercise?,
    val substitutedFrom: Exercise?,
    val message: String? = null,
    val patternDropped: Boolean = false,
)

object SubstitutionEngine {
    fun resolve(
        requested: Exercise,
        catalog: ExerciseCatalog,
        profile: UserProfile,
        role: ExerciseRole,
        weekHasHeavyFloorPull: Boolean,
    ): SubstitutionOutcome {
        val resolvedCatalog = catalog.withProfile(profile).associateBy { it.id }
        val requestedNow = resolvedCatalog[requested.id] ?: requested
        val manual = profile.manualSubstitutions.firstOrNull { it.fromExerciseId == requested.id }
        if (manual != null) {
            val target = resolvedCatalog[manual.toExerciseId]
            if (target != null &&
                target.pattern == requestedNow.pattern &&
                ExerciseAvailability.isAvailable(target, profile)
            ) {
                return SubstitutionOutcome(target, requestedNow)
            }
        }

        if (ExerciseAvailability.isAvailable(requestedNow, profile)) {
            return SubstitutionOutcome(requestedNow, null)
        }

        val candidates = preferredReplacements(requestedNow, role, weekHasHeavyFloorPull)
            .mapNotNull { resolvedCatalog[it] }
            .filter { candidate ->
                val samePattern = candidate.pattern == requestedNow.pattern
                val trapBarFallback = requestedNow.id == MandatoryExercises.TRAP_BAR &&
                    candidate.id == MandatoryExercises.RDL
                (samePattern || trapBarFallback) && ExerciseAvailability.isAvailable(candidate, profile)
            }

        val fallback = catalog.withProfile(profile)
            .filter {
                it.pattern == requestedNow.pattern &&
                    it.id != requestedNow.id &&
                    ExerciseAvailability.isAvailable(it, profile)
            }
            .sortedBy { replacementScore(requestedNow, it, role) }

        val ordered = (candidates + fallback).distinctBy { it.id }
        val chosen = if (
            requestedNow.id == MandatoryExercises.TRAP_BAR &&
            weekHasHeavyFloorPull &&
            role == ExerciseRole.HEAVY
        ) {
            ordered.firstOrNull { it.id == MandatoryExercises.RDL }
                ?: ordered.firstOrNull { it.pattern == requestedNow.pattern }
        } else {
            ordered.firstOrNull { it.pattern == requestedNow.pattern } ?: ordered.firstOrNull()
        }
        if (chosen == null) {
            return SubstitutionOutcome(
                exercise = null,
                substitutedFrom = requestedNow,
                message = "Нет доступной замены для «${requestedNow.name}» в том же паттерне.",
                patternDropped = true,
            )
        }
        return SubstitutionOutcome(
            exercise = chosen,
            substitutedFrom = requestedNow,
            message = substitutionMessage(requestedNow, chosen, profile),
        )
    }

    private fun substitutionMessage(from: Exercise, to: Exercise, profile: UserProfile): String {
        val reason = PredictedMaxRules.missingMaxReason(from, profile)
            ?: if (from.disabled || from.id in profile.disabledExerciseIds) "выключено" else "сейчас недоступно"
        return "«${from.name}»: $reason, взято «${to.name}»."
    }

    private fun preferredReplacements(
        requested: Exercise,
        role: ExerciseRole,
        weekHasHeavyFloorPull: Boolean,
    ): List<String> {
        return when (requested.id) {
            MandatoryExercises.TRAP_BAR -> if (weekHasHeavyFloorPull && role == ExerciseRole.HEAVY) {
                listOf(MandatoryExercises.RDL, MandatoryExercises.DEADLIFT_CONVENTIONAL, MandatoryExercises.DEADLIFT_SUMO)
            } else {
                listOf(MandatoryExercises.DEADLIFT_CONVENTIONAL, MandatoryExercises.DEADLIFT_SUMO, MandatoryExercises.RDL)
            }
            MandatoryExercises.SQUAT_HACK -> listOf(
                MandatoryExercises.LEG_PRESS,
                MandatoryExercises.SQUAT_HIGH_BAR,
                MandatoryExercises.SQUAT_HATFIELD,
            )
            MandatoryExercises.PULLUP_PRONATED,
            MandatoryExercises.PULLUP_SUPINATED,
            MandatoryExercises.PULLUP_NEUTRAL,
            -> listOf(
                MandatoryExercises.PULLUP_PRONATED,
                MandatoryExercises.PULLUP_NEUTRAL,
                MandatoryExercises.PULLUP_SUPINATED,
                MandatoryExercises.LAT_PULLDOWN,
            ).filterNot { it == requested.id }
            MandatoryExercises.DIPS -> listOf(MandatoryExercises.BENCH_PAUSE, MandatoryExercises.BENCH)
            MandatoryExercises.RDL_TBAR -> listOf(MandatoryExercises.RDL)
            MandatoryExercises.LAT_PULLDOWN -> listOf(
                MandatoryExercises.PULLUP_PRONATED,
                MandatoryExercises.PULLUP_NEUTRAL,
                MandatoryExercises.PULLUP_SUPINATED,
            )
            MandatoryExercises.LEG_PRESS -> listOf(
                MandatoryExercises.SQUAT_HACK,
                MandatoryExercises.SQUAT_HIGH_BAR,
                MandatoryExercises.SQUAT_HATFIELD,
            )
            MandatoryExercises.DEADLIFT_SUMO -> listOf(
                MandatoryExercises.DEADLIFT_CONVENTIONAL,
                MandatoryExercises.TRAP_BAR,
            )
            MandatoryExercises.SQUAT_LOW_BAR -> listOf(
                MandatoryExercises.SQUAT_HIGH_BAR,
                MandatoryExercises.SQUAT_HATFIELD,
                MandatoryExercises.SQUAT_ZERCHER,
            )
            MandatoryExercises.BARBELL_ROW -> emptyList()
            MandatoryExercises.RDL -> listOf(MandatoryExercises.RDL_TBAR)
            else -> emptyList()
        }
    }

    private fun replacementScore(from: Exercise, to: Exercise, role: ExerciseRole): Int {
        var score = 0
        if (to.currentMode != from.currentMode) score += 2
        if (role == ExerciseRole.HEAVY && to.fatigueCost == FatigueCost.LOW) score += 3
        if (role == ExerciseRole.VOLUME && to.fatigueCost == FatigueCost.HIGH) score += 2
        return score
    }
}
