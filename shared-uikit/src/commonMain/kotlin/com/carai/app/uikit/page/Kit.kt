package com.carai.app.uikit.page

import com.carai.app.core.CoreGraph

/**
 * 底座全局入口（进程级单例）。第一个 [BasePage] 创建时安装，之后所有页面共享。
 *
 * ```
 * Kit.core.tracker.click("btn_unlock")
 * Kit.core.router.open(Pages.ORDER)
 * ```
 * 业务层（AppGraph）持有同一个 CoreGraph，通过 `App.graph.core` 访问也一样。
 */
object Kit {
    private var _core: CoreGraph? = null

    val core: CoreGraph get() = _core ?: error("Kit 尚未初始化：只能在 BasePage 创建之后使用")
    val isInstalled: Boolean get() = _core != null

    fun install(core: CoreGraph) {
        _core = core
    }
}
