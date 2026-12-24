package com.carai.app.domain.order

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired

/** 助手的订单功能：查最近一笔。下单、取消要花钱或不可恢复，只在页面里操作 */
class OrderSkill(private val orders: OrderRepository) : AssistantSkill {
    override val id = "order"
    override val group = SkillGroup.SHOPPING
    override val functions = listOf(
        AssistantFunction(
            name = "order_latest", title = "查最近的订单", risk = FunctionRisk.QUERY,
            description = "查询最近一笔商城订单的商品和状态，例如发货了没有",
            examples = listOf("我的订单到哪了", "查订单"),
            requires = setOf(LoginRequired),
        ) { latest() },
        AssistantFunction(
            name = "order_shipping", title = "查物流", risk = FunctionRisk.QUERY,
            description = "查询正在配送的商城订单的最新物流动态，例如快递到哪了",
            examples = listOf("快递到哪了", "查物流", "查快递", "查一下快递", "物流信息"),
            requires = setOf(LoginRequired),
        ) { shipping() },
    )

    private suspend fun shipping(): AssistantReply {
        val order = when (val r = orders.list(OrderStatus.SHIPPED, null, 1)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.items.firstOrNull() ?: return AssistantReply.Text("没有正在配送的订单", listOf("打开我的订单"))
        }
        return when (val r = orders.shipping(order.id)) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> AssistantReply.Text("「${order.title}」：${r.value.events.firstOrNull()?.text ?: "刚发货，还没有物流动态"}", listOf("打开我的订单"))
        }
    }

    private suspend fun latest(): AssistantReply = when (val r = orders.list(null, null, 1)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> r.value.items.firstOrNull()
            ?.let { AssistantReply.Text("最近一笔订单「${it.title}」× ${it.count}：${it.status.title}", listOfNotNull("查物流".takeIf { _ -> it.status == OrderStatus.SHIPPED }, "打开我的订单")) }
            ?: AssistantReply.Text("还没有订单", listOf("打开精选商城"))
    }
}
