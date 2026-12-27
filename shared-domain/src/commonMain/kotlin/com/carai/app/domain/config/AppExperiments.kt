package com.carai.app.domain.config

import com.carai.app.core.config.Experiment

/** 全部实验。结束后保留胜出的方案，删掉这里的登记和另一个分支 */
object AppExperiments {
    /** 社区推荐流：两列瀑布流（默认）/ 单列列表 */
    val COMMUNITY_LAYOUT = Experiment("community_layout", listOf("grid", "list"))

    /** 服务页的运营楼层：不显示（默认）/ 显示 */
    val SERVICE_FLOOR = Experiment("service_floor", listOf("off", "on"))

    val all = listOf(COMMUNITY_LAYOUT, SERVICE_FLOOR)
}
