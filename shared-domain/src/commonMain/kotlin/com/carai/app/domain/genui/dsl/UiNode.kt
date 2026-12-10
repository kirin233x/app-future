package com.carai.app.domain.genui.dsl

import kotlinx.serialization.json.JsonObject

/** 解析后的一个属性值。数值类属性只能是 [Ref]，保证卡片上的数字来自工具数据。 */
sealed interface PropValue {
    /** 模型写的字面文本 */
    data class Str(val value: String) : PropValue

    data class Bool(val value: Boolean) : PropValue

    /** 整个属性绑定到一条数据路径，如 `$ref:vehicle.battery_pct` */
    data class Ref(val path: String) : PropValue

    /** 文本里内嵌引用，如 `续航 {{vehicle.range_km}} km` */
    data class Template(val parts: List<TemplatePart>) : PropValue
}

sealed interface TemplatePart {
    data class Literal(val text: String) : TemplatePart
    data class Ref(val path: String) : TemplatePart
}

/** 按钮等组件绑定的动作：只能是已注册的 tool。 */
data class ActionBinding(val tool: String, val args: JsonObject)

data class UiNode(
    val type: String,
    val props: Map<String, PropValue> = emptyMap(),
    val children: List<UiNode> = emptyList(),
    val action: ActionBinding? = null,
) {
    fun walk(visit: (UiNode) -> Unit) {
        visit(this)
        children.forEach { it.walk(visit) }
    }

    fun enumProp(name: String): String? = (props[name] as? PropValue.Str)?.value
}
