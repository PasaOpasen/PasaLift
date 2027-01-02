package com.pasa.lift.domain

class UndoHistory(
    private val limit: Int = 5,
) {
    private val stack = ArrayDeque<AppSnapshot>()
    private var draftKey: String? = null

    val canUndo: Boolean
        get() = stack.isNotEmpty()

    val size: Int
        get() = stack.size

    fun push(snapshot: AppSnapshot) {
        stack.addLast(snapshot)
        while (stack.size > limit) {
            stack.removeFirst()
        }
        draftKey = null
    }

    fun pushDraft(snapshot: AppSnapshot, key: String) {
        if (draftKey == key && stack.isNotEmpty()) return
        push(snapshot)
        draftKey = key
    }

    fun pop(): AppSnapshot? {
        draftKey = null
        return stack.removeLastOrNull()
    }

    fun clear() {
        stack.clear()
        draftKey = null
    }
}
