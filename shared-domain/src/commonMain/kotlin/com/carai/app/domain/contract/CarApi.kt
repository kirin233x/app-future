package com.carai.app.domain.contract

import com.carai.app.core.result.AppResult
import kotlinx.coroutines.flow.Flow

/** 一辆车的基本信息：够别的模块展示和做适配判断，不含车况和位置 */
data class CarBrief(val vin: String, val name: String, val model: String, val plate: String = "")

/** 用户的车。[loaded] = false 表示还没从服务端拿到，不能当成「没有车」 */
data class CarGarage(val loaded: Boolean = false, val cars: List<CarBrief> = emptyList(), val current: CarBrief? = null)

/** 爱车模块对外提供的能力。用 `graph.carApi` */
interface CarApi {
    /** 车库变化（加载完成、换车、绑车、解绑）时更新 */
    val garage: Flow<CarGarage>

    /** 此刻的车库，不联网 */
    val garageNow: CarGarage

    /** 直接进入二级页时车库可能还没加载，用到前先调一次；已经加载过不会重复请求 */
    suspend fun ensureLoaded(): AppResult<Unit>

    /** 现在能把目的地发到哪辆车；没有车、或车主没授权控车时为 null */
    fun destinationTarget(): CarBrief?

    /** 把目的地发到当前车的导航，坐标为 GCJ-02 */
    suspend fun sendDestination(name: String, latitude: Double, longitude: Double): AppResult<Unit>
}
