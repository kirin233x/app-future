package com.carai.app.android.module

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.carai.app.android.host.HostResults
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors

/**
 * 选图 / 拍照 / 选视频（[VideoPicker]）/ 直接读相册（[AlbumReader]）Module（异步单次）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * - 相册：Android 13+ 系统 Photo Picker（无需权限），低版本 ACTION_GET_CONTENT
 * - 拍照：ACTION_IMAGE_CAPTURE 写到 FileProvider 提供的缓存文件（相机权限由共享层先申请）
 * - 保存到相册：Android 10+ 写自己的媒体文件不需要权限，更低版本先申请存储权限
 * - 结果统一压缩（长边 ≤ maxSide、JPEG quality）并按 EXIF 摆正，写到 cacheDir/picked/
 */
class KRMediaModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        if (method == "saveToAlbum") { save(ModuleSupport.args(params).optString("path"), callback); return null }
        if (method == "pickVideos") { VideoPicker.pick(hostActivity ?: appContext, ModuleSupport.args(params), callback); return null }
        when (method) {
            "albums" -> { AlbumReader.albums(appContext, ModuleSupport.args(params), callback); return null }
            "albumItems" -> { AlbumReader.items(appContext, ModuleSupport.args(params), callback); return null }
            "exportItem" -> { AlbumReader.export(appContext, ModuleSupport.args(params), callback); return null }
            "chooseMore" -> { AlbumReader.chooseMore(hostActivity, callback); return null }
        }
        if (method != "pickImages") return super.call(method, params, callback)
        val a = ModuleSupport.args(params)
        val opts = Options(a.optString("source", "album"), a.optInt("maxCount", 1).coerceIn(1, 9), a.optInt("maxSide", 1920), a.optInt("quality", 80))
        val ctx = hostActivity ?: appContext
        if (opts.source == "camera") takePhoto(ctx, opts, callback) else pickFromAlbum(ctx, opts, callback)
        return null
    }

    private data class Options(val source: String, val maxCount: Int, val maxSide: Int, val quality: Int)

    private fun pickFromAlbum(ctx: Context, o: Options, callback: ((Any?) -> Unit)?) {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply {
                type = "image/*"
                if (o.maxCount > 1) putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, o.maxCount)
            }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, o.maxCount > 1)
            }
        }
        HostResults.launchForFiles(ctx, intent) { code, data, release ->
            if (code != Activity.RESULT_OK || data == null) { release(); return@launchForFiles reply(callback, code) }
            val uris = mutableListOf<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris += clip.getItemAt(i).uri }
            if (uris.isEmpty()) data.data?.let { uris += it }
            process(ctx, uris.take(o.maxCount), o, callback, release)
        }
    }

    private fun takePhoto(ctx: Context, o: Options, callback: ((Any?) -> Unit)?) {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("output", uri)
        }
        HostResults.launch(ctx, intent) { code, _ ->
            if (code != Activity.RESULT_OK || !file.exists() || file.length() == 0L) return@launch reply(callback, code)
            process(ctx, listOf(Uri.fromFile(file)), o, callback) { file.delete() }
        }
    }

    private fun save(path: String, callback: ((Any?) -> Unit)?) {
        val ctx = appContext.applicationContext
        val act = hostActivity
        if (Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(ctx, WRITE) == PackageManager.PERMISSION_GRANTED) {
            write(ctx, File(path), callback)
        } else if (act == null) {
            ModuleSupport.reply(callback, ModuleSupport.fail("denied", "没有存储权限"))
        } else {
            PermissionDispatcher.request(act, "photos_write", arrayOf(WRITE)) {
                if (ContextCompat.checkSelfPermission(ctx, WRITE) == PackageManager.PERMISSION_GRANTED) write(ctx, File(path), callback)
                else ModuleSupport.reply(callback, ModuleSupport.fail("denied", "没有存储权限"))
            }
        }
    }

    private fun write(ctx: Context, file: File, callback: ((Any?) -> Unit)?) = io.execute {
        val result = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val mime = bounds.outMimeType ?: throw IOException("不是图片文件")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "CarAI_${System.currentTimeMillis()}.${mime.substringAfter('/').replace("jpeg", "jpg")}")
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("无法写入相册")
            try {
                cr.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                if (Build.VERSION.SDK_INT >= 29) cr.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                cr.delete(uri, null, null)
                throw e
            }
            ModuleSupport.ok()
        } catch (e: Exception) {
            ModuleSupport.fail("io", e.message ?: "保存失败")
        }
        ModuleSupport.reply(callback, result)
    }

    private fun reply(callback: ((Any?) -> Unit)?, resultCode: Int) {
        val r = if (resultCode == Activity.RESULT_FIRST_USER) ModuleSupport.fail("unavailable", "没有可用的相册 / 相机应用")
        else ModuleSupport.fail("cancelled", "已取消")
        ModuleSupport.reply(callback, r)
    }

    /** 解码 + 缩放 + 摆正 + 压缩放到后台线程，结果回主线程 */
    private fun process(ctx: Context, uris: List<Uri>, o: Options, callback: ((Any?) -> Unit)?, after: () -> Unit = {}) {
        io.execute {
            val out = JSONArray()
            val result = try {
                val dir = File(ctx.cacheDir, "picked").apply { mkdirs() }
                uris.forEachIndexed { i, uri -> compress(ctx, uri, File(dir, "img_${System.currentTimeMillis()}_$i.jpg"), o.maxSide, o.quality)?.let { out.put(it) } }
                if (out.length() == 0) ModuleSupport.fail("io", "读取图片失败") else ModuleSupport.ok("images" to out)
            } catch (e: Throwable) {
                ModuleSupport.fail("io", e.message ?: "读取图片失败")
            } finally {
                after()
            }
            ModuleSupport.reply(callback, result)
        }
    }

    companion object {
        const val MODULE_NAME = "KRMediaModule"
        private const val WRITE = Manifest.permission.WRITE_EXTERNAL_STORAGE
        private val io = Executors.newSingleThreadExecutor()

        /** 缩小、转正、存成 JPEG，读不了返回 null */
        fun compress(ctx: Context, uri: Uri, target: File, maxSide: Int, quality: Int): JSONObject? {
            val cr = ctx.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // 只读尺寸时 decodeStream 固定返回 null，不能拿它判断失败
            (cr.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            val longSide = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxSide > 0) while (longSide / (sample * 2) >= maxSide) sample *= 2
            val decoded = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
            val rotation = cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            val scale = if (maxSide > 0) minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height)) else 1f
            val matrix = Matrix().apply { if (scale < 1f) postScale(scale, scale); if (rotation != 0) postRotate(rotation.toFloat()) }
            val bitmap = if (scale < 1f || rotation != 0) Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true) else decoded
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), it) }
            val json = JSONObject().put("path", target.absolutePath).put("width", bitmap.width).put("height", bitmap.height)
                .put("size", target.length()).put("mimeType", "image/jpeg")
            if (bitmap !== decoded) decoded.recycle()
            bitmap.recycle()
            return json
        }
    }
}
