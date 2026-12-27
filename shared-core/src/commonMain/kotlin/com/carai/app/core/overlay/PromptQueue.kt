package com.carai.app.core.overlay

/** 弹窗谁先谁后，从高到低 */
enum class PromptPriority {
    /** 不处理就不能继续用：必须升级 */
    BLOCKING,
    /** 用户自己的操作引出来的：确认、输入、菜单。绝大多数弹窗 */
    USER,
    /** App 主动的提示：有新版本、功能引导 */
    NOTICE,
    /** 活动、广告。正在显示时会给别的弹窗让位 */
    PROMOTION,
}

/**
 * 一个弹窗的规则，默认就是用户操作引出来的。
 * @param key 相同 [key] 的已经在排队或显示时，新的直接按取消返回
 * @param valid 轮到它时再问一次还要不要弹（活动过期、已经在别处处理过）
 * @param onShown 真正显示出来时调用，用来计次数和曝光
 */
class PromptRule(
    val priority: PromptPriority = PromptPriority.USER,
    val key: String? = null,
    val valid: () -> Boolean = { true },
    val onShown: () -> Unit = {},
)

/**
 * 一个页面上的弹窗队列，同一时刻只显示一个：
 * - 按 [PromptPriority] 从高到低，同级先来先弹；
 * - 正在显示的不会被打断，只有 [PromptPriority.PROMOTION] 会让位，让位等于取消；
 * - 页面看不见（被别的页面盖住、App 在后台）时，App 主动弹的先不弹，回来时再按 [PromptRule.valid] 决定；
 * - 页面销毁时全部按取消返回，绝不会替用户点「确定」。
 */
class PromptQueue(private val onChange: () -> Unit = {}) {
    /** [cancel] 要给出「取消」的结果，随后由调用方通知 [answered] */
    class Entry(val rule: PromptRule, val cancel: () -> Unit) {
        internal var answered = false
        /** 显示过 */
        var shown = false
            internal set
    }

    private var waiting = emptyList<Entry>()
    var current: Entry? = null
        private set
    private var closed = false

    var pageVisible: Boolean = true
        set(value) { field = value; next() }

    /** 返回 false 表示没有收下，已经按取消处理 */
    fun add(entry: Entry): Boolean {
        val key = entry.rule.key
        if (closed || key != null && (waiting + listOfNotNull(current)).any { it.rule.key == key }) {
            entry.cancel()
            return false
        }
        waiting = waiting + entry
        next()
        return true
    }

    fun answered(entry: Entry) {
        if (entry.answered) return
        entry.answered = true
        waiting = waiting - entry
        if (current === entry) current = null
        next()
    }

    fun close() {
        closed = true
        val all = listOfNotNull(current) + waiting
        waiting = emptyList()
        all.forEach { it.cancel() }
    }

    private fun next() {
        while (!closed) {
            val candidate = waiting.filter { pageVisible || it.rule.priority <= PromptPriority.USER }.minByOrNull { it.rule.priority }
            val showing = current
            if (showing != null) {
                val yields = showing.rule.priority == PromptPriority.PROMOTION && candidate != null && candidate.rule.priority < PromptPriority.PROMOTION
                if (yields && !candidate!!.rule.valid()) { candidate.cancel(); continue }
                if (!yields) break
                // 先让出位置：取消的回调里可能马上又弹一个
                current = null
                showing.cancel()
                continue
            }
            if (candidate == null) break
            if (!candidate.rule.valid()) { candidate.cancel(); continue }
            waiting = waiting - candidate
            current = candidate
            candidate.shown = true
            candidate.rule.onShown()
            break
        }
        onChange()
    }
}
