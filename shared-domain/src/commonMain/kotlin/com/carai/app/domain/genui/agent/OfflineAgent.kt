package com.carai.app.domain.genui.agent

import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.tools.MockVehicleBackend
import com.carai.app.domain.genui.tools.ToolRegistry
import com.carai.app.domain.genui.tools.VehicleScenario
import kotlinx.serialization.json.JsonObject

/**
 * 离线模式：按关键词识别意图，调用 mock 工具，选用内置 DSL 样例。不调用模型。
 */
class OfflineAgent(
    private val backend: MockVehicleBackend,
    private val tools: ToolRegistry = ToolRegistry.default(),
    private val parser: DslParser = DslParser(),
) {
    fun ask(question: String): CardResult {
        val q = question.trim()
        var data = DataContext()
        val trace = mutableListOf<String>()
        fun call(tool: String) {
            val def = tools[tool] ?: return
            data = data.with(def.dataKey, backend.call(tool, JsonObject(emptyMap())))
            trace += "$tool()"
        }

        val dsl = when {
            "容错" in q || "错误" in q -> { call(ToolRegistry.GET_VEHICLE_STATUS); OfflineSamples.BROKEN }
            "充电" in q -> { call(ToolRegistry.SEARCH_CHARGING_STATIONS); OfflineSamples.CHARGING }
            "后备箱" in q || "尾门" in q -> OfflineSamples.control("open_trunk", "打开后备箱", "后备箱开启后请注意车辆周边安全")
            "空调" in q -> OfflineSamples.control("ac_on", "开启空调", "将按自动模式开启，并同步车内温度")
            "解锁" in q || "开锁" in q -> OfflineSamples.control("unlock", "解锁车门", null)
            "锁车" in q || "上锁" in q -> OfflineSamples.control("lock", "锁车", null)
            "鸣笛" in q || "闪灯" in q || "找车" in q -> OfflineSamples.control("honk_flash", "闪灯鸣笛", null)
            "启动" in q -> OfflineSamples.control("remote_start", "远程启动", null)
            "车" in q || "胎压" in q || "电量" in q || "续航" in q || "状态" in q -> {
                call(ToolRegistry.GET_VEHICLE_STATUS)
                when (backend.scenario) {
                    VehicleScenario.NORMAL -> OfflineSamples.STATUS_NORMAL
                    VehicleScenario.LOW_BATTERY -> OfflineSamples.STATUS_LOW_BATTERY
                    VehicleScenario.TIRE_LOW -> OfflineSamples.STATUS_TIRE_LOW
                }
            }
            else -> null
        }
        if (dsl == null) {
            return CardResult(
                null, data, error = "离线模式只支持内置问题：车况、充电站、空调、后备箱、解锁、锁车、闪灯鸣笛、远程启动、DSL 容错演示。",
            )
        }
        val parsed = parser.parse(dsl)
        return CardResult(parsed.root, data, parsed.issues, dsl, trace)
    }
}
