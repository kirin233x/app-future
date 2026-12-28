package com.carai.app.domain.auth

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.settings.SettingsRepository
import com.carai.app.domain.upload.UploadQueue
import com.carai.app.domain.verify.SensitiveVerifier
import com.carai.app.domain.verify.VerifyTicket

/**
 * 注销账号：服务端成功后退出登录，并清掉本机上属于这个账号的数据。失败时什么都不清。
 * [VerifyTicket] 用 `SensitiveAction.DELETE_ACCOUNT` 验证本人得到。
 */
class DeleteAccountUseCase(
    private val repo: AuthRepository,
    private val sessions: SessionManager,
    private val settings: SettingsRepository,
    private val uploads: UploadQueue,
    private val verifier: SensitiveVerifier,
    private val core: CoreGraph,
) {
    suspend operator fun invoke(ticket: VerifyTicket): AppResult<Unit> {
        val session = sessions.current ?: return AppResult.Failure(AppError.Unauthorized())
        return repo.deleteAccount(ticket).onSuccess {
            // 先退出：各处换成未登录的状态后，才不会把内存里的旧数据又写回去。等结果时已经换了账号的，不影响新账号
            if (sessions.loginId == session.loginId) sessions.logout()
            wipe(session.user.id)
        }
    }

    private fun wipe(uid: String) {
        core.offline.tasks.value.filter { it.userId == uid }.forEach { core.offline.remove(it.id) }
        uploads.tasks.value.filter { it.userId == uid }.map { it.group }.distinct().forEach(uploads::finish)
        verifier.forget(uid)
        listOf(KvIds.DEFAULT, KvIds.RECENT, KvIds.SETTINGS).map(core::kv).forEach { kv -> kv.keys().filter { belongsTo(it, uid) }.forEach(kv::remove) }
        // 搜索历史和登录手机号按设备存，不分账号，也一起清
        core.kv(KvIds.RECENT).keys().filter { it.startsWith(RECENT) }.forEach { core.recent(it.removePrefix(RECENT)).clear() }
        settings.lastPhone = null
    }

    internal companion object {
        private const val RECENT = "recent."

        /** 按账号存的键把用户 id 单独作为一段（`draft.u_1.post`、`car@u_1:v`）。要整段相同，u_1 不能删到 u_12 的 */
        fun belongsTo(key: String, uid: String): Boolean = uid in key.split('.', '@', ':')
    }
}
