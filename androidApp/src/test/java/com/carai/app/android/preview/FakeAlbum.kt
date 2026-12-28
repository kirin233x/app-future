package com.carai.app.android.preview

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File

/** 测试用的系统相册：用真的 SQLite 执行查询条件，排序、分页、按相册筛选写错了都会测出来。共 200 项，每 10 项有 1 个视频，最新的在前 */
internal class FakeAlbum : ContentProvider() {
    /** 真的有人读相册时才建 */
    private val db by lazy { SQLiteDatabase.create(null).also(::fill) }

    override fun onCreate() = true

    private fun fill(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE files(_id INTEGER, media_type INTEGER, bucket_id TEXT, bucket_display_name TEXT, duration INTEGER, _size INTEGER, date_added INTEGER)")
        for (i in 1..COUNT) add(db, i, video = i % 10 == 7, camera = i % 4 != 0, size = 1_000)
        add(db, COUNT + 1, video = false, camera = true, size = 0) // 没下载完的
    }

    private fun add(db: SQLiteDatabase, id: Int, video: Boolean, camera: Boolean, size: Int) = db.execSQL(
        "INSERT INTO files VALUES(?,?,?,?,?,?,?)",
        arrayOf<Any?>(id, if (video) 3 else 1, if (camera) "11" else "22", if (camera) "Camera" else "Screenshots", if (video) id * 1_000 else null, size, 1_000 + id),
    )

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor = db.query("files", columns, where, args, null, null, order)
    override fun getType(uri: Uri) = if ("/video/" in uri.path!!) "video/mp4" else "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = File(context!!.cacheDir, "album_${uri.lastPathSegment}.jpg")
        if ("/video/" in uri.path!!) f.writeBytes(ByteArray(VIDEO_BYTES))
        else f.outputStream().use { Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0

    companion object {
        const val COUNT = 200
        const val VIDEO_BYTES = 5_000

        fun install() { Robolectric.buildContentProvider(FakeAlbum::class.java).create("media") }

        fun allow(app: Application, all: Boolean = true) {
            shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            if (all) shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        }
    }
}
