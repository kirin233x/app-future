package com.carai.app.domain.verify

import com.carai.app.core.biometric.BiometricAuth
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock

/** 用户本人刚刚同意了某一个操作。只能由 [Approver] 发出，换一个操作对象或过了 1 分钟就无效 */
class Approval internal constructor(private val target: Any, private val expiresAtMillis: Long) {
    fun covers(target: Any, nowMillis: Long): Boolean = this.target == target && nowMillis <= expiresAtMillis
}

/**
 * 高风险操作（解锁、开窗、执行含这些步骤的场景、安装车辆系统、把车授权给别人）在手机上验证本人，得到执行时要出示的 [Approval]。
 * 要不要验证、凭据对不对，由执行操作的 domain 代码检查，页面和助手都绕不过去。
 * ```
 * val order = graph.vehicles.order(command)                 // 先固定：哪次登录、哪辆车、什么指令
 * val approval = graph.approver.approve(order, "验证身份以解锁")   // 界面先让用户确认过
 * graph.vehicles.control(order, approval)                   // 期间换了车、换了账号都会被拒绝
 * ```
 * 只证明「手机这边是本人」。需要服务端也确认的操作用 [SensitiveVerifier]。
 */
class Approver(private val biometric: BiometricAuth, private val clock: AppClock) {
    /** [target] 按 `==` 比较，用 data class。没有录入指纹或面容时直接同意，此时界面上的确认就是唯一一次确认 */
    suspend fun approve(target: Any, reason: String): AppResult<Approval> =
        biometric.authenticateIfEnrolled(reason).map { Approval(target, clock.nowMillis() + VALID_MS) }

    private companion object {
        const val VALID_MS = 60_000L
    }
}
