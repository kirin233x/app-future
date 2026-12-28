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
 *
 * 数据分两类，规则见 docs/modules/storage.md「属于账号还是属于手机」：
 * - 账号的：一定清，哪怕等结果时已经换了别人登录；
 * - 手机的（搜索历史、上次登录的手机号）：没有别人在用这台手机时才清。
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
        val uid = sessions.current?.user?.id ?: return AppResult.Failure(AppError.Unauthorized())
        return repo.deleteAccount(ticket).onSuccess {
            // 先退出：各处换成未登录的状态后，才不会把内存里的旧数据又写回去
            val nobodyElse = sessions.logoutAccount(uid)
            clearAccount(uid)
            if (nobodyElse) clearDevice()
        }
    }

    private fun clearAccount(uid: String) {
        core.accounts.clear(uid)
        verifier.forget(uid)
        // 队列是所有账号共用的，每一条记着是谁的
        core.offline.tasks.value.filter { it.userId == uid }.forEach { core.offline.remove(it.id) }
        uploads.tasks.value.filter { it.userId == uid }.map { it.group }.distinct().forEach(uploads::finish)
    }

    private fun clearDevice() {
        core.kv(KvIds.RECENT).keys().filter { it.startsWith(RECENT) }.forEach { core.recent(it.removePrefix(RECENT)).clear() }
        settings.lastPhone = null
    }

    private companion object {
        const val RECENT = "recent."
    }
}
