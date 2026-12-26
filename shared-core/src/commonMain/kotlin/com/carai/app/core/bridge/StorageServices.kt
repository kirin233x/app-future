package com.carai.app.core.bridge

import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.NativeStorageUsage
import com.carai.app.core.storage.StorageService
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray

/** 存储统计与清理（KRStorageModule，异步单次）。协议见 docs/modules/bridge.md */
class NativeStorageService(private val channel: NativeChannel) : StorageService {
    override suspend fun usage(dirs: List<String>): AppResult<NativeStorageUsage> = when (val r = call("usage", "dirs" to dirs)) {
        is AppResult.Failure -> r
        is AppResult.Success -> r.value.run {
            val sizes = (get("dirs") as? JsonArray)?.map { it.primitiveContent()?.toDoubleOrNull()?.toLong() ?: 0L }.orEmpty()
            AppResult.Success(NativeStorageUsage(long("image"), long("web"), sizes, long("app"), long("free"), long("total")))
        }
    }

    override suspend fun clean(dirs: List<String>, olderThanMs: Long, image: Boolean, web: Boolean): AppResult<Unit> =
        when (val r = call("clean", "dirs" to dirs, "olderThanMs" to olderThanMs, "image" to image, "web" to web)) {
            is AppResult.Failure -> r
            is AppResult.Success -> AppResult.Success(Unit)
        }

    private suspend fun call(method: String, vararg args: Pair<String, Any?>): AppResult<NativeResult> {
        val r = withTimeoutOrNull(TIMEOUT_MS) { channel.await(M.STORAGE, method, nativeArgs(*args)) }
            ?: return AppResult.Failure(AppError.Platform("timeout", i18n("core_storage_failed")))
        return if (r.ok) AppResult.Success(r) else AppResult.Failure(AppError.Platform(r.code, r.message))
    }

    private companion object { const val TIMEOUT_MS = 30_000L }
}
