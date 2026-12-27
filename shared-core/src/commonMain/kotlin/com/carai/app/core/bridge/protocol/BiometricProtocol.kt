// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRBiometricModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object BiometricProtocol {
    const val MODULE = "KRBiometricModule"
    const val VERSION = 1

    suspend fun availability(channel: NativeChannel): Availability {
        val r = channel.await(MODULE, "availability", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return Availability(r)
    }

    class Availability(r: NativeResult) {
        val available: Boolean = r.boolField("available")
        val type: String = r.stringField("type")
        val reason: String = r.stringField("reason", "")  // 用不了的原因
    }

    suspend fun authenticate(channel: NativeChannel, reason: String): Unit {
        val r = channel.await(MODULE, "authenticate", nativeArgs("reason" to reason))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object AuthenticateErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val FAILED = "failed"  // 验证没通过
        const val LOCKED = "locked"  // 错误次数过多被系统锁定
        const val NOT_AVAILABLE = "not_available"  // 没有硬件或没有录入
        const val ERROR = "error"  // 其他错误
    }
}
