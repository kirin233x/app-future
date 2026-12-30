package com.carai.app.domain.carsale

import com.carai.app.domain.contract.CarGarage

/** 爱车页顶部的一个「车位」：开着的车、在等的车，或者去选一辆新车 */
sealed interface CarSlot {
    val key: String

    data class Owned(val vin: String, val name: String) : CarSlot { override val key get() = "car:$vin" }
    data class Waiting(val order: CarOrder) : CarSlot { override val key get() = "order:${order.id}" }
    data object Showroom : CarSlot { override val key get() = "showroom" }
}

/** 车位的顺序固定：开着的车、在等的车、选车。[showroom] = false 时不出现「选车」 */
fun carSlots(garage: CarGarage, orders: List<CarOrder>, showroom: Boolean = true): List<CarSlot> =
    garage.cars.map { CarSlot.Owned(it.vin, it.name) } + orders.map { CarSlot.Waiting(it) } + if (showroom) listOf(CarSlot.Showroom) else emptyList()

/** 打开时先看哪个：现在开的车 → 在等的车 → 选车 */
fun List<CarSlot>.preferred(garage: CarGarage): CarSlot? =
    garage.current?.let { car -> firstOrNull { it is CarSlot.Owned && it.vin == car.vin } } ?: firstOrNull { it is CarSlot.Waiting } ?: firstOrNull { it is CarSlot.Showroom }

/**
 * 顶部放不下全部车时显示哪几个，其余的在车库里找：选中的一定在，其次是现在开的车、在等的车，「选车」不占名额。
 * 只决定谁出现，不改变先后顺序，用户记住的位置不会跳
 */
fun List<CarSlot>.shownIn(max: Int, selected: String?, currentVin: String?): List<CarSlot> {
    val cars = filter { it !is CarSlot.Showroom }
    if (cars.size <= max) return this
    val keep = cars.sortedBy { slot ->
        when {
            slot.key == selected -> 0
            slot is CarSlot.Owned && slot.vin == currentVin -> 1
            slot is CarSlot.Waiting -> 2
            else -> 3
        }
    }.take(max).toSet()
    return filter { it is CarSlot.Showroom || it in keep }
}
