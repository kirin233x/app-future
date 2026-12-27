// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRDeviceKeyModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object DeviceKeyProtocol {
    const val MODULE = "KRDeviceKeyModule"
    const val VERSION = 1

    /** 同名的会被替换 */
    suspend fun create(channel: NativeChannel, alias: String): Create {
        val r = channel.await(MODULE, "create", nativeArgs("alias" to alias))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Create(r)
    }

    class Create(r: NativeResult) {
        val publicKey: String = r.stringField("publicKey")  // X.509 SubjectPublicKeyInfo 的 Base64
    }

    object CreateErrors {
        const val NOT_AVAILABLE = "not_available"  // 没有录入指纹或面容
        const val ERROR = "error"  // 其他错误
    }

    /** 弹出验证后签名 */
    suspend fun sign(channel: NativeChannel, alias: String, data: String, reason: String): Sign {
        val r = channel.await(MODULE, "sign", nativeArgs("alias" to alias, "data" to data, "reason" to reason))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Sign(r)
    }

    class Sign(r: NativeResult) {
        val signature: String = r.stringField("signature")  // SHA256withECDSA，DER 的 Base64
    }

    object SignErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val FAILED = "failed"  // 验证没通过
        const val LOCKED = "locked"  // 错误次数过多被系统锁定
        const val NOT_AVAILABLE = "not_available"  // 没有硬件或没有录入
        const val ERROR = "error"  // 其他错误
        const val KEY_LOST = "key_lost"  // 密钥不存在或因指纹变化作废
    }

    fun remove(channel: NativeChannel, alias: String) =
        channel.post(MODULE, "remove", nativeArgs("alias" to alias))
}
