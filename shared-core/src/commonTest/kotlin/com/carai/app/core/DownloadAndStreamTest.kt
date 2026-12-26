package com.carai.app.core

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeHttpEngine
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.NetworkException
import com.carai.app.core.net.SseEvent
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.util.Codec
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadAndStreamTest {
    private val files = InMemoryFileSystem()

    /** 支持续传的下载服务，每次最多给 [limit] 个字节就断线 */
    private inner class Server(var content: String, var etag: String? = "\"v1\"") : HttpEngine {
        var limit = Int.MAX_VALUE
        var status = 200
        val requests = mutableListOf<HttpRequest>()

        override suspend fun execute(request: HttpRequest): HttpResponse {
            requests += request
            if (status != 200) return HttpResponse(status, emptyMap(), ByteArray(0))
            val sink = request.sink!!
            val asked = request.headers["Range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
            if (asked != null && asked >= content.length && request.headers["If-Range"] == etag) return HttpResponse(416, emptyMap(), ByteArray(0))
            val from = asked?.takeIf { request.headers["If-Range"] == etag } ?: 0
            val headers = buildMap {
                etag?.let { put("ETag", it) }
                if (from > 0) put("Content-Range", "bytes $from-${content.length - 1}/${content.length}") else put("Content-Length", "${content.length}")
            }
            sink.onHeaders(headers)
            files.writeText(request.downloadTo!!, content.substring(from).take(limit), append = from > 0)
            if (content.length - from > limit) throw NetworkException("断线")
            return HttpResponse(if (from > 0) 206 else 200, headers, ByteArray(0), request.downloadTo)
        }
    }

    private fun AppResult<*>.error() = (this as AppResult.Failure).error

    private suspend fun download(server: Server, url: String = "https://cdn/f?sign=1") =
        CoreGraph.forTest(httpEngine = server, fileSystem = files).httpClient(HttpConfig()).download(url, "/d/f", resume = true)

    @Test
    fun continuesAfterDisconnect() = runTest {
        val server = Server("0123456789").apply { limit = 4 }
        assertEquals("/d/f", download(server).getOrNull())
        assertEquals("0123456789", files.readText("/d/f"))
        assertEquals(listOf(null, "bytes=4-", "bytes=8-"), server.requests.map { it.headers["Range"] })
        assertEquals(listOf("f"), files.list("/d"), "不留临时文件")
    }

    /** 下到第 6 个字节后被打断（页面关闭、杀进程） */
    private suspend fun interrupted(server: Server) {
        server.limit = 6
        val once = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = try {
                server.execute(request)
            } catch (e: NetworkException) {
                throw NetworkException("打断", retryable = false)
            }
        }
        CoreGraph.forTest(httpEngine = once, fileSystem = files).httpClient(HttpConfig()).download("https://cdn/f?sign=1", "/d/f", resume = true)
        server.limit = Int.MAX_VALUE
    }

    @Test
    fun continuesInNextCallEvenIfSignatureChanged() = runTest {
        val server = Server("0123456789")
        files.writeText("/d/f", "旧文件")
        interrupted(server)
        assertEquals("旧文件", files.readText("/d/f"), "没下完不能动目标文件")
        download(server, "https://cdn/f?sign=2")
        assertEquals("bytes=6-", server.requests.last().headers["Range"])
        assertEquals("0123456789", files.readText("/d/f"))
    }

    @Test
    fun startsOverWhenContentChangedOrCannotVerify() = runTest {
        val server = Server("0123456789")
        interrupted(server)
        server.content = "abcdefghij"
        server.etag = "\"v2\""
        download(server)
        assertEquals("abcdefghij", files.readText("/d/f"))

        val noTag = Server("0123456789", etag = null)
        interrupted(noTag)
        download(noTag)
        assertNull(noTag.requests.last().headers["Range"])
        assertEquals("0123456789", files.readText("/d/f"))
    }

    @Test
    fun givesUpWithoutProgressAndOnClientErrors() = runTest {
        val broken = Server("0123456789").apply { limit = 0 }
        assertIs<AppError.Network>(download(broken).error())
        assertEquals(3, broken.requests.size)
        val missing = Server("").apply { status = 404 }
        assertEquals(404, assertIs<AppError.Http>(download(missing).error()).status)
        assertEquals(1, missing.requests.size)
        assertFalse(files.exists("/d/f"))
    }

    @Test
    fun parsesEventsAcrossChunks() = runTest {
        val body = ": 注释\r\ndata: 你好\r\ndata: 世界\r\n\r\nevent: done\nid: 7\ndata: {}\n\nretry: 3\n\ndata: 最后一条"
        val engine = MockHttpEngine().on(null, "/chat") { HttpResponse(200, emptyMap(), body.encodeToByteArray()) }
        val http = CoreGraph.forTest(httpEngine = engine).httpClient(HttpConfig("https://x"))
        val events = mutableListOf<SseEvent>()
        assertTrue(http.sse(HttpMethod.POST, "/chat") { events += it }.isSuccess)
        assertEquals(listOf(SseEvent("你好\n世界"), SseEvent("{}", "done", "7"), SseEvent("最后一条", id = "7")), events)
        assertFailsWith<IllegalStateException> { http.sse(HttpMethod.POST, "/chat") { error("页面出错") } }
    }

    /** 鸿蒙要到结束才知道状态码：错误内容分段来了，也要当成错误返回 */
    @Test
    fun errorBodyIsNotAnEvent() = runTest {
        val ch = FakeNativeChannel().onAsync("KRHttpModule.request") { p, emit ->
            assertTrue("\"stream\":true" in p)
            emit("""{"event":"headers","headers":{}}""")
            emit("""{"event":"chunk","bodyBase64":"${Codec.base64Encode("""{"error":"额度用完"}""".encodeToByteArray())}"}""")
            emit("""{"event":"complete","status":429,"headers":{},"bodyBase64":""}""")
        }
        val http = CoreGraph.forTest(httpEngine = NativeHttpEngine(ch)).httpClient(HttpConfig("https://x"))
        val events = mutableListOf<SseEvent>()
        val error = http.sse(HttpMethod.POST, "/chat") { events += it }.error()
        assertTrue("额度用完" in assertIs<AppError.Http>(error).body)
        assertTrue(events.isEmpty())
    }
}
