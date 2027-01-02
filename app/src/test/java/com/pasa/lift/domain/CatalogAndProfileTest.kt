package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CatalogAndProfileTest {
    @Test
    fun mandatoryCatalogContainsAgreedExercises() {
        val catalog = ExerciseCatalog()
        val names = catalog.all().map { it.name }.toSet()
        MandatoryExercises.names().forEach { name ->
            assertTrue(name in names, name)
        }
        assertEquals(19, catalog.all().count { it.mandatory })
        assertTrue(catalog.all().all { it.weightStepKg == 1.25 })
        val listed = CategoryRules.displayOrder.flatMap { category ->
            CategoryRules.exercisesInPrimaryGroup(catalog.all(), category)
        }
        assertEquals(catalog.all().map { it.id }.toSet(), listed.map { it.id }.toSet())
        assertEquals(listed.size, listed.map { it.id }.toSet().size)
        assertEquals(ExerciseCategory.POSTERIOR, catalog.require(MandatoryExercises.DEADLIFT_CONVENTIONAL).primaryCategory())
        assertEquals(ExerciseCategory.POSTERIOR, catalog.require(MandatoryExercises.RDL).primaryCategory())
    }

    @Test
    fun defaultModesMatchRequirements() {
        val byId = ExerciseCatalog().all().associateBy { it.id }
        assertEquals(TrainingMode.STRENGTH, byId.getValue(MandatoryExercises.SQUAT_LOW_BAR).defaultMode)
        assertEquals(TrainingMode.STRENGTH, byId.getValue(MandatoryExercises.DEADLIFT_CONVENTIONAL).defaultMode)
        assertEquals(TrainingMode.STRENGTH, byId.getValue(MandatoryExercises.BENCH).defaultMode)
        assertEquals(TrainingMode.STRENGTH, byId.getValue(MandatoryExercises.PULLUP_PRONATED).defaultMode)
        assertEquals(TrainingMode.STRENGTH, byId.getValue(MandatoryExercises.DIPS).defaultMode)
        assertEquals(TrainingMode.VARIATION, byId.getValue(MandatoryExercises.SQUAT_HIGH_BAR).defaultMode)
        assertEquals(TrainingMode.VOLUME, byId.getValue(MandatoryExercises.SQUAT_HACK).defaultMode)
        assertEquals(TrainingMode.VOLUME, byId.getValue(MandatoryExercises.LEG_PRESS).defaultMode)
        assertEquals(TrainingMode.VOLUME, byId.getValue(MandatoryExercises.LAT_PULLDOWN).defaultMode)
    }

    @Test
    fun jsonStoresProgramRepRangesAndCatalogOverrideApplies() {
        val catalog = ExerciseCatalog()
        val bench = catalog.require(MandatoryExercises.BENCH)
        assertEquals(2, bench.programRepsMin)
        assertEquals(10, bench.programRepsMax)
        val hack = catalog.require(MandatoryExercises.SQUAT_HACK)
        assertEquals(4, hack.programRepsMin)
        assertEquals(12, hack.programRepsMax)
        val overridden = catalog.withProfile(
            UserProfile(programRepRanges = mapOf(MandatoryExercises.BENCH to ProgramRepRange(4, 5))),
        ).first { it.id == MandatoryExercises.BENCH }
        assertEquals(4, overridden.programRepsMin)
        assertEquals(5, overridden.programRepsMax)
    }

    @Test
    fun narrowedRepRangeClampsGeneratedStrengthReps() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH).copy(programRepsMin = 8, programRepsMax = 10)
        val planned = SetPlanner.strengthSets(
            exercise = bench,
            predictedMaxKg = 120.0,
            bodyWeightKg = 80.0,
            weekInBlock = 1,
            priority = true,
            secondExposure = false,
            calibration = false,
        )
        val top = planned.first { it.kind == SetKind.TOP }
        assertEquals(8, top.reps)
        assertEquals(8, top.repsMin)
        assertEquals(10, top.repsMax)
        planned.filter { it.kind == SetKind.BACKOFF }.forEach { set ->
            assertEquals(8, set.reps)
        }
        val warmup = planned.filter { it.kind == SetKind.WARMUP }
        assertTrue(warmup.isNotEmpty())
        assertEquals(8, warmup.first().reps)
        assertTrue(warmup.any { (it.reps ?: 0) < 8 })
    }

    @Test
    fun programRepRangeSurvivesBackup() {
        val engine = PasaLiftEngine(
            profile = UserProfile(
                bodyWeightKg = 80.0,
                programRepRanges = mapOf(MandatoryExercises.BENCH to ProgramRepRange(4, 5)),
            ),
        )
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(ProgramRepRange(4, 5), restored.value.profile.programRepRanges[MandatoryExercises.BENCH])
        val bench = ExerciseCatalog().withProfile(restored.value.profile).first { it.id == MandatoryExercises.BENCH }
        assertEquals(4, bench.programRepsMin)
        assertEquals(5, bench.programRepsMax)
    }

    @Test
    fun catalogRepRangeLimitsAssembledProgram() {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        val profile = UserProfile(
            trainingDaysPerWeek = 3,
            programWeeks = 4,
            bodyWeightKg = 82.0,
            priorityExerciseIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            estimates = estimates,
            programRepRanges = mapOf(MandatoryExercises.SQUAT_LOW_BAR to ProgramRepRange(5, 5)),
        )
        val engine = PasaLiftEngine(profile = profile)
        val created = engine.generateProgram(
            name = "Окно",
            days = 3,
            weeks = 4,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        val working = created.value.block.weeks.flatMap { week -> week.sessions }
            .flatMap { session -> session.exercises }
            .filter { it.exerciseId == MandatoryExercises.SQUAT_LOW_BAR }
            .flatMap { it.sets }
            .filter { it.kind != SetKind.WARMUP }
        assertTrue(working.isNotEmpty())
        working.forEach { set ->
            assertEquals(5, set.reps, set.kind.name)
        }
        val warmup = created.value.block.weeks.flatMap { week -> week.sessions }
            .flatMap { session -> session.exercises }
            .filter { it.exerciseId == MandatoryExercises.SQUAT_LOW_BAR }
            .flatMap { it.sets }
            .filter { it.kind == SetKind.WARMUP }
        assertTrue(warmup.isNotEmpty())
        assertTrue(warmup.any { it.reps == 8 })
        assertTrue(warmup.any { (it.reps ?: 0) < 5 })
    }

    @Test
    fun nextSetRepsStayInsideProgramRange() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH).copy(programRepsMin = 4, programRepsMax = 5)
        val planned = listOf(
            PlannedSet(SetKind.TOP, reps = 4, targetRpe = 8.0, weightKg = 100.0),
            PlannedSet(SetKind.BACKOFF, reps = 4, targetRpe = 7.0, weightKg = 90.0),
        )
        val adjusted = SessionSetAdjuster.afterInput(
            bench,
            80.0,
            planned,
            listOf(
                LoggedSet(SetKind.TOP, weightKg = 100.0, reps = 4, rpe = 6.0),
                LoggedSet(SetKind.BACKOFF, weightKg = 90.0, reps = 4),
            ),
        )
        val backoff = adjusted.first { it.kind == SetKind.BACKOFF }
        assertTrue(backoff.reps in 4..5, backoff.reps.toString())
    }

    @Test
    fun defaultStrengthRangeLeavesWarmupSchemeAlone() {
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        assertEquals(2, bench.programRepsMin)
        assertEquals(10, bench.programRepsMax)
        val planned = SetPlanner.strengthSets(
            exercise = bench,
            predictedMaxKg = 120.0,
            bodyWeightKg = 80.0,
            weekInBlock = 1,
            priority = true,
            secondExposure = false,
            calibration = false,
        )
        val warmup = planned.filter { it.kind == SetKind.WARMUP }
        assertEquals(8, warmup.first().reps)
        assertTrue(warmup.any { it.reps == 2 || it.reps == 4 })
        planned.filter { it.kind != SetKind.WARMUP }.forEach { set ->
            assertTrue((set.reps ?: 0) in 2..10, set.kind.name)
        }
        val calibrated = SetPlanner.strengthSets(
            exercise = bench,
            predictedMaxKg = null,
            bodyWeightKg = 80.0,
            weekInBlock = 1,
            priority = true,
            secondExposure = false,
            calibration = true,
        )
        assertEquals(8, calibrated.first { it.kind == SetKind.WARMUP }.reps)
        calibrated.filter { it.kind != SetKind.WARMUP }.forEach { set ->
            assertTrue((set.reps ?: 0) in 6..8, set.kind.name)
        }
    }

    @Test
    fun mandatoryExerciseCannotBeDeletedAndCanBeDisabled() {
        val catalog = ExerciseCatalog()
        val deleted = catalog.deleteCustom(MandatoryExercises.BENCH, confirmed = true)
        assertIs<DomainResult.Err>(deleted)
        val profile = ProfileRules.setDisabled(catalog, UserProfile(), MandatoryExercises.BENCH, true)
        assertIs<DomainResult.Ok<UserProfile>>(profile)
        assertTrue(MandatoryExercises.BENCH in profile.value.disabledExerciseIds)
    }

    @Test
    fun customExerciseRejectsEmptyAndDuplicateNames() {
        val catalog = ExerciseCatalog()
        val empty = catalog.addCustom("  ", MovementPattern.CORE, TrainingMode.CORE_SKILL, FatigueCost.LOW, WeightAccounting.SIMPLE)
        assertIs<DomainResult.Err>(empty)
        val duplicate = catalog.addCustom("жим лёжа", MovementPattern.PRESS, TrainingMode.VARIATION, FatigueCost.MEDIUM, WeightAccounting.EXTERNAL)
        assertIs<DomainResult.Err>(duplicate)
        val added = catalog.addCustom("планка", MovementPattern.CORE, TrainingMode.CORE_SKILL, FatigueCost.LOW, WeightAccounting.TIME)
        assertIs<DomainResult.Ok<Exercise>>(added)
        val unconfirmed = catalog.deleteCustom(added.value.id, confirmed = false)
        assertIs<DomainResult.Err>(unconfirmed)
        val confirmed = catalog.deleteCustom(added.value.id, confirmed = true)
        assertIs<DomainResult.Ok<Unit>>(confirmed)
    }

    @Test
    fun modeCanBeChangedAndCoreCannotBePriority() {
        val catalog = ExerciseCatalog()
        val changed = ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.TRAP_BAR, TrainingMode.STRENGTH)
        assertIs<DomainResult.Ok<UserProfile>>(changed)
        assertEquals(TrainingMode.STRENGTH, catalog.withProfile(changed.value).first { it.id == MandatoryExercises.TRAP_BAR }.currentMode)

        val core = catalog.addCustom("планка", MovementPattern.CORE, TrainingMode.CORE_SKILL, FatigueCost.LOW, WeightAccounting.TIME)
        assertIs<DomainResult.Ok<Exercise>>(core)
        val priority = ProfileRules.setPriorities(catalog, UserProfile(), listOf(core.value.id))
        assertIs<DomainResult.Err>(priority)
    }

    @Test
    fun forbiddenModesAreRejectedAndSanitized() {
        val catalog = ExerciseCatalog()
        assertIs<DomainResult.Err>(
            ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.BENCH, TrainingMode.VOLUME),
        )
        assertIs<DomainResult.Err>(
            ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.DEADLIFT_CONVENTIONAL, TrainingMode.VOLUME),
        )
        assertIs<DomainResult.Err>(
            ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.LAT_PULLDOWN, TrainingMode.STRENGTH),
        )
        assertIs<DomainResult.Err>(
            ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.LEG_PRESS, TrainingMode.STRENGTH),
        )
        assertIs<DomainResult.Err>(
            ProfileRules.changeMode(catalog, UserProfile(), MandatoryExercises.SQUAT_HACK, TrainingMode.STRENGTH),
        )
        assertIs<DomainResult.Err>(
            ProfileRules.setPriorities(catalog, UserProfile(), listOf(MandatoryExercises.LAT_PULLDOWN)),
        )

        val stale = UserProfile(
            modeOverrides = mapOf(
                MandatoryExercises.BENCH to TrainingMode.VOLUME,
                MandatoryExercises.LAT_PULLDOWN to TrainingMode.STRENGTH,
            ),
            priorityExerciseIds = listOf(MandatoryExercises.LAT_PULLDOWN),
        )
        val cleaned = ModeRules.sanitize(catalog, stale)
        assertEquals(TrainingMode.STRENGTH, catalog.withProfile(cleaned).first { it.id == MandatoryExercises.BENCH }.currentMode)
        assertEquals(TrainingMode.VOLUME, catalog.withProfile(cleaned).first { it.id == MandatoryExercises.LAT_PULLDOWN }.currentMode)
        assertTrue(cleaned.priorityExerciseIds.isEmpty())

        val engine = PasaLiftEngine()
        engine.load(
            AppSnapshot(
                catalog = catalog.all(),
                profile = stale,
                diary = Diary(),
            ),
        )
        assertEquals(TrainingMode.STRENGTH, engine.catalog.withProfile(engine.profile).first { it.id == MandatoryExercises.BENCH }.currentMode)
        assertEquals(TrainingMode.VOLUME, engine.catalog.withProfile(engine.profile).first { it.id == MandatoryExercises.LAT_PULLDOWN }.currentMode)
        assertTrue(engine.profile.priorityExerciseIds.isEmpty())

        val encoded = BackupCodec.encode(
            AppSnapshot(catalog = catalog.all(), profile = stale, diary = Diary()),
        )
        val decoded = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(decoded)
        val restored = PasaLiftEngine()
        restored.load(decoded.value)
        assertEquals(TrainingMode.STRENGTH, restored.catalog.withProfile(restored.profile).first { it.id == MandatoryExercises.BENCH }.currentMode)
        assertEquals(TrainingMode.VOLUME, restored.catalog.withProfile(restored.profile).first { it.id == MandatoryExercises.LAT_PULLDOWN }.currentMode)
        assertTrue(restored.profile.priorityExerciseIds.isEmpty())
    }

    @Test
    fun disabledExerciseCannotBePriority() {
        val catalog = ExerciseCatalog()
        val disabled = ProfileRules.setDisabled(catalog, UserProfile(), MandatoryExercises.SQUAT_LOW_BAR, true)
        assertIs<DomainResult.Ok<UserProfile>>(disabled)
        val priority = ProfileRules.setPriorities(catalog, disabled.value, listOf(MandatoryExercises.SQUAT_LOW_BAR))
        assertIs<DomainResult.Err>(priority)
    }

    @Test
    fun disabledExerciseIsUnavailable() {
        val profile = UserProfile()
        val bench = ExerciseCatalog().require(MandatoryExercises.BENCH)
        assertTrue(ExerciseAvailability.isAvailable(bench, profile))
        val disabled = profile.copy(disabledExerciseIds = setOf(MandatoryExercises.BENCH))
        assertFalse(ExerciseAvailability.isAvailable(bench, disabled))
    }

    @Test
    fun strengthPrioritiesMustComeFromDifferentGroups() {
        val catalog = ExerciseCatalog()
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        val sameGroup = ProfileRules.setPriorities(
            catalog,
            UserProfile(bodyWeightKg = 80.0, estimates = estimates),
            listOf(MandatoryExercises.SQUAT_LOW_BAR, MandatoryExercises.SQUAT_HIGH_BAR),
        )
        assertIs<DomainResult.Err>(sameGroup)
        val different = ProfileRules.setPriorities(
            catalog,
            UserProfile(bodyWeightKg = 80.0, estimates = estimates),
            listOf(MandatoryExercises.SQUAT_LOW_BAR, MandatoryExercises.BENCH, MandatoryExercises.DEADLIFT_CONVENTIONAL),
        )
        assertIs<DomainResult.Ok<UserProfile>>(different)
        assertEquals("выключено в каталоге", ProfileRules.priorityBlockReason(catalog, disabledProfile(), MandatoryExercises.SQUAT_LOW_BAR))
        val withBench = UserProfile(
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(MandatoryExercises.BENCH),
            estimates = estimates,
        )
        assertEquals("другая группа", ProfileRules.priorityBlockReason(catalog, withBench, MandatoryExercises.DIPS))
        val three = UserProfile(
            bodyWeightKg = 80.0,
            priorityExerciseIds = listOf(
                MandatoryExercises.SQUAT_LOW_BAR,
                MandatoryExercises.BENCH,
                MandatoryExercises.DEADLIFT_CONVENTIONAL,
            ),
            estimates = estimates,
        )
        assertEquals("уже выбрано 3", ProfileRules.priorityBlockReason(catalog, three, MandatoryExercises.PULLUP_PRONATED))
    }

    private fun disabledProfile(): UserProfile {
        val catalog = ExerciseCatalog()
        val disabled = ProfileRules.setDisabled(catalog, UserProfile(), MandatoryExercises.SQUAT_LOW_BAR, true)
        return (disabled as DomainResult.Ok).value
    }

    @Test
    fun customCategoriesCanBeEdited() {
        val catalog = ExerciseCatalog()
        val added = catalog.addCustom("планка", MovementPattern.CORE, TrainingMode.CORE_SKILL, FatigueCost.LOW, WeightAccounting.TIME)
        assertIs<DomainResult.Ok<Exercise>>(added)
        val updated = catalog.updateCustomCategories(
            added.value.id,
            listOf(CategoryLoad(ExerciseCategory.OTHER, InfluenceLevel.MEDIUM)),
        )
        assertIs<DomainResult.Ok<Exercise>>(updated)
        assertEquals(InfluenceLevel.MEDIUM, updated.value.influenceIn(ExerciseCategory.OTHER))
        val mandatory = catalog.updateCustomCategories(
            MandatoryExercises.BENCH,
            listOf(CategoryLoad(ExerciseCategory.PRESS, InfluenceLevel.LOW)),
        )
        assertIs<DomainResult.Err>(mandatory)
    }
}
