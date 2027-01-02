package com.pasa.lift.domain

object BackupCodec {
    private const val HEADER_V1 = "PASALIFT_BACKUP_V1"
    private const val HEADER_V2 = "PASALIFT_BACKUP_V2"
    private const val HEADER_V3 = "PASALIFT_BACKUP_V3"
    private const val HEADER_V4 = "PASALIFT_BACKUP_V4"
    private const val HEADER_V5 = "PASALIFT_BACKUP_V5"
    private const val HEADER_V6 = "PASALIFT_BACKUP_V6"
    private const val HEADER_V7 = "PASALIFT_BACKUP_V7"
    private const val HEADER_V8 = "PASALIFT_BACKUP_V8"

    fun encode(snapshot: AppSnapshot): String {
        val lines = mutableListOf<String>()
        lines += HEADER_V8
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
        snapshot.profile.programRepRanges.forEach { (id, range) ->
            lines += "preps=$id:${range.min}:${range.max}"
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
                exercise.programRepsMin,
                exercise.programRepsMax,
            ).joinToString("|")
        }
        snapshot.diary.workouts.forEach { workout ->
            lines += "workout=${workout.id}|${workout.weekIndex}|${workout.sessionIndex}|${workout.completed}|${workout.extraWork}|${escape(workout.note.orEmpty())}|${workout.programId.orEmpty()}|${workout.loggedAtMillis ?: ""}|${workout.blockIndex}"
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
                        logged.planned,
                    ).joinToString("|")
                }
            }
        }
        snapshot.programs.forEach { named ->
            val program = named.block
            lines += listOf(
                "named",
                named.id,
                escape(named.name),
                program.blockIndex,
                program.weekCount,
                named.currentWeekIndex,
                named.currentSessionIndex,
                named.easierNextWeek,
            ).joinToString("|")
            lines += "pdays=${named.trainingDaysPerWeek}"
            lines += "pweeks=${named.programWeeks}"
            lines += "ppriorities=${named.priorityExerciseIds.joinToString(",")}"
            lines += "pexcluded=${named.excludedExerciseIds.joinToString(",")}"
            lines += "playout=${ProgramSchemes.layoutId(named.weekLayout)}"
            lines += "pschemes=${ProgramSchemes.encodeSchemes(named.loadSchemes)}"
            lines += "pweekdays=${named.weekdays.joinToString(",")}"
            program.weeks.forEach { week ->
                lines += "week=${week.weekInBlock}|${week.calibrationOnly}|${week.weekNumber}"
                week.messages.forEach { message ->
                    lines += "weekmsg=${escape(message)}"
                }
                week.sessions.forEach { session ->
                    lines += "session=${session.index}|${session.weekday}|${session.manuallyEdited}"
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
        snapshot.activeProgramId?.let { lines += "active=$it" }
        snapshot.workoutDrafts.forEach { draft ->
            lines += listOf(
                "draft",
                draft.programId,
                draft.weekIndex,
                draft.sessionIndex,
                escape(draft.note),
                escape(draft.extraName),
            ).joinToString("|")
            draft.exercises.forEach { logged ->
                logged.sets.forEach { set ->
                    lines += encodeDraftSet(draft.programId, logged.exerciseId, logged.planned, set)
                }
            }
            draft.extraSets.forEach { set ->
                lines += encodeDraftSet(draft.programId, "extra", false, set)
            }
        }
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
        require(
            header == HEADER_V1 || header == HEADER_V2 || header == HEADER_V3 ||
                header == HEADER_V4 || header == HEADER_V5 || header == HEADER_V6 ||
                header == HEADER_V7 || header == HEADER_V8,
        )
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
        val programRepRanges = mutableMapOf<String, ProgramRepRange>()
        val workouts = mutableListOf<WorkoutLog>()
        val workoutExercises = mutableMapOf<String, MutableList<LoggedExercise>>()
        var blockIndex: Int? = null
        var storedProgram = false
        var weekCount = ProgramRules.DEFAULT_WEEKS
        val weeks = mutableListOf<TrainingWeek>()
        val namedPrograms = mutableListOf<TrainingProgram>()
        var currentNamed: NamedBuilder? = null
        var currentWeek: WeekBuilder? = null
        var currentSession: SessionBuilder? = null
        var currentExercise: ExerciseBuilder? = null
        var weekIndex = 0
        var sessionIndex = 0
        var easier = false
        var activeProgramId: String? = null
        val drafts = mutableListOf<WorkoutDraft>()
        val draftExercises = mutableMapOf<String, MutableList<LoggedExercise>>()
        val draftExtra = mutableMapOf<String, MutableList<LoggedSet>>()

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
            currentNamed?.weeks?.add(week.build())
            currentWeek = null
        }

        fun flushNamed() {
            flushWeek()
            val named = currentNamed ?: return
            namedPrograms += named.build()
            currentNamed = null
            weeks.clear()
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
                line.startsWith("preps=") -> {
                    val parts = line.removePrefix("preps=").split(":")
                    val range = ProgramReps.sanitize(parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: 0)
                    if (parts.isNotEmpty() && range != null) {
                        programRepRanges[parts[0]] = range
                    }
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
                                programRepsMin = parts.getOrNull(8)?.toIntOrNull()
                                    ?: ProgramReps.forMode(TrainingMode.valueOf(parts[4])).first,
                                programRepsMax = parts.getOrNull(9)?.toIntOrNull()
                                    ?: ProgramReps.forMode(TrainingMode.valueOf(parts[4])).second,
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
                        programId = parts.getOrNull(6)?.ifBlank { null },
                        loggedAtMillis = parts.getOrNull(7)?.ifBlank { null }?.toLongOrNull(),
                        blockIndex = parts.getOrNull(8)?.toIntOrNull() ?: 1,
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
                    val planned = parts.getOrNull(11)?.ifBlank { null }?.toBoolean() ?: true
                    val list = workoutExercises.getValue(workoutId)
                    val existing = list.indexOfFirst { it.exerciseId == exerciseId && it.planned == planned }
                    if (existing >= 0) {
                        val current = list[existing]
                        list[existing] = current.copy(sets = current.sets + set)
                    } else {
                        list += LoggedExercise(exerciseId, listOf(set), planned = planned)
                    }
                }
                line.startsWith("block=") -> blockIndex = line.removePrefix("block=").toInt()
                line.startsWith("named|") -> {
                    flushNamed()
                    storedProgram = true
                    val parts = splitFields(line)
                    currentNamed = NamedBuilder(
                        id = parts[1],
                        name = unescape(parts[2]),
                        blockIndex = parts[3].toInt(),
                        weekCount = parts[4].toInt(),
                        currentWeekIndex = parts.getOrNull(5)?.toInt() ?: 0,
                        currentSessionIndex = parts.getOrNull(6)?.toInt() ?: 0,
                        easierNextWeek = parts.getOrNull(7)?.toBoolean() ?: false,
                    )
                    blockIndex = currentNamed?.blockIndex
                    weekCount = currentNamed?.weekCount ?: ProgramRules.DEFAULT_WEEKS
                }
                line.startsWith("pdays=") -> {
                    currentNamed?.trainingDaysPerWeek = line.removePrefix("pdays=").toInt()
                }
                line.startsWith("pweeks=") -> {
                    currentNamed?.programWeeks = line.removePrefix("pweeks=").toInt()
                }
                line.startsWith("ppriorities=") -> {
                    currentNamed?.priorityExerciseIds =
                        line.removePrefix("ppriorities=").split(",").filter { it.isNotBlank() }
                }
                line.startsWith("pexcluded=") -> {
                    currentNamed?.excludedExerciseIds =
                        line.removePrefix("pexcluded=").split(",").filter { it.isNotBlank() }.toSet()
                }
                line.startsWith("playout=") -> {
                    currentNamed?.weekLayout = ProgramSchemes.parseLayout(line.removePrefix("playout="))
                }
                line.startsWith("pschemes=") -> {
                    currentNamed?.loadSchemes = ProgramSchemes.parseSchemes(line.removePrefix("pschemes="))
                }
                line.startsWith("pweekdays=") -> {
                    currentNamed?.weekdays = line.removePrefix("pweekdays=").split(",").mapNotNull { it.toIntOrNull() }
                }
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
                    currentSession = SessionBuilder(
                        parts[0].toInt(),
                        parts[1].toInt(),
                        parts.getOrNull(2)?.toBoolean() ?: false,
                    )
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
                line.startsWith("active=") -> activeProgramId = line.removePrefix("active=").ifBlank { null }
                line.startsWith("draft|") -> {
                    val parts = splitFields(line)
                    val programId = parts[1]
                    drafts += WorkoutDraft(
                        programId = programId,
                        weekIndex = parts[2].toInt(),
                        sessionIndex = parts[3].toInt(),
                        note = unescape(parts.getOrNull(4).orEmpty()),
                        extraName = unescape(parts.getOrNull(5).orEmpty()),
                    )
                    draftExercises[programId] = mutableListOf()
                    draftExtra[programId] = mutableListOf()
                }
                line.startsWith("draftset|") -> {
                    val parts = splitFields(line)
                    val programId = parts[1]
                    val exerciseId = parts[2]
                    val planned = parts[3].toBoolean()
                    val set = LoggedSet(
                        kind = SetKind.valueOf(parts[4]),
                        weightKg = parts[5].ifBlank { null }?.toDouble(),
                        addedWeightKg = parts[6].ifBlank { null }?.toDouble(),
                        reps = parts[7].ifBlank { null }?.toInt(),
                        rpe = parts[8].ifBlank { null }?.toDouble(),
                        completed = parts.getOrNull(9)?.ifBlank { null }?.toBoolean() ?: false,
                    )
                    if (exerciseId == "extra") {
                        draftExtra.getOrPut(programId) { mutableListOf() } += set
                    } else {
                        val list = draftExercises.getOrPut(programId) { mutableListOf() }
                        val existing = list.indexOfFirst { it.exerciseId == exerciseId }
                        if (existing >= 0) {
                            val current = list[existing]
                            list[existing] = current.copy(sets = current.sets + set)
                        } else {
                            list += LoggedExercise(exerciseId, listOf(set), planned = planned)
                        }
                    }
                }
                else -> error("unknown line")
            }
        }
        flushNamed()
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
            programRepRanges = programRepRanges,
        )
        val diary = Diary(
            workouts.map { workout ->
                workout.copy(exercises = workoutExercises[workout.id].orEmpty())
            },
        )
        val programs = when {
            namedPrograms.isNotEmpty() -> namedPrograms.map { program ->
                program.copy(
                    trainingDaysPerWeek = if (program.trainingDaysPerWeek in 2..6) {
                        program.trainingDaysPerWeek
                    } else {
                        days
                    },
                    programWeeks = ProgramEditorRules.storedWeeks(program),
                    priorityExerciseIds = program.priorityExerciseIds.ifEmpty { priorities },
                )
            }
            storedProgram && weeks.isNotEmpty() -> listOf(
                TrainingProgram(
                    id = "legacy",
                    name = "Программа",
                    block = ProgramBlock(blockIndex ?: 1, weeks, weekCount.coerceAtLeast(weeks.size)),
                    currentWeekIndex = weekIndex,
                    currentSessionIndex = sessionIndex,
                    easierNextWeek = easier,
                    trainingDaysPerWeek = days,
                    programWeeks = weekCount.coerceAtLeast(weeks.size),
                    priorityExerciseIds = priorities,
                ),
            )
            blockIndex != null -> when (val assembled = WeekAssembler.assembleBlock(catalog, profile, blockIndex ?: 1)) {
                is DomainResult.Ok -> listOf(
                    TrainingProgram(
                        id = "legacy",
                        name = "Программа",
                        block = assembled.value,
                        currentWeekIndex = weekIndex,
                        currentSessionIndex = sessionIndex,
                        easierNextWeek = easier,
                        trainingDaysPerWeek = days,
                        programWeeks = assembled.value.weekCount,
                        priorityExerciseIds = priorities,
                    ),
                )
                is DomainResult.Err -> emptyList()
            }
            else -> emptyList()
        }
        return AppSnapshot(
            catalog = catalog.all(),
            profile = profile,
            diary = diary,
            programs = programs,
            activeProgramId = activeProgramId ?: programs.firstOrNull()?.id,
            workoutDrafts = drafts.map { draft ->
                draft.copy(
                    exercises = draftExercises[draft.programId].orEmpty(),
                    extraSets = draftExtra[draft.programId].orEmpty(),
                )
            }.filter { draft -> programs.any { it.id == draft.programId } },
        )
    }

    private fun encodeDraftSet(programId: String, exerciseId: String, planned: Boolean, set: LoggedSet): String {
        return listOf(
            "draftset",
            programId,
            exerciseId,
            planned,
            set.kind.name,
            set.weightKg ?: "",
            set.addedWeightKg ?: "",
            set.reps ?: "",
            set.rpe ?: "",
            set.completed,
        ).joinToString("|")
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

    private class NamedBuilder(
        val id: String,
        val name: String,
        val blockIndex: Int,
        val weekCount: Int,
        val currentWeekIndex: Int,
        val currentSessionIndex: Int,
        val easierNextWeek: Boolean,
        var trainingDaysPerWeek: Int = 0,
        var programWeeks: Int = 0,
        var priorityExerciseIds: List<String> = emptyList(),
        var excludedExerciseIds: Set<String> = emptySet(),
        var weekLayout: WeekLayout = WeekLayout.DEFAULT,
        var loadSchemes: Set<LoadScheme> = emptySet(),
        var weekdays: List<Int> = emptyList(),
        val weeks: MutableList<TrainingWeek> = mutableListOf(),
    ) {
        fun build() = TrainingProgram(
            id = id,
            name = name,
            block = ProgramBlock(blockIndex, weeks.toList(), weekCount.coerceAtLeast(weeks.size)),
            currentWeekIndex = currentWeekIndex,
            currentSessionIndex = currentSessionIndex,
            easierNextWeek = easierNextWeek,
            trainingDaysPerWeek = trainingDaysPerWeek,
            programWeeks = programWeeks,
            priorityExerciseIds = priorityExerciseIds,
            excludedExerciseIds = excludedExerciseIds,
            weekLayout = weekLayout,
            loadSchemes = loadSchemes,
            weekdays = weekdays.ifEmpty { weeks.firstOrNull()?.sessions?.map { it.weekday }.orEmpty() },
        )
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
        val manuallyEdited: Boolean = false,
        val exercises: MutableList<PlannedExercise> = mutableListOf(),
    ) {
        fun build() = TrainingSession(index, weekday, exercises.toList(), manuallyEdited)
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
        programs = emptyList(),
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
