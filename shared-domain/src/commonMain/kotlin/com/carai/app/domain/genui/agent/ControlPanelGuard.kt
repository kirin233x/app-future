package com.carai.app.domain.genui.agent

import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.UiNode

/**
 * 安全兜底：模型调用过 vehicle_control 的指令，DSL 里必须有对应的 VehicleControlPanel，
 * 否则客户端自动补上。这样高风险指令的确认不依赖模型是否听话。
 */
object ControlPanelGuard {
    fun ensurePanels(root: UiNode?, commands: List<String>): UiNode? {
        if (commands.isEmpty()) return root
        val present = mutableSetOf<String>()
        root?.walk { n -> if (n.type == "VehicleControlPanel") n.enumProp("command")?.let(present::add) }
        val missing = commands.distinct().filter { it !in present }
        if (missing.isEmpty()) return root
        GenUiLog.w("ControlPanelGuard", "DSL 缺少车控面板，自动补充：$missing")
        val panels = missing.map { UiNode("VehicleControlPanel", mapOf("command" to PropValue.Str(it))) }
        return when {
            root == null -> UiNode("Column", children = panels)
            root.type == "Column" -> root.copy(children = root.children + panels)
            else -> UiNode("Column", children = listOf(root) + panels)
        }
    }
}
