package com.carai.app.domain.carsale

import com.carai.app.domain.contract.CarGarage

/** 爱车页能切换的一项：自己的车、在等的车（整车订单）。以后别的东西（如家充桩）也实现它 */
interface CarSlot {
    val key: String

    data class Owned(val vin: String, val name: String) : CarSlot { override val key get() = "car:$vin" }
    data class Waiting(val order: CarOrder) : CarSlot { override val key get() = "order:${order.id}" }
}

fun carSlots(garage: CarGarage, orders: List<CarOrder>): List<CarSlot> = garage.cars.map { CarSlot.Owned(it.vin, it.name) } + orders.map { CarSlot.Waiting(it) }

/** 打开时先看哪个：现在开的车 → 在等的车；都没有是 null，这时先看购车 */
fun List<CarSlot>.preferred(garage: CarGarage): CarSlot? =
    garage.current?.let { car -> firstOrNull { it is CarSlot.Owned && it.vin == car.vin } } ?: firstOrNull { it is CarSlot.Waiting }

/** 横划卡的顺序：有事要办的订单、自己的车（用户排的顺序）、其他。车再多，要办的事也看得到 */
fun List<CarSlot>.switcherOrder(): List<CarSlot> = sortedBy { if (it is CarSlot.Waiting && it.order.urgent != null) 0 else if (it is CarSlot.Owned) 1 else 2 }
