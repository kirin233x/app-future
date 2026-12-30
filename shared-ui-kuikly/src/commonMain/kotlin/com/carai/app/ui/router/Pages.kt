package com.carai.app.ui.router

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.LaunchMode
import com.carai.app.core.router.RouteDecision
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.RouteTransition
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.tencent.kuikly.core.manager.BridgeManager

/** 页面名常量：与 @Page("xxx") 一致；宿主默认首页是 [HOME]。原生页面名见 core 的 NativePages */
object Pages {
    const val HOME = "home"          // 四个 Tab 的主页，参数 tab=community|mall|car|service 指定初始 Tab；旧链接 tab=me 打开 [ME]
    const val LOGIN = "login"
    const val AGREEMENT = "agreement"            // id=协议 id；view=1 只读
    const val ME = "me"              // 我的
    const val SETTINGS = "settings"
    const val DELETE_ACCOUNT = "delete_account"
    const val STORAGE = "storage"                // 存储空间
    const val POST_DETAIL = "post_detail"        // id
    const val PRODUCT_DETAIL = "product_detail"  // id
    const val CART = "cart"
    const val ORDER_CONFIRM = "order_confirm"    // 直接购买：id=商品 id；spec、count。购物车结算：cart=购物车里的行 id，逗号隔开
    const val ORDERS = "orders"
    const val REVIEWS = "reviews"                // id=商品 id
    const val REVIEW_EDITOR = "review_editor"    // id=订单 id
    const val ORDER_DETAIL = "order_detail"      // id
    const val SHIPPING = "shipping"              // id=订单 id
    const val ADDRESSES = "addresses"            // pick=1：点一条把地址 id 交回上一页
    const val ADDRESS_EDIT = "address_edit"      // id 可选，不传为新增；保存后交回地址 id
    const val COUPONS = "coupons"
    const val BOOKINGS = "bookings"
    const val POINTS = "points"
    const val MEDALS = "medals"
    const val DRIVING_REPORT = "driving_report"
    const val CHARGING_HISTORY = "charging_history"
    const val TRIPS = "trips"
    const val TRIP_DETAIL = "trip_detail"      // id；删除后交回 true
    const val SOFTWARE_UPDATE = "software_update"  // 车辆系统升级
    const val SENTRY_EVENTS = "sentry_events"
    const val SENTRY_EVENT = "sentry_event"    // id；删除后交回 true
    const val CHARGE_SETTINGS = "charge_settings"
    const val CONTROL_RECORDS = "control_records"
    const val GARAGE = "garage"
    const val SCENES = "scenes"
    const val SCENE_EDIT = "scene_edit"        // id 修改已有的；template 推荐场景的名字；有改动时交回 true
    const val VEHICLE_SHARES = "vehicle_shares"          // 当前车授权给了谁
    const val VEHICLE_SHARE_EDIT = "vehicle_share_edit"  // vin；id 可选，不传为新增；有改动时交回 true
    const val BIND_VEHICLE = "bind_vehicle"    // vin 可选，预填车架号
    const val CHARGING_STATIONS = "charging_stations"
    const val PLACE_PICKER = "place_picker"      // 选好后交回 Place；go=1：选完直接导航或发送到车；q 直接搜索
    const val BOOKING = "booking"                // type=maintenance|test_drive；model 可选，想试驾的车型 id
    const val GENUI = "genui"
    const val SEARCH = "search"                  // scene=community|mall；q 可选，直接搜索
    const val AUTHOR = "author"                  // id
    const val BROWSING = "browsing"
    const val FOLLOWING = "following"
    const val MY_POSTS = "my_posts"              // type=published|favorites
    const val TOPIC = "topic"                    // name=话题名
    const val POST_EDITOR = "post_editor"        // content、topic 可选，预填内容和话题
    const val MESSAGE_CENTER = "message_center"  // category 可选：vehicle|interaction|service|activity
    const val NOTIFICATION_SETTINGS = "notification_settings"
    const val FEEDBACK = "feedback"              // content 可选，预填内容
    const val FEEDBACK_HISTORY = "feedback_history"
    const val ASSISTANT = "assistant"            // 助手对话页
    const val WEB = "web"                        // url（https）；title 可选，不传显示网页标题；scene 入口名，见 WebScenes
    const val VIDEO = "video"                    // url；title / cover / start（毫秒）可选
    const val MEDIA_PICKER = "media_picker"      // 选照片和视频，不直接打开，用 pickMedia / pickPhotos
    const val CAR = "car"                        // 切到某辆车再回爱车页：vin 可选
    const val CAR_BAYS = "car_bays"              // 我的车库：selected 正在看的车位；交回选中的车位 key
    const val CAR_ORDER = "car_order"            // 整车订单：id 可选，不传打开最近一张在等的
    const val CAR_MODEL = "car_model"            // 选车：id 可选；category 先看这一类；都不传接着上次看的
    const val CAR_CONFIG = "car_config"          // 选配：model=车型 id；wish 可选，修改心愿单里的那一条
    const val CAR_WISHES = "car_wishes"          // 心愿单
    const val CAR_ORDER_SHARE = "car_order_share"  // 分享订单海报：id

    // ---- 开发工具 ----
    const val TOOLBOX = "toolbox"
    const val COMPONENT_DEMO = "component_demo"    // id=组件 id，见 toolbox/catalog/Catalog.kt
    const val DEBUG = "debug"
    const val DEMO_NETWORK = "demo_network"
    const val DEMO_STORAGE = "demo_storage"
    const val DEMO_SECURITY = "demo_security"
    const val DEMO_DEVICE = "demo_device"
    const val DEMO_CAPABILITY = "demo_capability"  // 车控 App 能力
    const val DEMO_PAGING = "demo_paging"
    const val DEMO_INFRA = "demo_infra"            // 崩溃 / 语言 / 离线 / 序列化 / 主题
    const val DEMO_PLATFORM = "demo_platform"      // 安全存储 / 扫码 / 通知 / 数据库 / 长连接
    const val DEMO_CAR_MODEL = "demo_car_model"    // 3D 车模：开关车门、涂装、换场景
    const val PROFILE = "profile"
    const val DEMO_ROUTER = "demo_router"
    const val NOT_FOUND = "not_found"  // 降级页：页面名写错、未知链接

    /**
     * 原生页面也登记在这里（`native/` 前缀），和 Kuikly 页面一样走 Router.push + 拦截器 + 前置条件。
     * 宿主按前缀分流：Android PageStack / iOS KRPageStack / 鸿蒙 PageStack.ets。
     */
    const val NATIVE_PROFILE = "native/profile"   // 原生页面 + 共享逻辑示例（NativeDemo 页）
}

/**
 * 路由表。新增页面时在这里登记，没登记的页面会打开降级页。
 * - `exported = true`：允许浏览器 / 推送 / 扫码直接打开；默认不允许
 * - `links`：https 链接的 path 规则，完整地址是 `https://<LINK_HOST>/post/12`
 */
object AppRoutes {
    /** 用来满足前置条件的页面 */
    val guardPages = GuardPages(login = Pages.LOGIN, agreement = Pages.AGREEMENT, bindVehicle = Pages.BIND_VEHICLE)

    /** App 链接域名（占位）。替换时三端系统配置一起改，见 docs/modules/router.md「接入域名」 */
    private const val LINK_HOST = "app.example.com"

    /** 原来的车辆控制页。已经装在桌面上的快捷方式、推送里的旧链接还在用，打开爱车页 */
    private const val OLD_CONTROL = "vehicle_control"

    /** 原来的全部车型页，按分类看车的链接还在用 */
    private const val OLD_MODELS = "car_models"

    /** 分享出去的地址，装了 App 的人点开直接到对应页面。[path] 要能对上下面某个 RouteMeta 的 links */
    fun shareUrl(path: String): String = "https://$LINK_HOST$path"

    fun register(router: AppRouter) {
        router.links.hosts = setOf(LINK_HOST)
        router.notFoundPage = Pages.NOT_FOUND
        router.webPage = Pages.WEB
        // 首个 Kuikly 页面创建后才注册 @Page，之前无法判断
        router.pageExists = { !BridgeManager.isDidInit() || BridgeManager.isPageExist(it) }
        router.addInterceptor { request, _ ->
            when (request.page) {
                OLD_CONTROL -> RouteDecision.Redirect(RouteRequest(Pages.HOME, mapOf("tab" to "car")))
                OLD_MODELS -> RouteDecision.Redirect(RouteRequest(Pages.CAR_MODEL, request.params))
                else -> RouteDecision.Proceed
            }
        }
        router.register(
            // 主页自己有 PrivacyGate，不需要全局的隐私协议条件
            RouteMeta(Pages.HOME, "首页", skipGlobalRequirements = true, exported = true, links = listOf("/", "/home")),
            RouteMeta(Pages.LOGIN, "登录", transition = RouteTransition.BOTTOM, launchMode = LaunchMode.SINGLE_TOP),
            RouteMeta(Pages.AGREEMENT, "协议", skipGlobalRequirements = true, launchMode = LaunchMode.SINGLE_TOP),
            RouteMeta(Pages.NOT_FOUND, "页面不存在", skipGlobalRequirements = true, launchMode = LaunchMode.SINGLE_TOP),
            RouteMeta(Pages.ME, "我的", exported = true, launchMode = LaunchMode.SINGLE_TOP),
            RouteMeta(Pages.SETTINGS, "设置"),
            RouteMeta(Pages.DELETE_ACCOUNT, "注销账号", requires = setOf(LoginRequired)),
            RouteMeta(Pages.STORAGE, "存储空间"),
            RouteMeta(Pages.POST_DETAIL, "帖子详情", exported = true, links = listOf("/post/:id")),
            RouteMeta(Pages.PRODUCT_DETAIL, "商品详情", exported = true, links = listOf("/product/:id")),
            RouteMeta(Pages.CART, "购物车", requires = setOf(LoginRequired)),
            RouteMeta(Pages.ORDER_CONFIRM, "确认订单", requires = setOf(LoginRequired)),
            RouteMeta(Pages.ORDERS, "我的订单", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.SHIPPING, "物流信息", requires = setOf(LoginRequired)),
            RouteMeta(Pages.REVIEWS, "商品评价"),
            RouteMeta(Pages.REVIEW_EDITOR, "评价商品", requires = setOf(LoginRequired)),
            RouteMeta(Pages.ORDER_DETAIL, "订单详情", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.ADDRESSES, "收货地址", requires = setOf(LoginRequired)),
            RouteMeta(Pages.ADDRESS_EDIT, "编辑地址", requires = setOf(LoginRequired)),
            RouteMeta(Pages.POINTS, "我的积分", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.BOOKINGS, "我的预约", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.COUPONS, "优惠券", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.MEDALS, "车主勋章", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.DRIVING_REPORT, "行车报告", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.CHARGING_HISTORY, "充电统计", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.TRIPS, "行程记录", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.TRIP_DETAIL, "行程详情", requires = setOf(LoginRequired, VehicleRequired)),
            // 这三个要能从推送直接打开
            RouteMeta(Pages.SOFTWARE_UPDATE, "系统升级", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.SENTRY_EVENTS, "哨兵记录", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.SENTRY_EVENT, "记录详情", exported = true, requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(OLD_CONTROL, "车辆控制（已并入爱车页）", exported = true),
            RouteMeta(Pages.CHARGE_SETTINGS, "充电设置", requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)),
            RouteMeta(Pages.CONTROL_RECORDS, "控车记录", requires = setOf(LoginRequired, VehicleRequired)),
            // 「有人把车授权给你」的通知要能点开
            RouteMeta(Pages.GARAGE, "我的车辆", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.SCENES, "用车场景", exported = true, requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)),
            RouteMeta(Pages.SCENE_EDIT, "修改场景", requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)),
            RouteMeta(Pages.VEHICLE_SHARES, "用车授权", requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.VEHICLE_SHARE_EDIT, "修改授权", requires = setOf(LoginRequired, VehicleRequired)),
            RouteMeta(Pages.BIND_VEHICLE, "绑定车辆", requires = setOf(LoginRequired)),
            RouteMeta(Pages.PLACE_PICKER, "选择地点"),
            RouteMeta(Pages.CHARGING_STATIONS, "充电站", exported = true, links = listOf("/charging")),
            RouteMeta(Pages.BOOKING, "预约", exported = true, links = listOf("/booking/:type"), requires = setOf(LoginRequired)),
            RouteMeta(Pages.SEARCH, "搜索", transition = RouteTransition.FADE),
            RouteMeta(Pages.AUTHOR, "作者主页", exported = true),
            RouteMeta(Pages.BROWSING, "浏览记录"),
            RouteMeta(Pages.FOLLOWING, "我的关注", requires = setOf(LoginRequired)),
            RouteMeta(Pages.MY_POSTS, "我的帖子", requires = setOf(LoginRequired)),
            RouteMeta(Pages.TOPIC, "话题"),
            RouteMeta(Pages.POST_EDITOR, "发动态", transition = RouteTransition.BOTTOM, requires = setOf(LoginRequired, AgreementRequired(Agreements.COMMUNITY))),
            RouteMeta(Pages.MESSAGE_CENTER, "消息中心", exported = true, requires = setOf(LoginRequired)),
            RouteMeta(Pages.NOTIFICATION_SETTINGS, "通知设置"),
            RouteMeta(Pages.FEEDBACK, "意见反馈", requires = setOf(LoginRequired)),
            // 「反馈有回复」的通知要能点开
            RouteMeta(Pages.FEEDBACK_HISTORY, "我的反馈", exported = true, requires = setOf(LoginRequired)),
            // 不对外开放：外部链接不能替用户和助手说话
            RouteMeta(Pages.ASSISTANT, "助手", launchMode = LaunchMode.SINGLE_TOP),
            RouteMeta(Pages.GENUI, "动态界面演示"),
            // 不对外开放：外部链接不能让 App 打开任意网页
            RouteMeta(Pages.WEB, "网页"),
            RouteMeta(Pages.VIDEO, "视频播放", transition = RouteTransition.FADE),
            RouteMeta(Pages.MEDIA_PICKER, "选择照片和视频", transition = RouteTransition.BOTTOM),
            // 购车：车型不用登录就能看；订单、车辆先登录，登录后接着打开。车架号不放进 https 链接，免得留在网站日志里
            RouteMeta(Pages.CAR, "爱车", exported = true, requires = setOf(LoginRequired), transition = RouteTransition.FADE),
            RouteMeta(Pages.CAR_BAYS, "我的车库", transition = RouteTransition.FADE),
            RouteMeta(Pages.CAR_ORDER, "整车订单", exported = true, links = listOf("/car-orders", "/car-orders/:id"), requires = setOf(LoginRequired)),
            RouteMeta(Pages.CAR_MODEL, "选车", exported = true, links = listOf("/models", "/models/:id")),
            RouteMeta(OLD_MODELS, "全部车型（已并入选车）", exported = true),
            RouteMeta(Pages.CAR_CONFIG, "选配", exported = true, links = listOf("/models/:model/config")),
            RouteMeta(Pages.CAR_WISHES, "心愿单"),
            RouteMeta(Pages.CAR_ORDER_SHARE, "分享订单", requires = setOf(LoginRequired), transition = RouteTransition.BOTTOM),
            RouteMeta(Pages.TOOLBOX, "工具箱"),
            RouteMeta(Pages.COMPONENT_DEMO, "组件演示"),
            RouteMeta(Pages.DEBUG, "调试面板"),
            RouteMeta(Pages.DEMO_NETWORK, "网络"),
            RouteMeta(Pages.DEMO_STORAGE, "存储"),
            RouteMeta(Pages.DEMO_SECURITY, "脱敏与加解密"),
            RouteMeta(Pages.DEMO_DEVICE, "权限 / 定位 / 埋点"),
            RouteMeta(Pages.DEMO_CAPABILITY, "车控 App 能力"),
            RouteMeta(Pages.DEMO_PAGING, "分页列表"),
            RouteMeta(Pages.DEMO_INFRA, "横切能力"),
            RouteMeta(Pages.DEMO_CAR_MODEL, "3D 车模"),
            RouteMeta(Pages.DEMO_PLATFORM, "平台能力"),
            RouteMeta(Pages.DEMO_ROUTER, "路由与 Deep Link"),
            RouteMeta(Pages.PROFILE, "个人资料", requires = setOf(LoginRequired)),
            RouteMeta(Pages.NATIVE_PROFILE, "原生页面（共享逻辑）", extras = mapOf("native" to "1")),
        )
    }
}
