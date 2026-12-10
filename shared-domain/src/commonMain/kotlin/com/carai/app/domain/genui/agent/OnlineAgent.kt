package com.carai.app.domain.genui.agent

import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.tools.MockVehicleBackend
import com.carai.app.domain.genui.tools.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class LlmConfig(val baseUrl: String, val apiKey: String, val model: String) {
    val isValid: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
    val chatUrl: String get() = baseUrl.trimEnd('/') + "/chat/completions"
}

/**
 * 在线模式：OpenAI 兼容的 /chat/completions + function calling。
 * 流程：用户输入 → 模型调用工具 → 执行 mock 工具 → 回传结果 → 模型输出最终 UI DSL。
 *
 * 网络走 shared-core 的 [HttpClient]（Kuikly 侧由 NetworkModule 实现引擎），本类只做协议编排。
 * [ask] 是 suspend 函数，从不抛业务异常：失败时返回带 error 的 [CardResult]。
 */
class OnlineAgent(
    private val config: LlmConfig,
    private val http: HttpClient,
    private val backend: MockVehicleBackend,
    private val components: ComponentRegistry = ComponentRegistry.default(),
    private val tools: ToolRegistry = ToolRegistry.default(),
    private val parser: DslParser = DslParser(components, tools),
    private val maxRounds: Int = 4,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val systemPrompt by lazy { SystemPrompt.build(components, tools) }

    suspend fun ask(question: String): CardResult {
        val messages = mutableListOf<JsonElement>(
            message("system", systemPrompt),
            message("user", question),
        )
        var data = DataContext()
        val trace = mutableListOf<String>()
        val controlCommands = mutableListOf<String>()
        fun fail(error: String): CardResult {
            GenUiLog.e(TAG, error)
            return CardResult(null, data, emptyList(), "", trace, error)
        }

        for (round in 0 until maxRounds) {
            val body = buildJsonObject {
                put("model", config.model)
                put("messages", JsonArray(messages))
                put("tools", tools.toOpenAiTools())
                put("tool_choice", "auto")
                put("temperature", 0.2)
            }
            val text = when (val res = http.requestText(
                HttpMethod.POST,
                config.chatUrl,
                headers = mapOf("Authorization" to "Bearer ${config.apiKey}"),
                body = body,
            )) {
                is AppResult.Failure -> return fail("请求模型失败：${res.error.message}" + ((res.error as? AppError.Http)?.body?.take(300)?.let { " $it" } ?: ""))
                is AppResult.Success -> res.value
            }
            val root = try {
                json.parseToJsonElement(text).jsonObject
            } catch (e: Throwable) {
                return fail("模型响应不是 JSON：${text.take(300)}")
            }
            root["error"]?.let { return fail("模型返回错误：$it") }
            val msg = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("message") as? JsonObject
                ?: return fail("模型响应缺少 choices[0].message：${text.take(300)}")
            val toolCalls = msg["tool_calls"] as? JsonArray
            val content = (msg["content"] as? JsonPrimitive)?.contentOrNull

            if (toolCalls.isNullOrEmpty()) {
                val dsl = content.orEmpty()
                val parsed = parser.parse(dsl)
                val guarded = ControlPanelGuard.ensurePanels(parsed.root, controlCommands)
                return CardResult(guarded, data, parsed.issues, dsl, trace)
            }

            messages += buildJsonObject {
                put("role", "assistant")
                put("content", content?.let { JsonPrimitive(it) } ?: JsonNull)
                put("tool_calls", toolCalls)
            }
            for (call in toolCalls) {
                val c = call.jsonObject
                val id = (c["id"] as? JsonPrimitive)?.content ?: ""
                val fn = c["function"]?.jsonObject
                val name = (fn?.get("name") as? JsonPrimitive)?.content ?: ""
                val argsText = (fn?.get("arguments") as? JsonPrimitive)?.content ?: "{}"
                val args = runCatching { json.parseToJsonElement(argsText).jsonObject }.getOrElse { JsonObject(emptyMap()) }
                val def = tools[name]
                val result: JsonObject = if (def == null) {
                    buildJsonObject { put("error", "未注册的工具：$name") }
                } else {
                    backend.call(name, args).also {
                        data = data.with(def.dataKey, it)
                        if (name == ToolRegistry.VEHICLE_CONTROL) {
                            ToolRegistry.command(args)?.let { cmd -> controlCommands += cmd.id }
                        }
                    }
                }
                trace += "$name($argsText)"
                GenUiLog.i(TAG, "tool call #$round: $name($argsText)")
                messages += buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", id)
                    put("content", result.toString())
                }
            }
        }
        return fail("模型连续 $maxRounds 轮都在调用工具，未给出最终结果")
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    companion object {
        private const val TAG = "OnlineAgent"
    }
}
