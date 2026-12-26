package com.carai.app.android.module

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.carai.app.android.host.HostResults
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors

/**
 * 选视频 / 拍视频（KRMediaModule.pickVideos）。协议见 docs/modules/bridge.md。
 * 相册用系统选择器，拍摄用系统相机；结果复制到 cacheDir/picked/ 并取第一帧做封面，不压缩。
 */
internal object VideoPicker {
    private class TooLargeException : Exception("too_large")

    private val io = Executors.newSingleThreadExecutor()

    fun pick(ctx: Context, a: JSONObject, callback: ((Any?) -> Unit)?) {
        val maxCount = a.optInt("maxCount", 1).coerceIn(1, 9)
        val maxBytes = a.optLong("maxBytes", Long.MAX_VALUE)
        if (a.optString("source") == "camera") return capture(ctx, a.optInt("maxSeconds", 60), maxBytes, callback)
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply {
                type = "video/*"
                if (maxCount > 1) putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, maxCount)
            }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "video/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, maxCount > 1)
            }
        }
        HostResults.launchForFiles(ctx, intent) { code, data, release ->
            if (code != Activity.RESULT_OK || data == null) { release(); return@launchForFiles failed(callback, code) }
            val clip = data.clipData
            val uris = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
            process(ctx, uris.take(maxCount), maxBytes, callback, release)
        }
    }

    private fun capture(ctx: Context, maxSeconds: Int, maxBytes: Long, callback: ((Any?) -> Unit)?) {
        val file = File(File(ctx.cacheDir, "camera").apply { mkdirs() }, "video_${System.currentTimeMillis()}.mp4")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_VIDEO_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            putExtra(MediaStore.EXTRA_DURATION_LIMIT, maxSeconds)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("output", uri)
        }
        HostResults.launch(ctx, intent) { code, _ ->
            if (code != Activity.RESULT_OK || file.length() == 0L) return@launch failed(callback, code)
            process(ctx, listOf(Uri.fromFile(file)), maxBytes, callback) { file.delete() }
        }
    }

    private fun failed(callback: ((Any?) -> Unit)?, resultCode: Int) = ModuleSupport.reply(
        callback,
        if (resultCode == Activity.RESULT_FIRST_USER) ModuleSupport.fail("unavailable", "没有可用的相册 / 相机应用") else ModuleSupport.fail("cancelled", "已取消"),
    )

    private fun process(ctx: Context, uris: List<Uri>, maxBytes: Long, callback: ((Any?) -> Unit)?, after: () -> Unit) = io.execute {
        val copied = mutableListOf<File>()
        val result = try {
            val dir = File(ctx.cacheDir, "picked").apply { mkdirs() }
            val out = JSONArray()
            uris.forEachIndexed { i, uri -> out.put(copy(ctx, uri, File(dir, "video_${System.currentTimeMillis()}_$i"), maxBytes, copied)) }
            if (out.length() == 0) ModuleSupport.fail("io", "读取视频失败") else ModuleSupport.ok("videos" to out)
        } catch (e: TooLargeException) {
            copied.forEach { it.delete() }
            ModuleSupport.fail("too_large", "视频太大")
        } catch (e: Exception) {
            copied.forEach { it.delete() }
            ModuleSupport.fail("io", e.message ?: "读取视频失败")
        } finally {
            after()
        }
        ModuleSupport.reply(callback, result)
    }

    /** [base] 是不带扩展名的目标文件 */
    private fun copy(ctx: Context, uri: Uri, base: File, maxBytes: Long, copied: MutableList<File>): JSONObject {
        val mime = ctx.contentResolver.getType(uri) ?: "video/mp4"
        val target = File("${base.path}.${MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp4"}").also { copied += it }
        ctx.contentResolver.openInputStream(uri)!!.use { it.copyTo(target, maxBytes) }
        val info = JSONObject().put("path", target.path).put("size", target.length()).put("mimeType", mime)
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(target.path)
            val number = { key: Int -> reader.extractMetadata(key)?.toLongOrNull() ?: 0L }
            val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotated = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
            info.put("width", if (rotated) height else width).put("height", if (rotated) width else height)
            info.put("durationMs", number(MediaMetadataRetriever.METADATA_KEY_DURATION))
            reader.getFrameAtTime(0)?.let { frame ->
                val cover = File("${base.path}.jpg").also { copied += it }
                cover.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                frame.recycle()
                info.put("cover", cover.path)
            }
        } finally {
            reader.release()
        }
        return info
    }

    /** 边复制边数大小：有的相册应用不提供文件大小 */
    private fun InputStream.copyTo(target: File, maxBytes: Long) = target.outputStream().use { out ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw TooLargeException()
            out.write(buffer, 0, n)
        }
    }
}
