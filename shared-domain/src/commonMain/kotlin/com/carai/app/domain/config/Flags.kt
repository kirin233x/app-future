package com.carai.app.domain.config

import com.carai.app.core.config.ConfigKey
import com.carai.app.core.update.UpdateInfo

/** 全部远程配置项。新开关在这里登记；功能全量后要删掉对应的开关和旧分支 */
object Flags {
    /** 我的 → 扫一扫 */
    val SCAN = ConfigKey.bool("scan_enabled", true)
    /** 车况实时推送（长连接）；服务端就绪后打开，关闭时靠下拉刷新与轮询 */
    val REALTIME = ConfigKey.bool("realtime_enabled", false)
    /** 版本升级 */
    val UPDATE = ConfigKey.json("app_update", UpdateInfo(), UpdateInfo.serializer())

    /** 调试面板可切换的开关 */
    val switches = listOf(SCAN, REALTIME)
}
