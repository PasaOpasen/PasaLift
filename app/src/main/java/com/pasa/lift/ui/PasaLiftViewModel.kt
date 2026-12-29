package com.pasa.lift.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pasa.lift.data.RoomSnapshotStore
import com.pasa.lift.domain.AppSnapshot
import com.pasa.lift.domain.BackupCodec
import com.pasa.lift.domain.DomainResult
import com.pasa.lift.domain.Equipment
import com.pasa.lift.domain.Exercise
import com.pasa.lift.domain.FatigueCost
import com.pasa.lift.domain.LiftEstimate
import com.pasa.lift.domain.LoggedExercise
import com.pasa.lift.domain.LoggedSet
import com.pasa.lift.domain.MovementPattern
import com.pasa.lift.domain.PasaLiftEngine
import com.pasa.lift.domain.PredictedDailyMax
import com.pasa.lift.domain.ProfileRules
import com.pasa.lift.domain.SetKind
import com.pasa.lift.domain.TrainingMode
import com.pasa.lift.domain.UserProfile
import com.pasa.lift.domain.WeightAccounting
import com.pasa.lift.domain.WorkoutLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiftUiState(
    val snapshot: AppSnapshot,
    val exercises: List<Exercise>,
    val message: String? = null,
    val loaded: Boolean = false,
)

class PasaLiftViewModel(
    private val store: RoomSnapshotStore,
) : ViewModel() {
    private val engine = PasaLiftEngine()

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
            publish()
            state = state.copy(loaded = true)
        }
    }

    fun clearMessage() {
        state = state.copy(message = null)
    }

    fun setDays(days: Int) = updateProfile(engine.profile.copy(trainingDaysPerWeek = days))

    fun setBodyWeight(raw: String) {
        val value = raw.replace(',', '.').toDoubleOrNull()
        updateProfile(engine.profile.copy(bodyWeightKg = value))
    }

    fun toggleEquipment(equipment: Equipment, enabled: Boolean) {
        val current = engine.profile.availableEquipment ?: Equipment.entries.toSet()
        val next = if (enabled) current + equipment else current - equipment
        updateProfile(engine.profile.copy(availableEquipment = next))
    }

    fun togglePriority(exerciseId: String) {
        val current = engine.profile.priorityExerciseIds.toMutableList()
        if (exerciseId in current) {
            current.remove(exerciseId)
        } else if (current.size < 3) {
            current += exerciseId
        } else {
            state = state.copy(message = "Можно выбрать не больше трёх приоритетов.")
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

    fun calibrate(exerciseId: String, weightRaw: String, repsRaw: String, rpeRaw: String) {
        val exercise = engine.catalog.withProfile(engine.profile).firstOrNull { it.id == exerciseId } ?: return
        val weight = weightRaw.replace(',', '.').toDoubleOrNull()
        val reps = repsRaw.toIntOrNull()
        val rpe = rpeRaw.replace(',', '.').toDoubleOrNull()
        if (weight == null || reps == null || rpe == null) {
            state = state.copy(message = "Для калибровки нужны вес, повторы и RPE.")
            return
        }
        val system = PredictedDailyMax.systemWeightKg(exercise, weight, engine.profile.bodyWeightKg)
        val estimate = system?.let { PredictedDailyMax.estimate(it, reps, rpe) }
        if (estimate == null) {
            state = state.copy(message = "Калибровка не посчиталась. Нужны повторы 1–10 и RPE от 6.5 до 10.")
            return
        }
        val estimates = engine.profile.estimates.toMutableMap()
        estimates[exerciseId] = LiftEstimate(exerciseId, estimate)
        updateProfile(engine.profile.copy(estimates = estimates))
    }

    fun generateProgram() {
        when (val result = engine.generateProgram()) {
            is DomainResult.Ok -> {
                persistAndPublish(result.messages.firstOrNull() ?: "Программа собрана.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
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

    fun addCustom(name: String, pattern: MovementPattern, mode: TrainingMode) {
        val accounting = if (pattern == MovementPattern.CORE) WeightAccounting.SIMPLE else WeightAccounting.EXTERNAL
        when (
            val result = engine.catalog.addCustom(
                name = name,
                pattern = pattern,
                equipment = emptySet(),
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

    fun deleteCustom(id: String, confirmed: Boolean) {
        when (val result = engine.catalog.deleteCustom(id, confirmed)) {
            is DomainResult.Ok -> persistAndPublish("Упражнение удалено.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun replaceExercise(sessionIndex: Int, exerciseIndex: Int, replacementId: String) {
        when (val result = engine.replaceExercise(sessionIndex, exerciseIndex, replacementId)) {
            is DomainResult.Ok -> persistAndPublish(result.value.messages.lastOrNull() ?: "Упражнение заменено.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun removeSet(sessionIndex: Int, exerciseIndex: Int, setIndex: Int) {
        when (val result = engine.removeSet(sessionIndex, exerciseIndex, setIndex)) {
            is DomainResult.Ok -> persistAndPublish(result.value.messages.lastOrNull() ?: "Подход убран.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun shiftDay(sessionIndex: Int, weekday: Int) {
        when (val result = engine.shiftDay(sessionIndex, weekday)) {
            is DomainResult.Ok -> persistAndPublish(result.value.messages.lastOrNull() ?: "День сдвинут.")
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun completeWorkout(note: String, logged: List<LoggedExercise>) {
        val week = engine.currentWeek() ?: run {
            state = state.copy(message = "Сначала соберите программу.")
            return
        }
        val session = week.sessions.getOrNull(engine.currentSessionIndex)
        val strengthTopMissing = logged.any { exercise ->
            val planned = session?.exercises?.firstOrNull { it.exerciseId == exercise.exerciseId }
            planned?.mode == TrainingMode.STRENGTH &&
                exercise.sets.any { it.kind == SetKind.TOP && it.rpe == null }
        }
        if (strengthTopMissing) {
            state = state.copy(message = "На верхнем подходе силового упражнения нужен RPE.")
            return
        }
        val recovered = engine.recordWorkout(
            WorkoutLog(
                id = "w_${System.currentTimeMillis()}",
                weekIndex = engine.currentWeekIndex,
                sessionIndex = engine.currentSessionIndex,
                completed = true,
                exercises = logged,
                note = note.ifBlank { null },
            ),
        )
        persistAndPublish(recovered.messages.firstOrNull() ?: "Тренировка записана.")
    }

    fun missWorkout() {
        val recovered = engine.missCurrentSession()
        persistAndPublish(recovered.messages.firstOrNull() ?: "Тренировка пропущена.")
    }

    fun exportBackup(): String = BackupCodec.encode(engine.snapshot())

    fun importBackup(text: String) {
        when (val result = BackupCodec.decode(text, engine.snapshot())) {
            is DomainResult.Ok -> {
                engine.load(result.value)
                persistAndPublish("Резервная копия восстановлена.")
            }
            is DomainResult.Err -> state = state.copy(message = result.message)
        }
    }

    fun currentEngine(): PasaLiftEngine = engine

    private fun updateProfile(profile: UserProfile) {
        when (val result = engine.updateProfile(profile)) {
            is DomainResult.Ok -> persistAndPublish()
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
        )
    }
}
