package com.carai.app.android.module

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors

/**
 * 直接读系统相册（KRMediaModule 的 albums / albumItems / exportItem / chooseMore），给 App 自己的选择页用。协议见 docs/modules/bridge.md。
 * 每一项的 id 和地址都是 `content://media/…`，缩略图由 KRImageAdapter（Glide）加载，视频也能取到画面。
 */
internal object AlbumReader {
    private val io = Executors.newSingleThreadExecutor()
    private val FILES: Uri = MediaStore.Files.getContentUri("external")
    /** 常量类里 Android 10 才公开，列一直都有 */
    private const val BUCKET_ID = "bucket_id"
    private const val BUCKET_NAME = "bucket_display_name"
    private const val DURATION = "duration"

    fun albums(ctx: Context, a: JSONObject, callback: ((Any?) -> Unit)?) = run(ctx, callback) {
        class Album(val name: String, val cover: String) { var count = 0 }
        val albums = LinkedHashMap<String, Album>()
        query(ctx, a.optString("kinds"), "", arrayOf(FileColumns._ID, FileColumns.MEDIA_TYPE, BUCKET_ID, BUCKET_NAME)).use { c ->
            while (c.moveToNext()) {
                // 按新旧排好了，每个相册遇到的第一张就是封面
                fun count(id: String, name: String) { albums.getOrPut(id) { Album(name, uri(c).toString()) }.count++ }
                count("", "")
                c.getString(2)?.let { count(it, c.getString(3) ?: File.separator) }
            }
        }
        val list = JSONArray()
        albums.forEach { (id, album) -> list.put(JSONObject().put("id", id).put("name", album.name).put("count", album.count).put("cover", album.cover)) }
        ModuleSupport.ok("albums" to list, "limited" to isLimited(ctx))
    }

    fun items(ctx: Context, a: JSONObject, callback: ((Any?) -> Unit)?) = run(ctx, callback) {
        val limit = a.optInt("limit", 60)
        val items = JSONArray()
        query(ctx, a.optString("kinds"), a.optString("album"), arrayOf(FileColumns._ID, FileColumns.MEDIA_TYPE, DURATION, FileColumns.SIZE)).use { c ->
            // 直接移到要的位置，不拼 LIMIT：各系统版本写法不一样
            if (c.moveToPosition(a.optInt("offset"))) do {
                val uri = uri(c).toString()
                items.put(JSONObject().put("id", uri).put("uri", uri).put("video", isVideo(c)).put("durationMs", c.getLong(2)).put("size", c.getLong(3)))
            } while (items.length() < limit && c.moveToNext())
        }
        ModuleSupport.ok("items" to items)
    }

    fun export(ctx: Context, a: JSONObject, callback: ((Any?) -> Unit)?) = io.execute {
        val copied = mutableListOf<File>()
        val result = try {
            val uri = Uri.parse(a.optString("id"))
            require(uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY) { "不是相册里的内容" }
            val dir = File(ctx.cacheDir, "picked").apply { mkdirs() }
            val name = System.nanoTime()
            val file = if (ctx.contentResolver.getType(uri)?.startsWith("video/") == true) VideoPicker.copy(ctx, uri, File(dir, "video_$name"), a.optLong("maxBytes", Long.MAX_VALUE), copied)
            else KRMediaModule.compress(ctx, uri, File(dir, "img_$name.jpg").also { copied += it }, a.optInt("maxSide", 1920), a.optInt("quality", 80)) ?: throw FileNotFoundException()
            file.put("ok", true)
        } catch (e: VideoPicker.TooLargeException) {
            ModuleSupport.fail("too_large", "视频太大")
        } catch (e: Throwable) {
            ModuleSupport.fail("io", e.message ?: "读取失败")
        }
        if (!result.optBoolean("ok")) copied.forEach { it.delete() }
        ModuleSupport.reply(callback, result)
    }

    /** Android 14 起，已经允许一部分时再申请，系统会再次弹出选择框；更早的版本没有「一部分」 */
    fun chooseMore(act: Activity?, callback: ((Any?) -> Unit)?) {
        if (act == null) ModuleSupport.reply(callback, ModuleSupport.fail("unavailable", "页面未就绪"))
        else PermissionDispatcher.request(act, "photos", KRPermissionModule.photoPermissions().toTypedArray()) { ModuleSupport.reply(callback, ModuleSupport.ok()) }
    }

    private fun isLimited(ctx: Context) = Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED

    private fun run(ctx: Context, callback: ((Any?) -> Unit)?, block: () -> JSONObject) = io.execute {
        val result = try {
            block()
        } catch (e: SecurityException) {
            ModuleSupport.fail("denied", "没有相册权限")
        } catch (e: Exception) {
            ModuleSupport.fail("io", e.message ?: "读取相册失败")
        }
        ModuleSupport.reply(callback, result)
    }

    private fun query(ctx: Context, kinds: String, album: String, columns: Array<String>): Cursor {
        val types = when (kinds) { "image" -> listOf(FileColumns.MEDIA_TYPE_IMAGE); "video" -> listOf(FileColumns.MEDIA_TYPE_VIDEO); else -> listOf(FileColumns.MEDIA_TYPE_IMAGE, FileColumns.MEDIA_TYPE_VIDEO) }
        // 没下载完的文件大小是 0
        val where = "${FileColumns.MEDIA_TYPE} IN (${types.joinToString()}) AND ${FileColumns.SIZE} > 0" + if (album.isEmpty()) "" else " AND $BUCKET_ID = ?"
        val args = if (album.isEmpty()) null else arrayOf(album)
        return ctx.contentResolver.query(FILES, columns, where, args, "${FileColumns.DATE_ADDED} DESC, ${FileColumns._ID} DESC") ?: throw FileNotFoundException("相册不可用")
    }

    /** 前两列固定是 _ID、MEDIA_TYPE */
    private fun isVideo(c: Cursor) = c.getInt(1) == FileColumns.MEDIA_TYPE_VIDEO
    private fun uri(c: Cursor): Uri = ContentUris.withAppendedId(if (isVideo(c)) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0))
}
