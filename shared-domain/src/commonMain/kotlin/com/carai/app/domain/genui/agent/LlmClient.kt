package com.carai.app.domain.genui.agent

import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.BreakerPolicy
import com.carai.app.core.net.CircuitBreaker
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

data class LlmConfig(val baseUrl: String, val apiKey: String, val model: String) {
    val isValid: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
    val chatUrl: String get() = baseUrl.trimEnd('/') + "/chat/completions"
}

/** [raw] 是参数原文；写坏了、解析不出来时 [args] 是空的 */
data class LlmToolCall(val id: String, val name: String, val args: JsonObject, val raw: String = "")

/** 模型的一次回复。[message] 是原样的 assistant 消息，继续对话时要放回历史里 */
data class LlmTurn(val content: String, val toolCalls: List<LlmToolCall>, val message: JsonObject)

/** OpenAI 兼容的 `/chat/completions`，只管协议；GenUI 演示和助手共用 */
class LlmClient(private val config: LlmConfig, private val http: HttpClient, private val breaker: CircuitBreaker? = null) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** @param onPartial 传了就用流式：每收到一段就回调到目前为止的全部内容，返回值和不传时一样 */
    suspend fun chat(messages: List<JsonElement>, tools: JsonArray, onPartial: ((LlmPartial) -> Unit)? = null): AppResult<LlmTurn> {
        val body = buildJsonObject {
            put("model", config.model)
            put("messages", JsonArray(messages))
            if (tools.isNotEmpty()) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
            put("temperature", 0.2)
            if (onPartial != null) put("stream", true)
        }
        val headers = mapOf("Authorization" to "Bearer ${config.apiKey}")
        return when (val r = if (breaker == null) send(headers, body, onPartial) else breaker.run { send(headers, body, onPartial) }) {
            is AppResult.Failure -> if (r.error is AppError.Platform) r else requestFailed(r.error)
            is AppResult.Success -> r
        }
    }

    private suspend fun send(headers: Map<String, String>, body: JsonObject, onPartial: ((LlmPartial) -> Unit)?): AppResult<LlmTurn> {
        if (onPartial != null) return respondsWithin(FIRST_EVENT_MS) { started -> stream(headers, body, started, onPartial) }
        val text = when (val r = http.requestText(HttpMethod.POST, config.chatUrl, headers = headers, body = body)) {
            is AppResult.Failure -> return r
            is AppResult.Success -> r.value
        }
        val root = parseObject(text) ?: return fail("模型响应不是 JSON：${text.take(300)}")
        root["error"]?.let { return fail("模型返回错误：$it") }
        val msg = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
            ?: return fail("模型响应缺少 choices[0].message：${text.take(300)}")
        return AppResult.Success(turn(msg))
    }

    /** 模型迟迟不开口就放弃，让调用方改用本地回答；开口之后不限时 */
    private suspend fun respondsWithin(timeoutMs: Long, block: suspend (started: () -> Unit) -> AppResult<LlmTurn>): AppResult<LlmTurn> = coroutineScope {
        val started = CompletableDeferred<Unit>()
        val reply = async(start = CoroutineStart.UNDISPATCHED) { block { started.complete(Unit) } }
        reply.invokeOnCompletion { started.complete(Unit) }
        if (withTimeoutOrNull(timeoutMs) { started.await() } != null) reply.await()
        else AppResult.Failure(AppError.Network("模型 ${timeoutMs / 1000} 秒没有回应")).also { reply.cancel() }
    }

    private suspend fun stream(headers: Map<String, String>, body: JsonObject, started: () -> Unit, onPartial: (LlmPartial) -> Unit): AppResult<LlmTurn> {
        val reply = LlmStream()
        val result = http.sse(HttpMethod.POST, config.chatUrl, headers = headers, body = body) { e ->
            started()
            if (e.data == LlmStream.DONE) reply.done = true
            else parseObject(e.data)?.let { if (reply.append(it)) onPartial(reply) }
        }
        return when {
            result is AppResult.Failure -> result
            reply.error != null -> fail("模型返回错误：${reply.error}")
            !reply.done -> AppResult.Failure(AppError.Network("模型的回复中断了"))
            else -> AppResult.Success(turn(reply.message()))
        }
    }

    private fun turn(msg: JsonObject): LlmTurn {
        val content = (msg["content"] as? JsonPrimitive)?.contentOrNull
        val rawCalls = msg["tool_calls"] as? JsonArray
        val calls = rawCalls.orEmpty().mapNotNull { it as? JsonObject }.map { c ->
            val fn = c["function"] as? JsonObject
            LlmToolCall(c.text("id"), fn?.text("name").orEmpty(), parseObject(fn?.text("arguments").orEmpty()) ?: JsonObject(emptyMap()), fn?.text("arguments").orEmpty())
        }
        val assistant = buildJsonObject {
            put("role", "assistant")
            put("content", content?.let { JsonPrimitive(it) } ?: JsonNull)
            if (calls.isNotEmpty()) put("tool_calls", rawCalls!!)
        }
        return LlmTurn(content.orEmpty(), calls, assistant)
    }

    private fun requestFailed(e: AppError) = fail("请求模型失败：${e.message}" + ((e as? AppError.Http)?.body?.take(300)?.let { " $it" } ?: ""))

    private fun parseObject(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun fail(message: String) = AppResult.Failure(AppError.Platform("llm", message))

    companion object {
        private const val FIRST_EVENT_MS = 15_000L

        /** 密钥失效、欠费、模型返回错误时再问也没用，都算不可用；400 / 413 是这句话的问题，不算 */
        val BREAKER = BreakerPolicy { it !is AppError.Http || it.status !in setOf(400, 413) }

        fun message(role: String, content: String) = buildJsonObject {
            put("role", role)
            put("content", content)
        }

        fun toolResult(callId: String, result: JsonElement) = buildJsonObject {
            put("role", "tool")
            put("tool_call_id", callId)
            put("content", result.toString())
        }
    }
}
