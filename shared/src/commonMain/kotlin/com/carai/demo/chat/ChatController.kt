package com.carai.demo.chat

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.carai.genui.action.ActionDispatcher
import com.carai.genui.action.ControlPhase
import com.carai.genui.action.ControlState
import com.carai.genui.action.ControlStateMachine
import com.carai.genui.action.Dispatch
import com.carai.genui.agent.CardResult
import com.carai.genui.agent.LlmConfig
import com.carai.genui.agent.LlmTransport
import com.carai.genui.agent.OfflineAgent
import com.carai.genui.agent.OnlineAgent
import com.carai.genui.dsl.ActionBinding
import com.carai.genui.tools.MockVehicleBackend
import com.carai.genui.tools.ToolRegistry
import com.carai.genui.tools.VehicleScenario

sealed class ChatItem(val id: Int) {
    class User(id: Int, val text: String) : ChatItem(id)
    class Loading(id: Int, val hint: String) : ChatItem(id)
    class Assistant(id: Int, val result: CardResult, val source: String) : ChatItem(id)
    /** 用户点击按钮触发的车控：单独渲染一个车控面板 */
    class Control(id: Int, val command: String) : ChatItem(id)
    class Notice(id: Int, val text: String) : ChatItem(id)
}

/** 车控面板的状态放在这里而不是 remember，列表滚动回收后状态不会丢、指令不会重复执行 */
class PanelState {
    val state = mutableStateOf<ControlState?>(null)
    var machine: ControlStateMachine? = null
    var autoStarted = false
}

/**
 * Demo 页面的状态和业务逻辑（与 UI 分离，跨端共享）。
 */
class ChatController(
    private val llmConfig: LlmConfig,
    private val transport: LlmTransport,
    val schedule: (Int, () -> Unit) -> Unit,
) {
    val backend = MockVehicleBackend()
    private val offlineAgent = OfflineAgent(backend)
    private val dispatcher = ActionDispatcher()

    val items = mutableStateListOf<ChatItem>()
    val scenario = mutableStateOf(VehicleScenario.NORMAL)
    val online = mutableStateOf(false)
    val simulateFailure = mutableStateOf(false)
    val showLogs = mutableStateOf(true)
    val busy = mutableStateOf(false)

    val onlineAvailable: Boolean get() = llmConfig.isValid
    val modelName: String get() = llmConfig.model

    private val panels = mutableMapOf<String, PanelState>()
    private var nextId = 1

    init {
        items += ChatItem.Notice(nextId++, "你好，我是 AI 助手。可以问我车况、找充电站，或者让我帮你控车。")
    }

    fun applyPreset(scenarioName: String, questions: String) {
        VehicleScenario.entries.firstOrNull { it.name == scenarioName }?.let {
            scenario.value = it
            backend.scenario = it
        }
        val list = questions.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        fun next(i: Int) {
            if (i >= list.size) return
            if (busy.value) {
                schedule(200) { next(i) }
            } else {
                ask(list[i])
                schedule(200) { next(i + 1) }
            }
        }
        if (list.isNotEmpty()) schedule(300) { next(0) }
    }

    fun setScenario(s: VehicleScenario) {
        scenario.value = s
        backend.scenario = s
        backend.simulateControlFailure = simulateFailure.value
        items += ChatItem.Notice(nextId++, "车况 mock 数据已切换为「${s.label}」")
    }

    fun setOnline(value: Boolean) {
        if (value && !onlineAvailable) {
            items += ChatItem.Notice(nextId++, "未配置大模型：请在 local.properties 中填写 llm.baseUrl / llm.apiKey / llm.model 后重新编译。")
            return
        }
        online.value = value
        items += ChatItem.Notice(nextId++, if (value) "已切换到在线模式（$modelName）" else "已切换到离线模式（内置 DSL 样例）")
    }

    fun setSimulateFailure(value: Boolean) {
        simulateFailure.value = value
        backend.simulateControlFailure = value
    }

    fun clear() {
        items.clear()
        panels.clear()
    }

    fun ask(question: String, displayText: String = question) {
        val q = question.trim()
        if (q.isEmpty() || busy.value) return
        items += ChatItem.User(nextId++, displayText)
        val loading = ChatItem.Loading(nextId++, if (online.value) "模型思考中…" else "生成中…")
        items += loading
        busy.value = true
        val done: (CardResult) -> Unit = { result ->
            items.remove(loading)
            items += ChatItem.Assistant(nextId++, result, if (online.value) "在线 · $modelName" else "离线样例")
            busy.value = false
        }
        if (online.value) {
            OnlineAgent(llmConfig, transport, backend).ask(q, done)
        } else {
            // 离线模式模拟一点延迟，便于观察加载态
            schedule(350) { done(offlineAgent.ask(q)) }
        }
    }

    /** DSL 里按钮/列表项的动作统一从这里分发 */
    fun onAction(action: ActionBinding, label: String) {
        when (val d = dispatcher.dispatch(action)) {
            is Dispatch.Query -> when (d.tool.name) {
                ToolRegistry.SEARCH_CHARGING_STATIONS -> ask("附近有充电站吗", label)
                ToolRegistry.GET_VEHICLE_STATUS -> ask("我的车现在怎么样", label)
                else -> items += ChatItem.Notice(nextId++, "暂不支持的查询：${d.tool.name}")
            }
            // 低风险直接执行、高风险先确认：都交给车控面板的状态机处理
            is Dispatch.Control -> items += ChatItem.Control(nextId++, d.command.id)
            is Dispatch.Confirm -> items += ChatItem.Control(nextId++, d.command.id)
            is Dispatch.Rejected -> items += ChatItem.Notice(nextId++, "动作被拒绝：${d.reason}")
        }
    }

    fun panel(key: String): PanelState = panels.getOrPut(key) { PanelState() }

    fun runCommand(panel: PanelState, commandId: String) {
        val cmd = ToolRegistry.commandById(commandId) ?: return
        val phase = panel.state.value?.phase
        if (phase == ControlPhase.SENDING || phase == ControlPhase.WAKING || phase == ControlPhase.EXECUTING) return
        backend.simulateControlFailure = simulateFailure.value
        val machine = ControlStateMachine(cmd, backend, schedule, { panel.state.value = it })
        panel.machine = machine
        machine.start()
    }
}
