package com.pasa.lift.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pasa.lift.data.RoomSnapshotStore
import com.pasa.lift.domain.AppSnapshot
import com.pasa.lift.domain.BackupCodec
import com.pasa.lift.domain.CategoryLoad
import com.pasa.lift.domain.DomainResult
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.FatigueCost
import com.pasa.lift.domain.LiftEstimate
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PasaLiftEngine
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.ProgramReps
import com.pasa.lift.domain.ProfileRules
import com.pasa.lift.domain.RpeScale
import com.pasa.lift.domain.SessionProgress
import com.pasa.lift.domain.SetCompletion
import com.pasa.lift.domain.SetKind
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.UndoHistory
import com.pasa.lift.domain.UserProfile
import com.pasa.lift.domain.WeightAccounting
import com.pasa.lift.domain.WeightMath
import com.pasa.lift.domain.WorkoutDraft
import com.pasa.lift.domain.WorkoutLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiftUiState(
    val snapshot: AppSnapshot,
    val exercises: List<Exercise>,
    val message: String? = null,
    val loaded: Boolean = false,
    val canUndo: Boolean = false,
    val revision: Int = 0,
)

class PasaLiftViewModel(
    private val store: RoomSnapshotStore,
) : ViewModel() {
    private val engine = PasaLiftEngine()
    private val undoHistory = UndoHistory()
    private var revision = 0

    var state by mutableStateOf(
        LiftUiState(
            snapshot = engine.snapshot(),
            exercises = engine.catalog.withProfile(engine.profile),
        ),
    )
        private set

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { store.load() }
            engine.load(loaded)
            undoHistory.clear()
            if (engine.profile != loaded.profile) {
                persistAndPublish()
            } else {
                publish()
            }
            state = state.copy(loaded = true)
        }
    }

    fun clearMessage() {
        state = state.copy(message = null)
    }

    fun showMessage(text: String) {
        state = state.copy(message = text)
    }

    fun setDays(days: Int) = updateProfile(engine.profile.copy(trainingDaysPerWeek = days))

    fun setProgramWeeks(weeks: Int) {
        when (val result = ProfileRules.validateProgramWeeks(weeks)) {
            is DomainResult.Ok -> updateProfile(engine.profile.copy(programWeeks = weeks))
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun setBodyWeight(raw: String) {
        if (raw.isBlank()) {
            updateProfile(engine.profile.copy(bodyWeightKg = null), silent = true)
            return
        }
        if (WeightMath.isIncompleteKg(raw)) return
        val value = WeightMath.parseKg(raw)
        if (value == null || value < 0.0) {
            state = state.copy(message = "Вес тела должен быть числом не меньше 0.")
            return
        }
        updateProfile(engine.profile.copy(bodyWeightKg = value), silent = true)
    }

    fun togglePriority(exerciseId: String) {
        val current = engine.profile.priorityExerciseIds.toMutableList()
        if (exerciseId in current) {
            current.remove(exerciseId)
        } else if (current.size < 3) {
            current += exerciseId
        } else {
            state = state.copy(message = "Можно выбрать не больше трёх упражнений для развития силы.")
            return
        }
        if (current.isEmpty()) {
            updateProfile(engine.profile.copy(priorityExerciseIds = emptyList()))
            return
        }
        when (val result = ProfileRules.setPriorities(engine.catalog, engine.profile, current)) {
            is DomainResult.Ok -> updateProfile(result.value)
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun updatePersonalRecord(exerciseId: String, weightRaw: String, repsRaw: String, rpe: Double) {
        val exercise = engine.catalog.withProfile(engine.profile).firstOrNull { it.id == exerciseId } ?: return
        if (weightRaw.isBlank() || WeightMath.isIncompleteKg(weightRaw)) {
            publish()
            return
        }
        val parsed = WeightMath.validateInputKg(weightRaw)
        if (parsed is DomainResult.Err) {
            state = state.copy(message = parsed.message)
            return
        }
        val weight = (parsed as DomainResult.Ok).value
        val reps = repsRaw.toIntOrNull()
        if (reps == null) {
            publish()
            return
        }
        val rounded = WeightMath.roundDown(weight)
        val system = PredictedDailyMax.systemWeightKg(exercise, rounded, engine.profile.bodyWeightKg)
        val estimate = system?.let { PredictedDailyMax.estimate(it, reps, rpe) }
        if (estimate == null) {
            if (reps in 1..20) {
                publish()
            } else {
                state = state.copy(message = "Рекорд не посчитался. Нужны повторы 1–10 и RPE от 6 до 10.")
            }
            return
        }
        val estimates = engine.profile.estimates.toMutableMap()
        estimates[exerciseId] = ProfileRules.updatedRecordEstimate(
            current = estimates[exerciseId],
            exerciseId = exerciseId,
            recordMaxKg = estimate,
            weightKg = rounded,
            reps = reps,
            rpe = rpe,
        )
        updateProfile(engine.profile.copy(estimates = estimates), silent = true)
    }

    fun generateProgram(
        name: String,
        days: Int,
        weeks: Int,
        priorityIds: List<String>,
        excludedExerciseIds: Set<String>,
        weekLayout: com.pasa.lift.domain.WeekLayout = com.pasa.lift.domain.WeekLayout.DEFAULT,
        loadSchemes: Set<com.pasa.lift.domain.LoadScheme> = emptySet(),
        weekdays: List<Int> = emptyList(),
    ): Boolean {
        return when (val result = engine.generateProgram(name, days, weeks, priorityIds, excludedExerciseIds, weekLayout, loadSchemes, weekdays)) {
            is DomainResult.Ok -> {
                persistAndPublish(result.messages.firstOrNull() ?: "Программа «${result.value.name}» собрана.")
                true
            }
            is DomainResult.Err -> {
                state = state.copy(message = result.message)
                false
            }
        }
    }

    fun updateProgram(
        id: String,
        name: String,
        days: Int,
        weeks: Int,
        priorityIds: List<String>,
        excludedExerciseIds: Set<String>,
        weekLayout: com.pasa.lift.domain.WeekLayout,
        loadSchemes: Set<com.pasa.lift.domain.LoadScheme>,
        weekdays: List<Int>,
    ): Boolean {
        val before = engine.snapshot()
        return when (
            val result = engine.updateProgram(id, name, days, weeks, priorityIds, excludedExerciseIds, weekLayout, loadSchemes, weekdays)
        ) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish(result.messages.firstOrNull() ?: "Программа сохранена. Выполненные дни не изменены.")
                true
            }
            is DomainResult.Err -> {
                state = state.copy(message = result.message)
                false
            }
        }
    }

    fun copyProgram(id: String, name: String): Boolean {
        val before = engine.snapshot()
        return when (val result = engine.copyProgram(id, name)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Программа «${result.value.name}» скопирована.")
                true
            }
            is DomainResult.Err -> {
                state = state.copy(message = result.message)
                false
            }
        }
    }

    fun selectProgram(id: String) {
        when (val result = engine.selectProgram(id)) {
            is DomainResult.Ok -> persistAndPublish()
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun deleteProgram(id: String, confirmed: Boolean) {
        val before = engine.snapshot()
        when (val result = engine.deleteProgram(id, confirmed)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Программа удалена.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun renameProgram(id: String, name: String) {
        val before = engine.snapshot()
        when (val result = engine.renameProgram(id, name)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Программа переименована.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun saveWorkoutDraft(draft: WorkoutDraft) {
        undoHistory.pushDraft(
            engine.snapshot(),
            "${draft.programId}:${draft.weekIndex}:${draft.sessionIndex}",
        )
        engine.saveWorkoutDraft(draft)
        val snapshot = engine.snapshot()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(snapshot) }
        }
        state = state.copy(
            snapshot = snapshot,
            exercises = engine.catalog.withProfile(engine.profile),
            canUndo = undoHistory.canUndo,
        )
    }

    fun setDisabled(exerciseId: String, disabled: Boolean) {
        when (val result = ProfileRules.setDisabled(engine.catalog, engine.profile, exerciseId, disabled)) {
            is DomainResult.Ok -> updateProfile(result.value)
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun changeMode(exerciseId: String, mode: TrainingMode) {
        when (val result = ProfileRules.changeMode(engine.catalog, engine.profile, exerciseId, mode)) {
            is DomainResult.Ok -> updateProfile(result.value)
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun addCustom(name: String, pattern: MovementPattern, mode: TrainingMode, accounting: WeightAccounting) {
        when (
            val result = engine.catalog.addCustom(
                name = name,
                pattern = pattern,
                defaultMode = mode,
                fatigueCost = FatigueCost.LOW,
                accounting = accounting,
            )
        ) {
            is DomainResult.Ok -> persistAndPublish("Упражнение добавлено.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun renameCustom(id: String, name: String) {
        when (val result = engine.catalog.renameCustom(id, name)) {
            is DomainResult.Ok -> persistAndPublish("Упражнение переименовано.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun setProgramReps(id: String, min: Int, max: Int) {
        val range = ProgramReps.sanitize(min, max)
        if (range == null) {
            state = state.copy(message = "Повторы должны быть от 1 до 20.")
            return
        }
        val current = engine.catalog.get(id) ?: return
        if (!current.mandatory) {
            when (val result = engine.catalog.updateProgramReps(id, range.min, range.max)) {
                is DomainResult.Err -> {
                    state = state.copy(message = result.message)
                    return
                }
                is DomainResult.Ok -> Unit
            }
        }
        val next = engine.profile.programRepRanges.toMutableMap()
        val base = engine.catalog.get(id) ?: current
        if (base.programRepsMin == range.min && base.programRepsMax == range.max) {
            next.remove(id)
        } else {
            next[id] = range
        }
        updateProfile(engine.profile.copy(programRepRanges = next), silent = true)
    }

    fun updateCustomCategories(id: String, categories: List<CategoryLoad>) {
        when (val result = engine.catalog.updateCustomCategories(id, categories)) {
            is DomainResult.Ok -> {
                val next = engine.profile.customCategories.toMutableMap()
                next[id] = result.value.categories
                updateProfile(engine.profile.copy(customCategories = next), silent = true)
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun deleteCustom(id: String, confirmed: Boolean) {
        when (val result = engine.catalog.deleteCustom(id, confirmed)) {
            is DomainResult.Ok -> persistAndPublish("Упражнение удалено.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun replaceExercise(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int, replacementId: String) {
        val before = engine.snapshot()
        when (val result = engine.replaceExercise(weekIndex, sessionIndex, exerciseIndex, replacementId)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish(result.value.messages.lastOrNull() ?: "Упражнение заменено.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun removeSet(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int, setIndex: Int) {
        val before = engine.snapshot()
        when (val result = engine.removeSet(weekIndex, sessionIndex, exerciseIndex, setIndex)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish(result.value.messages.lastOrNull() ?: "Подход убран.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun moveExercise(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int, direction: Int) {
        val before = engine.snapshot()
        when (val result = engine.moveExercise(weekIndex, sessionIndex, exerciseIndex, direction)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish(result.value.messages.lastOrNull())
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun addExercise(weekIndex: Int, sessionIndex: Int, exerciseId: String) {
        val before = engine.snapshot()
        when (val result = engine.addExercise(weekIndex, sessionIndex, exerciseId)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Упражнение добавлено.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun addPlannedSet(weekIndex: Int, sessionIndex: Int, exerciseIndex: Int) {
        val before = engine.snapshot()
        when (val result = engine.addPlannedSet(weekIndex, sessionIndex, exerciseIndex)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Подход добавлен.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun updatePlannedSet(
        weekIndex: Int,
        sessionIndex: Int,
        exerciseIndex: Int,
        setIndex: Int,
        reps: Int?,
        targetRpe: Double?,
        weightKg: Double?,
        addedWeightKg: Double?,
    ) {
        when (val result = engine.updatePlannedSet(weekIndex, sessionIndex, exerciseIndex, setIndex, reps, targetRpe, weightKg, addedWeightKg)) {
            is DomainResult.Ok -> persistAndPublish(null)
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun previewWorkout(logged: List<LoggedExercise>): List<String> {
        return engine.previewWorkout(logged)
    }

    fun correctWorkout(id: String, exercises: List<LoggedExercise>, note: String?) {
        val before = engine.snapshot()
        when (val result = engine.correctWorkout(id, exercises, note)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Запись исправлена, максимумы пересчитаны.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun shiftDay(weekIndex: Int, sessionIndex: Int, weekday: Int) {
        val before = engine.snapshot()
        when (val result = engine.shiftDay(weekIndex, sessionIndex, weekday)) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish(result.value.messages.lastOrNull() ?: "День сдвинут.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun completeWorkout(note: String, logged: List<LoggedExercise>) {
        val week = engine.currentWeek() ?: run {
            state = state.copy(message = "Сначала соберите программу.")
            return
        }
        val session = week.sessions.getOrNull(engine.currentSessionIndex)
        val unfinished = logged.any { exercise -> exercise.sets.any { !it.completed } } ||
            logged.any { it.sets.isEmpty() }
        if (unfinished) {
            state = state.copy(message = "Отметьте все подходы галочкой, иначе тренировка не засчитывается.")
            return
        }
        val missingWeight = logged.any { exercise -> exercise.sets.any { !SetCompletion.canMarkCompleted(it) } }
        if (missingWeight) {
            state = state.copy(message = SetCompletion.missingWeightMessage())
            return
        }
        val strengthTopMissing = logged.any { exercise ->
            val planned = session?.exercises?.firstOrNull { it.exerciseId == exercise.exerciseId }
            planned?.mode == TrainingMode.STRENGTH &&
                exercise.sets.any { it.kind == SetKind.TOP && it.rpe == null }
        }
        if (strengthTopMissing) {
            state = state.copy(message = "На верхнем подходе силового упражнения нужен RPE.")
            return
        }
        val program = engine.snapshot().activeProgram
        when (
            val allowed = SessionProgress.canComplete(
                program = program,
                diary = engine.diary,
                weekIndex = engine.currentWeekIndex,
                sessionIndex = engine.currentSessionIndex,
            )
        ) {
            is DomainResult.Err -> {
                state = state.copy(message = allowed.message)
                return
            }
            is DomainResult.Ok -> Unit
        }
        undoHistory.push(engine.snapshot())
        val recovered = engine.recordWorkout(
            WorkoutLog(
                id = "w_${System.currentTimeMillis()}",
                weekIndex = engine.currentWeekIndex,
                sessionIndex = engine.currentSessionIndex,
                completed = true,
                exercises = logged,
                note = note.ifBlank { null },
                programId = engine.activeProgramId,
            ),
        )
        persistAndPublish(recovered.messages.firstOrNull() ?: "Тренировка записана.")
    }

    fun startNextBlock() {
        val before = engine.snapshot()
        when (val result = engine.startNextBlock()) {
            is DomainResult.Ok -> {
                undoHistory.push(before)
                persistAndPublish("Собран следующий блок. Выполненные дни прошлого блока остаются в истории.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun clearManualSubstitution(fromId: String) {
        val before = engine.snapshot()
        engine.clearManualSubstitution(fromId)
        undoHistory.push(before)
        persistAndPublish("Замена снята.")
    }

    fun missWorkout() {
        undoHistory.push(engine.snapshot())
        val recovered = engine.missCurrentSession()
        persistAndPublish(recovered.messages.firstOrNull() ?: "Тренировка пропущена.")
    }

    fun undo() {
        val previous = undoHistory.pop() ?: return
        engine.load(previous)
        revision += 1
        persistAndPublish("Действие отменено.")
    }

    fun exportBackup(): String = BackupCodec.encode(engine.snapshot())

    fun importBackup(text: String) {
        when (val result = BackupCodec.decode(text, engine.snapshot())) {
            is DomainResult.Ok -> {
                engine.load(result.value)
                undoHistory.clear()
                persistAndPublish("Резервная копия восстановлена.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun currentEngine(): PasaLiftEngine = engine

    private fun updateProfile(profile: UserProfile, silent: Boolean = false) {
        when (val result = engine.updateProfile(profile)) {
            is DomainResult.Ok -> persistAndPublish(if (silent) null else null)
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    private fun persistAndPublish(message: String? = null) {
        val snapshot = engine.snapshot()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(snapshot) }
        }
        publish(message)
    }

    private fun publish(message: String? = state.message) {
        state = LiftUiState(
            snapshot = engine.snapshot(),
            exercises = engine.catalog.withProfile(engine.profile),
            message = message,
            loaded = true,
            canUndo = undoHistory.canUndo,
            revision = revision,
        )
    }
}
