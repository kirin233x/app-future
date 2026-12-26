package com.carai.app.android.module

import android.app.Application
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/** 起一个真的 HTTP 服务，验证 OkHttp 这一层：gzip 解压、上传、下载 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class KRHttpModuleTest {
    private val text = "你好 kuikly ".repeat(500)
    private val requests = Collections.synchronizedList(mutableListOf<String>())
    private val server = ServerSocket(0, 10, InetAddress.getByName("localhost")).also { s ->
        thread(isDaemon = true) { while (!s.isClosed) runCatching { serve(s) } }
    }

    private fun serve(s: ServerSocket) = s.accept().use { c ->
        val input = c.getInputStream()
        val head = ByteArrayOutputStream()
        while (!head.toString("ISO-8859-1").endsWith("\r\n\r\n")) head.write(input.read())
        val h = head.toString("ISO-8859-1")
        val length = Regex("(?i)content-length: (\\d+)").find(h)?.groupValues?.get(1)?.toInt() ?: 0
        val sent = ByteArray(length).also { b -> var n = 0; while (n < length) n += input.read(b, n, length - n) }
        requests += h + sent.toString(Charsets.UTF_8)
        val gzip = Regex("(?i)accept-encoding: gzip").containsMatchIn(h)
        val body = text.toByteArray().let { raw -> if (gzip) ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(raw) } }.toByteArray() else raw }
        c.getOutputStream().run {
            write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: ${body.size}\r\n" + (if (gzip) "Content-Encoding: gzip\r\n" else "") + "\r\n").toByteArray())
            write(body)
            flush()
        }
    }

    @After
    fun tearDown() = server.close()

    private fun send(vararg args: Pair<String, Any?>): List<JSONObject> {
        val events = Collections.synchronizedList(mutableListOf<JSONObject>())
        val params = JSONObject(mapOf("id" to "r1", "method" to "GET", "url" to "http://localhost:${server.localPort}/a") + args)
        KRHttpModule().call("request", params.toString()) { events += JSONObject(it as String) }
        val deadline = System.currentTimeMillis() + 10_000
        while (events.none { it.getString("event") != "progress" } && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return events.toList()
    }

    private fun bodyOf(e: JSONObject) = String(Base64.decode(e.getString("bodyBase64"), Base64.NO_WRAP))

    @Test
    fun gzipIsRequestedAndDecoded() {
        assertEquals(text, bodyOf(send("headers" to mapOf("Accept-Encoding" to "gzip")).last()))
        assertTrue(requests.last().contains("Accept-Encoding: gzip", ignoreCase = true))
        assertEquals(text, bodyOf(send("headers" to mapOf("Accept-Encoding" to "identity")).last()))
        assertFalse(requests.last().contains("gzip"))
    }

    @Test
    fun downloadReportsTotalAndWritesFile() {
        val file = File.createTempFile("download", ".txt")
        val events = send("headers" to mapOf("Accept-Encoding" to "identity"), "downloadTo" to file.path, "progress" to true)
        assertEquals(text.toByteArray().size.toLong(), events.first { it.getString("event") == "progress" }.getLong("total"))
        assertEquals(file.absolutePath, events.last().getString("savedPath"))
        assertEquals(text, file.readText())
        file.delete()
    }

    @Test
    fun uploadSendsFieldsAndFile() {
        val file = File.createTempFile("upload", ".txt").apply { writeText("file-content") }
        val parts = JSONArray(listOf(JSONObject(mapOf("name" to "type", "value" to "avatar")), JSONObject(mapOf("name" to "file", "filePath" to file.path, "fileName" to "a.txt", "contentType" to "text/plain"))))
        val events = send("method" to "POST", "multipart" to parts, "progress" to true)
        assertEquals(200, events.last().getInt("status"))
        val sent = requests.last()
        assertTrue("name=\"type\"" in sent && "avatar" in sent && "filename=\"a.txt\"" in sent && "file-content" in sent)
        assertTrue(events.any { it.getString("event") == "progress" && it.getLong("bytes") == it.getLong("total") })
        file.delete()
    }
}
