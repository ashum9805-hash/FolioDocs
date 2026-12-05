package com.example.viewmodel

/**
 * Bounded, typing-coalescing undo/redo stack for workspace document snapshots.
 */
class EditorHistory<T>(
    private val maxEntries: Int = 50,
    private val coalesceWindowMs: Long = 1200L
) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    private var lastEditGroup: String? = null
    private var lastEditTimeMs: Long = 0L

    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    fun record(
        previous: T,
        updated: T,
        editGroup: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (previous == updated) return
        redoStack.clear()

        val shouldCoalesce = editGroup != null &&
            editGroup == lastEditGroup &&
            (nowMs - lastEditTimeMs) in 0L..coalesceWindowMs &&
            undoStack.isNotEmpty()

        if (!shouldCoalesce) {
            if (undoStack.size >= maxEntries) {
                undoStack.removeFirst()
            }
            undoStack.addLast(previous)
        }
        lastEditGroup = editGroup
        lastEditTimeMs = nowMs
    }

    fun undo(current: T): T? {
        val previous = undoStack.removeLastOrNull() ?: return null
        if (redoStack.size >= maxEntries) {
            redoStack.removeFirst()
        }
        redoStack.addLast(current)
        lastEditGroup = null
        return previous
    }

    fun redo(current: T): T? {
        val next = redoStack.removeLastOrNull() ?: return null
        if (undoStack.size >= maxEntries) {
            undoStack.removeFirst()
        }
        undoStack.addLast(current)
        lastEditGroup = null
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        lastEditGroup = null
        lastEditTimeMs = 0L
    }
}
