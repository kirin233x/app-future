package com.carai.app.ui.router

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.RouteMeta

/** 页面名常量：与 @Page("xxx") 一致；宿主默认首页是 [HOME]。原生页面名见 core 的 NativePages */
object Pages {
    const val HOME = "home"          // Tab 主页（首页 / 工具箱 / 我的）
    const val LOGIN = "login"
    const val GENUI = "genui"
    const val DEBUG = "debug"
    const val DEMO_NETWORK = "demo_network"
    const val DEMO_STORAGE = "demo_storage"
    const val DEMO_SECURITY = "demo_security"
    const val DEMO_DEVICE = "demo_device"
    const val DEMO_COMPONENTS = "demo_components"
    const val DEMO_WIDGETS = "demo_widgets"        // 车控 App 组件
    const val DEMO_CAPABILITY = "demo_capability"  // 车控 App 能力
    const val DEMO_PAGING = "demo_paging"
    const val PROFILE = "profile"    // 需要登录的页面示例

    /**
     * 原生页面也登记在这里（`native/` 前缀），和 Kuikly 页面一样走 Router.open + 拦截器。
     * 宿主的路由适配按前缀分流：Android KRRouterAdapter / iOS KRRouterHandler / 鸿蒙 AppKRRouterAdapter。
     */
    const val NATIVE_PROFILE = "native/profile"   // 原生页面 + 共享逻辑示例（NativeDemo 页）
}

/** 路由表：页面元信息（标题、是否需要登录）。新增页面时在这里登记 */
object AppRoutes {
    fun register(router: AppRouter) = router.register(
        RouteMeta(Pages.HOME, "首页"),
        RouteMeta(Pages.LOGIN, "登录"),
        RouteMeta(Pages.GENUI, "AI 助手"),
        RouteMeta(Pages.DEBUG, "调试面板"),
        RouteMeta(Pages.DEMO_NETWORK, "网络"),
        RouteMeta(Pages.DEMO_STORAGE, "存储"),
        RouteMeta(Pages.DEMO_SECURITY, "脱敏与加解密"),
        RouteMeta(Pages.DEMO_DEVICE, "权限 / 定位 / 埋点"),
        RouteMeta(Pages.DEMO_COMPONENTS, "通用组件"),
        RouteMeta(Pages.DEMO_WIDGETS, "车控 App 组件"),
        RouteMeta(Pages.DEMO_CAPABILITY, "车控 App 能力"),
        RouteMeta(Pages.DEMO_PAGING, "分页列表"),
        RouteMeta(Pages.PROFILE, "个人资料", requireLogin = true),
        RouteMeta(Pages.NATIVE_PROFILE, "原生页面（共享逻辑）", extras = mapOf("native" to "1")),
    )
}
