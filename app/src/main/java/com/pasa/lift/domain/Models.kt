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

data class ProgramRepRange(
    val min: Int,
    val max: Int,
)

object ProgramReps {
    const val ABSOLUTE_MIN = 1
    const val ABSOLUTE_MAX = 20

    fun forMode(mode: TrainingMode): Pair<Int, Int> = when (mode) {
        TrainingMode.STRENGTH -> 3 to 6
        TrainingMode.VARIATION -> 5 to 8
        TrainingMode.VOLUME -> 6 to 12
        TrainingMode.CORE_SKILL -> 8 to 15
    }

    fun sanitize(min: Int, max: Int): ProgramRepRange? {
        val low = min.coerceIn(ABSOLUTE_MIN, ABSOLUTE_MAX)
        val high = max.coerceIn(ABSOLUTE_MIN, ABSOLUTE_MAX)
        val ordered = if (low <= high) low to high else high to low
        return ProgramRepRange(ordered.first, ordered.second)
    }

    fun clamp(exercise: Exercise, reps: Int): Int {
        return reps.coerceIn(exercise.programRepsMin, exercise.programRepsMax)
    }

    fun window(exercise: Exercise, min: Int, max: Int): Pair<Int, Int> {
        val low = maxOf(min, exercise.programRepsMin)
        val high = minOf(max, exercise.programRepsMax)
        return if (low <= high) low to high else exercise.programRepsMin to exercise.programRepsMax
    }
}

data class Exercise(
    val id: String,
    val name: String,
    val pattern: MovementPattern,
    val defaultMode: TrainingMode,
    val currentMode: TrainingMode,
    val fatigueCost: FatigueCost,
    val weightStepKg: Double = WeightMath.CALIBRATION_STEP_KG,
    val accounting: WeightAccounting,
    val mandatory: Boolean,
    val disabled: Boolean = false,
    val categories: List<CategoryLoad> = emptyList(),
    val programRepsMin: Int = ProgramReps.forMode(defaultMode).first,
    val programRepsMax: Int = ProgramReps.forMode(defaultMode).second,
) {
    fun primaryCategory(): ExerciseCategory {
        return categories.maxByOrNull { it.influence.ordinal }?.category
            ?: CategoryRules.defaultCategory(pattern)
    }

    fun influenceIn(category: ExerciseCategory): InfluenceLevel? {
        return categories.firstOrNull { it.category == category }?.influence
    }

    fun countsInGroup(category: ExerciseCategory): Boolean {
        val influence = influenceIn(category) ?: return false
        return influence == InfluenceLevel.MEDIUM || influence == InfluenceLevel.HIGH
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
    val manuallyEdited: Boolean = false,
)

data class TrainingWeek(
    val blockIndex: Int,
    val weekInBlock: Int,
    val sessions: List<TrainingSession>,
    val messages: List<String> = emptyList(),
    val calibrationOnly: Boolean = false,
    val weekNumber: Int = weekInBlock,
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
    val weekCount: Int = weeks.size,
)

data class LoggedSet(
    val kind: SetKind,
    val weightKg: Double? = null,
    val addedWeightKg: Double? = null,
    val reps: Int? = null,
    val rpe: Double? = null,
    val durationSeconds: Int? = null,
    val reserveFelt: Boolean? = null,
    val completed: Boolean = false,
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
    val programId: String? = null,
    val loggedAtMillis: Long? = null,
    val blockIndex: Int = 1,
)

data class LiftEstimate(
    val exerciseId: String,
    val predictedMaxKg: Double,
    val lastUpdatedWorkoutId: String? = null,
    val consecutiveDrops: Int = 0,
    val recordWeightKg: Double? = null,
    val recordReps: Int? = null,
    val recordRpe: Double = RpeScale.DEFAULT,
)

data class ManualSubstitution(
    val fromExerciseId: String,
    val toExerciseId: String,
)

data class UserProfile(
    val trainingDaysPerWeek: Int = 3,
    val programWeeks: Int = ProgramRules.DEFAULT_WEEKS,
    val bodyWeightKg: Double? = null,
    val priorityExerciseIds: List<String> = emptyList(),
    val modeOverrides: Map<String, TrainingMode> = emptyMap(),
    val disabledExerciseIds: Set<String> = emptySet(),
    val estimates: Map<String, LiftEstimate> = emptyMap(),
    val workingWeightsKg: Map<String, Double> = emptyMap(),
    val manualSubstitutions: List<ManualSubstitution> = emptyList(),
    val customCategories: Map<String, List<CategoryLoad>> = emptyMap(),
    val programRepRanges: Map<String, ProgramRepRange> = emptyMap(),
    val weekLayout: WeekLayout = WeekLayout.DEFAULT,
    val loadSchemes: Set<LoadScheme> = emptySet(),
    val weekdays: List<Int> = emptyList(),
)

data class Diary(
    val workouts: List<WorkoutLog> = emptyList(),
)

data class TrainingProgram(
    val id: String,
    val name: String,
    val block: ProgramBlock,
    val currentWeekIndex: Int = 0,
    val currentSessionIndex: Int = 0,
    val easierNextWeek: Boolean = false,
    val trainingDaysPerWeek: Int = 3,
    val programWeeks: Int = ProgramRules.DEFAULT_WEEKS,
    val priorityExerciseIds: List<String> = emptyList(),
    val excludedExerciseIds: Set<String> = emptySet(),
    val weekLayout: WeekLayout = WeekLayout.DEFAULT,
    val loadSchemes: Set<LoadScheme> = emptySet(),
    val weekdays: List<Int> = emptyList(),
)

data class WorkoutDraft(
    val programId: String,
    val weekIndex: Int,
    val sessionIndex: Int,
    val note: String = "",
    val extraName: String = "",
    val extraSets: List<LoggedSet> = emptyList(),
    val exercises: List<LoggedExercise> = emptyList(),
)

data class AppSnapshot(
    val catalog: List<Exercise>,
    val profile: UserProfile,
    val diary: Diary,
    val programs: List<TrainingProgram> = emptyList(),
    val activeProgramId: String? = null,
    val workoutDrafts: List<WorkoutDraft> = emptyList(),
) {
    val activeProgram: TrainingProgram?
        get() = programs.firstOrNull { it.id == activeProgramId } ?: programs.firstOrNull()

    val program: ProgramBlock?
        get() = activeProgram?.block

    val currentWeekIndex: Int
        get() = activeProgram?.currentWeekIndex ?: 0

    val currentSessionIndex: Int
        get() = activeProgram?.currentSessionIndex ?: 0

    val easierNextWeek: Boolean
        get() = activeProgram?.easierNextWeek ?: false
}

object ProgramNames {
    fun normalize(name: String): String = name.trim()

    fun validate(name: String, existing: List<TrainingProgram>, ignoreId: String? = null): DomainResult<String> {
        val trimmed = normalize(name)
        if (trimmed.isEmpty()) {
            return DomainResult.Err("Пустое имя программы не сохраняется.")
        }
        if (existing.any { it.id != ignoreId && it.name.equals(trimmed, ignoreCase = true) }) {
            return DomainResult.Err("Программа с таким именем уже есть.")
        }
        return DomainResult.Ok(trimmed)
    }
}

sealed class DomainResult<out T> {
    data class Ok<T>(val value: T, val messages: List<String> = emptyList()) : DomainResult<T>()
    data class Err(val message: String) : DomainResult<Nothing>()
}

object WeightMath {
    const val CALIBRATION_STEP_KG = 1.25
    const val PROGRAM_STEP_KG = 2.5
    const val STEP_KG = CALIBRATION_STEP_KG
    const val EMPTY_BAR_KG = 20.0

    fun roundDown(kg: Double, step: Double = CALIBRATION_STEP_KG): Double {
        val steps = kg / step
        val nearest = kotlin.math.round(steps)
        if (kotlin.math.abs(steps - nearest) < 1e-6) {
            return nearest * step
        }
        return kotlin.math.floor(steps + 1e-9) * step
    }

    fun roundNearest(kg: Double, step: Double = CALIBRATION_STEP_KG): Double {
        val steps = kg / step
        return kotlin.math.round(steps) * step
    }

    fun roundDownProgram(kg: Double): Double = roundDown(kg, PROGRAM_STEP_KG)

    fun roundNearestProgram(kg: Double): Double = roundNearest(kg, PROGRAM_STEP_KG)

    fun isOnStep(kg: Double, step: Double = CALIBRATION_STEP_KG): Boolean {
        val rounded = roundNearest(kg, step)
        return kotlin.math.abs(rounded - kg) < 1e-6
    }

    fun isOnProgramStep(kg: Double): Boolean = isOnStep(kg, PROGRAM_STEP_KG)

    fun parseKg(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val normalized = buildString {
            var separatorSeen = false
            trimmed.forEach { char ->
                when {
                    char.isDigit() -> append(char)
                    (char == '.' || char == ',' || char == ' ') && !separatorSeen -> {
                        append('.')
                        separatorSeen = true
                    }
                    else -> return null
                }
            }
        }
        if (normalized.isEmpty() || normalized == "." || normalized.endsWith('.')) return null
        return normalized.toDoubleOrNull()
    }

    fun isIncompleteKg(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.isEmpty() || trimmed.endsWith('.') || trimmed.endsWith(',') || trimmed.endsWith(' ')
    }

    fun validateInputKg(raw: String): DomainResult<Double> {
        val value = parseKg(raw) ?: return DomainResult.Err("Вес должен быть числом не меньше 0.")
        if (value < 0.0) {
            return DomainResult.Err("Вес должен быть числом не меньше 0.")
        }
        if (!isOnProgramStep(value)) {
            return DomainResult.Err("Вес должен быть кратен 2.5 кг.")
        }
        return DomainResult.Ok(value)
    }

    fun filterKgInput(raw: String): String {
        return buildString {
            var separatorSeen = false
            raw.forEach { char ->
                when {
                    char.isDigit() -> append(char)
                    (char == '.' || char == ',' || char == ' ') && !separatorSeen -> {
                        append(char)
                        separatorSeen = true
                    }
                }
            }
        }
    }
}

object SetCompletion {
    fun specifiedWeightKg(set: LoggedSet): Double? = set.addedWeightKg ?: set.weightKg

    fun canMarkCompleted(set: LoggedSet): Boolean {
        val weight = specifiedWeightKg(set) ?: return false
        return weight >= 0.0 && WeightMath.isOnProgramStep(weight)
    }

    fun missingWeightMessage(): String = "Нельзя отметить подход без указанного веса."
}

data class RpeChoice(
    val rpe: Double,
    val label: String,
)

object RpeScale {
    const val DEFAULT = 10.0

    fun isHalfStep(rpe: Double): Boolean {
        val doubled = rpe * 2.0
        return kotlin.math.abs(doubled - kotlin.math.round(doubled)) < 1e-6
    }

    fun repsInReserve(rpe: Double): Double = (10.0 - rpe).coerceAtLeast(0.0)

    fun choices(): List<RpeChoice> = RpeJsonSource.choices()

    fun label(rpe: Double): String {
        return choices().firstOrNull { kotlin.math.abs(it.rpe - rpe) < 1e-6 }?.label
            ?: formatFallback(rpe)
    }

    fun display(rpe: Double): String {
        val number = if (rpe == rpe.toInt().toDouble()) rpe.toInt().toString() else rpe.toString().replace('.', ',')
        return "$number (${label(rpe)})"
    }

    private fun formatFallback(rpe: Double): String = "RPE $rpe"
}

object PredictedMaxRules {
    fun needsPredictedMax(exercise: Exercise): Boolean {
        return exercise.accounting != WeightAccounting.TIME
    }

    fun predictedMaxKg(exercise: Exercise, profile: UserProfile): Double? {
        return profile.estimates[exercise.id]?.predictedMaxKg
    }

    fun missingMaxReason(exercise: Exercise, profile: UserProfile): String? {
        if (!needsPredictedMax(exercise)) return null
        if (
            (exercise.accounting == WeightAccounting.BODYWEIGHT_PLUS_LOAD ||
                exercise.accounting == WeightAccounting.BODYWEIGHT_ONLY) &&
            (profile.bodyWeightKg == null || profile.bodyWeightKg <= 0.0)
        ) {
            return "нужен вес тела"
        }
        if (predictedMaxKg(exercise, profile) == null) {
            return "нет максимума"
        }
        return null
    }
}

object ProgramEditorRules {
    fun catalogBlockReason(exercise: Exercise, profile: UserProfile): String? {
        if (exercise.disabled || exercise.id in profile.disabledExerciseIds) {
            return "выключено в каталоге"
        }
        return PredictedMaxRules.missingMaxReason(exercise, profile)
    }

    fun canInclude(exercise: Exercise, profile: UserProfile): Boolean {
        return catalogBlockReason(exercise, profile) == null
    }

    fun unavailableExerciseIds(catalog: ExerciseCatalog, profile: UserProfile): Set<String> {
        return catalog.withProfile(profile)
            .filterNot { canInclude(it, profile) }
            .map { it.id }
            .toSet()
    }

    fun generationProfile(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        days: Int,
        weeks: Int,
        priorityIds: List<String>,
        excludedExerciseIds: Set<String>,
        weekLayout: WeekLayout = profile.weekLayout,
        loadSchemes: Set<LoadScheme> = profile.loadSchemes,
        weekdays: List<Int> = profile.weekdays,
    ): UserProfile {
        val blocked = unavailableExerciseIds(catalog, profile)
        val context = ProgramSchemes.context(
            catalog = catalog,
            profile = profile,
            days = days,
            weeks = weeks,
            priorityIds = priorityIds,
            excludedExerciseIds = excludedExerciseIds,
            layout = weekLayout,
        )
        val layout = ProgramSchemes.sanitizeLayout(weekLayout, context)
        val schemes = ProgramSchemes.sanitizeSchemes(loadSchemes, context.copy(layout = layout))
        return profile.copy(
            trainingDaysPerWeek = days,
            programWeeks = weeks,
            priorityExerciseIds = priorityIds,
            disabledExerciseIds = profile.disabledExerciseIds + excludedExerciseIds + blocked,
            weekLayout = layout,
            loadSchemes = schemes,
            weekdays = WeekTemplates.sanitizeWeekdays(days, weekdays),
        )
    }

    fun profileForProgram(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        program: TrainingProgram,
    ): UserProfile {
        return generationProfile(
            catalog = catalog,
            profile = profile,
            days = program.trainingDaysPerWeek,
            weeks = storedWeeks(program, profile.programWeeks),
            priorityIds = program.priorityExerciseIds.ifEmpty { profile.priorityExerciseIds },
            excludedExerciseIds = program.excludedExerciseIds,
            weekLayout = program.weekLayout,
            loadSchemes = program.loadSchemes,
            weekdays = program.weekdays,
        )
    }

    fun storedWeeks(program: TrainingProgram, fallback: Int = ProgramRules.DEFAULT_WEEKS): Int {
        val stored = program.programWeeks
        val blockWeeks = program.block.weekCount
        return when {
            ProgramRules.isAllowedWeeks(stored) && stored == blockWeeks -> stored
            ProgramRules.isAllowedWeeks(blockWeeks) -> blockWeeks
            ProgramRules.isAllowedWeeks(stored) -> stored
            ProgramRules.isAllowedWeeks(fallback) -> fallback
            else -> ProgramRules.DEFAULT_WEEKS
        }
    }
}

object ProgramRules {
    val ALLOWED_WEEKS = listOf(4, 6, 8, 12, 16)
    const val DEFAULT_WEEKS = 4
    const val DELOAD_EVERY = 4
    const val MAX_EXERCISES_PER_SESSION = 5
    const val MAX_PROGRAM_EXERCISES_PER_GROUP = 4

    fun isAllowedWeeks(weeks: Int): Boolean = weeks in ALLOWED_WEEKS

    fun isDeloadWeek(weekNumber: Int): Boolean = weekNumber % DELOAD_EVERY == 0

    fun weekInBlock(weekNumber: Int): Int = ((weekNumber - 1) % DELOAD_EVERY) + 1

    fun warmupMinSets(mode: TrainingMode): Int = when (mode) {
        TrainingMode.STRENGTH -> 4
        TrainingMode.VARIATION -> 3
        TrainingMode.VOLUME, TrainingMode.CORE_SKILL -> 2
    }
}
