package com.carai.app.core.bridge

import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.bridge.protocol.NativeException
import com.carai.app.core.bridge.protocol.ShareProtocol
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.share.ShareChannel
import com.carai.app.core.share.ShareContent
import com.carai.app.core.share.ShareManager
import com.carai.app.core.share.ShareService

/** 分享（KRShareModule，异步单次）。协议见 docs/modules/bridge.md */
class NativeShareService(private val channel: NativeChannel) : ShareService {
    override suspend fun channels(): Set<ShareChannel> {
        val ids = nativeResult(3_000) { ShareProtocol.channels(channel).channels.contentList() }.getOrNull().orEmpty()
        return ids.mapNotNull { ShareChannel.of(it) }.toSet() + ShareChannel.SYSTEM
    }

    /** 用户可能在对方 App 里停留很久，不设超时 */
    override suspend fun share(channel: ShareChannel, content: ShareContent): AppResult<Unit> {
        val native = this.channel
        return try {
            when (content) {
                is ShareContent.Link -> ShareProtocol.share(native, channel.id, "link", content.imageUrl, content.title, content.description, content.url)
                is ShareContent.Image -> ShareProtocol.share(native, channel.id, "image", content.path, content.text)
            }
            AppResult.Success(Unit)
        } catch (e: NativeException) {
            when (e.code) {
                ShareProtocol.ShareErrors.CANCELLED -> AppResult.Failure(AppError.Cancelled())
                ShareProtocol.ShareErrors.UNSUPPORTED -> ShareManager.unsupported()
                else -> AppResult.Failure(AppError.Platform(e.code, e.message.orEmpty()))
            }
        }
    }
}
