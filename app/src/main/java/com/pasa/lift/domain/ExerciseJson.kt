package com.pasa.lift.domain

import java.io.File

object ExerciseJson {
    fun loadDefault(): List<Exercise> {
        val candidates = listOf(
            File("exercises.json"),
            File("../exercises.json"),
            File("app/src/main/assets/exercises.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Не найден exercises.json")
        return parse(file.readText())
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
            Exercise(
                id = obj.string("id"),
                name = obj.string("name"),
                pattern = pattern,
                equipment = (obj["equipment"] as? List<*>)?.map { Equipment.valueOf(it.toString()) }?.toSet().orEmpty(),
                defaultMode = mode,
                currentMode = mode,
                fatigueCost = fatigue,
                accounting = WeightAccounting.valueOf(obj.string("accounting")),
                mandatory = obj["mandatory"] as? Boolean ?: true,
                categories = categories,
            )
        }
    }

    private fun Map<*, *>.string(key: String): String = this[key]?.toString() ?: error("Нет поля $key")
}

private class JsonParser(private val text: String) {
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
