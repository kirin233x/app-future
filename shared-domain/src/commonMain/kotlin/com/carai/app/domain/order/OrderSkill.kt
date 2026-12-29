package com.carai.app.domain.order

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.json.asString
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.flag
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.text
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 助手的订单功能：查最近一笔、某个状态的订单、物流。下单、取消要花钱或不可恢复，只在页面里操作 */
class OrderSkill(private val orders: OrderRepository) : AssistantSkill {
    override val id = "order"
    override val group = SkillGroup.SHOPPING
    override val functions = listOf(
        AssistantFunction(
            name = "order_latest", title = "查最近的订单", risk = FunctionRisk.QUERY,
            description = "查询最近一笔商城订单的状态和金额，例如付款了没有、发货了没有；说了状态就查那个状态的订单。不能按时间查，查不到退款进度",
            examples = listOf("我的订单到哪了", "查订单"),
            requires = setOf(LoginRequired),
            // 商品名只显示在手机上
            output = QueryOutput(
                "最近一笔商城订单，或某个状态的订单", "商城", validMinutes = 5, strict = true, claims = CLAIMS,
                fields = arrayOf(
                    text("status", "订单状态", level = { if (it.content == i18nZh(OrderStatus.UNPAID.textId) || it.content == i18nZh(OrderStatus.UNKNOWN.textId)) "warning" else "normal" }),
                    number("amount_yuan", "订单金额", "元", "实付", "支付金额", "付款金额"), text(QueryOutput.NOTE, "说明", say = "%s"),
                ),
            ),
            params = listOf(FunctionParam("status", "只问某个状态时填：${STATUS_WORDS.keys.joinToString(" / ") { i18nZh(it.textId) }}；没说就不填", isAnswer = { statusOf(it) != null }, find = { s -> STATUS_WORDS.keys.map { i18nZh(it.textId) }.find { it in s } })),
            patterns = listOf("{status}的订单", "{status}订单").flatMap { o ->
                listOf("", "我", "我的", "查", "查看", "看看", "有哪些", "有没有", "我有没有", "有几个", "还有几个").flatMap { listOf(it + o, "$it${o}有哪些", "$it${o}有几个", "$it${o}吗") } + "有${o}吗"
            },
        ) { call -> call.arg("status")?.let(::statusOf)?.let { ofStatus(it) } ?: latest() },
        AssistantFunction(
            name = DATA_KEY, title = "查物流", risk = FunctionRisk.QUERY,
            description = "查询正在配送的商城订单的最新物流动态，例如快递到哪了",
            examples = listOf("快递到哪了", "查物流", "查快递", "查一下快递", "物流信息"),
            requires = setOf(LoginRequired),
            output = QueryOutput("最近一笔正在配送的订单，新的动态在前", "物流", validMinutes = 30, text("order", "商品"), flag("more_shipping_orders", "还有没有别的在配送"), text("events[].text", "动态"), text("events[].time", "时间"), text(QueryOutput.NOTE, "没有数据时的说明")),
        ) { shipping() },
    )

    private suspend fun shipping(): AssistantReply {
        // 多取一笔，只为知道还有没有别的在配送
        val page = when (val r = orders.list(OrderStatus.SHIPPED, null, 2)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.items
        }
        val order = page.firstOrNull() ?: return "没有正在配送的订单".let { AssistantReply.Text(it, listOf("打开我的订单"), data = buildJsonObject { put(QueryOutput.NOTE, it) }) }
        val events = when (val r = orders.shipping(order.id)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.events
        }
        val more = if (page.size > 1) "。还有别的订单也在配送，可以到我的订单里看" else ""
        val text = "「${order.title}」：${events.firstOrNull()?.text ?: "刚发货，还没有物流动态"}$more"
        val data = order.shippingData(events, page.size > 1)
        return if (events.size < 2) AssistantReply.Text(text, listOf("打开我的订单"), data = data) else AssistantReply.Card(text, DATA_KEY, data, CARD)
    }

    /** 云端大模型只看得到这里的数据，不含运单号和收件人 */
    private fun Order.shippingData(events: List<ShippingEvent>, more: Boolean) = buildJsonObject {
        put("order", title)
        put("more_shipping_orders", more)
        putJsonArray("events") {
            events.take(SHOWN).forEach { e -> addJsonObject { put("text", e.text); put("time", DateTimes.formatMillis(e.timeMillis, "M月d日 HH:mm")) } }
        }
    }

    private suspend fun ofStatus(status: OrderStatus): AssistantReply = when (val r = orders.list(status, null, SHOWN)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> {
            val items = r.value.items
            val open = if (status == OrderStatus.CANCELLED) "打开我的订单" else "打开${i18nZh(status.textId)}订单"
            if (items.isEmpty()) "没有${i18nZh(status.textId)}的订单".let { AssistantReply.Text(it, listOf("打开我的订单"), data = note(it)) }
            else AssistantReply.Text(
                (if (r.value.nextKey == null) "${i18nZh(status.textId)}的订单有 ${items.size} 个：" else "${i18nZh(status.textId)}的订单，最近 ${items.size} 个是：") + items.joinToString("、") { "「${it.title}」× ${it.count}" },
                listOfNotNull("查物流".takeIf { status == OrderStatus.SHIPPED }, open),
                data = note("${i18nZh(status.textId)}的订单有 ${items.size}${if (r.value.nextKey == null) "" else " 个以上，最近 ${items.size}"} 个"),
            )
        }
    }

    /** 「没付款」→ 待付款；要整个说法都对得上，「取消订单」不是在查订单 */
    private fun statusOf(said: String): OrderStatus? = STATUS_WORDS.entries.find { (s, words) -> said == i18nZh(s.textId) || said == s.id || said in words }?.key

    private suspend fun latest(): AssistantReply = when (val r = orders.list(null, null, 1)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> r.value.items.firstOrNull()
            ?.let { AssistantReply.Text("最近一笔订单「${it.title}」× ${it.count}：${i18nZh(it.status.textId)}", listOfNotNull("查物流".takeIf { _ -> it.status == OrderStatus.SHIPPED }, "打开我的订单"), data = it.statusData()) }
            ?: AssistantReply.Text("还没有订单", listOf("打开精选商城"), data = note("还没有订单"))
    }

    private fun note(text: String) = buildJsonObject { put(QueryOutput.NOTE, text) }

    private fun Order.statusData() = buildJsonObject {
        put("status", i18nZh(status.textId))
        put("amount_yuan", totalCents / 100.0)
    }

    private companion object {
        const val SHOWN = 4

        /** 最近一笔订单是不是这几个状态 */
        private fun among(vararg statuses: OrderStatus): (JsonObject) -> Boolean = { d -> d["status"].asString() in statuses.map { i18nZh(it.textId) } }

        /** 付款、发货、收货按订单状态核对；退款进度订单里没有，说了都不能算 */
        val CLAIMS = listOf(
            Claim(
                "status", listOf("支付", "付款", "扣款", "下单"), "未完成|没有?(?:成功|完成)|未成功" to among(OrderStatus.UNPAID), "成功|完成" to among(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DONE),
                roots = "成功|失败|完成|到账|了|过",
            ),
            Claim("status", listOf("还没", "没有", "没", "未", "待"), "付款|支付|付钱" to among(OrderStatus.UNPAID), "发货" to among(OrderStatus.PAID, OrderStatus.UNPAID), "收货|签收" to among(OrderStatus.SHIPPED)),
            Claim("status", listOf("已经", "已"), "付款|支付" to among(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DONE), "发货" to among(OrderStatus.SHIPPED, OrderStatus.DONE), "收货|签收" to among(OrderStatus.DONE), "取消" to among(OrderStatus.CANCELLED), roots = "退款|退货|到账"),
            Claim("status", listOf("订单", "交易", "发货", "收货", "签收"), "已经?取消" to among(OrderStatus.CANCELLED), "已经?完成" to among(OrderStatus.DONE), roots = "成功|失败|完成|取消|关闭|生效|了|异常"),
            Claim("status", listOf("退款", "退货"), roots = "成功|失败|完成|到账|通过|处理|退回|了|中"),
        )
        val STATUS_WORDS = mapOf(
            OrderStatus.UNPAID to listOf("没付款", "未付款", "没付钱", "待支付", "未支付", "还没付款"),
            OrderStatus.PAID to listOf("没发货", "未发货", "还没发货"),
            OrderStatus.SHIPPED to listOf("没收货", "未收货", "还没收到", "没收到", "配送中", "在路上", "已发货"),
            OrderStatus.DONE to listOf("完成", "完成了", "收到了"),
            OrderStatus.CANCELLED to listOf("取消了", "取消过"),
        )
        /** 与功能名一致，云端大模型按它引用数据 */
        const val DATA_KEY = "order_shipping"
        val CARD = """
            {"type":"Column","children":[
              {"type":"Timeline","props":{"title":"最近的物流动态","source":"${'$'}ref:$DATA_KEY.events","text":"${'$'}ref:item.text","time":"${'$'}ref:item.time"}},
              {"type":"Button","props":{"label":"打开我的订单","style":"secondary"},"action":{"tool":"open_page","args":{"page":"我的订单"}}}
            ]}
        """.trimIndent()
    }
}
