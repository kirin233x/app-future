package com.carai.app.domain.genui.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** 车控风险分级 */
enum class Risk { QUERY, LOW, HIGH }

data class ControlCommand(val id: String, val label: String, val risk: Risk)

data class ToolParam(
    val name: String,
    val description: String,
    val enumValues: List<String> = emptyList(),
    val required: Boolean = false,
)

data class ToolDef(
    val name: String,
    val description: String,
    val params: List<ToolParam> = emptyList(),
    /** 工具结果在数据上下文中的命名空间，DSL 用 `$ref:<dataKey>.xxx` 引用 */
    val dataKey: String,
) {
    fun param(name: String) = params.firstOrNull { it.name == name }
}

/**
 * 工具注册表：模型 function calling 的 schema、DSL 动作校验、风险分级都从这里来。
 * 助手的功能表（`AssistantRegistry`）也转换成它，由 [risk] 给出每个功能的等级。
 */
class ToolRegistry(defs: List<ToolDef>, private val risk: ((tool: String) -> Risk)? = null) {
    private val byName = defs.associateBy { it.name }

    val all: List<ToolDef> get() = byName.values.toList()

    operator fun get(name: String): ToolDef? = byName[name]

    fun riskOf(tool: String, args: JsonObject): Risk = risk?.invoke(tool) ?: when (tool) {
        VEHICLE_CONTROL -> command(args)?.risk ?: Risk.HIGH // 未知指令按高风险处理
        else -> Risk.QUERY
    }

    /** OpenAI 兼容的 tools 数组 */
    fun toOpenAiTools(): JsonArray = buildJsonArray {
        all.forEach { def ->
            add(buildJsonObject {
                put("type", "function")
                putJsonObject("function") {
                    put("name", def.name)
                    put("description", def.description)
                    putJsonObject("parameters") {
                        put("type", "object")
                        putJsonObject("properties") {
                            def.params.forEach { p ->
                                putJsonObject(p.name) {
                                    put("type", "string")
                                    put("description", p.description)
                                    if (p.enumValues.isNotEmpty()) {
                                        putJsonArray("enum") { p.enumValues.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                                    }
                                }
                            }
                        }
                        putJsonArray("required") {
                            def.params.filter { it.required }.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.name)) }
                        }
                    }
                }
            })
        }
    }

    fun promptSpec(): String = buildString {
        appendLine("## 工具与数据路径")
        all.forEach { def ->
            appendLine("- ${def.name}：${def.description} 结果在 DSL 中用 \$ref:${def.dataKey}.<字段> 引用。")
        }
        if (VEHICLE_CONTROL in byName) appendLine("- 车控指令及风险：" + CONTROL_COMMANDS.joinToString("；") { "${it.id}=${it.label}(${riskText(it.risk)})" })
    }

    companion object {
        const val GET_VEHICLE_STATUS = "get_vehicle_status"
        const val SEARCH_CHARGING_STATIONS = "search_charging_stations"
        const val VEHICLE_CONTROL = "vehicle_control"

        val CONTROL_COMMANDS = listOf(
            ControlCommand("ac_on", "开空调", Risk.LOW),
            ControlCommand("honk_flash", "闪灯鸣笛", Risk.LOW),
            ControlCommand("lock", "锁车", Risk.LOW),
            ControlCommand("unlock", "解锁车门", Risk.HIGH),
            ControlCommand("open_trunk", "打开后备箱", Risk.HIGH),
            ControlCommand("remote_start", "远程启动", Risk.HIGH),
        )

        fun commandById(id: String?): ControlCommand? = CONTROL_COMMANDS.firstOrNull { it.id == id }

        fun command(args: JsonObject): ControlCommand? =
            commandById(args["command"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() })

        fun riskText(risk: Risk) = when (risk) {
            Risk.QUERY -> "查询"
            Risk.LOW -> "低风险，直接执行"
            Risk.HIGH -> "高风险，需用户确认"
        }

        fun default(): ToolRegistry = ToolRegistry(
            listOf(
                ToolDef(
                    name = GET_VEHICLE_STATUS,
                    description = "查询车辆状态：电量、续航、胎压、车门车窗、空调、告警。",
                    dataKey = "vehicle",
                ),
                ToolDef(
                    name = SEARCH_CHARGING_STATIONS,
                    description = "搜索附近充电站，返回名称、距离、空闲桩数/总数、价格。",
                    dataKey = "charging",
                ),
                ToolDef(
                    name = VEHICLE_CONTROL,
                    description = "下发车控指令。调用后必须在回复中放置 VehicleControlPanel(command=该指令)，由客户端执行并处理确认。",
                    params = listOf(
                        ToolParam("command", "车控指令", CONTROL_COMMANDS.map { it.id }, required = true),
                    ),
                    dataKey = "control",
                ),
            )
        )
    }
}
