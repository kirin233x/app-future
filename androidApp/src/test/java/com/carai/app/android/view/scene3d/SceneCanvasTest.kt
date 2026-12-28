package com.carai.app.android.view.scene3d

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneCanvasTest {
    /** 左半红、右半蓝 */
    private val picture = File(RuntimeEnvironment.getApplication().cacheDir, "p.png").apply {
        val b = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        for (x in 0 until 40) for (y in 0 until 20) b.setPixel(x, y, if (x < 20) Color.RED else Color.BLUE)
        outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.path

    private fun draw(layer: String) = SceneCanvas().draw(JSONObject("""{"material":"paint","size":100,"color":"#00FF00","layers":[$layer]}"""))

    private fun layer(image: String = picture, clip: String = "[0.2,0.2,0.4,0.2]", rotation: Int = 0, scale: Float = 1f) =
        """{"image":"$image","area":[0.2,0.2,0.4,0.2],"clip":$clip,"x":0.5,"y":0.5,"scale":$scale,"rotation":$rotation}"""

    @Test
    fun fillsTheAreaAndNothingElse() {
        val b = draw(layer())
        assertEquals(Color.RED, b.getPixel(25, 30))
        assertEquals(Color.BLUE, b.getPixel(55, 30))
        assertEquals(Color.GREEN, b.getPixel(10, 30))
        assertEquals(Color.GREEN, b.getPixel(25, 45))
    }

    @Test
    fun neverPaintsOutsideTheClip() {
        val b = draw(layer(clip = "[0.2,0.2,0.1,0.2]", scale = 4f))
        assertEquals(Color.RED, b.getPixel(25, 30))
        assertEquals(Color.GREEN, b.getPixel(35, 30))
    }

    @Test
    fun rotatesClockwise() {
        // 转 90 度：原来的左边到了上面
        val b = draw(layer(rotation = 90, scale = 0.5f))
        assertEquals(Color.RED, b.getPixel(40, 24))
        assertEquals(Color.BLUE, b.getPixel(40, 36))
    }

    @Test
    fun missingPictureIsSkipped() {
        assertEquals(Color.GREEN, draw(layer(image = "/nope.png")).getPixel(40, 30))
        assertEquals(Color.GREEN, draw(layer(image = "data:image/png;base64,xx")).getPixel(40, 30))
    }
}
