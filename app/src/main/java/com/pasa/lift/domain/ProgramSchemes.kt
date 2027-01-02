package com.pasa.lift.domain

enum class WeekLayout {
    DEFAULT,
    SMART_PROG_TWICE,
    SPLIT_MAIN_LIFTS,
    FULL_BODY_SHORT,
    CLASSIC_THREE,
    INTENSITY_CONTRAST,
    ONE_MAIN_LIFT,
    BENCH_FOCUS,
}

enum class LoadScheme {
    LIGHT_FIRST,
    LIGHT_SECOND,
    HEAVY_LIGHT,
    DEADLIFT_WAVE,
    MEDIUM_LIGHT_HEAVY,
}

enum class IntensityBias {
    MEDIUM,
    LIGHT,
    HEAVY,
}

data class SchemeChoice(
    val id: String,
    val label: String,
)

data class SchemeContext(
    val days: Int,
    val weeks: Int,
    val availablePatterns: Set<MovementPattern>,
    val benchAvailable: Boolean,
    val priorityIds: List<String>,
    val layout: WeekLayout = WeekLayout.DEFAULT,
)

object ProgramSchemes {
    const val DEFAULT_LAYOUT_ID = "default"

    fun layoutId(layout: WeekLayout): String = when (layout) {
        WeekLayout.DEFAULT -> DEFAULT_LAYOUT_ID
        WeekLayout.SMART_PROG_TWICE -> "smart_prog_twice"
        WeekLayout.SPLIT_MAIN_LIFTS -> "split_main_lifts"
        WeekLayout.FULL_BODY_SHORT -> "full_body_short"
        WeekLayout.CLASSIC_THREE -> "classic_three"
        WeekLayout.INTENSITY_CONTRAST -> "intensity_contrast"
        WeekLayout.ONE_MAIN_LIFT -> "one_main_lift"
        WeekLayout.BENCH_FOCUS -> "bench_focus"
    }

    fun parseLayout(raw: String?): WeekLayout = when (raw?.trim()?.lowercase()) {
        "smart_prog_twice" -> WeekLayout.SMART_PROG_TWICE
        "split_main_lifts" -> WeekLayout.SPLIT_MAIN_LIFTS
        "full_body_short" -> WeekLayout.FULL_BODY_SHORT
        "classic_three" -> WeekLayout.CLASSIC_THREE
        "intensity_contrast" -> WeekLayout.INTENSITY_CONTRAST
        "one_main_lift" -> WeekLayout.ONE_MAIN_LIFT
        "bench_focus" -> WeekLayout.BENCH_FOCUS
        else -> WeekLayout.DEFAULT
    }

    fun schemeId(scheme: LoadScheme): String = when (scheme) {
        LoadScheme.LIGHT_FIRST -> "light_first"
        LoadScheme.LIGHT_SECOND -> "light_second"
        LoadScheme.HEAVY_LIGHT -> "heavy_light"
        LoadScheme.DEADLIFT_WAVE -> "deadlift_wave"
        LoadScheme.MEDIUM_LIGHT_HEAVY -> "medium_light_heavy"
    }

    fun parseScheme(raw: String): LoadScheme? = when (raw.trim().lowercase()) {
        "light_first" -> LoadScheme.LIGHT_FIRST
        "light_second" -> LoadScheme.LIGHT_SECOND
        "heavy_light" -> LoadScheme.HEAVY_LIGHT
        "deadlift_wave" -> LoadScheme.DEADLIFT_WAVE
        "medium_light_heavy" -> LoadScheme.MEDIUM_LIGHT_HEAVY
        else -> null
    }

    fun parseSchemes(raw: String?): Set<LoadScheme> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(",").mapNotNull(::parseScheme).toSet()
    }

    fun encodeSchemes(schemes: Set<LoadScheme>): String {
        return LoadScheme.entries.filter { it in schemes }.joinToString(",") { schemeId(it) }
    }

    fun layoutDescription(layout: WeekLayout, days: Int): String = when (layout) {
        WeekLayout.DEFAULT -> when (days) {
            2 -> "Оба дня на всё тело. Первый день: присед, жим, тяга руками. Второй: тяга с пола, брусья или жим, вариация приседа."
            3 -> "День 1: тяжёлый присед, жим, тяга к поясу. День 2: тяга с пола, подтягивания, лёгкий жим. День 3: вариация приседа, брусья или жим, румынская тяга, верхний блок."
            4 -> "Верх, низ, верх, низ. Приоритет получает второй, более тяжёлый день своего движения."
            else -> "Тот же недельный объём разложен мельче. В день обычно один тяжёлый паттерн и одна вариация."
        }
        WeekLayout.SMART_PROG_TWICE ->
            "День 1: присед, жим, подтягивания. День 2: тяга с пола, лёгкий жим, тяга к поясу. День 3: вариация приседа, жим, румынская тяга."
        WeekLayout.SPLIT_MAIN_LIFTS ->
            "Тяжёлые присед, тяга с пола и жим стоят в разные дни."
        WeekLayout.FULL_BODY_SHORT ->
            "День 1: жим, тяга с пола, жим ногами. День 2: присед, подтягивания, лёгкий жим. День 3: вариация приседа, тяга к поясу, жим."
        WeekLayout.CLASSIC_THREE ->
            "День 1: присед и жим. День 2: тяга с пола. День 3: вариация приседа и лёгкий жим."
        WeekLayout.INTENSITY_CONTRAST ->
            "День 1: тяжёлый присед и лёгкий жим. День 2: тяга с пола и лёгкий жим. День 3: лёгкий присед и тяжёлый жим."
        WeekLayout.ONE_MAIN_LIFT ->
            "Присед, тяжёлый жим, тяга с пола, лёгкий жим."
        WeekLayout.BENCH_FOCUS ->
            "Тяжёлый жим, тяга с пола, лёгкий жим, присед."
    }

    fun layoutLabel(layout: WeekLayout): String = when (layout) {
        WeekLayout.DEFAULT -> "обычная"
        WeekLayout.SMART_PROG_TWICE -> "жим и присед дважды"
        WeekLayout.SPLIT_MAIN_LIFTS -> "присед, тяга, жим"
        WeekLayout.FULL_BODY_SHORT -> "всё тело коротко"
        WeekLayout.CLASSIC_THREE -> "классика"
        WeekLayout.INTENSITY_CONTRAST -> "разная тяжесть"
        WeekLayout.ONE_MAIN_LIFT -> "один главный лифт"
        WeekLayout.BENCH_FOCUS -> "вокруг жима"
    }

    fun schemeLabel(scheme: LoadScheme): String = when (scheme) {
        LoadScheme.LIGHT_FIRST -> "первая экспозиция легче"
        LoadScheme.LIGHT_SECOND -> "вторая экспозиция легче"
        LoadScheme.HEAVY_LIGHT -> "тяжёлый и лёгкий день"
        LoadScheme.DEADLIFT_WAVE -> "волна тяги"
        LoadScheme.MEDIUM_LIGHT_HEAVY -> "средний, лёгкий и тяжёлый"
    }

    fun schemeDescription(scheme: LoadScheme): String = when (scheme) {
        LoadScheme.LIGHT_FIRST ->
            "Если приоритетное упражнение стоит в неделе дважды, первый день легче второго: ниже целевой RPE и меньше тяжёлых подходов. Основная силовая работа приходится на повтор движения."
        LoadScheme.LIGHT_SECOND ->
            "Если приоритетное упражнение стоит в неделе дважды, второй день легче первого: ниже целевой RPE и меньше тяжёлых подходов. Так сила растёт без двух тяжёлых дней одного движения."
        LoadScheme.HEAVY_LIGHT ->
            "Первый день приседа, жима или тяги с пола остаётся основным. Повтор того же движения в неделе становится легче: ниже RPE и меньше тяжёлых подходов."
        LoadScheme.DEADLIFT_WAVE ->
            "Недели чередуются. В одной тяга с пола объёмнее: больше повторов и подходов при умеренном RPE. В следующей она тяжелее: меньше повторов и выше RPE. Каждая 4-я неделя остаётся разгрузочной."
        LoadScheme.MEDIUM_LIGHT_HEAVY ->
            "В каждом блоке из 4 недель первая рабочая неделя средняя, вторая легче, третья тяжелее, четвёртая разгрузочная. Меняются целевой RPE и число подходов, без выхода к отказу."
    }

    fun context(
        catalog: ExerciseCatalog,
        profile: UserProfile,
        days: Int,
        weeks: Int,
        priorityIds: List<String>,
        excludedExerciseIds: Set<String>,
        layout: WeekLayout = WeekLayout.DEFAULT,
    ): SchemeContext {
        val blocked = profile.disabledExerciseIds + excludedExerciseIds
        val view = profile.copy(disabledExerciseIds = blocked)
        val available = catalog.withProfile(view).filter { exercise ->
            exercise.id !in blocked &&
                !exercise.disabled &&
                PredictedMaxRules.missingMaxReason(exercise, view) == null
        }
        return SchemeContext(
            days = days,
            weeks = weeks,
            availablePatterns = available.map { it.pattern }.toSet(),
            benchAvailable = available.any { it.id == MandatoryExercises.BENCH },
            priorityIds = priorityIds,
            layout = layout,
        )
    }

    fun availableLayouts(context: SchemeContext): List<WeekLayout> {
        return WeekLayout.entries.filter { layoutAvailable(it, context) }
    }

    fun availableSchemes(context: SchemeContext, selected: Set<LoadScheme> = emptySet()): List<LoadScheme> {
        return LoadScheme.entries.filter { schemeAvailable(it, context, selected) }
    }

    fun layoutAvailable(layout: WeekLayout, context: SchemeContext): Boolean {
        val squat = MovementPattern.SQUAT in context.availablePatterns
        val press = MovementPattern.PRESS in context.availablePatterns
        val floor = MovementPattern.FLOOR_PULL in context.availablePatterns
        val vertical = MovementPattern.VERTICAL_PULL in context.availablePatterns
        return when (layout) {
            WeekLayout.DEFAULT -> true
            WeekLayout.SMART_PROG_TWICE -> context.days == 3 && squat && press && floor && vertical
            WeekLayout.SPLIT_MAIN_LIFTS,
            WeekLayout.FULL_BODY_SHORT,
            WeekLayout.CLASSIC_THREE,
            WeekLayout.INTENSITY_CONTRAST,
            -> context.days == 3 && squat && press && floor
            WeekLayout.ONE_MAIN_LIFT -> context.days == 4 && squat && press && floor
            WeekLayout.BENCH_FOCUS -> context.days == 4 && context.benchAvailable && squat && floor
        }
    }

    fun schemeAvailable(
        scheme: LoadScheme,
        context: SchemeContext,
        selected: Set<LoadScheme> = emptySet(),
    ): Boolean {
        val squat = MovementPattern.SQUAT in context.availablePatterns
        val floor = MovementPattern.FLOOR_PULL in context.availablePatterns
        return when (scheme) {
            LoadScheme.LIGHT_FIRST -> {
                context.days >= 3 &&
                    context.priorityIds.isNotEmpty() &&
                    layoutHasSecondExposure(context.layout) &&
                    LoadScheme.LIGHT_SECOND !in selected &&
                    LoadScheme.HEAVY_LIGHT !in selected
            }
            LoadScheme.LIGHT_SECOND -> {
                context.days >= 3 &&
                    context.priorityIds.isNotEmpty() &&
                    layoutHasSecondExposure(context.layout) &&
                    LoadScheme.LIGHT_FIRST !in selected &&
                    LoadScheme.HEAVY_LIGHT !in selected
            }
            LoadScheme.HEAVY_LIGHT -> {
                context.days >= 3 &&
                    squat &&
                    floor &&
                    context.layout != WeekLayout.INTENSITY_CONTRAST &&
                    LoadScheme.LIGHT_FIRST !in selected &&
                    LoadScheme.LIGHT_SECOND !in selected
            }
            LoadScheme.DEADLIFT_WAVE -> floor && context.weeks >= 4
            LoadScheme.MEDIUM_LIGHT_HEAVY -> context.weeks >= 4
        }
    }

    fun sanitizeLayout(layout: WeekLayout, context: SchemeContext): WeekLayout {
        return if (layoutAvailable(layout, context)) layout else WeekLayout.DEFAULT
    }

    fun sanitizeSchemes(schemes: Set<LoadScheme>, context: SchemeContext): Set<LoadScheme> {
        val kept = mutableSetOf<LoadScheme>()
        LoadScheme.entries.forEach { scheme ->
            if (scheme in schemes && schemeAvailable(scheme, context, kept)) {
                kept += scheme
            }
        }
        return kept
    }

    fun layoutHasSecondExposure(layout: WeekLayout): Boolean = when (layout) {
        WeekLayout.SPLIT_MAIN_LIFTS, WeekLayout.ONE_MAIN_LIFT -> false
        else -> true
    }

    fun intensityBias(schemes: Set<LoadScheme>, weekInBlock: Int): IntensityBias? {
        if (LoadScheme.MEDIUM_LIGHT_HEAVY !in schemes) return null
        return when (weekInBlock) {
            2 -> IntensityBias.LIGHT
            3 -> IntensityBias.HEAVY
            else -> IntensityBias.MEDIUM
        }
    }

    fun deadliftWaveHeavy(schemes: Set<LoadScheme>, weekInBlock: Int): Boolean? {
        if (LoadScheme.DEADLIFT_WAVE !in schemes || weekInBlock == 4) return null
        return weekInBlock % 2 == 0
    }
}
