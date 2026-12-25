package com.carai.app.domain.assistant

/**
 * 能用「打开 xxx」到达的页面。[names] 第一个是显示名，其余是别名。
 * [tasks] 在这个页面里能办的事，用户原话，如「取消我的预约」：助手不替用户操作，带到页面让用户自己点。页面真能办才写
 * [filterable] 页面会读 `filter` 参数：回答卡片的「查看全部」按钮可以把刚才说的条件带过去。取值由页面解析，认不出的要忽略
 */
class PageTarget(
    val page: String, vararg val names: String, val params: Map<String, String> = emptyMap(), val tasks: List<String> = emptyList(),
    val filterable: Boolean = false,
)

/** 「打开设置」「消息中心在哪」。页面表由 ui 层提供（domain 不认识页面），见 `AssistantPages` */
class NavigationSkill(private val targets: List<PageTarget>) : AssistantSkill {
    override val id = "navigation"
    override val group = SkillGroup.APP

    override val functions = listOf(
        AssistantFunction(
            name = "open_page", title = "打开页面", risk = FunctionRisk.LOW,
            description = "打开 App 里的某个页面，可选：" + targets.joinToString("、") { it.names.first() },
            examples = listOf("打开设置"), openers = listOf("打开页面"),
            // 页面名是确定的，不交给模型猜：「打开爱车」会被听成解锁车辆
            sayings = targets.flatMap { it.names.toList() }.flatMap { n -> (GO.map { it + n } + WHERE.map { n + it }).map { it to mapOf("page" to n) } }.toMap() +
                targets.flatMap { it.tasks }.associateWith { mapOf("page" to it) },
            params = listOf(
                FunctionParam("page", "页面名称", required = true, ask = "想打开哪个页面？", isAnswer = { find(it) != null }),
                FunctionParam("filter", "从卡片按钮带来的筛选条件；用户直接说打开页面时不填"),
            ),
        ) { call -> open(call.arg("page").orEmpty(), call.arg("filter")) },
    )

    private fun open(said: String, filter: String?): AssistantReply {
        targets.firstOrNull { said in it.tasks }?.let { return AssistantReply.Open(it.page, "这个要你自己操作，已打开「${it.names.first()}」", it.params) }
        val t = find(said) ?: return AssistantReply.Text("没有找到「$said」页面", targets.take(SUGGESTIONS).map { "打开${it.names.first()}" })
        return AssistantReply.Open(t.page, "正在打开${t.names.first()}", if (t.filterable && filter != null) t.params + ("filter" to filter) else t.params)
    }

    /** 先完全一致，再看包含；包含时取最长的名字，避免「通知设置」命中「设置」 */
    private fun find(said: String): PageTarget? {
        // 「首页」本身带「页」字，先按原话找
        targets.firstOrNull { t -> t.names.any { it.equals(said.trim(), ignoreCase = true) } }?.let { return it }
        val key = said.lowercase().removeSuffix("页面").removeSuffix("界面").removeSuffix("页").trim()
        if (key.isEmpty()) return null
        targets.firstOrNull { t -> t.names.any { it.lowercase() == key } }?.let { return it }
        return targets.flatMap { t -> t.names.map { t to it.lowercase() } }.filter { (_, n) -> n in key || (key.length >= 2 && key in n) }.maxByOrNull { it.second.length }?.first
    }

    private companion object {
        const val SUGGESTIONS = 4
        val GO = listOf("打开", "进入", "去", "跳到", "跳转到", "切换到", "回到", "怎么进", "怎么去", "怎么打开", "在哪打开", "在哪看")
        val WHERE = listOf("在哪", "在哪里", "在哪儿", "在哪看", "在哪里看", "怎么打开", "怎么进", "怎么找")
    }
}
