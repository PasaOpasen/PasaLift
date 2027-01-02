package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgramEditorTest {
    private fun readyProfile(): UserProfile {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        return UserProfile(
            trainingDaysPerWeek = 3,
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(MandatoryExercises.BENCH),
            estimates = estimates,
        )
    }

    @Test
    fun catalogDisabledExerciseCannotBeChosenInEditor() {
        val catalog = ExerciseCatalog()
        val profile = readyProfile().copy(
            disabledExerciseIds = setOf(MandatoryExercises.BENCH),
            priorityExerciseIds = emptyList(),
        )
        val bench = catalog.withProfile(profile).first { it.id == MandatoryExercises.BENCH }
        assertEquals("выключено в каталоге", ProgramEditorRules.catalogBlockReason(bench, profile))
        assertFalse(ProgramEditorRules.canInclude(bench, profile))
        assertEquals("выключено в каталоге", ProfileRules.priorityBlockReason(catalog, profile, MandatoryExercises.BENCH))
    }

    @Test
    fun exerciseWithoutPredictedMaxCannotBeChosenInEditor() {
        val catalog = ExerciseCatalog()
        val profile = UserProfile(bodyWeightKg = 80.0, priorityExerciseIds = emptyList())
        val bench = catalog.withProfile(profile).first { it.id == MandatoryExercises.BENCH }
        assertEquals("нет максимума", ProgramEditorRules.catalogBlockReason(bench, profile))
        assertEquals("нет максимума", ProfileRules.priorityBlockReason(catalog, profile, MandatoryExercises.BENCH))
        assertIs<DomainResult.Err>(ProfileRules.setPriorities(catalog, profile, listOf(MandatoryExercises.BENCH)))
    }

    @Test
    fun bodyweightExerciseNeedsBodyWeightForMax() {
        val catalog = ExerciseCatalog()
        val profile = readyProfile().copy(bodyWeightKg = null)
        val pullup = catalog.withProfile(profile).first { it.id == MandatoryExercises.PULLUP_PRONATED }
        assertEquals("нужен вес тела", ProgramEditorRules.catalogBlockReason(pullup, profile))
    }

    @Test
    fun generatedProgramKeepsEditorDaysPrioritiesAndExclusions() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Сила",
            days = 4,
            weeks = 8,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            excludedExerciseIds = setOf(MandatoryExercises.SQUAT_HACK),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        assertEquals(4, created.value.trainingDaysPerWeek)
        assertEquals(8, created.value.programWeeks)
        assertEquals(8, created.value.block.weekCount)
        assertEquals(8, created.value.block.weeks.size)
        assertEquals(listOf(MandatoryExercises.SQUAT_LOW_BAR), created.value.priorityExerciseIds)
        assertEquals(setOf(MandatoryExercises.SQUAT_HACK), created.value.excludedExerciseIds)
        assertEquals(4, created.value.block.weeks.first().sessions.size)
        val ids = created.value.block.weeks.flatMap { week -> week.sessions.flatMap { session -> session.exercises.map { it.exerciseId } } }
        assertFalse(MandatoryExercises.SQUAT_HACK in ids)
    }

    @Test
    fun excludedPriorityIsRejected() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Сила",
            days = 3,
            priorityIds = listOf(MandatoryExercises.BENCH),
            excludedExerciseIds = setOf(MandatoryExercises.BENCH),
        )
        assertIs<DomainResult.Err>(created)
    }

    @Test
    fun backupKeepsProgramEditorSettings() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram(
            name = "Сила",
            days = 5,
            weeks = 12,
            priorityIds = listOf(MandatoryExercises.DEADLIFT_CONVENTIONAL),
            excludedExerciseIds = setOf(MandatoryExercises.LEG_PRESS),
        )
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        val program = restored.value.programs.single()
        assertEquals(5, program.trainingDaysPerWeek)
        assertEquals(12, program.programWeeks)
        assertEquals(12, program.block.weekCount)
        assertEquals(listOf(MandatoryExercises.DEADLIFT_CONVENTIONAL), program.priorityExerciseIds)
        assertEquals(setOf(MandatoryExercises.LEG_PRESS), program.excludedExerciseIds)
    }

    @Test
    fun oldBackupWithoutProgramSettingsTakesProfileDaysAndPriorities() {
        val engine = PasaLiftEngine(profile = readyProfile().copy(trainingDaysPerWeek = 4))
        engine.generateProgram("Основная")
        val encoded = BackupCodec.encode(engine.snapshot())
            .replace("PASALIFT_BACKUP_V6", "PASALIFT_BACKUP_V5")
            .lineSequence()
            .filterNot {
                it.startsWith("pdays=") ||
                    it.startsWith("pweeks=") ||
                    it.startsWith("ppriorities=") ||
                    it.startsWith("pexcluded=")
            }
            .joinToString("\n")
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(4, restored.value.programs.single().trainingDaysPerWeek)
        assertEquals(4, restored.value.programs.single().programWeeks)
        assertEquals(listOf(MandatoryExercises.BENCH), restored.value.programs.single().priorityExerciseIds)
    }

    @Test
    fun invalidProgramLengthIsRejected() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(name = "Сила", weeks = 5)
        assertIs<DomainResult.Err>(created)
        assertTrue(engine.programs.isEmpty())
    }

    @Test
    fun oldProgramWithoutStoredWeeksTakesBlockLength() {
        val engine = PasaLiftEngine(profile = readyProfile().copy(programWeeks = 8))
        engine.generateProgram("Основная")
        val encoded = BackupCodec.encode(engine.snapshot())
            .lineSequence()
            .filterNot { it.startsWith("pweeks=") }
            .joinToString("\n")
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(8, restored.value.programs.single().programWeeks)
        assertEquals(8, restored.value.programs.single().block.weekCount)
    }

    @Test
    fun rebuildUsesProgramLengthNotLaterProfileDefault() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(name = "Сила", weeks = 8)
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        engine.updateProfile(engine.profile.copy(programWeeks = 4))
        assertEquals(8, engine.generationProfile().programWeeks)
        assertEquals(8, engine.program?.weekCount)
    }

    @Test
    fun deletedProgramReturnsAfterRestoringPreviousSnapshot() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram("Основная")
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        val before = engine.snapshot()
        assertIs<DomainResult.Ok<Unit>>(engine.deleteProgram(created.value.id, confirmed = true))
        assertTrue(engine.programs.isEmpty())
        engine.load(before)
        assertEquals(listOf("Основная"), engine.programs.map { it.name })
    }

    @Test
    fun timeExerciseDoesNotNeedPredictedMax() {
        val catalog = ExerciseCatalog()
        val added = catalog.addCustom("планка", MovementPattern.CORE, TrainingMode.CORE_SKILL, FatigueCost.LOW, WeightAccounting.TIME)
        assertIs<DomainResult.Ok<Exercise>>(added)
        val exercise = catalog.withProfile(UserProfile()).first { it.id == added.value.id }
        assertNull(ProgramEditorRules.catalogBlockReason(exercise, UserProfile()))
        assertTrue(ProgramEditorRules.canInclude(exercise, UserProfile()))
    }
}
