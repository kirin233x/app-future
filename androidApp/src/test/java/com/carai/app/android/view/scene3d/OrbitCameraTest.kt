package com.carai.app.android.view.scene3d

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OrbitCameraTest {
    private fun camera(yaw: Int, pitch: Int = 0) = JSONObject("""{"target":[0,1,0],"yaw":$yaw,"pitch":$pitch,"distance":5,"minDistance":4,"maxDistance":10}""")

    @Test
    fun standsInFrontAtZeroAndOnTheLeftSideAtNinety() {
        val orbit = OrbitCamera()
        orbit.set(camera(0, 1), false)
        assertEquals(5f, orbit.eye()[2], 0.01f)
        orbit.set(camera(90, 30), false)
        assertArrayEquals(floatArrayOf(4.33f, 3.5f, 0f), orbit.eye(), 0.01f)
    }

    @Test
    fun staysAboveGroundAndWithinZoomRange() {
        val orbit = OrbitCamera().apply { set(camera(0), false) }
        orbit.drag(0f, -1000f)
        assertEquals(1f, orbit.pitch)
        orbit.drag(0f, 1000f)
        assertEquals(75f, orbit.pitch)
        orbit.zoom(100f)
        assertEquals(4f, orbit.distance)
        orbit.zoom(0.01f)
        assertEquals(10f, orbit.distance)
    }

    @Test
    fun turnsTheShortWayAndThenStops() {
        val orbit = OrbitCamera().apply { set(camera(350), false) }
        orbit.set(camera(10), true)
        orbit.step(0.016f)
        assertTrue("${orbit.yaw}", orbit.yaw > 350f)
        var frames = 0
        while (orbit.step(0.016f)) frames++
        assertEquals(370f, orbit.yaw, 0.1f)
        assertTrue("$frames", frames in 20..120)
    }

    @Test
    fun glidesAfterFlingAndTouchStopsIt() {
        val orbit = OrbitCamera().apply { set(camera(0), false) }
        orbit.fling(-600f, 0f)
        assertTrue(orbit.step(0.016f))
        assertTrue(orbit.yaw > 0f)
        orbit.stop()
        assertFalse(orbit.step(0.016f))
    }

    @Test
    fun hidesPointsOnTheFarSide() {
        val orbit = OrbitCamera().apply { set(camera(90), false) }
        assertTrue(orbit.faces(floatArrayOf(1f, 1f, 0f)))
        assertFalse(orbit.faces(floatArrayOf(-1f, 1f, 0f)))
    }

    @Test
    fun widensTheViewOnNarrowScreens() {
        assertEquals(32.0, OrbitCamera.fov(1.6), 0.01)
        assertTrue(OrbitCamera.fov(0.8) > 45)
    }
}
