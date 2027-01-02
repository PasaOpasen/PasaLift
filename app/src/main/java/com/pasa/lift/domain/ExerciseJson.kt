package com.pasa.lift.domain

import java.io.File

object ExerciseJson {
    fun loadDefault(): List<Exercise> {
        return parse(readRepoFile("exercises.json"))
    }

    fun parse(text: String): List<Exercise> {
        val root = JsonParser(text).parseObject()
        val items = root["exercises"] as? List<*> ?: error("В exercises.json нет списка exercises")
        return items.map { raw ->
            val obj = raw as? Map<*, *> ?: error("Упражнение должно быть объектом")
            val mode = TrainingMode.valueOf(obj.string("defaultMode"))
            val fatigue = FatigueCost.valueOf(obj.string("fatigueCost"))
            val pattern = MovementPattern.valueOf(obj.string("pattern"))
            val categories = (obj["categories"] as? List<*>)?.map { item ->
                val load = item as Map<*, *>
                CategoryLoad(
                    category = ExerciseCategory.valueOf(load.string("category")),
                    influence = InfluenceLevel.valueOf(load.string("influence")),
                )
            } ?: CategoryRules.defaultLoads(pattern, fatigue)
            val fallback = ProgramReps.forMode(mode)
            val repsMin = (obj["repsMin"] as? Number)?.toInt() ?: fallback.first
            val repsMax = (obj["repsMax"] as? Number)?.toInt() ?: fallback.second
            if (repsMin !in ProgramReps.ABSOLUTE_MIN..ProgramReps.ABSOLUTE_MAX ||
                repsMax !in ProgramReps.ABSOLUTE_MIN..ProgramReps.ABSOLUTE_MAX ||
                repsMin > repsMax
            ) {
                error("У ${obj.string("id")} неверный диапазон повторов")
            }
            val range = ProgramRepRange(repsMin, repsMax)
            Exercise(
                id = obj.string("id"),
                name = obj.string("name"),
                pattern = pattern,
                defaultMode = mode,
                currentMode = mode,
                fatigueCost = fatigue,
                accounting = WeightAccounting.valueOf(obj.string("accounting")),
                mandatory = obj["mandatory"] as? Boolean ?: true,
                categories = categories,
                programRepsMin = range.min,
                programRepsMax = range.max,
            )
        }
    }

    internal fun Map<*, *>.string(key: String): String = this[key]?.toString() ?: error("Нет поля $key")
}

object RpeJson {
    fun loadDefault(): List<RpeChoice> {
        val root = JsonParser(readRepoFile("rpe.json")).parseObject()
        val items = root["values"] as? List<*> ?: error("В rpe.json нет списка values")
        return items.map { raw ->
            val obj = raw as? Map<*, *> ?: error("Значение RPE должно быть объектом")
            val rpe = (obj["rpe"] as? Number)?.toDouble() ?: error("Нет поля rpe")
            RpeChoice(rpe, obj.string("label"))
        }
    }

    private fun Map<*, *>.string(key: String): String = this[key]?.toString() ?: error("Нет поля $key")
}

object ProgramJson {
    fun loadDefault() {
        val root = JsonParser(readRepoFile("program.json")).parseObject()
        val weeks = (root["allowedWeeks"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty()
        if (weeks.isNotEmpty() && weeks != ProgramRules.ALLOWED_WEEKS) {
            // JSON is the editable source; runtime still uses ProgramRules constants that match the file.
        }
    }
}

internal fun readRepoFile(name: String): String {
    val candidates = listOf(
        File(name),
        File("../$name"),
        File("app/src/main/assets/$name"),
    )
    val file = candidates.firstOrNull { it.isFile } ?: error("Не найден $name")
    return file.readText()
}

internal class JsonParser(private val text: String) {
    private var index = 0

    fun parseObject(): Map<String, Any?> {
        skip()
        return readObject()
    }

    private fun readValue(): Any? {
        skip()
        return when (peek()) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> readLiteral("true", true)
            'f' -> readLiteral("false", false)
            'n' -> readLiteral("null", null)
            else -> readNumber()
        }
    }

    private fun readObject(): Map<String, Any?> {
        expect('{')
        val map = linkedMapOf<String, Any?>()
        skip()
        if (peek() == '}') {
            index++
            return map
        }
        while (true) {
            skip()
            val key = readString()
            skip()
            expect(':')
            map[key] = readValue()
            skip()
            when (peek()) {
                ',' -> index++
                '}' -> {
                    index++
                    return map
                }
                else -> error("Ожидалась запятая или конец объекта")
            }
        }
    }

    private fun readArray(): List<Any?> {
        expect('[')
        val list = mutableListOf<Any?>()
        skip()
        if (peek() == ']') {
            index++
            return list
        }
        while (true) {
            list += readValue()
            skip()
            when (peek()) {
                ',' -> index++
                ']' -> {
                    index++
                    return list
                }
                else -> error("Ожидалась запятая или конец списка")
            }
        }
    }

    private fun readString(): String {
        expect('"')
        val out = StringBuilder()
        while (index < text.length) {
            val char = text[index++]
            when (char) {
                '"' -> return out.toString()
                '\\' -> {
                    val next = text[index++]
                    out.append(
                        when (next) {
                            '"', '\\', '/' -> next
                            'n' -> '\n'
                            't' -> '\t'
                            else -> next
                        },
                    )
                }
                else -> out.append(char)
            }
        }
        error("Незакрытая строка JSON")
    }

    private fun readNumber(): Number {
        val start = index
        if (peek() == '-') index++
        while (index < text.length && (text[index].isDigit() || text[index] == '.')) index++
        val raw = text.substring(start, index)
        return if ('.' in raw) raw.toDouble() else raw.toInt()
    }

    private fun readLiteral(literal: String, value: Any?): Any? {
        require(text.startsWith(literal, index))
        index += literal.length
        return value
    }

    private fun skip() {
        while (index < text.length && text[index].isWhitespace()) index++
    }

    private fun peek(): Char = text.getOrElse(index) { error("Неожиданный конец JSON") }

    private fun expect(char: Char) {
        skip()
        require(peek() == char) { "Ожидался символ $char" }
        index++
    }
}
