package com.carai.app.core.net

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

/**
 * 常见的业务包装格式 { "code": 0, "message": "ok", "data": {...} }。
 * 服务端格式不同就改这里（字段名用 @SerialName），然后：
 * ```
 * http.get<ApiEnvelope<User>>("/user").unwrap()   // AppResult<User>
 * ```
 */
@Serializable
data class ApiEnvelope<T>(
    val code: Int = 0,
    val message: String = "",
    val data: T? = null,
)

/** 业务码 != successCode → AppError.Business；data 为空 → AppError.Parse */
fun <T> AppResult<ApiEnvelope<T>>.unwrap(successCode: Int = 0): AppResult<T> = when (this) {
    is AppResult.Failure -> this
    is AppResult.Success -> {
        val env = value
        when {
            env.code != successCode -> AppResult.Failure(AppError.Business(env.code, env.message.ifBlank { "业务错误 ${env.code}" }))
            env.data == null -> AppResult.Failure(AppError.Parse("响应缺少 data 字段"))
            else -> AppResult.Success(env.data)
        }
    }
}
