package com.carai.app.domain.order

import com.carai.app.core.result.AppResult
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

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
            name = DATA_KEY, title = "查物流", risk = FunctionRisk.QUERY,
            description = "查询正在配送的商城订单的最新物流动态，例如快递到哪了",
            examples = listOf("快递到哪了", "查物流", "查快递", "查一下快递", "物流信息"),
            requires = setOf(LoginRequired),
        ) { shipping() },
    )

    private suspend fun shipping(): AssistantReply {
        // 多取一笔，只为知道还有没有别的在配送
        val page = when (val r = orders.list(OrderStatus.SHIPPED, null, 2)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.items
        }
        val order = page.firstOrNull() ?: return AssistantReply.Text("没有正在配送的订单", listOf("打开我的订单"))
        val events = when (val r = orders.shipping(order.id)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.events
        }
        val more = if (page.size > 1) "。还有别的订单也在配送，可以到我的订单里看" else ""
        val text = "「${order.title}」：${events.firstOrNull()?.text ?: "刚发货，还没有物流动态"}$more"
        return if (events.size < 2) AssistantReply.Text(text, listOf("打开我的订单")) else AssistantReply.Card(text, DATA_KEY, order.shippingData(events, page.size > 1), CARD)
    }

    /** 云端大模型只看得到这里的数据，不含运单号和收件人 */
    private fun Order.shippingData(events: List<ShippingEvent>, more: Boolean) = buildJsonObject {
        put("order", title)
        put("more_shipping_orders", more)
        putJsonArray("events") {
            events.take(SHOWN).forEach { e -> addJsonObject { put("text", e.text); put("time", DateTimes.formatMillis(e.timeMillis, "M月d日 HH:mm")) } }
        }
    }

    private suspend fun latest(): AssistantReply = when (val r = orders.list(null, null, 1)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> r.value.items.firstOrNull()
            ?.let { AssistantReply.Text("最近一笔订单「${it.title}」× ${it.count}：${it.status.title}", listOfNotNull("查物流".takeIf { _ -> it.status == OrderStatus.SHIPPED }, "打开我的订单")) }
            ?: AssistantReply.Text("还没有订单", listOf("打开精选商城"))
    }

    private companion object {
        const val SHOWN = 4
        /** 与功能名一致，云端大模型按它引用数据 */
        const val DATA_KEY = "order_shipping"
        val CARD = """
            {"type":"Column","children":[
              {"type":"List","props":{"title":"最近的物流动态","source":"${'$'}ref:$DATA_KEY.events"},"children":[
                {"type":"ListItem","props":{"title":"${'$'}ref:item.text","subtitle":"${'$'}ref:item.time"}}]},
              {"type":"Button","props":{"label":"打开我的订单","style":"secondary"},"action":{"tool":"open_page","args":{"page":"我的订单"}}}
            ]}
        """.trimIndent()
    }
}
