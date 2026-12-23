package com.carai.app.uikit.bridge

import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.pager.Pager

/**
 * 记录当前存活的 Kuikly 页面。
 *
 * Kuikly 的 Module 挂在 Pager 上，而 shared-core 的网络 / KV 是进程级对象，
 * 所以这里维护一个页面栈，走 Kuikly 通道时取栈顶页面的 Module。
 * 异步调用取存活最久的页面（通常是主页）：Kuikly 会在页面销毁时丢弃挂在它上面的全部回调，若挂在栈顶页，
 * 「登录成功 → 主页开始请求 → 登录页关闭」时主页的请求会永远收不到结果。协程恢复由各页面自己的调度器派发，跨页面安全。
 * 页面在 BasePage.willInit 入栈，pageDidAppear 移到栈顶，pageWillDestroy 出栈（都在 Kuikly 线程，顺带标记该线程）。
 */
object KuiklyPlatform {
    private var pagers: List<Pager> = emptyList()
    /** 按创建顺序（不随显示变化） */
    private var alive: List<Pager> = emptyList()

    fun register(pager: Pager) {
        markKuiklyThread()
        pagers = pagers - pager + pager
        if (pager !in alive) alive = alive + pager
    }

    fun unregister(pager: Pager) {
        pagers = pagers - pager
        alive = alive - pager
    }

    val currentPager: Pager? get() = pagers.lastOrNull()

    val hasPager: Boolean get() = pagers.isNotEmpty()

    /** 当前线程是否是 Kuikly 线程（有存活页面且在其线程上）：决定原生调用走 Kuikly 通道还是宿主通道 */
    fun isOnKuiklyThread(): Boolean = hasPager && isKuiklyThread()

    fun <T : Module> module(name: String): T =
        (currentPager ?: error("没有存活的 Kuikly 页面：Module[$name] 只能在页面创建之后调用"))
            .acquireModule(name)

    /** 带回调的异步调用用它，见类注释 */
    fun <T : Module> longLivedModule(name: String): T = alive.firstOrNull()?.acquireModule(name) ?: module(name)
}
