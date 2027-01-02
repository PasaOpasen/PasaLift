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
            val range = profile.programRepRanges[exercise.id]
            exercise.copy(
                currentMode = ModeRules.resolvedMode(exercise, profile.modeOverrides[exercise.id]),
                disabled = exercise.id in profile.disabledExerciseIds,
                categories = profile.customCategories[exercise.id] ?: exercise.categories,
                programRepsMin = range?.min ?: exercise.programRepsMin,
                programRepsMax = range?.max ?: exercise.programRepsMax,
            )
        }
    }

    fun addCustom(
        name: String,
        pattern: MovementPattern,
        defaultMode: TrainingMode,
        fatigueCost: FatigueCost,
        accounting: WeightAccounting,
        categories: List<CategoryLoad> = CategoryRules.defaultLoads(pattern, fatigueCost),
    ): DomainResult<Exercise> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Err("Пустое имя упражнения не сохраняется.")
        }
        if (exercises.values.any { it.name.equals(trimmed, ignoreCase = true) }) {
            return DomainResult.Err("Упражнение с таким именем уже есть.")
        }
        val preview = Exercise(
            id = "preview",
            name = trimmed,
            pattern = pattern,
            defaultMode = defaultMode,
            currentMode = defaultMode,
            fatigueCost = fatigueCost,
            accounting = accounting,
            mandatory = false,
        )
        ModeRules.rejectionMessage(preview, defaultMode)?.let { message ->
            return DomainResult.Err(message)
        }
        val reps = ProgramReps.forMode(defaultMode)
        val exercise = Exercise(
            id = "custom_${trimmed.lowercase().replace(Regex("[^a-zа-я0-9]+"), "_")}_${exercises.size}",
            name = trimmed,
            pattern = pattern,
            defaultMode = defaultMode,
            currentMode = defaultMode,
            fatigueCost = fatigueCost,
            accounting = accounting,
            mandatory = false,
            categories = categories.ifEmpty { CategoryRules.defaultLoads(pattern, fatigueCost) },
            programRepsMin = reps.first,
            programRepsMax = reps.second,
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

    fun updateProgramReps(id: String, min: Int, max: Int): DomainResult<Exercise> {
        val current = exercises[id] ?: return DomainResult.Err("Упражнение не найдено.")
        val range = ProgramReps.sanitize(min, max) ?: return DomainResult.Err("Повторы должны быть от 1 до 20.")
        if (current.mandatory) {
            return DomainResult.Ok(current.copy(programRepsMin = range.min, programRepsMax = range.max))
        }
        val updated = current.copy(programRepsMin = range.min, programRepsMax = range.max)
        exercises[id] = updated
        return DomainResult.Ok(updated)
    }

    fun updateCustomCategories(id: String, categories: List<CategoryLoad>): DomainResult<Exercise> {
        val current = exercises[id] ?: return DomainResult.Err("Упражнение не найдено.")
        if (current.mandatory) {
            return DomainResult.Err("Группы обязательного упражнения задаются в каталоге и здесь не меняются.")
        }
        if (categories.isEmpty()) {
            return DomainResult.Err("У упражнения должна быть хотя бы одна группа.")
        }
        val unique = categories.distinctBy { it.category }
        val updated = current.copy(categories = unique)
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

object RpeJsonSource {
    @Volatile
    var text: String? = null

    fun choices(): List<RpeChoice> {
        val payload = text
        return if (payload.isNullOrBlank()) {
            runCatching { RpeJson.loadDefault() }.getOrElse { defaultChoices() }
        } else {
            parseChoices(payload)
        }
    }

    private fun parseChoices(payload: String): List<RpeChoice> {
        val root = JsonParser(payload).parseObject()
        val items = root["values"] as? List<*> ?: return defaultChoices()
        return items.mapNotNull { raw ->
            val obj = raw as? Map<*, *> ?: return@mapNotNull null
            val rpe = (obj["rpe"] as? Number)?.toDouble() ?: return@mapNotNull null
            val label = obj["label"]?.toString() ?: return@mapNotNull null
            RpeChoice(rpe, label)
        }.ifEmpty { defaultChoices() }
    }

    private fun defaultChoices() = listOf(
        RpeChoice(10.0, "отказ, запаса нет"),
        RpeChoice(9.5, "запаса нет, вес можно чуть увеличить"),
        RpeChoice(9.0, "одно повторение в запасе"),
        RpeChoice(8.5, "около полутора повторений в запасе"),
        RpeChoice(8.0, "два повторения в запасе"),
        RpeChoice(7.5, "около двух с половиной повторений в запасе"),
        RpeChoice(7.0, "три повторения в запасе"),
        RpeChoice(6.5, "около трёх с половиной повторений в запасе"),
        RpeChoice(6.0, "четыре повторения в запасе"),
    )
}

object ExerciseAvailability {
    fun isAvailable(exercise: Exercise, profile: UserProfile): Boolean {
        return !exercise.disabled && exercise.id !in profile.disabledExerciseIds
    }
}
