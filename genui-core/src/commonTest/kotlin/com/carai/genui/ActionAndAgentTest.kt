package com.carai.genui

import com.carai.genui.action.ActionDispatcher
import com.carai.genui.action.ControlPhase
import com.carai.genui.action.ControlStateMachine
import com.carai.genui.action.Dispatch
import com.carai.genui.agent.CardResult
import com.carai.genui.agent.HttpResult
import com.carai.genui.agent.LlmConfig
import com.carai.genui.agent.OfflineAgent
import com.carai.genui.agent.OnlineAgent
import com.carai.genui.agent.SystemPrompt
import com.carai.genui.dsl.ActionBinding
import com.carai.genui.registry.ComponentRegistry
import com.carai.genui.tools.MockVehicleBackend
import com.carai.genui.tools.ToolRegistry
import com.carai.genui.tools.VehicleScenario
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ActionAndAgentTest {

    private fun control(cmd: String) = ActionBinding("vehicle_control", JsonObject(mapOf("command" to JsonPrimitive(cmd))))

    @Test
    fun riskLevels() {
        val d = ActionDispatcher()
        assertIs<Dispatch.Query>(d.dispatch(ActionBinding("get_vehicle_status", JsonObject(emptyMap()))))
        assertIs<Dispatch.Control>(d.dispatch(control("ac_on")))
        assertIs<Dispatch.Control>(d.dispatch(control("honk_flash")))
        assertIs<Dispatch.Confirm>(d.dispatch(control("unlock")))
        assertIs<Dispatch.Confirm>(d.dispatch(control("open_trunk")))
        assertIs<Dispatch.Confirm>(d.dispatch(control("remote_start")))
        assertIs<Dispatch.Rejected>(d.dispatch(control("self_destruct")))
        assertIs<Dispatch.Rejected>(d.dispatch(ActionBinding("rm_rf", JsonObject(emptyMap()))))
    }

    private fun runMachine(cmd: String, backend: MockVehicleBackend, confirm: Boolean?): List<ControlPhase> {
        val phases = mutableListOf<ControlPhase>()
        val pending = ArrayDeque<() -> Unit>()
        val m = ControlStateMachine(ToolRegistry.commandById(cmd)!!, backend, { _, block -> pending.addLast(block) }, { phases += it.phase })
        m.start()
        when (confirm) {
            true -> m.confirm()
            false -> m.cancel()
            null -> {}
        }
        while (pending.isNotEmpty()) pending.removeFirst().invoke()
        return phases
    }

    @Test
    fun lowRiskRunsDirectly() {
        val phases = runMachine("ac_on", MockVehicleBackend(), confirm = null)
        assertEquals(listOf(ControlPhase.SENDING, ControlPhase.WAKING, ControlPhase.EXECUTING, ControlPhase.SUCCESS), phases)
    }

    @Test
    fun highRiskWaitsForConfirmation() {
        val backend = MockVehicleBackend()
        assertEquals(listOf(ControlPhase.AWAIT_CONFIRM), runMachine("open_trunk", backend, confirm = null))
        assertEquals(listOf(ControlPhase.AWAIT_CONFIRM, ControlPhase.CANCELLED), runMachine("open_trunk", backend, confirm = false))
        val phases = runMachine("open_trunk", backend, confirm = true)
        assertEquals(ControlPhase.AWAIT_CONFIRM, phases.first())
        assertEquals(ControlPhase.SUCCESS, phases.last())
        // 车辆已唤醒，第二次不再经过 WAKING
        assertTrue(ControlPhase.WAKING !in runMachine("ac_on", backend, confirm = null))
    }

    @Test
    fun simulatedFailure() {
        val backend = MockVehicleBackend().apply { simulateControlFailure = true }
        assertEquals(ControlPhase.FAILED, runMachine("lock", backend, null).last())
    }

    @Test
    fun offlineStatusLayoutDiffersByScenario() {
        val backend = MockVehicleBackend()
        val agent = OfflineAgent(backend)
        val layouts = VehicleScenario.entries.map { s ->
            backend.scenario = s
            val r = agent.ask("我的车现在怎么样")
            assertNotNull(r.root)
            r.root!!.children.first().let { it.type + ":" + it.enumProp("level") }
        }
        assertEquals(listOf("StatusBadge:normal", "StatusBadge:danger", "StatusBadge:warning"), layouts)
    }

    @Test
    fun offlineTrunkUsesControlPanel() {
        val r = OfflineAgent(MockVehicleBackend()).ask("打开后备箱")
        val panel = r.root!!.children.last()
        assertEquals("VehicleControlPanel", panel.type)
        assertEquals("open_trunk", panel.enumProp("command"))
    }

    @Test
    fun systemPromptIsGeneratedFromRegistry() {
        val prompt = SystemPrompt.build(ComponentRegistry.default(), ToolRegistry.default())
        ComponentRegistry.default().all.forEach { assertTrue(it.name in prompt, it.name) }
        ToolRegistry.default().all.forEach { assertTrue(it.name in prompt, it.name) }
        val tools = ToolRegistry.default().toOpenAiTools()
        assertEquals(3, tools.size)
    }

    /** 用假的 HTTP 跑一遍 function calling 流程：模型先调工具，再输出 DSL（但漏掉车控面板） */
    @Test
    fun onlineAgentLoopWithFakeTransport() {
        val requests = mutableListOf<String>()
        val transport = com.carai.genui.agent.LlmTransport { _, headers, body, cb ->
            requests += body
            assertEquals("Bearer k", headers["Authorization"])
            val resp = if (requests.size == 1) {
                completion(toolCalls = listOf("get_vehicle_status" to "{}", "vehicle_control" to """{"command":"open_trunk"}"""))
            } else {
                completion(content = """{"type":"Column","children":[{"type":"Gauge","props":{"label":"电量","value":"${'$'}ref:vehicle.battery_pct","unit":"%"}}]}""")
            }
            cb(HttpResult(true, resp))
        }
        val backend = MockVehicleBackend(VehicleScenario.TIRE_LOW)
        var result: CardResult? = null
        OnlineAgent(LlmConfig("https://x/v1", "k", "m"), transport, backend).ask("打开后备箱") { result = it }
        val r = assertNotNull(result)
        assertEquals(null, r.error)
        assertEquals(2, requests.size)
        // 第二轮请求带上了 tool 结果
        val second = Json.parseToJsonElement(requests[1]).jsonObject["messages"]!!.jsonArray
        assertEquals("tool", second.last().jsonObject["role"].toString().trim('"'))
        // 车况数据进入了数据上下文
        assertNotNull(r.data.resolve("vehicle.battery_pct"))
        // 模型漏放车控面板 → 客户端自动补上，高风险确认不依赖模型
        val panel = r.root!!.children.last()
        assertEquals("VehicleControlPanel", panel.type)
        assertEquals("open_trunk", panel.enumProp("command"))
        // 模型侧的 vehicle_control 不会真正执行
        assertEquals(false, backend.vehicleStatus()["doors"]!!.jsonObject["trunk_open"].toString().toBoolean())
    }

    @Test
    fun onlineAgentHttpErrorDoesNotCrash() {
        var result: CardResult? = null
        OnlineAgent(LlmConfig("https://x/v1", "k", "m"), { _, _, _, cb -> cb(HttpResult(false, "", "timeout")) }, MockVehicleBackend())
            .ask("hi") { result = it }
        assertTrue(result!!.error!!.contains("timeout"))
        var garbage: CardResult? = null
        OnlineAgent(LlmConfig("https://x/v1", "k", "m"), { _, _, _, cb -> cb(HttpResult(true, "<html>502</html>")) }, MockVehicleBackend())
            .ask("hi") { garbage = it }
        assertNotNull(garbage!!.error)
    }

    private fun completion(content: String? = null, toolCalls: List<Pair<String, String>> = emptyList()) = buildJsonObject {
        put("choices", buildJsonArray {
            add(buildJsonObject {
                putJsonObject("message") {
                    put("role", "assistant")
                    if (content != null) put("content", content)
                    if (toolCalls.isNotEmpty()) put("tool_calls", buildJsonArray {
                        toolCalls.forEachIndexed { i, (name, args) ->
                            add(buildJsonObject {
                                put("id", "call_$i")
                                put("type", "function")
                                putJsonObject("function") { put("name", name); put("arguments", args) }
                            })
                        }
                    })
                }
            })
        })
    }.toString()
}
