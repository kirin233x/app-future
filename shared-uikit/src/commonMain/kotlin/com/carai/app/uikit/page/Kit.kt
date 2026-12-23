package com.carai.app.uikit.page

import com.carai.app.core.CoreGraph

/**
 * 底座全局入口（进程级单例）。宿主启动时由 AppRuntime.start 安装（Kuikly 页面与原生页面共用）；
 * 宿主没有接入 AppRuntime 时，由第一个 [BasePage] 安装。
 *
 * ```
 * Kit.core.tracker.click("btn_unlock")
 * Kit.core.router.push(Pages.ORDER)
 * ```
 * 业务层（AppGraph）持有同一个 CoreGraph，通过 `App.graph.core` 访问也一样。
 */
object Kit {
    private var _core: CoreGraph? = null

    val core: CoreGraph get() = _core ?: error("Kit 尚未初始化：宿主启动时调用 AppRuntime.start，或在 BasePage 创建之后使用")
    val isInstalled: Boolean get() = _core != null

    fun install(core: CoreGraph) {
        _core = core
    }
}
