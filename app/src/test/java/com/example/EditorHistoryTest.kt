package com.example

import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.viewmodel.EditorHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorHistoryTest {

    @Test
    fun discreteEdits_pushAndRestoreInLifoOrder() {
        val history = EditorHistory<String>()
        var current = "v0"

        history.record(current, "v1")
        current = "v1"
        history.record(current, "v2")
        current = "v2"

        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        current = history.undo(current)!!
        assertEquals("v1", current)
        assertTrue(history.canRedo)

        current = history.undo(current)!!
        assertEquals("v0", current)
        assertFalse(history.canUndo)
        assertNull(history.undo(current))

        current = history.redo(current)!!
        assertEquals("v1", current)
        current = history.redo(current)!!
        assertEquals("v2", current)
        assertFalse(history.canRedo)
    }

    @Test
    fun rapidTypingInSameGroup_coalescesIntoSingleUndoStep() {
        val history = EditorHistory<String>(coalesceWindowMs = 1200L)
        var current = "Hello"

        history.record(current, "Hello ", editGroup = "txt", nowMs = 1000L)
        current = "Hello "
        history.record(current, "Hello W", editGroup = "txt", nowMs = 1200L)
        current = "Hello W"
        history.record(current, "Hello World", editGroup = "txt", nowMs = 1500L)
        current = "Hello World"

        // One undo reverts the entire rapid typing burst
        current = history.undo(current)!!
        assertEquals("Hello", current)
        assertFalse(history.canUndo)

        // New edit after time window expires starts a new undo entry
        history.record(current, "Hello Again", editGroup = "txt", nowMs = 5000L)
        current = "Hello Again"
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun maxCapacity_evictsOldestSnapshots() {
        val history = EditorHistory<Int>(maxEntries = 3)
        var current = 0
        for (i in 1..5) {
            history.record(current, i)
            current = i
        }

        assertEquals(4, history.undo(current).also { current = it!! })
        assertEquals(3, history.undo(current).also { current = it!! })
        assertEquals(2, history.undo(current).also { current = it!! })
        assertNull(history.undo(current))
    }

    @Test
    fun payloadSnapshots_workAcrossDocxMutations() {
        val history = EditorHistory<DocumentPayload>()
        val initial = DocumentPayload.DocxContent(
            listOf(DocxBlock(id = "b1", style = DocxBlockStyle.PARAGRAPH, text = "Draft"))
        )
        val styled = DocumentPayload.DocxContent(
            listOf(DocxBlock(id = "b1", style = DocxBlockStyle.HEADING_1, text = "Draft", bold = true))
        )
        history.record(initial, styled)

        val undone = history.undo(styled) as DocumentPayload.DocxContent
        assertEquals(DocxBlockStyle.PARAGRAPH, undone.blocks.first().style)
        assertFalse(undone.blocks.first().bold)
    }
}
