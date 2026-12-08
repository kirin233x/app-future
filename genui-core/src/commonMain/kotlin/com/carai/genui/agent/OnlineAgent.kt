package com.carai.genui.agent

import com.carai.genui.GenUiLog
import com.carai.genui.binding.DataContext
import com.carai.genui.dsl.DslParser
import com.carai.genui.registry.ComponentRegistry
import com.carai.genui.tools.MockVehicleBackend
import com.carai.genui.tools.ToolRegistry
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

data class HttpResult(val ok: Boolean, val body: String, val error: String = "")

/** HTTP 由宿主实现（Kuikly 侧用 NetworkModule），genui-core 不依赖具体网络库 */
fun interface LlmTransport {
    fun postJson(url: String, headers: Map<String, String>, body: String, callback: (HttpResult) -> Unit)
}

/**
 * 在线模式：OpenAI 兼容的 /chat/completions + function calling。
 * 流程：用户输入 → 模型调用工具 → 执行 mock 工具 → 回传结果 → 模型输出最终 UI DSL。
 */
class OnlineAgent(
    private val config: LlmConfig,
    private val transport: LlmTransport,
    private val backend: MockVehicleBackend,
    private val components: ComponentRegistry = ComponentRegistry.default(),
    private val tools: ToolRegistry = ToolRegistry.default(),
    private val parser: DslParser = DslParser(components, tools),
    private val maxRounds: Int = 4,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val systemPrompt by lazy { SystemPrompt.build(components, tools) }

    fun ask(question: String, callback: (CardResult) -> Unit) {
        val messages = mutableListOf<JsonElement>(
            message("system", systemPrompt),
            message("user", question),
        )
        Round(messages, DataContext(), mutableListOf(), mutableListOf(), callback).next(0)
    }

    private inner class Round(
        val messages: MutableList<JsonElement>,
        var data: DataContext,
        val trace: MutableList<String>,
        val controlCommands: MutableList<String>,
        val callback: (CardResult) -> Unit,
    ) {
        fun next(round: Int) {
            if (round >= maxRounds) {
                fail("模型连续 $maxRounds 轮都在调用工具，未给出最终结果")
                return
            }
            val body = buildJsonObject {
                put("model", config.model)
                put("messages", JsonArray(messages))
                put("tools", tools.toOpenAiTools())
                put("tool_choice", "auto")
                put("temperature", 0.2)
            }.toString()
            val headers = mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer ${config.apiKey}",
            )
            transport.postJson(config.chatUrl, headers, body) { res ->
                try {
                    handle(round, res)
                } catch (t: Throwable) {
                    fail("处理模型响应出错：${t.message}")
                }
            }
        }

        private fun handle(round: Int, res: HttpResult) {
            if (!res.ok) {
                fail("请求模型失败：${res.error} ${res.body.take(300)}")
                return
            }
            val root = json.parseToJsonElement(res.body).jsonObject
            root["error"]?.let { fail("模型返回错误：$it"); return }
            val msg = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("message") as? JsonObject
                ?: return fail("模型响应缺少 choices[0].message：${res.body.take(300)}")
            val toolCalls = msg["tool_calls"] as? JsonArray
            val content = (msg["content"] as? JsonPrimitive)?.contentOrNull

            if (toolCalls != null && toolCalls.isNotEmpty()) {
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
                next(round + 1)
                return
            }

            val dsl = content.orEmpty()
            val parsed = parser.parse(dsl)
            val guarded = ControlPanelGuard.ensurePanels(parsed.root, controlCommands)
            callback(CardResult(guarded, data, parsed.issues, dsl, trace))
        }

        private fun fail(error: String) {
            GenUiLog.e(TAG, error)
            callback(CardResult(null, data, emptyList(), "", trace, error))
        }
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    companion object {
        private const val TAG = "OnlineAgent"
    }
}
