package com.carai.app.core.result

import com.carai.app.core.i18n.CoreStrings
import kotlin.coroutines.cancellation.CancellationException

/**
 * 统一错误类型。Repository / UseCase 对外只暴露 AppResult，不向上抛异常。
 */
sealed class AppError(open val message: String, open val cause: Throwable? = null) {
    /** 网络不可达、超时、DNS 等传输层错误 */
    data class Network(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    /** HTTP 状态码非 2xx */
    data class Http(val status: Int, val body: String) : AppError("HTTP $status")

    /** 服务端返回成功但业务码失败（见 ApiEnvelope） */
    data class Business(val code: Int, override val message: String) : AppError(message)

    /** 未登录 / 登录失效 */
    data class Unauthorized(override val message: String = CoreStrings.current.sessionExpired) : AppError(message)

    /** 响应解析失败 */
    data class Parse(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    /** 参数校验失败（本地） */
    data class Validation(override val message: String) : AppError(message)

    /** 系统权限未授予（定位、相机等）；permanent = 用户选了"不再询问"，只能去系统设置打开 */
    data class PermissionDenied(val permission: String, val permanent: Boolean = false) :
        AppError("permission denied: $permission")

    /** 原生能力调用失败（定位超时、设备不支持、加解密失败等），code 由各能力定义 */
    data class Platform(val code: String, override val message: String) : AppError(message)

    /** 操作被取消（如用户关闭选择器）。注意：协程取消仍然抛 CancellationException，不会变成它 */
    data class Cancelled(override val message: String = CoreStrings.current.cancelled) : AppError(message)

    data class Unknown(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    /** 给用户看的文案 */
    open val userMessage: String
        get() = when (this) {
            is Network -> CoreStrings.current.networkError
            is Http -> if (status >= 500) CoreStrings.current.serverError(status) else CoreStrings.current.requestFailed(status)
            is Business -> message
            is Unauthorized -> message
            is Parse -> CoreStrings.current.dataError
            is Validation -> message
            is PermissionDenied -> if (permanent) CoreStrings.current.permissionClosed else CoreStrings.current.permissionRequired
            is Platform -> message
            is Cancelled -> message
            is Unknown -> CoreStrings.current.unknownError
        }
}

sealed interface AppResult<out T> {
    data class Success<out T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    val isSuccess: Boolean get() = this is Success

    companion object {
        fun <T> success(value: T): AppResult<T> = Success(value)
        fun failure(error: AppError): AppResult<Nothing> = Failure(error)
    }
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.value
fun <T> AppResult<T>.errorOrNull(): AppError? = (this as? AppResult.Failure)?.error
inline fun <T> AppResult<T>.getOrElse(onFailure: (AppError) -> T): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> onFailure(error)
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(value))
    is AppResult.Failure -> this
}

inline fun <T, R> AppResult<T>.flatMap(transform: (T) -> AppResult<R>): AppResult<R> = when (this) {
    is AppResult.Success -> transform(value)
    is AppResult.Failure -> this
}

inline fun <T> AppResult<T>.onSuccess(block: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) block(value)
    return this
}

inline fun <T> AppResult<T>.onFailure(block: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) block(error)
    return this
}

/**
 * 把可能抛异常的代码包成 AppResult。CancellationException 会继续抛出（协程取消必须向上传递）。
 */
inline fun <T> appCatching(block: () -> T): AppResult<T> =
    try {
        AppResult.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        AppResult.Failure(AppError.Unknown(e.message ?: e::class.simpleName.orEmpty(), e))
    }
