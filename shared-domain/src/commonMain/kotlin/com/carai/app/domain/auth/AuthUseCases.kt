package com.carai.app.domain.auth

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Validators
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager

/** UseCase：一个用户意图 = 一个类，组合 Repository + 校验 + 全局状态更新。UI 只依赖 UseCase。 */
class SendSmsCodeUseCase(private val repo: AuthRepository) {
    suspend operator fun invoke(phone: String): AppResult<Unit> {
        if (!Validators.isMobile(phone)) return AppResult.Failure(AppError.Validation("请输入正确的手机号"))
        return repo.sendSmsCode(phone)
    }
}

class LoginUseCase(
    private val repo: AuthRepository,
    private val sessions: SessionManager,
) {
    suspend operator fun invoke(phone: String, code: String): AppResult<Session> {
        if (!Validators.isMobile(phone)) return AppResult.Failure(AppError.Validation("请输入正确的手机号"))
        if (!Validators.isSmsCode(code)) return AppResult.Failure(AppError.Validation("请输入 6 位验证码"))
        return repo.login(phone, code).onSuccess { sessions.login(it) }
    }
}

class LogoutUseCase(private val sessions: SessionManager) {
    operator fun invoke() = sessions.logout()
}
