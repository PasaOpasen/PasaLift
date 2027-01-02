package com.pasa.lift.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProgramSchemesTest {
    private fun readyProfile(
        days: Int = 3,
        weeks: Int = 4,
        priorities: List<String> = listOf(MandatoryExercises.SQUAT_LOW_BAR),
    ): UserProfile {
        val estimates = MandatoryExercises.all().associate { it.id to LiftEstimate(it.id, 150.0) }
        return UserProfile(
            trainingDaysPerWeek = days,
            programWeeks = weeks,
            bodyWeightKg = 82.0,
            priorityExerciseIds = priorities,
            estimates = estimates,
        )
    }

    private fun context(
        days: Int = 3,
        weeks: Int = 4,
        excluded: Set<String> = emptySet(),
        priorities: List<String> = listOf(MandatoryExercises.SQUAT_LOW_BAR),
        layout: WeekLayout = WeekLayout.DEFAULT,
        disabled: Set<String> = emptySet(),
    ): SchemeContext {
        return ProgramSchemes.context(
            catalog = ExerciseCatalog(),
            profile = readyProfile(days, weeks, priorities).copy(disabledExerciseIds = disabled),
            days = days,
            weeks = weeks,
            priorityIds = priorities,
            excludedExerciseIds = excluded,
            layout = layout,
        )
    }

    @Test
    fun loadSchemesHaveDetailedDescriptions() {
        LoadScheme.entries.forEach { scheme ->
            val description = ProgramSchemes.schemeDescription(scheme)
            assertTrue(description.length > ProgramSchemes.schemeLabel(scheme).length, scheme.name)
            assertTrue(description.contains("RPE") || description.contains("разгруз"), scheme.name)
        }
    }

    @Test
    fun threeDaysShowExtraLayoutsAndTwoDaysKeepDefaultOnly() {
        val three = ProgramSchemes.availableLayouts(context(days = 3)).map(ProgramSchemes::layoutId)
        assertTrue("classic_three" in three)
        assertTrue("smart_prog_twice" in three)
        assertFalse("one_main_lift" in three)
        val two = ProgramSchemes.availableLayouts(context(days = 2))
        assertEquals(listOf(WeekLayout.DEFAULT), two)
        val four = ProgramSchemes.availableLayouts(context(days = 4)).map(ProgramSchemes::layoutId)
        assertTrue("one_main_lift" in four)
        assertTrue("bench_focus" in four)
        assertFalse("classic_three" in four)
    }

    @Test
    fun hidingBenchRemovesBenchFocusAndClassicLayouts() {
        val withoutBench = context(
            days = 4,
            excluded = setOf(MandatoryExercises.BENCH, MandatoryExercises.BENCH_PAUSE, MandatoryExercises.DIPS),
        )
        val layouts = ProgramSchemes.availableLayouts(withoutBench)
        assertFalse(WeekLayout.BENCH_FOCUS in layouts)
        assertFalse(WeekLayout.ONE_MAIN_LIFT in layouts)
        val three = ProgramSchemes.availableLayouts(
            context(
                days = 3,
                excluded = setOf(MandatoryExercises.BENCH, MandatoryExercises.BENCH_PAUSE, MandatoryExercises.DIPS),
            ),
        )
        assertEquals(listOf(WeekLayout.DEFAULT), three)
    }

    @Test
    fun loadSchemesHideWhenTheyDoNotFit() {
        val noPriority = ProgramSchemes.availableSchemes(context(priorities = emptyList()))
        assertFalse(LoadScheme.LIGHT_SECOND in noPriority)
        assertFalse(LoadScheme.LIGHT_FIRST in noPriority)
        val split = ProgramSchemes.availableSchemes(context(layout = WeekLayout.SPLIT_MAIN_LIFTS))
        assertFalse(LoadScheme.LIGHT_SECOND in split)
        assertFalse(LoadScheme.LIGHT_FIRST in split)
        val contrast = ProgramSchemes.availableSchemes(context(layout = WeekLayout.INTENSITY_CONTRAST))
        assertFalse(LoadScheme.HEAVY_LIGHT in contrast)
        val twoDays = ProgramSchemes.availableSchemes(context(days = 2))
        assertFalse(LoadScheme.LIGHT_SECOND in twoDays)
        assertFalse(LoadScheme.HEAVY_LIGHT in twoDays)
        assertTrue(LoadScheme.DEADLIFT_WAVE in twoDays)
        val selectedHeavy = ProgramSchemes.availableSchemes(context(), setOf(LoadScheme.HEAVY_LIGHT))
        assertFalse(LoadScheme.LIGHT_SECOND in selectedHeavy)
        assertFalse(LoadScheme.LIGHT_FIRST in selectedHeavy)
        val selectedFirst = ProgramSchemes.availableSchemes(context(), setOf(LoadScheme.LIGHT_FIRST))
        assertFalse(LoadScheme.LIGHT_SECOND in selectedFirst)
        assertFalse(LoadScheme.HEAVY_LIGHT in selectedFirst)
        val selectedSecond = ProgramSchemes.availableSchemes(context(), setOf(LoadScheme.LIGHT_SECOND))
        assertFalse(LoadScheme.LIGHT_FIRST in selectedSecond)
    }

    @Test
    fun classicLayoutPutsDeadliftOnSeparateDay() {
        val profile = readyProfile().copy(weekLayout = WeekLayout.CLASSIC_THREE)
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val week = result.value
        assertEquals(3, week.sessions.size)
        val day1 = week.sessions[0].exercises.map { it.pattern }
        val day2 = week.sessions[1].exercises.map { it.pattern }
        val day3 = week.sessions[2].exercises.map { it.pattern }
        assertTrue(MovementPattern.SQUAT in day1 && MovementPattern.PRESS in day1)
        assertTrue(MovementPattern.FLOOR_PULL in day2)
        assertFalse(MovementPattern.FLOOR_PULL in day1)
        assertTrue(MovementPattern.SQUAT in day3 && MovementPattern.PRESS in day3)
        assertTrue(ConstraintChecker.check(week, ExerciseCatalog()).ok)
    }

    @Test
    fun fourDayOneMainLiftKeepsHeavyPatternsApart() {
        val profile = readyProfile(days = 4).copy(weekLayout = WeekLayout.ONE_MAIN_LIFT)
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val week = result.value
        assertEquals(4, week.sessions.size)
        week.sessions.forEach { session ->
            val heavy = session.exercises.filter {
                it.role == ExerciseRole.HEAVY || it.role == ExerciseRole.PRIORITY
            }.map { it.pattern }.filter {
                it == MovementPattern.SQUAT || it == MovementPattern.PRESS || it == MovementPattern.FLOOR_PULL
            }.toSet()
            assertTrue(heavy.size <= 1, session.exercises.joinToString { it.name })
        }
        assertTrue(ConstraintChecker.check(week, ExerciseCatalog()).ok, week.messages.joinToString())
    }

    @Test
    fun extraLayoutsAssembleWithoutBrokenDays() {
        val layouts = listOf(
            3 to WeekLayout.SMART_PROG_TWICE,
            3 to WeekLayout.SPLIT_MAIN_LIFTS,
            3 to WeekLayout.FULL_BODY_SHORT,
            3 to WeekLayout.CLASSIC_THREE,
            3 to WeekLayout.INTENSITY_CONTRAST,
            4 to WeekLayout.ONE_MAIN_LIFT,
            4 to WeekLayout.BENCH_FOCUS,
        )
        layouts.forEach { (days, layout) ->
            val profile = readyProfile(days = days).copy(weekLayout = layout)
            val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
            assertIs<DomainResult.Ok<TrainingWeek>>(result, layout.name)
            val week = result.value
            assertEquals(days, week.sessions.size, layout.name)
            assertTrue(ConstraintChecker.check(week, ExerciseCatalog()).ok, week.messages.joinToString())
            week.sessions.forEach { session ->
                assertTrue(session.exercises.size <= 5, session.exercises.joinToString { it.name })
            }
        }
    }

    @Test
    fun splitLayoutKeepsMainLiftsOnSeparateDays() {
        val profile = readyProfile().copy(weekLayout = WeekLayout.SPLIT_MAIN_LIFTS)
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val week = result.value
        week.sessions.forEach { session ->
            val heavy = session.exercises.filter {
                it.role == ExerciseRole.HEAVY || it.role == ExerciseRole.PRIORITY
            }.map { it.pattern }.filter {
                it == MovementPattern.SQUAT || it == MovementPattern.PRESS || it == MovementPattern.FLOOR_PULL
            }.toSet()
            assertTrue(heavy.size <= 1, session.exercises.joinToString { it.name })
        }
        assertTrue(ConstraintChecker.check(week, ExerciseCatalog()).ok, week.messages.joinToString())
    }

    @Test
    fun generatedProgramStoresLayoutAndSchemes() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Классика",
            days = 3,
            weeks = 4,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            weekLayout = WeekLayout.CLASSIC_THREE,
            loadSchemes = setOf(LoadScheme.DEADLIFT_WAVE, LoadScheme.MEDIUM_LIGHT_HEAVY),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        assertEquals(WeekLayout.CLASSIC_THREE, created.value.weekLayout)
        assertEquals(setOf(LoadScheme.DEADLIFT_WAVE, LoadScheme.MEDIUM_LIGHT_HEAVY), created.value.loadSchemes)
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(WeekLayout.CLASSIC_THREE, restored.value.programs.single().weekLayout)
        assertEquals(setOf(LoadScheme.DEADLIFT_WAVE, LoadScheme.MEDIUM_LIGHT_HEAVY), restored.value.programs.single().loadSchemes)
        engine.updateProfile(engine.profile.copy(programWeeks = 8))
        assertEquals(WeekLayout.CLASSIC_THREE, engine.generationProfile().weekLayout)
        assertEquals(setOf(LoadScheme.DEADLIFT_WAVE, LoadScheme.MEDIUM_LIGHT_HEAVY), engine.generationProfile().loadSchemes)
    }

    @Test
    fun invalidLayoutFallsBackToDefault() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Два дня",
            days = 2,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            weekLayout = WeekLayout.CLASSIC_THREE,
            loadSchemes = setOf(LoadScheme.LIGHT_SECOND),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        assertEquals(WeekLayout.DEFAULT, created.value.weekLayout)
        assertTrue(created.value.loadSchemes.isEmpty())
    }

    @Test
    fun deadliftWaveChangesRepsAcrossWeeks() {
        val profile = readyProfile().copy(loadSchemes = setOf(LoadScheme.DEADLIFT_WAVE))
        val volume = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        val heavy = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 2)
        assertIs<DomainResult.Ok<TrainingWeek>>(volume)
        assertIs<DomainResult.Ok<TrainingWeek>>(heavy)
        val volumeTop = volume.value.sessions.flatMap { it.exercises }
            .first { it.pattern == MovementPattern.FLOOR_PULL }
            .sets.first { it.kind == SetKind.TOP }
        val heavyTop = heavy.value.sessions.flatMap { it.exercises }
            .first { it.pattern == MovementPattern.FLOOR_PULL }
            .sets.first { it.kind == SetKind.TOP }
        assertEquals(6, volumeTop.reps)
        assertEquals(3, heavyTop.reps)
    }

    @Test
    fun lightFirstKeepsSecondPriorityDayHeavy() {
        val profile = readyProfile().copy(loadSchemes = setOf(LoadScheme.LIGHT_FIRST))
        val result = WeekAssembler.assembleWeek(ExerciseCatalog(), profile, 1, 1)
        assertIs<DomainResult.Ok<TrainingWeek>>(result)
        val squats = result.value.sessions.flatMap { session ->
            session.exercises.filter { it.exerciseId == MandatoryExercises.SQUAT_LOW_BAR }
        }
        assertTrue(squats.size >= 2, squats.joinToString { it.name })
        assertEquals(ExerciseRole.VARIATION, squats.first().role)
        assertEquals(ExerciseRole.PRIORITY, squats.last().role)
        val firstRpe = squats.first().sets.first { it.kind != SetKind.WARMUP }.targetRpe
        val secondRpe = squats.last().sets.first { it.kind == SetKind.TOP }.targetRpe
        assertTrue(
            firstRpe != null && secondRpe != null && secondRpe > firstRpe,
            "first=$firstRpe second=$secondRpe roles=${squats.map { it.role }}",
        )
        val report = ConstraintChecker.check(result.value, ExerciseCatalog())
        assertTrue(report.ok, report.violations.joinToString())
        val squatDays = result.value.sessions.filter { session ->
            session.exercises.any(ConstraintChecker::isHeavySquat)
        }
        val pullDays = result.value.sessions.filter { session ->
            session.exercises.any(ConstraintChecker::isHeavyFloorPull)
        }
        squatDays.forEach { squat ->
            pullDays.forEach { pull ->
                val hours = kotlin.math.abs(WeekTemplates.hoursBetween(squat.weekday, pull.weekday))
                assertTrue(hours >= 72, "squat=${squat.weekday} pull=${pull.weekday} hours=$hours")
            }
        }
    }

    @Test
    fun generatedProgramStoresLightFirst() {
        val engine = PasaLiftEngine(profile = readyProfile())
        val created = engine.generateProgram(
            name = "Лёгкий старт",
            days = 3,
            weeks = 4,
            priorityIds = listOf(MandatoryExercises.SQUAT_LOW_BAR),
            loadSchemes = setOf(LoadScheme.LIGHT_FIRST),
        )
        assertIs<DomainResult.Ok<TrainingProgram>>(created)
        assertEquals(setOf(LoadScheme.LIGHT_FIRST), created.value.loadSchemes)
        val restored = BackupCodec.decode(BackupCodec.encode(engine.snapshot()), engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(setOf(LoadScheme.LIGHT_FIRST), restored.value.programs.single().loadSchemes)
    }

    @Test
    fun oldBackupWithoutSchemesKeepsDefaultLayout() {
        val engine = PasaLiftEngine(profile = readyProfile())
        engine.generateProgram("Основная")
        val encoded = BackupCodec.encode(engine.snapshot())
            .lineSequence()
            .filterNot { it.startsWith("playout=") || it.startsWith("pschemes=") }
            .joinToString("\n")
            .replace("PASALIFT_BACKUP_V8", "PASALIFT_BACKUP_V6")
        val restored = BackupCodec.decode(encoded, engine.snapshot())
        assertIs<DomainResult.Ok<AppSnapshot>>(restored)
        assertEquals(WeekLayout.DEFAULT, restored.value.programs.single().weekLayout)
        assertTrue(restored.value.programs.single().loadSchemes.isEmpty())
    }
}
