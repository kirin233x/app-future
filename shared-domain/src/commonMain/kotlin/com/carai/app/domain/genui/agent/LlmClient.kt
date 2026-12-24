package com.carai.app.domain.genui.agent

import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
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

data class LlmToolCall(val id: String, val name: String, val args: JsonObject)

/** 模型的一次回复。[message] 是原样的 assistant 消息，继续对话时要放回历史里 */
data class LlmTurn(val content: String, val toolCalls: List<LlmToolCall>, val message: JsonObject)

/** OpenAI 兼容的 `/chat/completions`，只管协议；GenUI 演示和助手共用 */
class LlmClient(private val config: LlmConfig, private val http: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun chat(messages: List<JsonElement>, tools: JsonArray): AppResult<LlmTurn> {
        val body = buildJsonObject {
            put("model", config.model)
            put("messages", JsonArray(messages))
            if (tools.isNotEmpty()) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
            put("temperature", 0.2)
        }
        val text = when (val r = http.requestText(HttpMethod.POST, config.chatUrl, headers = mapOf("Authorization" to "Bearer ${config.apiKey}"), body = body)) {
            is AppResult.Failure -> return fail("请求模型失败：${r.error.message}" + ((r.error as? AppError.Http)?.body?.take(300)?.let { " $it" } ?: ""))
            is AppResult.Success -> r.value
        }
        val root = parseObject(text) ?: return fail("模型响应不是 JSON：${text.take(300)}")
        root["error"]?.let { return fail("模型返回错误：$it") }
        val msg = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
            ?: return fail("模型响应缺少 choices[0].message：${text.take(300)}")
        val content = (msg["content"] as? JsonPrimitive)?.contentOrNull
        val rawCalls = msg["tool_calls"] as? JsonArray
        val calls = rawCalls.orEmpty().mapNotNull { it as? JsonObject }.map { c ->
            val fn = c["function"] as? JsonObject
            LlmToolCall(c.text("id"), fn?.text("name").orEmpty(), parseObject(fn?.text("arguments").orEmpty()) ?: JsonObject(emptyMap()))
        }
        val assistant = buildJsonObject {
            put("role", "assistant")
            put("content", content?.let { JsonPrimitive(it) } ?: JsonNull)
            if (calls.isNotEmpty()) put("tool_calls", rawCalls!!)
        }
        return AppResult.Success(LlmTurn(content.orEmpty(), calls, assistant))
    }

    private fun parseObject(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun fail(message: String) = AppResult.Failure(AppError.Platform("llm", message))

    companion object {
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
