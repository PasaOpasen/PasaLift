package com.pasa.lift.domain

class ExerciseCatalog(
    initial: List<Exercise> = MandatoryExercises.all(),
) {
    private val exercises = initial.associateBy { it.id }.toMutableMap()

    fun all(): List<Exercise> = exercises.values.sortedWith(
        compareBy<Exercise> { !it.mandatory }.thenBy { it.name },
    )

    fun get(id: String): Exercise? = exercises[id]

    fun require(id: String): Exercise =
        exercises[id] ?: error("Неизвестное упражнение: $id")

    fun withProfile(profile: UserProfile): List<Exercise> {
        return all().map { exercise ->
            exercise.copy(
                currentMode = profile.modeOverrides[exercise.id] ?: exercise.defaultMode,
                disabled = exercise.id in profile.disabledExerciseIds,
            )
        }
    }

    fun addCustom(
        name: String,
        pattern: MovementPattern,
        equipment: Set<Equipment>,
        defaultMode: TrainingMode,
        fatigueCost: FatigueCost,
        accounting: WeightAccounting,
    ): DomainResult<Exercise> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Err("Пустое имя упражнения не сохраняется.")
        }
        if (exercises.values.any { it.name.equals(trimmed, ignoreCase = true) }) {
            return DomainResult.Err("Упражнение с таким именем уже есть.")
        }
        if (pattern == MovementPattern.CORE && defaultMode == TrainingMode.STRENGTH) {
            return DomainResult.Err("Упражнение корпуса нельзя вести в силовом режиме.")
        }
        val exercise = Exercise(
            id = "custom_${trimmed.lowercase().replace(Regex("[^a-zа-я0-9]+"), "_")}_${exercises.size}",
            name = trimmed,
            pattern = pattern,
            equipment = equipment,
            defaultMode = defaultMode,
            currentMode = defaultMode,
            fatigueCost = fatigueCost,
            accounting = accounting,
            mandatory = false,
            categories = CategoryRules.defaultLoads(pattern, fatigueCost),
        )
        exercises[exercise.id] = exercise
        return DomainResult.Ok(exercise)
    }

    fun renameCustom(id: String, newName: String): DomainResult<Exercise> {
        val current = exercises[id] ?: return DomainResult.Err("Упражнение не найдено.")
        if (current.mandatory) {
            return DomainResult.Err("Обязательное упражнение нельзя переименовать.")
        }
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Err("Пустое имя упражнения не сохраняется.")
        }
        if (exercises.values.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) {
            return DomainResult.Err("Упражнение с таким именем уже есть.")
        }
        val updated = current.copy(name = trimmed)
        exercises[id] = updated
        return DomainResult.Ok(updated)
    }

    fun deleteCustom(id: String, confirmed: Boolean): DomainResult<Unit> {
        val current = exercises[id] ?: return DomainResult.Err("Упражнение не найдено.")
        if (current.mandatory) {
            return DomainResult.Err("Обязательное упражнение нельзя удалить.")
        }
        if (!confirmed) {
            return DomainResult.Err("Удаление пользовательского упражнения требует подтверждения.")
        }
        exercises.remove(id)
        return DomainResult.Ok(Unit)
    }

    fun putRestoredCustom(exercise: Exercise): DomainResult<Exercise> {
        if (exercise.mandatory) {
            return DomainResult.Err("Обязательное упражнение нельзя восстановить как пользовательское.")
        }
        val trimmed = exercise.name.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Err("Пустое имя упражнения не сохраняется.")
        }
        if (exercises.values.any { it.id != exercise.id && it.name.equals(trimmed, ignoreCase = true) }) {
            return DomainResult.Err("Упражнение с таким именем уже есть.")
        }
        val restored = exercise.copy(name = trimmed, mandatory = false)
        exercises[restored.id] = restored
        return DomainResult.Ok(restored)
    }

    fun replaceAll(items: List<Exercise>) {
        exercises.clear()
        items.forEach { exercises[it.id] = it }
        MandatoryExercises.all().forEach { mandatory ->
            val current = exercises[mandatory.id]
            exercises[mandatory.id] = if (current == null) {
                mandatory
            } else {
                current.copy(
                    categories = current.categories.ifEmpty { mandatory.categories },
                    mandatory = true,
                )
            }
        }
    }
}

object MandatoryExercises {
    const val DEADLIFT_CONVENTIONAL = "deadlift_conventional"
    const val DEADLIFT_SUMO = "deadlift_sumo"
    const val RDL = "rdl"
    const val RDL_TBAR = "rdl_tbar"
    const val TRAP_BAR = "trap_bar_deadlift"
    const val SQUAT_HIGH_BAR = "squat_high_bar"
    const val SQUAT_LOW_BAR = "squat_low_bar"
    const val SQUAT_HATFIELD = "squat_hatfield"
    const val SQUAT_ZERCHER = "squat_zercher"
    const val SQUAT_HACK = "squat_hack"
    const val PULLUP_PRONATED = "pullup_pronated"
    const val PULLUP_SUPINATED = "pullup_supinated"
    const val PULLUP_NEUTRAL = "pullup_neutral"
    const val LAT_PULLDOWN = "lat_pulldown"
    const val BARBELL_ROW = "barbell_row_floor"
    const val BENCH = "bench_press"
    const val BENCH_PAUSE = "bench_press_pause"
    const val DIPS = "dips"
    const val LEG_PRESS = "leg_press"

    fun all(): List<Exercise> = ExerciseJsonSource.exercises()

    fun names(): List<String> = all().map { it.name }
}

object ExerciseJsonSource {
    @Volatile
    var text: String? = null

    fun exercises(): List<Exercise> {
        val payload = text
        return if (payload.isNullOrBlank()) ExerciseJson.loadDefault() else ExerciseJson.parse(payload)
    }
}

object EquipmentAvailability {
    val fullMandatory: Set<Equipment> = Equipment.entries.toSet()

    fun resolved(profile: UserProfile): Set<Equipment> {
        return profile.availableEquipment ?: fullMandatory
    }

    fun isAvailable(exercise: Exercise, profile: UserProfile): Boolean {
        if (exercise.disabled || exercise.id in profile.disabledExerciseIds) return false
        val available = resolved(profile)
        return exercise.equipment.all { it in available }
    }
}
