package com.carai.app.android.view.scene3d

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ModelFileTest {
    /** 没声明默认场景时，glTF 规范允许引擎什么都不画：安卓、iOS 正常，鸿蒙可能看不到车 */
    @Test
    fun carModelDeclaresItsDefaultScene() {
        val bytes = RuntimeEnvironment.getApplication().assets.open("scene3d/demo_car/model.glb").use { it.readBytes() }
        val size = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(0, JSONObject(String(bytes, 20, size)).optInt("scene", -1))
    }
}
