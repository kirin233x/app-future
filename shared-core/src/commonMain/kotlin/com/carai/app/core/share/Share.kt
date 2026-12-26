package com.carai.app.core.share

import com.carai.app.core.i18n.i18n
import com.carai.app.core.media.MediaService
import com.carai.app.core.platform.SystemService
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/** 分享到哪里。顺序就是分享面板里的顺序 */
enum class ShareChannel(val id: String) {
    WECHAT("wechat"),
    WECHAT_TIMELINE("wechat_timeline"),
    WEIBO("weibo"),
    DOUYIN("douyin"),
    XIAOHONGSHU("xiaohongshu"),
    /** App 自己的私信。做了聊天功能后用 [ShareManager.imHandler] 接入 */
    IM("im"),
    COPY_LINK("copy_link"),
    SAVE_IMAGE("save_image"),
    /** 系统分享面板，三端都有，不用接 SDK */
    SYSTEM("system");

    companion object {
        fun of(id: String): ShareChannel? = entries.firstOrNull { it.id == id }
    }
}

sealed interface ShareContent {
    /** 一个网页。[imageUrl] 是缩略图，海报里也用它 */
    data class Link(val url: String, val title: String, val description: String = "", val imageUrl: String = "") : ShareContent

    /** 一张本地图片，如海报 */
    data class Image(val path: String, val text: String = "") : ShareContent
}

/** SPI：原生 KRShareModule。微信、微博等由宿主接 SDK 后登记，没登记的不在 [channels] 里 */
interface ShareService {
    /** 接了 SDK 并且手机上装了对应 App 的渠道，一定包含 [ShareChannel.SYSTEM] */
    suspend fun channels(): Set<ShareChannel>

    /** 没接 SDK 返回 `unsupported`；用户在对方 App 里取消返回 [AppError.Cancelled]（微信等不告诉结果，按成功算） */
    suspend fun share(channel: ShareChannel, content: ShareContent): AppResult<Unit>
}

/**
 * 分享。页面用 `overlay.share(ShareContent.Link(..))` 弹出分享面板，不直接调这里；
 * 只有固定分享到某个渠道的按钮才用 [share]。
 */
class ShareManager(private val service: ShareService, private val system: SystemService, private val media: MediaService) {
    /** 分享到 App 私信：接入聊天功能时赋值，没有赋值时面板不显示这个渠道 */
    var imHandler: (suspend (ShareContent) -> AppResult<Unit>)? = null

    /** 能分享 [content] 的渠道，按面板顺序 */
    suspend fun channels(content: ShareContent): List<ShareChannel> {
        val native = service.channels()
        return ShareChannel.entries.filter {
            when (it) {
                ShareChannel.IM -> imHandler != null
                ShareChannel.COPY_LINK -> content is ShareContent.Link
                ShareChannel.SAVE_IMAGE -> content is ShareContent.Image
                else -> it in native
            }
        }
    }

    suspend fun share(channel: ShareChannel, content: ShareContent): AppResult<Unit> = when (channel) {
        ShareChannel.IM -> imHandler?.invoke(content) ?: unsupported()
        ShareChannel.COPY_LINK -> if (content is ShareContent.Link) AppResult.Success(system.copyToClipboard(content.url)) else unsupported()
        ShareChannel.SAVE_IMAGE -> if (content is ShareContent.Image) media.saveToAlbum(content.path) else unsupported()
        else -> service.share(channel, content)
    }

    companion object {
        const val UNSUPPORTED = "unsupported"

        internal fun unsupported() = AppResult.Failure(AppError.Platform(UNSUPPORTED, i18n("core_share_unsupported")))
    }
}

/** 单测 / 预览：[connected] 里的渠道都能分享成功 */
class FakeShareService(var connected: Set<ShareChannel> = setOf(ShareChannel.SYSTEM)) : ShareService {
    val shared = mutableListOf<Pair<ShareChannel, ShareContent>>()
    override suspend fun channels(): Set<ShareChannel> = connected
    override suspend fun share(channel: ShareChannel, content: ShareContent): AppResult<Unit> {
        if (channel !in connected) return ShareManager.unsupported()
        shared += channel to content
        return AppResult.Success(Unit)
    }
}
