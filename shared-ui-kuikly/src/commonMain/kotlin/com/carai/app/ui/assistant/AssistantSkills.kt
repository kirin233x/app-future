package com.carai.app.ui.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.LinkSource
import com.carai.app.core.scan.ScanContent
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.NavigationSkill
import com.carai.app.domain.assistant.PageTarget
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.router.Pages

/** 需要认识页面的助手功能。能用「打开 xxx」到达的页面加在这里，第一个名字用来展示，其余是别名 */
internal object AssistantSkills {
    private val pages = listOf(
        PageTarget(Pages.HOME, "爱车", "首页", "我的车", params = mapOf("tab" to "car")),
        PageTarget(Pages.HOME, "社区", "论坛", "帖子", params = mapOf("tab" to "community")),
        PageTarget(Pages.HOME, "精选商城", "商城", "精选", "商店", params = mapOf("tab" to "mall")),
        PageTarget(Pages.HOME, "服务", "服务页", params = mapOf("tab" to "service")),
        PageTarget(Pages.HOME, "我的", "个人中心", params = mapOf("tab" to "me")),
        PageTarget(Pages.SETTINGS, "设置", "系统设置", "app设置", tasks = listOf("退出登录", "退出账号", "清理缓存", "清除缓存", "切换语言", "换成英文", "字体调大一点", "字调大一点", "调整字号", "换主题色")),
        PageTarget(Pages.NOTIFICATION_SETTINGS, "通知设置", "消息设置", "推送设置", "免打扰设置"),
        PageTarget(Pages.MESSAGE_CENTER, "消息中心", "消息", "通知", "我的消息"),
        PageTarget(Pages.ORDERS, "我的订单", "订单", "订单列表", "买的东西", tasks = listOf("取消订单", "取消我的订单")),
        PageTarget(Pages.ORDERS, "待付款订单", "待付款的订单", params = mapOf("filter" to "unpaid")),
        PageTarget(Pages.ORDERS, "待发货订单", "待发货的订单", params = mapOf("filter" to "paid")),
        PageTarget(Pages.ORDERS, "待收货订单", "待收货的订单", params = mapOf("filter" to "shipped")),
        PageTarget(Pages.ORDERS, "已完成订单", "已完成的订单", params = mapOf("filter" to "done")),
        PageTarget(Pages.ADDRESSES, "收货地址", "地址簿", "地址管理", tasks = listOf("换收货地址", "改收货地址", "修改收货地址", "添加收货地址", "添加地址")),
        PageTarget(Pages.POINTS, "我的积分", "积分", "积分明细"),
        PageTarget(Pages.COUPONS, "优惠券", "卡券", "代金券", "权益中心"),
        PageTarget(Pages.MEDALS, "车主勋章", "勋章"),
        PageTarget(Pages.DRIVING_REPORT, "行车报告", "驾驶报告", "驾驶评分", "电耗统计", filterable = true),
        PageTarget(Pages.CHARGING_HISTORY, "充电统计", "充电记录", "充电账单", "电费账单"),
        PageTarget(Pages.TRIPS, "行程记录", "我的行程", "行程", "行驶记录", "出行记录"),
        PageTarget(Pages.SOFTWARE_UPDATE, "系统升级", "车机升级", "车辆升级", "车辆系统升级", tasks = listOf("升级车机系统", "给车升级", "车机有新版本吗")),
        PageTarget(Pages.SENTRY_EVENTS, "哨兵记录", "哨兵录像", "异常记录"),
        PageTarget(Pages.VEHICLE_CONTROL, "车辆控制", "控车", "远程控车", "车控"),
        PageTarget(Pages.CHARGE_SETTINGS, "充电设置", "预约充电", "充电上限"),
        PageTarget(Pages.CONTROL_RECORDS, "控车记录", "操作记录", "开锁记录", "解锁记录"),
        PageTarget(Pages.BROWSING, "浏览记录", "浏览历史", "看过的帖子", "看过的商品"),
        PageTarget(Pages.GARAGE, "我的车辆", "车库", "车辆管理", "管理车辆", tasks = listOf("切换车辆", "换一台车", "解绑车辆", "修改车牌", "改车牌")),
        PageTarget(Pages.SCENES, "用车场景", "智慧场景", "我的场景", "一键场景", tasks = listOf("定时开空调", "预约备车", "定时备车", "预约开空调")),
        PageTarget(Pages.VEHICLE_SHARES, "用车授权", "授权用车", "车辆授权", "亲友用车", tasks = listOf("把车借给别人", "授权给别人", "授权给家人", "取消授权", "收回授权")),
        PageTarget(Pages.BIND_VEHICLE, "绑定车辆", "绑车", "添加车辆", tasks = listOf("绑定新车", "添加一台车")),
        PageTarget(Pages.CHARGING_STATIONS, "充电地图", "充电站", "充电桩", filterable = true),
        PageTarget(Pages.BOOKING, "维保预约", "预约保养", "保养", "维保", "维修", params = mapOf("type" to "maintenance")),
        PageTarget(Pages.BOOKINGS, "我的预约", "预约记录", "预约进度", tasks = listOf("取消预约", "取消我的预约", "取消保养", "取消试驾", "改预约时间", "修改预约时间", "改一下预约时间", "预约改期")),
        PageTarget(Pages.BOOKING, "预约试驾", "试驾", params = mapOf("type" to "test_drive")),
        PageTarget(Pages.POST_EDITOR, "发动态", "发帖", "发帖页", "写帖子"),
        PageTarget(Pages.MY_POSTS, "我的发布", "我的帖子", "我发的帖子", "我发的动态", params = mapOf("type" to "published"), tasks = listOf("删除我的帖子", "删除我的动态")),
        PageTarget(Pages.FOLLOWING, "我的关注", "我关注的人", "关注列表"),
        PageTarget(Pages.MY_POSTS, "我的收藏", "收藏", "收藏夹", params = mapOf("type" to "favorites")),
        PageTarget(Pages.FEEDBACK, "意见反馈", "反馈", "投诉建议"),
        PageTarget(Pages.FEEDBACK_HISTORY, "我的反馈", "反馈记录", "反馈进度"),
        PageTarget(Pages.PROFILE, "个人资料", "资料", "账号", tasks = listOf("修改头像", "换头像", "修改昵称", "改昵称", "改名字")),
    )

    fun register(registry: AssistantRegistry, core: CoreGraph) = registry.register(NavigationSkill(pages), ScanSkill(core))
}

/** 扫一扫 */
private class ScanSkill(private val core: CoreGraph) : AssistantSkill {
    override val id = "scan"
    override val group = SkillGroup.APP
    override val functions = listOf(
        AssistantFunction(
            name = "scan_code", title = "扫一扫", risk = FunctionRisk.LOW, description = "打开相机扫二维码：绑车、打开网页、查看内容",
            examples = listOf("扫一扫", "扫二维码", "扫码"),
        ) { scan() },
    )

    private suspend fun scan(): AssistantReply = when (val r = core.scanner.scan()) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> when (val c = r.value) {
            is ScanContent.Vin -> AssistantReply.Open(Pages.BIND_VEHICLE, "扫到了车架号，去绑定车辆", mapOf("vin" to c.raw))
            is ScanContent.Text -> AssistantReply.Text("扫到的内容：${c.raw}")
            is ScanContent.Link -> when {
                core.router.openUrl(c.raw, LinkSource.SCAN) -> AssistantReply.Text("已打开")
                c.raw.startsWith("http", ignoreCase = true) -> AssistantReply.Open(Pages.WEB, "正在打开网页", mapOf("url" to c.raw, "scene" to WebScenes.SCAN.id))
                else -> AssistantReply.Text("暂不支持这个二维码")
            }
        }
    }
}
