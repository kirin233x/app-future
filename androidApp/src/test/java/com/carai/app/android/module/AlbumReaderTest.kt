package com.carai.app.android.module

import android.app.Application
import android.os.Looper
import com.carai.app.android.host.HostRuntime
import com.carai.app.android.preview.FakeAlbum
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 读相册：分页、按相册筛选、只读到允许的地址、超大视频不留半个文件 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class AlbumReaderTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        HostRuntime::class.java.getDeclaredField("app").apply { isAccessible = true }.set(HostRuntime, app)
        FakeAlbum.install()
    }

    private fun call(method: String, vararg params: Pair<String, Any>): JSONObject {
        var reply: JSONObject? = null
        KRMediaModule().call(method, JSONObject(params.toMap()).toString()) { reply = JSONObject(it as String) }
        val end = System.nanoTime() + 5_000_000_000
        while (reply == null && System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        return checkNotNull(reply) { "$method 没有回调" }
    }

    private fun items(album: String = "", kinds: String = "all", offset: Int = 0, limit: Int = 60): List<JSONObject> {
        val r = call("albumItems", "album" to album, "kinds" to kinds, "offset" to offset, "limit" to limit)
        assertTrue("$r", r.getBoolean("ok"))
        return r.getJSONArray("items").let { a -> (0 until a.length()).map(a::getJSONObject) }
    }

    @Test
    fun albumsHaveCountsAndNewestCover() {
        val r = call("albums", "kinds" to "all")
        val albums = r.getJSONArray("albums").let { a -> (0 until a.length()).map(a::getJSONObject) }
        assertEquals(listOf("" to 200, "Screenshots" to 50, "Camera" to 150), albums.map { it.getString("name") to it.getInt("count") })
        assertEquals("content://media/external/images/media/200", albums[0].getString("cover"))
        assertEquals("没有视频权限以外的内容", 20, call("albums", "kinds" to "video").getJSONArray("albums").getJSONObject(0).getInt("count"))
        assertTrue("没有全部权限时是「只允许一部分」", r.getBoolean("limited"))
        FakeAlbum.allow(app)
        assertFalse(call("albums", "kinds" to "all").getBoolean("limited"))
    }

    @Test
    fun pagesDoNotOverlapAndEnd() {
        val all = generateSequence(0) { it + 60 }.map { items(offset = it) }.takeWhile { it.isNotEmpty() }.toList().flatten().map { it.getString("id") }
        assertEquals(200, all.size)
        assertEquals(200, all.distinct().size)
        assertTrue(all.first().endsWith("/200") && all.last().endsWith("/1"))
        assertEquals(emptyList<JSONObject>(), items(offset = 200))
    }

    @Test
    fun filtersByAlbumAndKind() {
        assertEquals(50, items(album = "22", limit = 200).size)
        val videos = items(kinds = "video", limit = 200)
        assertEquals(20, videos.size)
        assertTrue(videos.all { it.getBoolean("video") && it.getLong("durationMs") > 0 && "/video/" in it.getString("uri") })
        assertTrue(items(kinds = "image", limit = 200).none { it.getBoolean("video") })
    }

    @Test
    fun exportsCompressedImage() {
        val r = call("exportItem", "id" to items(kinds = "image")[0].getString("id"), "maxSide" to 100, "quality" to 80, "maxBytes" to 1L)
        assertTrue("$r", r.getBoolean("ok"))
        assertEquals(100 to 50, r.getInt("width") to r.getInt("height"))
        assertTrue(File(r.getString("path")).length() == r.getLong("size"))
    }

    @Test
    fun refusesOtherAppsContentAndLargeVideos() {
        // 参数来自页面，不能借它读别的内容
        for (id in listOf("file:///data/data/x", "content://com.other/1", "content://contacts/1", "")) {
            assertEquals(id, "io", call("exportItem", "id" to id, "maxSide" to 100, "quality" to 80, "maxBytes" to 1L).getString("code"))
        }
        val video = items(kinds = "video")[0].getString("id")
        assertEquals("too_large", call("exportItem", "id" to video, "maxSide" to 100, "quality" to 80, "maxBytes" to FakeAlbum.VIDEO_BYTES - 1L).getString("code"))
        assertEquals("不留半个文件", emptyList<String>(), File(app.cacheDir, "picked").list().orEmpty().toList())
    }
}
