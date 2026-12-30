package com.carai.app.domain.config

import com.carai.app.core.config.ConfigKey
import com.carai.app.core.update.UpdateInfo
import com.carai.app.core.web.WebSite
import kotlinx.serialization.builtins.ListSerializer

/** 全部远程配置项。新开关在这里登记；功能全量后要删掉对应的开关和旧分支 */
object Flags {
    /** 我的 → 扫一扫 */
    val SCAN = ConfigKey.bool("scan_enabled", true)
    /** 车况实时推送（长连接）；服务端就绪后打开，关闭时靠下拉刷新与轮询 */
    val REALTIME = ConfigKey.bool("realtime_enabled", false)
    /** 助手的云端大模型；关掉后只用本地识别 */
    val CLOUD_ASSISTANT = ConfigKey.bool("assistant_cloud_enabled", true)
    /** 大模型能不能组合卡片；关掉后它只回文字，查数据的问题用本地的默认卡片 */
    val CLOUD_CARDS = ConfigKey.bool("assistant_cloud_cards_enabled", true)
    /** 助手的正文按 Markdown 排版；关掉后去掉标记，显示成纯文字 */
    val ASSISTANT_MARKDOWN = ConfigKey.bool("assistant_markdown_enabled", true)
    /** 精选顶部的运营图和公告 */
    val MALL_PROMOS = ConfigKey.bool("mall_promos_enabled", true)
    /** 爱车页的「选车」；关掉后只剩自己的车和订单，链接也打不开车型页 */
    val CAR_SHOWROOM = ConfigKey.bool("car_showroom_enabled", true)
    /** 解锁连续失败时的提醒；关掉后已经显示的也马上撤掉。打开了也要用户自己同意才提醒 */
    val UNLOCK_NOTICE = ConfigKey.bool("unlock_notice_enabled", true)
    /** 全链路追踪上报百分之几的操作；0 = 不上报、也不带给服务端 */
    val TRACE_PERCENT = ConfigKey.int("trace_percent", 5)
    /** 版本升级 */
    val UPDATE = ConfigKey.json("app_update", UpdateInfo(), UpdateInfo.serializer())
    /** 网站规则，整表替换 `WebSites.default`；空 = 用内置的 */
    val WEB_SITES = ConfigKey.json("web_sites", emptyList(), ListSerializer(WebSite.serializer()))

    /** 调试面板可切换的开关 */
    val switches = listOf(SCAN, REALTIME, CLOUD_ASSISTANT, CLOUD_CARDS, ASSISTANT_MARKDOWN, MALL_PROMOS, CAR_SHOWROOM, UNLOCK_NOTICE)
}
