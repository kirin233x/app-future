package com.carai.app.android.view.scene3d

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Base64
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

/** 把共享层的 SceneTexture 画成一张图。算法三端一致，见 docs/modules/scene3d.md。在后台线程调用 */
internal class SceneCanvas {
    // 拖动调整位置时每一帧都要重画，解码过的图留着
    private val images = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun draw(texture: JSONObject): Bitmap {
        val size = texture.getInt("size").coerceIn(1, MAX_SIZE)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.parseColor(texture.getString("color")))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val layers = texture.optJSONArray("layers") ?: JSONArray()
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            val image = load(layer.getString("image")) ?: continue
            val area = layer.getJSONArray("area").pixels(size)
            val clip = layer.getJSONArray("clip").pixels(size)
            val scale = max(area[2] / image.width, area[3] / image.height) * layer.optDouble("scale", 1.0).toFloat()
            val matrix = Matrix().apply {
                postTranslate(-image.width / 2f, -image.height / 2f)
                postScale(scale, scale)
                postRotate(layer.optDouble("rotation", 0.0).toFloat())
                postTranslate(area[0] + area[2] * layer.optDouble("x", 0.5).toFloat(), area[1] + area[3] * layer.optDouble("y", 0.5).toFloat())
            }
            canvas.save()
            canvas.clipRect(clip[0], clip[1], clip[0] + clip[2], clip[1] + clip[3])
            canvas.drawBitmap(image, matrix, paint)
            canvas.restore()
        }
        return out
    }

    private fun JSONArray.pixels(size: Int) = FloatArray(4) { (getDouble(it) * size).toFloat() }

    private fun load(source: String): Bitmap? = images.get(source) ?: decode(source)?.also { images.put(source, it) }

    /** 读不出来返回 null，跳过这一张 */
    private fun decode(source: String): Bitmap? = runCatching {
        if (source.startsWith("data:image")) {
            val bytes = Base64.decode(source.substringAfter("base64,"), Base64.DEFAULT)
            return@runCatching BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        val path = source.removePrefix("file://")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= MAX_IMAGE) options.inSampleSize *= 2
        BitmapFactory.decodeFile(path, options)
    }.getOrNull()

    private companion object {
        const val MAX_SIZE = 4096
        const val MAX_IMAGE = 1024
        const val CACHE_BYTES = 24 * 1024 * 1024
    }
}
