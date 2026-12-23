package com.carai.app.ui.router

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.RouteMeta
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired

/** 页面名常量：与 @Page("xxx") 一致；宿主默认首页是 [HOME]。原生页面名见 core 的 NativePages */
object Pages {
    const val HOME = "home"          // 五个 Tab 的主页，参数 tab=community|mall|car|service|me 指定初始 Tab
    const val LOGIN = "login"
    const val AGREEMENT = "agreement"            // id=协议 id；view=1 只读
    const val SETTINGS = "settings"
    const val POST_DETAIL = "post_detail"        // id
    const val PRODUCT_DETAIL = "product_detail"  // id
    const val VEHICLE_CONTROL = "vehicle_control"
    const val BIND_VEHICLE = "bind_vehicle"
    const val CHARGING_STATIONS = "charging_stations"
    const val BOOKING = "booking"                // type=maintenance|test_drive
    const val GENUI = "genui"
    const val WEB = "web"                        // url（https）；title 可选，不传显示网页标题
    const val VIDEO = "video"                    // url；title / cover / start（毫秒）可选

    // ---- 开发工具 ----
    const val TOOLBOX = "toolbox"
    const val COMPONENT_DEMO = "component_demo"    // id=组件 id，见 toolbox/catalog/Catalog.kt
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
     * 原生页面也登记在这里（`native/` 前缀），和 Kuikly 页面一样走 Router.open + 拦截器 + 前置条件。
     * 宿主的路由适配按前缀分流：Android KRRouterAdapter / iOS KRRouterHandler / 鸿蒙 AppKRRouterAdapter。
     */
    const val NATIVE_PROFILE = "native/profile"   // 原生页面 + 共享逻辑示例（NativeDemo 页）
}

/** 路由表：页面元信息（标题、前置条件）。新增页面时在这里登记 */
object AppRoutes {
    /** 用来满足前置条件的页面 */
    val guardPages = GuardPages(login = Pages.LOGIN, agreement = Pages.AGREEMENT, bindVehicle = Pages.BIND_VEHICLE)

    fun register(router: AppRouter) = router.register(
        RouteMeta(Pages.HOME, "首页"),
        RouteMeta(Pages.LOGIN, "登录"),
        RouteMeta(Pages.AGREEMENT, "协议", skipGlobalRequirements = true),
        RouteMeta(Pages.SETTINGS, "设置"),
        RouteMeta(Pages.POST_DETAIL, "帖子详情"),
        RouteMeta(Pages.PRODUCT_DETAIL, "商品详情"),
        RouteMeta(Pages.VEHICLE_CONTROL, "车辆控制", requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)),
        RouteMeta(Pages.BIND_VEHICLE, "绑定车辆", requires = setOf(LoginRequired)),
        RouteMeta(Pages.CHARGING_STATIONS, "充电站"),
        RouteMeta(Pages.BOOKING, "预约", requires = setOf(LoginRequired)),
        RouteMeta(Pages.GENUI, "AI 助手"),
        RouteMeta(Pages.WEB, "网页"),
        RouteMeta(Pages.VIDEO, "视频播放"),
        RouteMeta(Pages.TOOLBOX, "工具箱"),
        RouteMeta(Pages.COMPONENT_DEMO, "组件演示"),
        RouteMeta(Pages.DEBUG, "调试面板"),
        RouteMeta(Pages.DEMO_NETWORK, "网络"),
        RouteMeta(Pages.DEMO_STORAGE, "存储"),
        RouteMeta(Pages.DEMO_SECURITY, "脱敏与加解密"),
        RouteMeta(Pages.DEMO_DEVICE, "权限 / 定位 / 埋点"),
        RouteMeta(Pages.DEMO_COMPONENTS, "通用组件"),
        RouteMeta(Pages.DEMO_WIDGETS, "车控 App 组件"),
        RouteMeta(Pages.DEMO_CAPABILITY, "车控 App 能力"),
        RouteMeta(Pages.DEMO_PAGING, "分页列表"),
        RouteMeta(Pages.PROFILE, "个人资料", requires = setOf(LoginRequired)),
        RouteMeta(Pages.NATIVE_PROFILE, "原生页面（共享逻辑）", extras = mapOf("native" to "1")),
    )
}
