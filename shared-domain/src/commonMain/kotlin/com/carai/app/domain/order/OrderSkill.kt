package com.carai.app.domain.order

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.router.LoginRequired

/** 助手的订单功能：查最近一笔。下单、取消要花钱或不可恢复，只在页面里操作 */
class OrderSkill(private val orders: OrderRepository) : AssistantSkill {
    override val id = "order"
    override val functions = listOf(
        AssistantFunction(
            name = "order_latest", title = "查最近的订单", risk = FunctionRisk.QUERY,
            description = "查询最近一笔商城订单的商品和状态，例如发货了没有",
            // 本地模型还没有这个意图，常见说法都写在这里；其它说法由云端识别
            examples = listOf("我的订单到哪了", "查订单", "查一下订单", "订单发货了吗", "我买的东西到哪了", "最近的订单"),
            requires = setOf(LoginRequired),
        ) { latest() },
    )

    private suspend fun latest(): AssistantReply = when (val r = orders.list(null, null, 1)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> r.value.items.firstOrNull()
            ?.let { AssistantReply.Text("最近一笔订单「${it.title}」× ${it.count}：${it.status.title}", listOf("打开我的订单")) }
            ?: AssistantReply.Text("还没有订单", listOf("打开精选商城"))
    }
}
