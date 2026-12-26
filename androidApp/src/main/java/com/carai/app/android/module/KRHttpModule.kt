package com.carai.app.android.module

import android.util.Base64
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * 网络 Module（OkHttp）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）：
 * - request：{id, method, url, headers, timeout, bodyBase64?, multipart?, downloadTo?, progress, tls?, appendFrom?, stream}
 *   回调多次：headers / chunk / progress / complete / error
 * - cancel：{id}
 */
class KRHttpModule : KuiklyRenderBaseModule() {

    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val args = ModuleSupport.args(params)
        return when (method) {
            "request" -> { request(args, callback); null }
            "cancel" -> { calls.remove(args.optString("id"))?.cancel(); null }
            else -> super.call(method, params, callback)
        }
    }

    private fun request(args: JSONObject, callback: ((Any?) -> Unit)?) {
        val id = args.optString("id")
        val timeout = args.optLong("timeout", 30)
        val wantProgress = args.optBoolean("progress")
        val downloadTo = args.optString("downloadTo").ifEmpty { null }
        val appendFrom = if (args.has("appendFrom")) args.optLong("appendFrom") else null
        val method = args.optString("method", "GET").uppercase()

        fun emit(event: String, vararg pairs: Pair<String, Any?>) = ModuleSupport.reply(callback, JSONObject().apply {
            put("event", event)
            pairs.forEach { (k, v) -> put(k, v) }
        })

        val call = try {
            val headers = Headers.Builder().apply {
                args.optJSONObject("headers")?.let { h -> h.keys().forEach { if (!isGzip(it, h.optString(it))) add(it, h.optString(it)) } }
            }.build()
            val contentType = headers["Content-Type"]?.toMediaTypeOrNull()
            var body: RequestBody? = when {
                args.has("multipart") -> buildMultipart(args)
                args.has("bodyBase64") -> Base64.decode(args.optString("bodyBase64"), Base64.NO_WRAP).toRequestBody(contentType)
                method in setOf("POST", "PUT", "PATCH") -> ByteArray(0).toRequestBody(contentType)
                else -> null
            }
            if (body != null && wantProgress && args.has("multipart")) {
                body = ProgressBody(body) { sent, total -> emit("progress", "bytes" to sent, "total" to total) }
            }
            val request = Request.Builder().url(args.optString("url")).headers(headers).method(method, body).build()
            clientFor(request.url.host, args.optJSONObject("tls")).newBuilder().callTimeout(timeout, TimeUnit.SECONDS).readTimeout(timeout, TimeUnit.SECONDS).build().newCall(request)
        } catch (e: Exception) {
            emit("error", "code" to "invalid", "message" to (e.message ?: "请求参数错误"))
            return
        }
        calls[id] = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                calls.remove(id)
                val code = when {
                    call.isCanceled() -> "cancelled"
                    e is InterruptedIOException -> "timeout"
                    e is SSLHandshakeException || e is SSLPeerUnverifiedException -> "tls"
                    else -> "network"
                }
                emit("error", "code" to code, "message" to (e.message ?: code))
            }

            override fun onResponse(call: Call, response: Response) {
                calls.remove(id)
                response.use { r ->
                    val headers = JSONObject().apply { r.headers.names().forEach { put(it, r.header(it)) } }
                    try {
                        if (downloadTo != null && r.isSuccessful) {
                            val file = File(downloadTo).apply { parentFile?.mkdirs() }
                            val start = if (appendFrom == null) 0 else resumeOffset(r, file, appendFrom)
                            if (appendFrom != null) emit("headers", "headers" to headers)
                            save(r, file, start) { read, total -> if (wantProgress) emit("progress", "bytes" to read, "total" to total) }
                            emit("complete", "status" to r.code, "headers" to headers, "bodyBase64" to "", "savedPath" to file.absolutePath)
                        } else if (args.optBoolean("stream") && r.isSuccessful) {
                            emit("headers", "headers" to headers)
                            r.body?.byteStream()?.forEachChunk { buf, n -> emit("chunk", "bodyBase64" to Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)) }
                            emit("complete", "status" to r.code, "headers" to headers, "bodyBase64" to "")
                        } else {
                            val bytes = r.body?.bytes() ?: ByteArray(0)
                            emit("complete", "status" to r.code, "headers" to headers, "bodyBase64" to Base64.encodeToString(bytes, Base64.NO_WRAP))
                        }
                    } catch (e: IOException) {
                        emit("error", "code" to if (call.isCanceled()) "cancelled" else "io", "message" to (e.message ?: "io"))
                    }
                }
            }
        })
    }

    /** 服务端按要求的位置返回时接着写，返回完整内容时从头写 */
    private fun resumeOffset(r: Response, file: File, appendFrom: Long): Long {
        if (r.code != 206) return 0
        val start = r.header("Content-Range")?.removePrefix("bytes ")?.substringBefore('-')?.toLongOrNull()
        if (start != appendFrom || file.length() < appendFrom) throw IOException("续传位置不一致：$start / $appendFrom")
        return start
    }

    private fun save(r: Response, file: File, start: Long, onProgress: (Long, Long) -> Unit) {
        val length = r.body?.contentLength() ?: -1L
        val total = if (length < 0) -1 else start + length
        var read = start
        var lastEmit = start
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(start)
            out.seek(start)
            r.body?.byteStream()?.forEachChunk { buf, n ->
                out.write(buf, 0, n)
                read += n
                if (read - lastEmit > 64 * 1024 || read == total) {
                    lastEmit = read
                    onProgress(read, total)
                }
            }
        }
    }

    private fun InputStream.forEachChunk(block: (ByteArray, Int) -> Unit) = use { input ->
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            block(buf, n)
        }
    }

    /** gzip 由 OkHttp 自己加并解压；手写了这个请求头，OkHttp 就不解压了 */
    private fun isGzip(name: String, value: String) = name.equals("Accept-Encoding", ignoreCase = true) && !value.equals("identity", ignoreCase = true)

    private fun clientFor(host: String, tls: JSONObject?): OkHttpClient {
        fun list(key: String) = tls?.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        return if (tls == null) client else if (tls.optBoolean("skipVerify")) HttpTls.unverified(client) else HttpTls.client(client, host, list("certificates"), list("pins"))
    }

    private fun buildMultipart(args: JSONObject): RequestBody {
        val parts = args.optJSONArray("multipart")
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
        for (i in 0 until (parts?.length() ?: 0)) {
            val p = parts!!.getJSONObject(i)
            val name = p.optString("name")
            if (p.has("filePath")) {
                val file = File(p.optString("filePath"))
                val type = p.optString("contentType", "application/octet-stream").toMediaTypeOrNull()
                builder.addFormDataPart(name, p.optString("fileName", file.name), file.asRequestBody(type))
            } else {
                builder.addFormDataPart(name, p.optString("value"))
            }
        }
        return builder.build()
    }

    /** 统计上传字节数 */
    private class ProgressBody(private val delegate: RequestBody, private val onProgress: (Long, Long) -> Unit) : RequestBody() {
        override fun contentType() = delegate.contentType()
        override fun contentLength() = delegate.contentLength()
        override fun writeTo(sink: BufferedSink) {
            val total = contentLength()
            var written = 0L
            var lastEmit = 0L
            val counting = object : ForwardingSink(sink) {
                override fun write(source: Buffer, byteCount: Long) {
                    super.write(source, byteCount)
                    written += byteCount
                    if (written - lastEmit > 32 * 1024 || written == total) {
                        lastEmit = written
                        onProgress(written, total)
                    }
                }
            }.buffer()
            delegate.writeTo(counting)
            counting.flush()
        }
    }

    companion object {
        const val MODULE_NAME = "KRHttpModule"

        /** 全局共享连接池；抓包代理等在这里配置，证书见 [HttpTls] */
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
        }
        private val calls = ConcurrentHashMap<String, Call>()
    }
}
