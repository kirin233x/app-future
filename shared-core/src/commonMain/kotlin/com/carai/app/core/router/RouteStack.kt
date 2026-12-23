package com.carai.app.core.router

/** 栈里的一页。[id] 每次打开唯一（同一页面可以在栈里出现多次） */
data class RouteEntry(val id: String, val page: String, val params: Map<String, Any?> = emptyMap()) {
    /** 同一页面且业务参数相同（保留参数不参与比较；跨端传递后数字会变类型，所以按文本比） */
    fun isSameTarget(page: String, params: Map<String, Any?>) = this.page == page && this.params.comparable() == params.comparable()

    private fun Map<String, Any?>.comparable() = filter { (k, v) -> v != null && !k.startsWith("_") }.mapValues { it.value.toString() }
}

/** 发给宿主的导航指令。[seq] 递增，宿主执行后带着它回报栈（[AppRouter.onHostStack]） */
sealed interface NavCommand {
    val seq: Int

    data class Push(override val seq: Int, val entry: RouteEntry, val transition: RouteTransition) : NavCommand
    data class Replace(override val seq: Int, val entry: RouteEntry, val transition: RouteTransition) : NavCommand
    /** 退 [delta] 级，最多退到栈底。[from] 是发起时的栈顶：它已经关闭（例如用户同时侧滑返回）时整条指令作废，避免多退一页 */
    data class Back(override val seq: Int, val delta: Int, val from: String?) : NavCommand
    data class BackTo(override val seq: Int, val target: String) : NavCommand
    /** 回主页：栈里有主页就退到它，没有就用 [entry] 新建并清空其余页面 */
    data class Main(override val seq: Int, val entry: RouteEntry) : NavCommand
}

/**
 * 页面栈（栈底在前）与指令规则。这里是**唯一的规则定义**：三端宿主对原生栈的操作必须与 [reduce] 结果一致，
 * 共享层用它预测「指令执行后的栈」，单测也直接测它。
 */
data class RouteStack(val entries: List<RouteEntry> = emptyList()) {
    val top: RouteEntry? get() = entries.lastOrNull()
    val size: Int get() = entries.size
    val canGoBack: Boolean get() = size > 1

    operator fun contains(id: String) = entries.any { it.id == id }
    fun hasPage(page: String) = entries.any { it.page == page }

    /** [Router.backTo] 的目标：优先找当前页下面最近的一个 */
    fun nearest(page: String): RouteEntry? =
        entries.dropLast(1).lastOrNull { it.page == page } ?: top?.takeIf { it.page == page }

    fun reduce(c: NavCommand): RouteStack = when (c) {
        is NavCommand.Push -> if (c.entry.isOutOfApp) this else RouteStack(entries + c.entry)
        is NavCommand.Replace -> RouteStack(if (c.entry.isOutOfApp) entries.dropLast(1) else entries.dropLast(1) + c.entry)
        is NavCommand.Back ->
            if (c.from != null && c.from !in this) this else RouteStack(entries.take((size - c.delta).coerceAtLeast(1)))
        is NavCommand.BackTo -> upTo(entries.indexOfLast { it.id == c.target }) ?: this
        is NavCommand.Main -> upTo(entries.indexOfFirst { it.page == c.entry.page }) ?: RouteStack(listOf(c.entry))
    }

    private fun upTo(index: Int) = if (index < 0) null else RouteStack(entries.take(index + 1))

    /** 打开的是系统设置等 App 外的页面，不占栈 */
    private val RouteEntry.isOutOfApp get() = page == NativePages.APP_SETTINGS
}
