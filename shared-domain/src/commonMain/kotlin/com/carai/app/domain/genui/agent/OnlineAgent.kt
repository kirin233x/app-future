package com.carai.app.domain.genui.agent

import com.carai.app.core.net.HttpClient
import com.carai.app.core.result.AppResult
import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.tools.MockVehicleBackend
import com.carai.app.domain.genui.tools.ToolRegistry
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 在线模式：OpenAI 兼容的 /chat/completions + function calling。
 * 流程：用户输入 → 模型调用工具 → 执行 mock 工具 → 回传结果 → 模型输出最终 UI DSL。
 *
 * 网络走 shared-core 的 [HttpClient]（Kuikly 侧由 NetworkModule 实现引擎），本类只做协议编排。
 * [ask] 是 suspend 函数，从不抛业务异常：失败时返回带 error 的 [CardResult]。
 */
class OnlineAgent(
    config: LlmConfig,
    http: HttpClient,
    private val backend: MockVehicleBackend,
    private val components: ComponentRegistry = ComponentRegistry.default(),
    private val tools: ToolRegistry = ToolRegistry.default(),
    private val parser: DslParser = DslParser(components, tools),
    private val maxRounds: Int = 4,
) {
    private val llm = LlmClient(config, http)
    private val systemPrompt by lazy { SystemPrompt.build(components, tools) }

    suspend fun ask(question: String): CardResult {
        val messages = mutableListOf<JsonElement>(
            LlmClient.message("system", systemPrompt),
            LlmClient.message("user", question),
        )
        var data = DataContext()
        val trace = mutableListOf<String>()
        val controlCommands = mutableListOf<String>()
        fun fail(error: String): CardResult {
            GenUiLog.e(TAG, error)
            return CardResult(null, data, emptyList(), "", trace, error)
        }

        for (round in 0 until maxRounds) {
            val turn = when (val r = llm.chat(messages, tools.toOpenAiTools())) {
                is AppResult.Failure -> return fail(r.error.message)
                is AppResult.Success -> r.value
            }
            if (turn.toolCalls.isEmpty()) {
                val dsl = turn.content
                val parsed = parser.parse(dsl)
                val guarded = ControlPanelGuard.ensurePanels(parsed.root, controlCommands)
                return CardResult(guarded, data, parsed.issues, dsl, trace)
            }

            messages += turn.message
            for ((id, name, args) in turn.toolCalls) {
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
                trace += "$name($args)"
                GenUiLog.i(TAG, "tool call #$round: $name($args)")
                messages += LlmClient.toolResult(id, result)
            }
        }
        return fail("模型连续 $maxRounds 轮都在调用工具，未给出最终结果")
    }

    companion object {
        private const val TAG = "OnlineAgent"
    }
}
