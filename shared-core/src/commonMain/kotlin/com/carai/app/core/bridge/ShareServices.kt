package com.carai.app.core.bridge

import com.carai.app.core.bridge.NativeModuleNames as M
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
        val ids = channel.request(M.SHARE, "channels", 3_000).getOrNull()?.get("channels")?.contentList().orEmpty()
        return ids.mapNotNull { ShareChannel.of(it) }.toSet() + ShareChannel.SYSTEM
    }

    /** 用户可能在对方 App 里停留很久，不设超时 */
    override suspend fun share(channel: ShareChannel, content: ShareContent): AppResult<Unit> {
        val fields = when (content) {
            is ShareContent.Link -> arrayOf("type" to "link", "url" to content.url, "title" to content.title, "description" to content.description, "image" to content.imageUrl)
            is ShareContent.Image -> arrayOf("type" to "image", "image" to content.path, "title" to content.text)
        }
        val r = this.channel.await(M.SHARE, "share", nativeArgs("channel" to channel.id, *fields))
        return when {
            r.ok -> AppResult.Success(Unit)
            r.code == "cancelled" -> AppResult.Failure(AppError.Cancelled())
            r.code == ShareManager.UNSUPPORTED -> ShareManager.unsupported()
            else -> AppResult.Failure(AppError.Platform(r.code, r.message))
        }
    }
}
