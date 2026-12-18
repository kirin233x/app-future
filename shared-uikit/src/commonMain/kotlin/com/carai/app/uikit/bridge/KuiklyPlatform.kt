package com.carai.app.uikit.bridge

import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.pager.Pager

/**
 * 记录当前存活的 Kuikly 页面。
 *
 * Kuikly 的 Module 挂在 Pager 上，而 shared-core 的网络 / KV 是进程级对象，
 * 所以这里维护一个页面栈，进程级服务调用原生时取栈顶页面的 Module。
 * 页面在 BasePage.created() 入栈（此时 Module 已注册），pageWillDestroy() 出栈。
 */
object KuiklyPlatform {
    private val pagers = ArrayList<Pager>()

    fun register(pager: Pager) {
        pagers.remove(pager)
        pagers.add(pager)
    }

    fun unregister(pager: Pager) {
        pagers.remove(pager)
    }

    val currentPager: Pager?
        get() = pagers.lastOrNull()

    val hasPager: Boolean get() = pagers.isNotEmpty()

    fun <T : Module> module(name: String): T =
        (currentPager ?: error("没有存活的 Kuikly 页面：Module[$name] 只能在页面创建（BasePage.created）之后调用"))
            .acquireModule(name)
}
