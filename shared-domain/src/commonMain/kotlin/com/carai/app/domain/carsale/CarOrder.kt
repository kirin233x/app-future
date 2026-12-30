package com.carai.app.domain.carsale

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.SafeEnumSerializer
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.serialization.Serializable

/** 整车订单走到哪一步。[CLOSED] 是退订或取消；认不出的新状态当作 [UNKNOWN]，不显示进度 */
enum class CarOrderStage(val id: String, private val textId: String) {
    PLACED("placed", textId = "car_sale_stage_placed"),
    LOCKED("locked", textId = "car_sale_stage_locked"),
    PRODUCING("producing", textId = "car_sale_stage_producing"),
    SHIPPING("shipping", textId = "car_sale_stage_shipping"),
    READY("ready", textId = "car_sale_stage_ready"),
    DELIVERED("delivered", textId = "car_sale_stage_delivered"),
    CLOSED("closed", textId = "car_sale_stage_closed"),
    UNKNOWN("", textId = "car_sale_stage_unknown");

    val title: String get() = i18n(textId)

    object Safe : SafeEnumSerializer<CarOrderStage>("CarOrderStage", entries, UNKNOWN, { it.id })

    companion object {
        /** 页面上画出来的几步 */
        val steps = listOf(PLACED, LOCKED, PRODUCING, SHIPPING, READY)
    }
}

/** 现在要用户做的一件事。[urgent] 是有截止时间、不做会影响提车的，在爱车页也提醒；[link] 是 App 链接或网页 */
@Serializable
data class CarOrderTodo(val title: String, val hint: String = "", val action: String = "", val link: String = "", val urgent: Boolean = false)

/** 进度里的一步，[text] 是日期或「进行中」，直接显示 */
@Serializable
data class CarOrderStep(@Serializable(with = CarOrderStage.Safe::class) val stage: CarOrderStage = CarOrderStage.UNKNOWN, val text: String = "")

/** 能随车安装的商品，点开是商品详情 */
@Serializable
data class CarAddon(val productId: String, val title: String, val price: String = "", val imageUrl: String = "")

/**
 * 整车订单。[id] 就是链接里用的，如 `carai://car_order?id=CO20261201`。
 * @property modelName 车型，如「X1」
 * @property modelId 车型 id，分享时别人打开的是这款车
 * @property config 完整配置；[configBrief] 是短的，如「长续航版 · 熔岩橙」
 * @property deliveryText 预计交付日期，直接显示；[deliveryDate] 是同一天的 yyyy-MM-dd，用来算还有几天
 * @property steps 每一步的日期，没给的只显示步骤名
 * @property deliveryCenter 交付中心
 * @property sketchUrl 线稿，[imageUrl] 上好色的车，两张同一个角度、同样大小
 * @property tint 页面顶部的底色 `#RRGGBB`，和车漆相配
 * @property todos 现在能办的事，最要紧的在前
 * @property addonHint 加购的截止时间说明
 * @property contractUrl 订单和合同网页
 */
@Serializable
data class CarOrder(
    val id: String,
    val modelId: String = "",
    val modelName: String = "",
    val config: String = "",
    val configBrief: String = "",
    @Serializable(with = CarOrderStage.Safe::class) val stage: CarOrderStage = CarOrderStage.UNKNOWN,
    val deliveryText: String = "",
    val deliveryDate: String = "",
    val steps: List<CarOrderStep> = emptyList(),
    val deliveryCenter: String = "",
    val sketchUrl: String = "",
    val imageUrl: String = "",
    val tint: String = "",
    val todos: List<CarOrderTodo> = emptyList(),
    val addons: List<CarAddon> = emptyList(),
    val addonHint: String = "",
    val contractUrl: String = "",
    val advisorPhone: String = "",
) {
    /** 还在等车：提了车的在车库里，退了的不用再看 */
    val waiting: Boolean get() = stage != CarOrderStage.DELIVERED && stage != CarOrderStage.CLOSED

    /** 有截止时间、要用户马上处理的 */
    val urgent: CarOrderTodo? get() = if (waiting) todos.firstOrNull { it.urgent } else null

    /** 在第几步，从 0 开始；认不出的状态为 null */
    val step: Int? get() = CarOrderStage.steps.indexOf(stage).takeIf { it >= 0 }

    /** 某一步的日期，没给时为空 */
    fun textOf(stage: CarOrderStage): String = steps.firstOrNull { it.stage == stage }?.text.orEmpty()

    /** 离预计交付还有几天；日期没给、写错了或已经过了为 null */
    fun daysLeft(today: LocalDate): Int? = runCatching { today.daysUntil(LocalDate.parse(deliveryDate)) }.getOrNull()?.takeIf { it >= 0 }

    /** 车画到多少：刚下定是线稿，走到哪一步就上色到哪里，到店了是完整的车 */
    val painted: Float get() = when (stage) {
        CarOrderStage.PLACED, CarOrderStage.UNKNOWN -> 0f
        CarOrderStage.LOCKED -> 0.25f
        CarOrderStage.PRODUCING -> 0.55f
        CarOrderStage.SHIPPING -> 0.8f
        CarOrderStage.READY, CarOrderStage.DELIVERED, CarOrderStage.CLOSED -> 1f
    }
}
