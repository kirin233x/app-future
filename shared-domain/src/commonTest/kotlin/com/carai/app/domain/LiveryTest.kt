package com.carai.app.domain

import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.livery.CarModel
import com.carai.app.domain.vehicle.livery.LiveryDesign
import com.carai.app.domain.vehicle.livery.openParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LiveryTest {
    private val json = """
        {"version":1,"target":[0,0.5,0],"bounds":{"min":[0,0,0],"max":[1,1,1]},"paint":{"material":"paint","textureSize":2048},
         "parts":[{"id":"door_l","node":"hinge_l","axis":[0,1,0],"open":-62},{"id":"trunk","node":"trunk","axis":[1,0,0],"open":-38}],
         "panels":[
           {"id":"hood","nodes":["paint_hood"],"rect":[0.1,0.2,0.3,0.4],"parts":[{"clip":[0.1,0.2,0.3,0.4],"shift":[0,0]}]},
           {"id":"side_l","nodes":["paint_side_l"],"rect":[0,0,0.6,0.2],
            "parts":[{"clip":[0,0,0.6,0.2],"shift":[0,0]},{"clip":[0.1,0.8,0.2,0.1],"shift":[-0.1,0.75]}]}],
         "anchors":[{"id":"trunk","position":[0,1,-1.5]}]}
    """
    private val model = assertNotNull(CarModel.parse(json))

    @Test
    fun onlyTheOpenPartsTurn() {
        assertEquals(listOf("hinge_l" to -62f, "trunk" to 0f), model.rotations(setOf("door_l")).map { it.node to it.degrees })
    }

    /** 五小时前上报的「后备箱开着」不能当成现在，车模上不打开 */
    @Test
    fun onlyLiveStatusOpensTheTrunk() {
        val now = 1_760_000_000_000
        val status = VehicleStatus("V", 60, 300.0, 100.0, trunkOpen = true, reported = mapOf("doors" to now))
        assertEquals(setOf("trunk"), status.openParts(now))
        assertEquals(emptySet(), status.openParts(now + 5 * 3_600_000L))
        assertEquals(emptySet(), status.copy(reported = emptyMap()).openParts(now))
        assertEquals(emptySet(), status.copy(trunkOpen = false).openParts(now))
    }

    @Test
    fun tappedNodeMapsToItsPanel() {
        assertEquals("hood", model.panelAt("paint_hood")?.id)
        assertNull(model.panelAt("body_glass"))
        assertNull(model.panelAt(""))
    }

    @Test
    fun brokenOrNewerManifestIsRejected() {
        assertNull(CarModel.parse("{"))
        assertNull(CarModel.parse(json.replace("\"version\":1", "\"version\":2")))
    }

    @Test
    fun wholeSideIsDrawnOnBothPieces() {
        val layers = LiveryDesign("#FFFFFF").add("side_l", "a.png").edit(1) { it.copy(x = 0.25f, rotation = 30f) }.toTexture(model).layers
        assertEquals(2, layers.size)
        assertEquals(listOf(0f, 0f, 0.6f, 0.2f), layers[0].area)
        // 车门那块：图片跟着平移，仍然只画在车门自己的范围里
        assertEquals(listOf(-0.1f, 0.75f, 0.6f, 0.2f), layers[1].area)
        assertEquals(listOf(0.1f, 0.8f, 0.2f, 0.1f), layers[1].clip)
        assertTrue(layers.all { it.x == 0.25f && it.rotation == 30f })
    }

    @Test
    fun panelsMissingFromTheModelAreSkipped() {
        val texture = LiveryDesign("#112233").add("roof", "a.png").add("hood", "b.png").toTexture(model)
        assertEquals(listOf("b.png"), texture.layers.map { it.image })
        assertEquals("#112233", texture.color)
        assertEquals(2048, texture.size)
    }

    @Test
    fun editsStayInRange() {
        val layer = LiveryDesign("#FFFFFF").add("hood", "a.png").edit(1) { it.copy(x = -3f, y = 9f, scale = 100f, rotation = -90f) }.layers.single()
        assertEquals(listOf(0f, 1f, LiveryDesign.MAX_SCALE, 270f), listOf(layer.x, layer.y, layer.scale, layer.rotation))
    }

    @Test
    fun layerIdsAreNotReusedWhileOthersRemain() {
        val design = LiveryDesign("#FFFFFF").add("hood", "a").add("hood", "b").remove(1).add("hood", "c")
        assertEquals(listOf(2 to "b", 3 to "c"), design.layers.map { it.id to it.image })
    }

    @Test
    fun fullDesignRejectsMoreImages() {
        val full = (1..LiveryDesign.MAX_LAYERS).fold(LiveryDesign("#FFFFFF")) { d, i -> d.add("hood", "$i.png") }
        assertTrue(full.isFull)
        assertSame(full, full.add("hood", "more.png"))
    }
}
