package com.carai.app.domain.vehicle

import kotlin.math.abs
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource

/**
 * 车况按来源分的几块，各自上报、各有各的时间：车休眠时电量还会更新，车门可能几小时没有报过。
 * @param id 接口 `reported` 里的名字
 */
enum class StatusPart(val id: String) {
    /** 电量、续航、充电 */
    ENERGY("energy"),
    /** 车锁、车窗、后备箱 */
    DOORS("doors"),
    /** 空调、车内温度 */
    CLIMATE("climate"),
    TIRES("tires"),
    MILEAGE("mileage"),
    LOCATION("location"),
    /** 是不是在行驶 */
    MOTION("motion"),
    /** 加热、除霜、哨兵、宠物 / 露营模式，见 [VehicleFeature] */
    FEATURES("features"),
}

enum class Freshness {
    /** 可以当作现在的情况 */
    LIVE,
    /** 只能说「上次上报时是这样」，要带上时间 */
    STALE,
    /** 车没有报过，字段里是默认值，不能拿来显示或判断 */
    UNKNOWN,
}

private const val LIVE_MS = 10 * 60_000L

/** 这一块是什么时候上报的，没有报过时为 null */
fun VehicleStatus.reportedAt(part: StatusPart): Long? = reported[part.id]?.takeIf { it > 0 }

/** 车停在哪。没有上报过、坐标不合法时为 null；是什么时候的位置看 `location.timeMillis` */
fun VehicleStatus.place(vehicleName: String): Place? =
    reportedAt(StatusPart.LOCATION)?.let { Place.fromApi(vehicleName, address, PlaceSource.VEHICLE, latitude, longitude, locationAccuracy, it) }

/** 读车况里任何一块之前先看它。缓存里的旧车况也是这样变成「过期」的 */
fun VehicleStatus.freshness(part: StatusPart, nowMillis: Long): Freshness {
    val at = reportedAt(part) ?: return Freshness.UNKNOWN
    // 比现在还晚很多说明车上时钟不准，同样不能当作实时
    return if (abs(nowMillis - at) <= LIVE_MS) Freshness.LIVE else Freshness.STALE
}
