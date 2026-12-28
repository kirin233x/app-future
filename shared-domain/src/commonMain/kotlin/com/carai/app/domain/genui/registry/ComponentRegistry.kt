package com.carai.app.domain.genui.registry

import com.carai.app.domain.genui.tools.ToolRegistry

enum class PropType { STRING, NUMBER, BOOLEAN, ENUM }

/**
 * - LITERAL_OR_REF：可以写文本，也可以写 `$ref:` / `{{path}}`（文本里的数字会被检查）
 * - REF_ONLY：必须是 `$ref:`（数值、数据源）
 * - LITERAL：只能写字面量（枚举、开关）
 */
enum class Binding { LITERAL_OR_REF, REF_ONLY, LITERAL }

data class PropSpec(
    val name: String,
    val type: PropType,
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String> = emptyList(),
    val binding: Binding = when (type) {
        PropType.NUMBER -> Binding.REF_ONLY
        PropType.STRING -> Binding.LITERAL_OR_REF
        else -> Binding.LITERAL
    },
    /** 枚举属性非法/缺失时的降级值 */
    val default: String? = null,
)

sealed interface ChildPolicy {
    data object None : ChildPolicy
    data object Any : ChildPolicy
    data class Only(val types: Set<String>) : ChildPolicy
}

/** 业务模块自己的卡片组件，登记在 `ModuleGraph.cards`。[example] 是一张示例卡片的 DSL，数据取自 `CardSamples.DATA` */
class ModuleCard(val def: ComponentDef, val example: String)

enum class ActionPolicy { NONE, OPTIONAL, REQUIRED }

data class ComponentDef(
    val name: String,
    val description: String,
    val props: List<PropSpec> = emptyList(),
    val children: ChildPolicy = ChildPolicy.None,
    val action: ActionPolicy = ActionPolicy.NONE,
    /** 允许绑定的 tool；null 表示所有已注册 tool */
    val allowedTools: Set<String>? = null,
    /** 业务大组件：内部逻辑写死，模型只能整体放置 */
    val composite: Boolean = false,
) {
    fun prop(name: String): PropSpec? = props.firstOrNull { it.name == name }
}

/**
 * 组件注册表：唯一的组件定义来源。解析器按它校验，system prompt 也由它生成。
 */
class ComponentRegistry(defs: List<ComponentDef>) {
    private val byName = defs.associateBy { it.name }

    val all: List<ComponentDef> get() = byName.values.toList()

    operator fun get(name: String): ComponentDef? = byName[name]

    /** 加上业务模块的组件 */
    operator fun plus(cards: List<ModuleCard>): ComponentRegistry {
        cards.forEach { require(it.def.name !in byName) { "卡片组件重名：${it.def.name}" } }
        return ComponentRegistry(all + cards.map { it.def })
    }

    /** 去掉某些组件后的注册表 */
    fun without(vararg names: String) = ComponentRegistry(all.filter { it.name !in names })

    /** 生成拼进 system prompt 的组件说明 */
    fun promptSpec(): String = buildString {
        appendLine("## 可用组件（只能使用以下组件，未列出的组件和属性会被丢弃）")
        all.forEach { def ->
            append("- ").append(def.name)
            if (def.composite) append("（业务组件，内部逻辑固定，只能整体放置）")
            append("：").appendLine(def.description)
            def.props.forEach { p ->
                append("    - props.").append(p.name).append(": ")
                append(
                    when (p.type) {
                        PropType.ENUM -> p.enumValues.joinToString("|")
                        PropType.NUMBER -> "数值"
                        PropType.STRING -> "文本"
                        PropType.BOOLEAN -> "true|false"
                    }
                )
                if (p.required) append("，必填")
                when (p.binding) {
                    Binding.REF_ONLY -> append("，必须写成 \"\$ref:数据路径\"")
                    Binding.LITERAL_OR_REF -> append("，可写文本、\"\$ref:数据路径\" 或内嵌 {{数据路径}}")
                    Binding.LITERAL -> {}
                }
                append("。").appendLine(p.description)
            }
            when (val c = def.children) {
                ChildPolicy.None -> appendLine("    - 不允许 children")
                ChildPolicy.Any -> appendLine("    - children: 任意组件数组")
                is ChildPolicy.Only -> appendLine("    - children: 只能是 ${c.types.joinToString("、")}")
            }
            when (def.action) {
                ActionPolicy.NONE -> {}
                ActionPolicy.OPTIONAL -> appendLine("    - action: 可选，{\"tool\": 已注册工具名, \"args\": {...}}")
                ActionPolicy.REQUIRED -> appendLine("    - action: 必填，{\"tool\": 已注册工具名, \"args\": {...}}")
            }
        }
    }

    companion object {
        val LEVELS = listOf("normal", "warning", "danger")

        fun default(): ComponentRegistry = ComponentRegistry(
            listOf(
                ComponentDef(
                    name = "Column",
                    description = "纵向布局容器。",
                    props = listOf(
                        PropSpec("container", PropType.ENUM, "card=带卡片底色的分组，plain=无底色", enumValues = listOf("plain", "card"), default = "plain"),
                    ),
                    children = ChildPolicy.Any,
                ),
                ComponentDef(
                    name = "Row",
                    description = "横向布局容器，子元素平分宽度。",
                    children = ChildPolicy.Any,
                ),
                ComponentDef(
                    name = "Text",
                    description = "文本。",
                    props = listOf(
                        PropSpec("text", PropType.STRING, "文本内容，涉及数字时必须用 {{数据路径}}", required = true),
                        PropSpec("style", PropType.ENUM, "字号层级", enumValues = listOf("title", "body", "caption"), default = "body"),
                    ),
                ),
                ComponentDef(
                    name = "Gauge",
                    description = "指标（条形或环形）。",
                    props = listOf(
                        PropSpec("label", PropType.STRING, "指标名称", required = true),
                        PropSpec("value", PropType.NUMBER, "指标值", required = true),
                        PropSpec("unit", PropType.STRING, "单位，如 % / km / kPa"),
                        PropSpec("max", PropType.NUMBER, "满量程；不填时单位为 % 则按 100 计，否则只显示数值"),
                        PropSpec("variant", PropType.ENUM, "样式", enumValues = listOf("bar", "ring"), default = "bar"),
                        PropSpec("level", PropType.ENUM, "状态色", enumValues = LEVELS, default = "normal"),
                    ),
                ),
                ComponentDef(
                    name = "StatusBadge",
                    description = "状态标签，用于提示正常/预警/危险信息。",
                    props = listOf(
                        PropSpec("level", PropType.ENUM, "级别", required = true, enumValues = LEVELS, default = "normal"),
                        PropSpec("text", PropType.STRING, "提示文字", required = true),
                    ),
                ),
                ComponentDef(
                    name = "List",
                    description = "列表。可以直接写多个 ListItem；也可以用 source 绑定一个数组，此时只写一个 ListItem 作为模板，模板中用 item.xxx 引用当前元素。",
                    props = listOf(
                        PropSpec("title", PropType.STRING, "列表标题"),
                        PropSpec("source", PropType.STRING, "数组数据路径，如 \"\$ref:charging_search_1.stations\"", binding = Binding.REF_ONLY),
                    ),
                    children = ChildPolicy.Only(setOf("ListItem")),
                ),
                ComponentDef(
                    name = "ListItem",
                    description = "列表项。",
                    props = listOf(
                        PropSpec("title", PropType.STRING, "主标题", required = true),
                        PropSpec("subtitle", PropType.STRING, "副标题"),
                        PropSpec("trailing", PropType.STRING, "右侧信息"),
                        PropSpec("level", PropType.ENUM, "右侧信息的状态色，可绑定数据如 \"\$ref:item.level\"", enumValues = LEVELS, binding = Binding.LITERAL_OR_REF, default = "normal"),
                    ),
                    action = ActionPolicy.OPTIONAL,
                ),
                ComponentDef(
                    name = "Chart",
                    description = "图表，展示一组数据的变化或对比，如每天的里程。数据少于两项时用 List。",
                    props = listOf(
                        PropSpec("title", PropType.STRING, "图表标题"),
                        PropSpec("source", PropType.STRING, "数组数据路径，如 \"\$ref:driving_report_1.days\"", required = true, binding = Binding.REF_ONLY),
                        PropSpec("label", PropType.STRING, "每一项的横轴文字，如 \"\$ref:item.label\"", required = true, binding = Binding.REF_ONLY),
                        PropSpec("value", PropType.NUMBER, "每一项的数值，如 \"\$ref:item.distance_km\"", required = true),
                        PropSpec("unit", PropType.STRING, "数值的单位"),
                        PropSpec("variant", PropType.ENUM, "bar=柱状，比大小；line=折线，看趋势", enumValues = listOf("bar", "line"), default = "bar"),
                    ),
                ),
                ComponentDef(
                    name = "Metric",
                    description = "一个大数字，用户只问一个数时用它。要画进度用 Gauge。",
                    props = listOf(
                        PropSpec("label", PropType.STRING, "指标名称", required = true),
                        PropSpec("value", PropType.NUMBER, "指标值", required = true),
                        PropSpec("unit", PropType.STRING, "单位"),
                        PropSpec("note", PropType.STRING, "下面的一行说明，如和上周比的变化"),
                    ),
                ),
                ComponentDef(
                    name = "Table",
                    description = "对比表，最多三列。直接写多个 TableRow；或用 source 绑定数组，只写一个 TableRow 作为模板，用 item.xxx 引用当前元素。",
                    props = listOf(
                        PropSpec("title", PropType.STRING, "表格标题"),
                        PropSpec("a", PropType.STRING, "第一列的表头，如 这周", required = true),
                        PropSpec("b", PropType.STRING, "第二列的表头"),
                        PropSpec("c", PropType.STRING, "第三列的表头"),
                        PropSpec("source", PropType.STRING, "数组数据路径", binding = Binding.REF_ONLY),
                    ),
                    children = ChildPolicy.Only(setOf("TableRow")),
                ),
                ComponentDef(
                    name = "TableRow",
                    description = "对比表的一行，只能放在 Table 里。",
                    props = listOf(
                        PropSpec("label", PropType.STRING, "这一行比的是什么", required = true),
                        PropSpec("a", PropType.STRING, "第一列的内容", required = true),
                        PropSpec("b", PropType.STRING, "第二列的内容"),
                        PropSpec("c", PropType.STRING, "第三列的内容"),
                    ),
                ),
                ComponentDef(
                    name = "Timeline",
                    description = "时间线，按顺序展示经过，如物流动态、一次操作的过程。",
                    props = listOf(
                        PropSpec("title", PropType.STRING, "标题"),
                        PropSpec("source", PropType.STRING, "数组数据路径", required = true, binding = Binding.REF_ONLY),
                        PropSpec("text", PropType.STRING, "每一项的内容，如 \"\$ref:item.text\"", required = true, binding = Binding.REF_ONLY),
                        PropSpec("time", PropType.STRING, "每一项的时间，如 \"\$ref:item.time\"", binding = Binding.REF_ONLY),
                        PropSpec("state", PropType.STRING, "每一项的状态，取值 done / current / pending，如 \"\$ref:item.state\"", binding = Binding.REF_ONLY),
                    ),
                ),
                ComponentDef(
                    name = "ActionGroup",
                    description = "一排按钮，放不下会换行。有两个以上操作时用它。",
                    children = ChildPolicy.Only(setOf("Button")),
                ),
                ComponentDef(
                    name = "Button",
                    description = "按钮，必须绑定 action。",
                    props = listOf(
                        PropSpec("label", PropType.STRING, "按钮文字", required = true),
                        PropSpec("style", PropType.ENUM, "primary=主按钮，secondary=次按钮", enumValues = listOf("primary", "secondary"), default = "primary"),
                    ),
                    action = ActionPolicy.REQUIRED,
                ),
                ComponentDef(
                    name = "VehicleControlPanel",
                    description = "车控面板。执行车控指令必须放置此组件，指令由客户端在面板内执行（含发送/唤醒/执行状态，高风险指令会先弹确认）。",
                    props = listOf(
                        PropSpec("command", PropType.ENUM, "要执行的指令；不填则只展示面板", enumValues = ToolRegistry.CONTROL_COMMANDS.map { it.id }),
                    ),
                    composite = true,
                ),
            )
        )
    }
}
