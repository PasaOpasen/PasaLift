package com.pasa.lift.domain

object BackupCodec {
    private const val HEADER = "PASALIFT_BACKUP_V1"

    fun encode(snapshot: AppSnapshot): String {
        val lines = mutableListOf<String>()
        lines += HEADER
        lines += "days=${snapshot.profile.trainingDaysPerWeek}"
        lines += "body=${snapshot.profile.bodyWeightKg ?: ""}"
        lines += "equipment=${snapshot.profile.availableEquipment?.joinToString(",") { it.name } ?: ""}"
        lines += "priorities=${snapshot.profile.priorityExerciseIds.joinToString(",")}"
        lines += "disabled=${snapshot.profile.disabledExerciseIds.joinToString(",")}"
        snapshot.profile.modeOverrides.forEach { (id, mode) ->
            lines += "mode=$id:${mode.name}"
        }
        snapshot.profile.estimates.forEach { (id, estimate) ->
            lines += "e1rm=$id:${estimate.predictedMaxKg}:${estimate.consecutiveDrops}"
        }
        snapshot.profile.workingWeightsKg.forEach { (id, weight) ->
            lines += "work=$id:$weight"
        }
        snapshot.profile.manualSubstitutions.forEach { substitution ->
            lines += "sub=${substitution.fromExerciseId}:${substitution.toExerciseId}"
        }
        snapshot.catalog.filterNot { it.mandatory }.forEach { exercise ->
            lines += listOf(
                "custom",
                exercise.id,
                exercise.name.replace('|', '/'),
                exercise.pattern.name,
                exercise.equipment.joinToString(",") { it.name },
                exercise.defaultMode.name,
                exercise.fatigueCost.name,
                exercise.accounting.name,
            ).joinToString("|")
        }
        snapshot.diary.workouts.forEach { workout ->
            lines += "workout=${workout.id}|${workout.weekIndex}|${workout.sessionIndex}|${workout.completed}|${workout.extraWork}|${workout.note.orEmpty().replace('|', '/')}"
            workout.exercises.forEach { logged ->
                logged.sets.forEach { set ->
                    lines += listOf(
                        "set",
                        workout.id,
                        logged.exerciseId,
                        set.kind.name,
                        set.weightKg ?: "",
                        set.addedWeightKg ?: "",
                        set.reps ?: "",
                        set.rpe ?: "",
                        set.durationSeconds ?: "",
                        set.reserveFelt ?: "",
                    ).joinToString("|")
                }
            }
        }
        snapshot.program?.let { program ->
            lines += "block=${program.blockIndex}"
            lines += "weekIndex=${snapshot.currentWeekIndex}"
            lines += "sessionIndex=${snapshot.currentSessionIndex}"
        }
        return lines.joinToString("\n")
    }

    fun decode(text: String, current: AppSnapshot): DomainResult<AppSnapshot> {
        return try {
            val parsed = parse(text)
            DomainResult.Ok(parsed)
        } catch (error: Exception) {
            DomainResult.Err("Файл резервной копии сломан. Текущие данные не изменены.")
        }
    }

    fun restore(text: String, current: AppSnapshot): AppSnapshot {
        return when (val result = decode(text, current)) {
            is DomainResult.Ok -> result.value
            is DomainResult.Err -> current
        }
    }

    private fun parse(text: String): AppSnapshot {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.isNotEmpty() && lines.first() == HEADER)
        val catalog = ExerciseCatalog()
        var days = 3
        var body: Double? = null
        var equipment: Set<Equipment>? = null
        var priorities = emptyList<String>()
        var disabled = emptySet<String>()
        val modes = mutableMapOf<String, TrainingMode>()
        val estimates = mutableMapOf<String, LiftEstimate>()
        val weights = mutableMapOf<String, Double>()
        val substitutions = mutableListOf<ManualSubstitution>()
        val workouts = mutableListOf<WorkoutLog>()
        val workoutExercises = mutableMapOf<String, MutableList<LoggedExercise>>()
        var blockIndex: Int? = null
        var weekIndex = 0
        var sessionIndex = 0

        lines.drop(1).forEach { line ->
            when {
                line.startsWith("days=") -> days = line.removePrefix("days=").toInt()
                line.startsWith("body=") -> body = line.removePrefix("body=").ifBlank { null }?.toDouble()
                line.startsWith("equipment=") -> {
                    val raw = line.removePrefix("equipment=")
                    equipment = raw.ifBlank { null }?.split(",")?.map { Equipment.valueOf(it) }?.toSet()
                }
                line.startsWith("priorities=") -> {
                    priorities = line.removePrefix("priorities=").split(",").filter { it.isNotBlank() }
                }
                line.startsWith("disabled=") -> {
                    disabled = line.removePrefix("disabled=").split(",").filter { it.isNotBlank() }.toSet()
                }
                line.startsWith("mode=") -> {
                    val parts = line.removePrefix("mode=").split(":")
                    modes[parts[0]] = TrainingMode.valueOf(parts[1])
                }
                line.startsWith("e1rm=") -> {
                    val parts = line.removePrefix("e1rm=").split(":")
                    estimates[parts[0]] = LiftEstimate(parts[0], parts[1].toDouble(), consecutiveDrops = parts[2].toInt())
                }
                line.startsWith("work=") -> {
                    val parts = line.removePrefix("work=").split(":")
                    weights[parts[0]] = parts[1].toDouble()
                }
                line.startsWith("sub=") -> {
                    val parts = line.removePrefix("sub=").split(":")
                    substitutions += ManualSubstitution(parts[0], parts[1])
                }
                line.startsWith("custom|") -> {
                    val parts = line.split("|")
                    val added = catalog.addCustom(
                        name = parts[2],
                        pattern = MovementPattern.valueOf(parts[3]),
                        equipment = parts[4].split(",").filter { it.isNotBlank() }.map { Equipment.valueOf(it) }.toSet(),
                        defaultMode = TrainingMode.valueOf(parts[5]),
                        fatigueCost = FatigueCost.valueOf(parts[6]),
                        accounting = WeightAccounting.valueOf(parts[7]),
                    )
                    require(added is DomainResult.Ok)
                }
                line.startsWith("workout=") -> {
                    val parts = line.removePrefix("workout=").split("|")
                    workouts += WorkoutLog(
                        id = parts[0],
                        weekIndex = parts[1].toInt(),
                        sessionIndex = parts[2].toInt(),
                        completed = parts[3].toBoolean(),
                        extraWork = parts[4].toBoolean(),
                        exercises = emptyList(),
                        note = parts.getOrNull(5)?.ifBlank { null },
                    )
                    workoutExercises[parts[0]] = mutableListOf()
                }
                line.startsWith("set|") -> {
                    val parts = line.split("|")
                    val workoutId = parts[1]
                    val exerciseId = parts[2]
                    val set = LoggedSet(
                        kind = SetKind.valueOf(parts[3]),
                        weightKg = parts[4].ifBlank { null }?.toDouble(),
                        addedWeightKg = parts[5].ifBlank { null }?.toDouble(),
                        reps = parts[6].ifBlank { null }?.toInt(),
                        rpe = parts[7].ifBlank { null }?.toDouble(),
                        durationSeconds = parts[8].ifBlank { null }?.toInt(),
                        reserveFelt = parts[9].ifBlank { null }?.toBoolean(),
                    )
                    val list = workoutExercises.getValue(workoutId)
                    val existing = list.indexOfFirst { it.exerciseId == exerciseId }
                    if (existing >= 0) {
                        val current = list[existing]
                        list[existing] = current.copy(sets = current.sets + set)
                    } else {
                        list += LoggedExercise(exerciseId, listOf(set), planned = true)
                    }
                }
                line.startsWith("block=") -> blockIndex = line.removePrefix("block=").toInt()
                line.startsWith("weekIndex=") -> weekIndex = line.removePrefix("weekIndex=").toInt()
                line.startsWith("sessionIndex=") -> sessionIndex = line.removePrefix("sessionIndex=").toInt()
                else -> error("unknown line")
            }
        }
        require(days in 2..6)
        val profile = UserProfile(
            trainingDaysPerWeek = days,
            bodyWeightKg = body,
            availableEquipment = equipment,
            priorityExerciseIds = priorities,
            modeOverrides = modes,
            disabledExerciseIds = disabled,
            estimates = estimates,
            workingWeightsKg = weights,
            manualSubstitutions = substitutions,
        )
        val diary = Diary(
            workouts.map { workout ->
                workout.copy(exercises = workoutExercises[workout.id].orEmpty())
            },
        )
        val program = blockIndex?.let { index ->
            when (val assembled = WeekAssembler.assembleBlock(catalog, profile, index)) {
                is DomainResult.Ok -> assembled.value
                is DomainResult.Err -> null
            }
        }
        return AppSnapshot(
            catalog = catalog.all(),
            profile = profile,
            diary = diary,
            program = program,
            currentWeekIndex = weekIndex,
            currentSessionIndex = sessionIndex,
        )
    }
}

class LocalStore(
    initial: AppSnapshot = AppSnapshot(
        catalog = ExerciseCatalog().all(),
        profile = UserProfile(),
        diary = Diary(),
        program = null,
    ),
) {
    var snapshot: AppSnapshot = initial
        private set

    fun replace(next: AppSnapshot) {
        snapshot = next
    }

    fun saveBackup(): String = BackupCodec.encode(snapshot)

    fun restoreBackup(text: String): DomainResult<AppSnapshot> {
        val result = BackupCodec.decode(text, snapshot)
        if (result is DomainResult.Ok) {
            snapshot = result.value
        }
        return result
    }
}
