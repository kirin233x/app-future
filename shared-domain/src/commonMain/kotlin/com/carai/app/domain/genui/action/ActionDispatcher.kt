package com.carai.app.domain.genui.action

import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.dsl.ActionBinding
import com.carai.app.domain.genui.tools.ControlCommand
import com.carai.app.domain.genui.tools.Risk
import com.carai.app.domain.genui.tools.ToolDef
import com.carai.app.domain.genui.tools.ToolRegistry

/** 动作分发的决策结果，由 UI 层执行 */
sealed interface Dispatch {
    /** 查询类工具：直接执行 */
    data class Query(val tool: ToolDef) : Dispatch

    /** 低风险车控：直接执行 */
    data class Control(val command: ControlCommand) : Dispatch

    /** 高风险车控：必须先弹确认卡片 */
    data class Confirm(val command: ControlCommand) : Dispatch

    data class Rejected(val reason: String) : Dispatch
}

/**
 * 按钮/列表项的动作只能绑定已注册的 tool，并按风险分级。
 */
class ActionDispatcher(private val tools: ToolRegistry = ToolRegistry.default()) {

    fun dispatch(action: ActionBinding): Dispatch {
        val tool = tools[action.tool] ?: return reject("未注册的 tool：${action.tool}")
        if (tool.name != ToolRegistry.VEHICLE_CONTROL) return Dispatch.Query(tool)
        val cmd = ToolRegistry.command(action.args) ?: return reject("未知车控指令：${action.args}")
        return when (tools.riskOf(tool.name, action.args)) {
            Risk.HIGH -> Dispatch.Confirm(cmd)
            else -> Dispatch.Control(cmd)
        }
    }

    private fun reject(reason: String): Dispatch {
        GenUiLog.w("ActionDispatcher", reason)
        return Dispatch.Rejected(reason)
    }
}
