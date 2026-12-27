// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRLocationModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object LocationProtocol {
    const val MODULE = "KRLocationModule"
    const val VERSION = 1

    suspend fun current(channel: NativeChannel, accuracy: String, timeoutMs: Long, maxCacheAgeMs: Long): Current {
        val r = channel.await(MODULE, "current", nativeArgs("accuracy" to accuracy, "timeoutMs" to timeoutMs, "maxCacheAgeMs" to maxCacheAgeMs))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Current(r)
    }

    class Current(r: NativeResult) {
        val latitude: Double = r.doubleField("latitude")  // 度
        val longitude: Double = r.doubleField("longitude")  // 度
        val accuracy: Double = r.doubleField("accuracy", -1.0)  // 米，未知 -1
        val altitude: Double = r.doubleField("altitude", 0.0)  // 米
        val speed: Double = r.doubleField("speed", 0.0)  // 米/秒
        val time: Long = r.longField("time", 0L)  // 定位时刻，毫秒时间戳
    }

    object CurrentErrors {
        const val TIMEOUT = "timeout"  // 超时且没有可用的缓存位置
        const val UNAVAILABLE = "unavailable"  // 系统定位服务出错
        const val DISABLED = "disabled"  // 系统定位开关关着
        const val DENIED = "denied"  // 没有权限
    }
}
