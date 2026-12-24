package com.carai.app.domain.assistant

/** 自动生成，不要手改：训练端对同一批句子的计算结果，用来保证 Kotlin 推理与训练端一致 */
internal class Golden(val text: String, val intent: String?, val confidence: Float, val slots: Map<String, String>)

internal object IntentModelGolden {
    val rows = listOf(
        Golden("车给我解开", "vehicle_unlock", 0.9452f, mapOf()),
        Golden("四个车门都给我锁死", "vehicle_lock", 0.9604f, mapOf()),
        Golden("关空条", null, 0.5038f, mapOf()),
        Golden("开一下车尾门放行李", "trunk_open", 0.9480f, mapOf()),
        Golden("车里面现在热不热", "vehicle_status", 0.9762f, mapOf()),
        Golden("冲电桩在哪", "charging_search", 0.9762f, mapOf()),
        Golden("把川西自驾第三天，海拔四千五发到社区", "post_create", 0.9540f, mapOf("content" to "把川西自驾第三天，海拔四千五")),
        Golden("打开路书", "open_page", 0.9357f, mapOf("page" to "路书")),
        Golden("我有通知吗", "message_unread", 0.9704f, mapOf()),
        Golden("会开完了，恢复推送", "dnd_off", 0.9429f, mapOf()),
        Golden("换回白色的", "dark_mode_off", 0.9813f, mapOf()),
        Golden("看看app要不要更新", "app_update", 0.9786f, mapOf()),
        Golden("充电桩怎么安装", "charging_search", 0.6057f, mapOf()),
        Golden("高速限速多少", null, 0.9693f, mapOf()),
        Golden("帮我把车开过来", null, 0.8958f, mapOf()),
        Golden("所一下车", "vehicle_lock", 0.7489f, mapOf()),
        Golden("不去了，空调关一下", "ac_off", 0.9723f, mapOf()),
        Golden("把后面的箱盖打开", "trunk_open", 0.9660f, mapOf()),
        Golden("我刚才窗户关了没", "vehicle_status", 0.9616f, mapOf()),
        Golden("需要补个电，哪里可以", "charging_search", 0.9926f, mapOf()),
        Golden("晒晒车", "post_create", 0.9845f, mapOf()),
        Golden("给我调出车辆控制", "open_page", 0.9853f, mapOf("page" to "车辆控制")),
        Golden("最近有谁评论了我", "message_unread", 0.9547f, mapOf()),
        Golden("恢复正常通知吧", "dnd_off", 0.9729f, mapOf()),
        Golden("页面变暗点", "dark_mode_on", 0.9669f, mapOf()),
        Golden("帮我升到最新版", "app_update", 0.9716f, mapOf()),
        Golden("胎压多少算正常", "vehicle_status", 0.6725f, mapOf()),
        Golden("帮我查下快递到哪了", null, 0.5851f, mapOf()),
        Golden("不约保养了", null, 0.9532f, mapOf()),
        Golden("给我瞧瞧最近的驾驶数据", "driving_report", 0.9847f, mapOf()),
        Golden("帮我把订单取消了", null, 0.4524f, mapOf()),
        Golden("查一下试驾约好了没", "booking_query", 0.9159f, mapOf()),
        Golden("预约试驾要带驾照吗", "booking_test_drive", 0.3794f, mapOf()),
    )
}
