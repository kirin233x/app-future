package com.carai.app.domain

import com.carai.app.domain.vehicle.livery.LiveryDesign
import com.carai.app.domain.vehicle.livery.LiveryEditor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveryEditorTest {
    private val editor = LiveryEditor("#FFFFFF", "hood")
    private val state get() = editor.state.value

    @Test
    fun addedPictureIsSelectedOnItsPanel() {
        assertTrue(editor.add("a.png", "door_l", 0.5f))
        assertEquals("door_l", state.panel)
        assertEquals("a.png" to 0.5f, state.layer?.let { it.image to it.scale })
    }

    @Test
    fun selectingPanelPicksItsTopPicture() {
        editor.add("a.png"); editor.add("b.png"); editor.add("c.png", "roof")
        editor.select("hood")
        assertEquals("b.png", state.layer?.image)
        editor.select("trunk")
        assertNull(state.layer)
    }

    @Test
    fun wholeDragIsOneUndoStep() {
        editor.add("a.png")
        listOf(0.4f, 0.3f, 0.2f).forEach { x -> editor.edit { it.copy(x = x) } }
        editor.commit()
        editor.undo()
        assertEquals(0.5f, state.layer?.x)
        editor.undo()
        assertNull(state.layer)
        assertFalse(state.canUndo)
        editor.undo()
        assertEquals(LiveryDesign("#FFFFFF"), state.design)
    }

    @Test
    fun removeAndUndoRestoresPicture() {
        editor.add("a.png"); editor.add("b.png")
        editor.remove()
        assertEquals("a.png", state.layer?.image)
        editor.undo()
        assertEquals(listOf("a.png", "b.png"), state.design.layers.map { it.image })
    }

    @Test
    fun repaintKeepsPictures() {
        editor.add("a.png")
        editor.paint("#000000")
        assertEquals("#000000" to 1, state.design.color to state.design.layers.size)
    }

    @Test
    fun fullDesignRefusesMore() {
        repeat(LiveryDesign.MAX_LAYERS) { assertTrue(editor.add("$it.png")) }
        assertFalse(editor.add("more.png"))
        assertEquals(LiveryDesign.MAX_LAYERS, state.design.layers.size)
    }
}
