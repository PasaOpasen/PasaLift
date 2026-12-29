package com.pasa.lift.domain

enum class MovementPattern {
    SQUAT,
    FLOOR_PULL,
    HINGE,
    PRESS,
    VERTICAL_PULL,
    HORIZONTAL_PULL,
    CORE,
    OTHER,
}

enum class TrainingMode {
    STRENGTH,
    VARIATION,
    VOLUME,
    CORE_SKILL,
}

enum class FatigueCost {
    LOW,
    MEDIUM,
    HIGH,
}

enum class WeightAccounting {
    EXTERNAL,
    BODYWEIGHT_PLUS_LOAD,
    BODYWEIGHT_ONLY,
    TIME,
    SIMPLE,
}

enum class Equipment {
    BARBELL,
    TRAP_BAR,
    T_BAR,
    HACK_MACHINE,
    LEG_PRESS,
    PULLUP_BAR,
    DIP_BARS,
    LAT_PULLDOWN,
    FLOOR_ROW_SPACE,
}

enum class SetKind {
    WARMUP,
    TOP,
    BACKOFF,
    WORKING,
    CALIBRATION,
}

enum class ExerciseRole {
    HEAVY,
    VARIATION,
    VOLUME,
    ACCESSORY,
    CORE,
    PRIORITY,
}

enum class ExerciseCategory {
    PRESS,
    PULL,
    POSTERIOR,
    SQUAT,
    OTHER,
}

enum class InfluenceLevel {
    LOW,
    MEDIUM,
    HIGH,
}

data class CategoryLoad(
    val category: ExerciseCategory,
    val influence: InfluenceLevel,
)

data class Exercise(
    val id: String,
    val name: String,
    val pattern: MovementPattern,
    val equipment: Set<Equipment>,
    val defaultMode: TrainingMode,
    val currentMode: TrainingMode,
    val fatigueCost: FatigueCost,
    val weightStepKg: Double = WeightMath.STEP_KG,
    val accounting: WeightAccounting,
    val mandatory: Boolean,
    val disabled: Boolean = false,
    val categories: List<CategoryLoad> = emptyList(),
) {
    fun primaryCategory(): ExerciseCategory {
        return categories.maxByOrNull { it.influence.ordinal }?.category
            ?: CategoryRules.defaultCategory(pattern)
    }

    fun influenceIn(category: ExerciseCategory): InfluenceLevel? {
        return categories.firstOrNull { it.category == category }?.influence
    }
}

data class RestPrescription(
    val minSeconds: Int,
    val maxSeconds: Int,
    val prescribedSeconds: Int,
)

data class PlannedSet(
    val kind: SetKind,
    val reps: Int? = null,
    val repsMin: Int? = null,
    val repsMax: Int? = null,
    val targetRpe: Double? = null,
    val weightKg: Double? = null,
    val addedWeightKg: Double? = null,
    val durationSeconds: Int? = null,
) {
    val countsTowardWorkingVolume: Boolean
        get() = kind != SetKind.WARMUP
}

data class PlannedExercise(
    val exerciseId: String,
    val name: String,
    val pattern: MovementPattern,
    val mode: TrainingMode,
    val role: ExerciseRole,
    val rest: RestPrescription,
    val sets: List<PlannedSet>,
    val substitutedFromId: String? = null,
    val substitutedFromName: String? = null,
)

data class TrainingSession(
    val index: Int,
    val weekday: Int,
    val exercises: List<PlannedExercise>,
)

data class TrainingWeek(
    val blockIndex: Int,
    val weekInBlock: Int,
    val sessions: List<TrainingSession>,
    val messages: List<String> = emptyList(),
    val calibrationOnly: Boolean = false,
) {
    val workingSetCount: Int
        get() = sessions.sumOf { session ->
            session.exercises.sumOf { exercise ->
                exercise.sets.count { it.countsTowardWorkingVolume }
            }
        }
}

data class ProgramBlock(
    val blockIndex: Int,
    val weeks: List<TrainingWeek>,
)

data class LoggedSet(
    val kind: SetKind,
    val weightKg: Double? = null,
    val addedWeightKg: Double? = null,
    val reps: Int? = null,
    val rpe: Double? = null,
    val durationSeconds: Int? = null,
    val reserveFelt: Boolean? = null,
)

data class LoggedExercise(
    val exerciseId: String,
    val sets: List<LoggedSet>,
    val planned: Boolean = true,
)

data class WorkoutLog(
    val id: String,
    val weekIndex: Int,
    val sessionIndex: Int,
    val completed: Boolean,
    val exercises: List<LoggedExercise>,
    val note: String? = null,
    val extraWork: Boolean = false,
)

data class LiftEstimate(
    val exerciseId: String,
    val predictedMaxKg: Double,
    val lastUpdatedWorkoutId: String? = null,
    val consecutiveDrops: Int = 0,
)

data class ManualSubstitution(
    val fromExerciseId: String,
    val toExerciseId: String,
)

data class UserProfile(
    val trainingDaysPerWeek: Int = 3,
    val bodyWeightKg: Double? = null,
    val availableEquipment: Set<Equipment>? = null,
    val priorityExerciseIds: List<String> = emptyList(),
    val modeOverrides: Map<String, TrainingMode> = emptyMap(),
    val disabledExerciseIds: Set<String> = emptySet(),
    val estimates: Map<String, LiftEstimate> = emptyMap(),
    val workingWeightsKg: Map<String, Double> = emptyMap(),
    val manualSubstitutions: List<ManualSubstitution> = emptyList(),
)

data class Diary(
    val workouts: List<WorkoutLog> = emptyList(),
)

data class AppSnapshot(
    val catalog: List<Exercise>,
    val profile: UserProfile,
    val diary: Diary,
    val program: ProgramBlock?,
    val currentWeekIndex: Int = 0,
    val currentSessionIndex: Int = 0,
    val easierNextWeek: Boolean = false,
)

sealed class DomainResult<out T> {
    data class Ok<T>(val value: T, val messages: List<String> = emptyList()) : DomainResult<T>()
    data class Err(val message: String) : DomainResult<Nothing>()
}

object WeightMath {
    const val STEP_KG = 1.25

    fun roundDown(kg: Double): Double {
        val steps = kotlin.math.floor(kg / STEP_KG + 1e-9)
        return steps * STEP_KG
    }

    fun roundNearest(kg: Double): Double {
        val steps = kotlin.math.round(kg / STEP_KG)
        return steps * STEP_KG
    }

    fun isOnStep(kg: Double): Boolean {
        val rounded = roundNearest(kg)
        return kotlin.math.abs(rounded - kg) < 1e-6
    }
}

object RpeScale {
    fun isHalfStep(rpe: Double): Boolean {
        val doubled = rpe * 2.0
        return kotlin.math.abs(doubled - kotlin.math.round(doubled)) < 1e-6
    }

    fun repsInReserve(rpe: Double): Double = (10.0 - rpe).coerceAtLeast(0.0)
}
