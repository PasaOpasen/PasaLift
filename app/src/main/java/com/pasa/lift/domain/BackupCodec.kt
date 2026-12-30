package com.pasa.lift.domain

object BackupCodec {
    private const val HEADER_V1 = "PASALIFT_BACKUP_V1"
    private const val HEADER_V2 = "PASALIFT_BACKUP_V2"
    private const val HEADER_V3 = "PASALIFT_BACKUP_V3"

    fun encode(snapshot: AppSnapshot): String {
        val lines = mutableListOf<String>()
        lines += HEADER_V3
        lines += "days=${snapshot.profile.trainingDaysPerWeek}"
        lines += "programWeeks=${snapshot.profile.programWeeks}"
        lines += "body=${snapshot.profile.bodyWeightKg ?: ""}"
        lines += "priorities=${snapshot.profile.priorityExerciseIds.joinToString(",")}"
        lines += "disabled=${snapshot.profile.disabledExerciseIds.joinToString(",")}"
        snapshot.profile.modeOverrides.forEach { (id, mode) ->
            lines += "mode=$id:${mode.name}"
        }
        snapshot.profile.estimates.forEach { (id, estimate) ->
            lines += "e1rm=$id:${estimate.predictedMaxKg}:${estimate.consecutiveDrops}:${estimate.recordWeightKg ?: ""}:${estimate.recordReps ?: ""}:${estimate.recordRpe}"
        }
        snapshot.profile.workingWeightsKg.forEach { (id, weight) ->
            lines += "work=$id:$weight"
        }
        snapshot.profile.manualSubstitutions.forEach { substitution ->
            lines += "sub=${substitution.fromExerciseId}:${substitution.toExerciseId}"
        }
        snapshot.profile.customCategories.forEach { (id, categories) ->
            lines += "cats=$id:${encodeCategories(categories)}"
        }
        snapshot.catalog.filterNot { it.mandatory }.forEach { exercise ->
            lines += listOf(
                "custom",
                exercise.id,
                escape(exercise.name),
                exercise.pattern.name,
                exercise.defaultMode.name,
                exercise.fatigueCost.name,
                exercise.accounting.name,
                encodeCategories(exercise.categories),
            ).joinToString("|")
        }
        snapshot.diary.workouts.forEach { workout ->
            lines += "workout=${workout.id}|${workout.weekIndex}|${workout.sessionIndex}|${workout.completed}|${workout.extraWork}|${escape(workout.note.orEmpty())}"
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
                        set.completed,
                    ).joinToString("|")
                }
            }
        }
        snapshot.program?.let { program ->
            lines += "program=${program.blockIndex}|${program.weekCount}"
            program.weeks.forEach { week ->
                lines += "week=${week.weekInBlock}|${week.calibrationOnly}|${week.weekNumber}"
                week.messages.forEach { message ->
                    lines += "weekmsg=${escape(message)}"
                }
                week.sessions.forEach { session ->
                    lines += "session=${session.index}|${session.weekday}"
                    session.exercises.forEach { exercise ->
                        lines += listOf(
                            "pex",
                            exercise.exerciseId,
                            escape(exercise.name),
                            exercise.pattern.name,
                            exercise.mode.name,
                            exercise.role.name,
                            exercise.rest.minSeconds,
                            exercise.rest.maxSeconds,
                            exercise.rest.prescribedSeconds,
                            exercise.substitutedFromId.orEmpty(),
                            escape(exercise.substitutedFromName.orEmpty()),
                        ).joinToString("|")
                        exercise.sets.forEach { set ->
                            lines += listOf(
                                "pset",
                                set.kind.name,
                                set.reps ?: "",
                                set.repsMin ?: "",
                                set.repsMax ?: "",
                                set.targetRpe ?: "",
                                set.weightKg ?: "",
                                set.addedWeightKg ?: "",
                                set.durationSeconds ?: "",
                            ).joinToString("|")
                        }
                    }
                }
            }
        }
        lines += "weekIndex=${snapshot.currentWeekIndex}"
        lines += "sessionIndex=${snapshot.currentSessionIndex}"
        lines += "easier=${snapshot.easierNextWeek}"
        return lines.joinToString("\n")
    }

    fun decode(text: String, current: AppSnapshot): DomainResult<AppSnapshot> {
        return try {
            DomainResult.Ok(parse(text))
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
        require(lines.isNotEmpty())
        val header = lines.first()
        require(header == HEADER_V1 || header == HEADER_V2 || header == HEADER_V3)
        val catalog = ExerciseCatalog()
        var days = 3
        var programWeeks = ProgramRules.DEFAULT_WEEKS
        var body: Double? = null
        var priorities = emptyList<String>()
        var disabled = emptySet<String>()
        val modes = mutableMapOf<String, TrainingMode>()
        val estimates = mutableMapOf<String, LiftEstimate>()
        val weights = mutableMapOf<String, Double>()
        val substitutions = mutableListOf<ManualSubstitution>()
        val customCategories = mutableMapOf<String, List<CategoryLoad>>()
        val workouts = mutableListOf<WorkoutLog>()
        val workoutExercises = mutableMapOf<String, MutableList<LoggedExercise>>()
        var blockIndex: Int? = null
        var storedProgram = false
        var weekCount = ProgramRules.DEFAULT_WEEKS
        val weeks = mutableListOf<TrainingWeek>()
        var currentWeek: WeekBuilder? = null
        var currentSession: SessionBuilder? = null
        var currentExercise: ExerciseBuilder? = null
        var weekIndex = 0
        var sessionIndex = 0
        var easier = false

        fun flushExercise() {
            val exercise = currentExercise ?: return
            currentSession?.exercises?.add(exercise.build())
            currentExercise = null
        }

        fun flushSession() {
            flushExercise()
            val session = currentSession ?: return
            currentWeek?.sessions?.add(session.build())
            currentSession = null
        }

        fun flushWeek() {
            flushSession()
            val week = currentWeek ?: return
            weeks += week.build()
            currentWeek = null
        }

        lines.drop(1).forEach { line ->
            when {
                line.startsWith("days=") -> days = line.removePrefix("days=").toInt()
                line.startsWith("programWeeks=") -> programWeeks = line.removePrefix("programWeeks=").toInt()
                line.startsWith("body=") -> body = line.removePrefix("body=").ifBlank { null }?.toDouble()
                line.startsWith("equipment=") -> Unit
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
                    estimates[parts[0]] = LiftEstimate(
                        exerciseId = parts[0],
                        predictedMaxKg = parts[1].toDouble(),
                        consecutiveDrops = parts[2].toInt(),
                        recordWeightKg = parts.getOrNull(3)?.ifBlank { null }?.toDouble(),
                        recordReps = parts.getOrNull(4)?.ifBlank { null }?.toInt(),
                        recordRpe = parts.getOrNull(5)?.ifBlank { null }?.toDouble() ?: RpeScale.DEFAULT,
                    )
                }
                line.startsWith("work=") -> {
                    val parts = line.removePrefix("work=").split(":")
                    weights[parts[0]] = parts[1].toDouble()
                }
                line.startsWith("sub=") -> {
                    val parts = line.removePrefix("sub=").split(":")
                    substitutions += ManualSubstitution(parts[0], parts[1])
                }
                line.startsWith("cats=") -> {
                    val raw = line.removePrefix("cats=")
                    val id = raw.substringBefore(":")
                    customCategories[id] = decodeCategories(raw.substringAfter(":", ""))
                }
                line.startsWith("custom|") -> {
                    val parts = splitFields(line)
                    val restored = if (parts.size >= 8 && parts[4] in TrainingMode.entries.map { it.name }) {
                        catalog.putRestoredCustom(
                            Exercise(
                                id = parts[1],
                                name = unescape(parts[2]),
                                pattern = MovementPattern.valueOf(parts[3]),
                                defaultMode = TrainingMode.valueOf(parts[4]),
                                currentMode = TrainingMode.valueOf(parts[4]),
                                fatigueCost = FatigueCost.valueOf(parts[5]),
                                accounting = WeightAccounting.valueOf(parts[6]),
                                mandatory = false,
                                categories = decodeCategories(parts.getOrNull(7).orEmpty()),
                            ),
                        )
                    } else {
                        catalog.putRestoredCustom(
                            Exercise(
                                id = parts[1],
                                name = unescape(parts[2]),
                                pattern = MovementPattern.valueOf(parts[3]),
                                defaultMode = TrainingMode.valueOf(parts[5]),
                                currentMode = TrainingMode.valueOf(parts[5]),
                                fatigueCost = FatigueCost.valueOf(parts[6]),
                                accounting = WeightAccounting.valueOf(parts[7]),
                                mandatory = false,
                            ),
                        )
                    }
                    require(restored is DomainResult.Ok)
                }
                line.startsWith("workout=") -> {
                    val parts = splitFields(line.removePrefix("workout="))
                    workouts += WorkoutLog(
                        id = parts[0],
                        weekIndex = parts[1].toInt(),
                        sessionIndex = parts[2].toInt(),
                        completed = parts[3].toBoolean(),
                        extraWork = parts[4].toBoolean(),
                        exercises = emptyList(),
                        note = unescape(parts.getOrNull(5).orEmpty()).ifBlank { null },
                    )
                    workoutExercises[parts[0]] = mutableListOf()
                }
                line.startsWith("set|") -> {
                    val parts = splitFields(line)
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
                        completed = parts.getOrNull(10)?.ifBlank { null }?.toBoolean() ?: false,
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
                line.startsWith("program=") -> {
                    storedProgram = true
                    val parts = splitFields(line.removePrefix("program="))
                    blockIndex = parts[0].toInt()
                    weekCount = parts.getOrNull(1)?.toInt() ?: ProgramRules.DEFAULT_WEEKS
                }
                line.startsWith("week=") -> {
                    flushWeek()
                    val parts = splitFields(line.removePrefix("week="))
                    currentWeek = WeekBuilder(
                        blockIndex = blockIndex ?: 1,
                        weekInBlock = parts[0].toInt(),
                        calibrationOnly = parts[1].toBoolean(),
                        weekNumber = parts.getOrNull(2)?.toInt() ?: parts[0].toInt(),
                    )
                }
                line.startsWith("weekmsg=") -> {
                    currentWeek?.messages?.add(unescape(line.removePrefix("weekmsg=")))
                }
                line.startsWith("session=") -> {
                    flushSession()
                    val parts = splitFields(line.removePrefix("session="))
                    currentSession = SessionBuilder(parts[0].toInt(), parts[1].toInt())
                }
                line.startsWith("pex|") -> {
                    flushExercise()
                    val parts = splitFields(line)
                    currentExercise = ExerciseBuilder(
                        exerciseId = parts[1],
                        name = unescape(parts[2]),
                        pattern = MovementPattern.valueOf(parts[3]),
                        mode = TrainingMode.valueOf(parts[4]),
                        role = ExerciseRole.valueOf(parts[5]),
                        rest = RestPrescription(parts[6].toInt(), parts[7].toInt(), parts[8].toInt()),
                        substitutedFromId = parts.getOrNull(9)?.ifBlank { null },
                        substitutedFromName = unescape(parts.getOrNull(10).orEmpty()).ifBlank { null },
                    )
                }
                line.startsWith("pset|") -> {
                    val parts = splitFields(line)
                    currentExercise?.sets?.add(
                        PlannedSet(
                            kind = SetKind.valueOf(parts[1]),
                            reps = parts[2].ifBlank { null }?.toInt(),
                            repsMin = parts[3].ifBlank { null }?.toInt(),
                            repsMax = parts[4].ifBlank { null }?.toInt(),
                            targetRpe = parts[5].ifBlank { null }?.toDouble(),
                            weightKg = parts[6].ifBlank { null }?.toDouble(),
                            addedWeightKg = parts[7].ifBlank { null }?.toDouble(),
                            durationSeconds = parts[8].ifBlank { null }?.toInt(),
                        ),
                    )
                }
                line.startsWith("weekIndex=") -> weekIndex = line.removePrefix("weekIndex=").toInt()
                line.startsWith("sessionIndex=") -> sessionIndex = line.removePrefix("sessionIndex=").toInt()
                line.startsWith("easier=") -> easier = line.removePrefix("easier=").toBoolean()
                else -> error("unknown line")
            }
        }
        flushWeek()
        require(days in 2..6)
        val profile = UserProfile(
            trainingDaysPerWeek = days,
            programWeeks = if (ProgramRules.isAllowedWeeks(programWeeks)) programWeeks else ProgramRules.DEFAULT_WEEKS,
            bodyWeightKg = body,
            priorityExerciseIds = priorities,
            modeOverrides = modes,
            disabledExerciseIds = disabled,
            estimates = estimates,
            workingWeightsKg = weights,
            manualSubstitutions = substitutions,
            customCategories = customCategories,
        )
        val diary = Diary(
            workouts.map { workout ->
                workout.copy(exercises = workoutExercises[workout.id].orEmpty())
            },
        )
        val program = when {
            storedProgram && weeks.isNotEmpty() -> ProgramBlock(blockIndex ?: 1, weeks, weekCount.coerceAtLeast(weeks.size))
            blockIndex != null -> when (val assembled = WeekAssembler.assembleBlock(catalog, profile, blockIndex ?: 1)) {
                is DomainResult.Ok -> assembled.value
                is DomainResult.Err -> null
            }
            else -> null
        }
        return AppSnapshot(
            catalog = catalog.all(),
            profile = profile,
            diary = diary,
            program = program,
            currentWeekIndex = weekIndex,
            currentSessionIndex = sessionIndex,
            easierNextWeek = easier,
        )
    }

    private fun encodeCategories(categories: List<CategoryLoad>): String {
        return categories.joinToString(",") { "${it.category.name}:${it.influence.name}" }
    }

    private fun decodeCategories(raw: String): List<CategoryLoad> {
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { item ->
            val parts = item.split(":")
            if (parts.size != 2) return@mapNotNull null
            runCatching {
                CategoryLoad(ExerciseCategory.valueOf(parts[0]), InfluenceLevel.valueOf(parts[1]))
            }.getOrNull()
        }
    }

    private fun splitFields(line: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        line.forEach { char ->
            when {
                escaped -> {
                    current.append('\\')
                    current.append(char)
                    escaped = false
                }
                char == '\\' -> escaped = true
                char == '|' -> {
                    parts += current.toString()
                    current.clear()
                }
                else -> current.append(char)
            }
        }
        parts += current.toString()
        return parts
    }

    private fun escape(value: String): String = value.replace("\\", "\\\\").replace("|", "\\|")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var escaped = false
        value.forEach { char ->
            if (escaped) {
                out.append(char)
                escaped = false
            } else if (char == '\\') {
                escaped = true
            } else {
                out.append(char)
            }
        }
        return out.toString()
    }

    private class WeekBuilder(
        val blockIndex: Int,
        val weekInBlock: Int,
        val calibrationOnly: Boolean,
        val weekNumber: Int,
        val sessions: MutableList<TrainingSession> = mutableListOf(),
        val messages: MutableList<String> = mutableListOf(),
    ) {
        fun build() = TrainingWeek(blockIndex, weekInBlock, sessions.toList(), messages.toList(), calibrationOnly, weekNumber)
    }

    private class SessionBuilder(
        val index: Int,
        val weekday: Int,
        val exercises: MutableList<PlannedExercise> = mutableListOf(),
    ) {
        fun build() = TrainingSession(index, weekday, exercises.toList())
    }

    private class ExerciseBuilder(
        val exerciseId: String,
        val name: String,
        val pattern: MovementPattern,
        val mode: TrainingMode,
        val role: ExerciseRole,
        val rest: RestPrescription,
        val substitutedFromId: String?,
        val substitutedFromName: String?,
        val sets: MutableList<PlannedSet> = mutableListOf(),
    ) {
        fun build() = PlannedExercise(
            exerciseId = exerciseId,
            name = name,
            pattern = pattern,
            mode = mode,
            role = role,
            rest = rest,
            sets = sets.toList(),
            substitutedFromId = substitutedFromId,
            substitutedFromName = substitutedFromName,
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
