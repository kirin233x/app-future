package com.carai.app.domain.support

import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonPrimitive

/**
 * 按剧本回答的大模型，其余请求交给 [backend]。只能证明协议和边界是对的，**不能当作模型能力的验证**。
 * `llm.script += ScriptedLlm.call("vehicle_unlock")`，一次请求用掉一条；用完了就返回空回复。
 */
class ScriptedLlm(private val backend: HttpEngine) : HttpEngine {
    val script = ArrayDeque<String>()
    private var paused: Pair<CompletableDeferred<Unit>, String>? = null

    /** 下一个回答发完剧本里那一段先停住，放行后再发 [rest]：测试生成到一半时发生的事 */
    fun pause(rest: String): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { paused = it to rest }

    /** 每次请求的正文，检查给了模型什么 */
    val asked = mutableListOf<String>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        if ("/chat/completions" !in request.url) return backend.execute(request)
        asked += request.body?.decodeToString().orEmpty()
        val reply = (script.removeFirstOrNull() ?: say("")).encodeToByteArray()
        val headers = mapOf("Content-Type" to "text/event-stream")
        val onChunk = request.sink?.onChunk ?: return HttpResponse(200, headers, reply)
        // 和真实网络一样分段到达，会切断汉字和 JSON
        request.sink?.onHeaders?.invoke(headers)
        reply.toList().chunked(CHUNK).forEach { onChunk(it.toByteArray()) }
        paused?.let { (gate, rest) ->
            paused = null
            gate.await()
            rest.encodeToByteArray().toList().chunked(CHUNK).forEach { onChunk(it.toByteArray()) }
        }
        return HttpResponse(200, headers, ByteArray(0))
    }

    companion object {
        private const val CHUNK = 64
        const val DONE = "data: [DONE]\n\n"

        /** 文字回答，每 [size] 个字一段 */
        fun say(text: String, size: Int = 2) = text.chunked(size).joinToString("") { delta("""{"content":${JsonPrimitive(it)}}""") } + DONE

        /** 调用工具，参数分段到达 */
        fun call(name: String, args: String = "{}", size: Int = 5) = calls(name to args, size = size)

        fun calls(vararg all: Pair<String, String>, size: Int = 5) = all.withIndex().joinToString("") { (i, c) ->
            delta("""{"tool_calls":[{"index":$i,"id":"c$i","type":"function","function":{"name":"${c.first}","arguments":""}}]}""") +
                c.second.chunked(size).joinToString("") { delta("""{"tool_calls":[{"index":$i,"function":{"arguments":${JsonPrimitive(it)}}}]}""") }
        } + DONE

        fun delta(body: String) = "data: {\"choices\":[{\"delta\":$body}]}\n\n"
    }
}
