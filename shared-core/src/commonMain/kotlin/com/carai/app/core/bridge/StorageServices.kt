package com.carai.app.core.bridge

import com.carai.app.core.result.AppResult
import com.carai.app.core.bridge.protocol.StorageProtocol
import com.carai.app.core.storage.NativeStorageUsage
import com.carai.app.core.storage.StorageService

/** 存储统计与清理（KRStorageModule，异步单次）。协议见 docs/modules/bridge.md */
class NativeStorageService(private val channel: NativeChannel) : StorageService {
    override suspend fun usage(dirs: List<String>): AppResult<NativeStorageUsage> = nativeResult(30_000) {
        StorageProtocol.usage(channel, dirs).run {
            NativeStorageUsage(image, web, this.dirs.map { it.primitiveContent()?.toDoubleOrNull()?.toLong() ?: 0L }, app, free, total)
        }
    }

    override suspend fun clean(dirs: List<String>, olderThanMs: Long, image: Boolean, web: Boolean): AppResult<Unit> =
        nativeResult(30_000) { StorageProtocol.clean(channel, dirs, olderThanMs, image, web) }
}
