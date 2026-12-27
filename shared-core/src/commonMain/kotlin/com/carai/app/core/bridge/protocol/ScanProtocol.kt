// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRScanModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await

internal object ScanProtocol {
    const val MODULE = "KRScanModule"
    const val VERSION = 1

    suspend fun scan(channel: NativeChannel): Scan {
        val r = channel.await(MODULE, "scan", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return Scan(r)
    }

    class Scan(r: NativeResult) {
        val text: String = r.stringField("text")
    }

    object ScanErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val UNAVAILABLE = "unavailable"  // 相机不可用或页面未就绪
        const val ERROR = "error"  // 其他错误
    }
}
