package com.carai.app.domain.promotion

import com.carai.app.core.crypto.Digest
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.Paths
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** 要展示的开屏内容，图片已经在手机上 */
data class SplashContent(val promotion: Promotion, val imagePath: String)

/**
 * 开屏广告和首页弹窗：这次启动拉取，决定展示什么、控制次数。
 * - 开屏：用**上次**启动时下载好的，不等网络，所以不拖慢打开速度。
 * - 弹窗：用这次刚拉到的，下线的活动不会再弹。
 *
 * 用户同意隐私协议之前不拉取，也就不会展示。
 */
class PromotionCenter(
    private val repository: PromotionRepository,
    private val kv: KeyValueStore,
    private val files: FileSystem,
    private val clock: AppClock,
    private val download: suspend (url: String, path: String) -> AppResult<String>,
) {
    @Serializable
    private data class Shown(val times: Int = 0, val lastMs: Long = 0)

    private var splashTaken = false
    private val _popup = MutableStateFlow<Promotion?>(null)

    /** 现在该弹的首页弹窗；弹出时调 [onPopupShown]，关掉后调 [onPopupClosed] */
    val popup: StateFlow<Promotion?> = _popup.asStateFlow()

    private val imageDir get() = Paths.join(files.cacheDir, DIR)

    /** 这次启动要展示的开屏内容，没有返回 null。每次启动只给一次，取走就算展示过 */
    fun takeSplash(): SplashContent? {
        if (splashTaken) return null
        splashTaken = true
        val saved = kv.getObject<List<Promotion>>(KEY_SPLASH) ?: return null
        val chosen = saved.filter { files.exists(imagePath(it)) }.firstOrNull(::canShow) ?: return null
        markShown(chosen)
        return SplashContent(chosen, imagePath(chosen))
    }

    fun onPopupShown(promotion: Promotion) = markShown(promotion)
    fun onPopupClosed() { _popup.value = null }

    /** 拉取最新配置。失败时保留上次的 */
    suspend fun refresh() {
        val latest = repository.list().getOrNull() ?: return
        kv.putObject(KEY_SPLASH, latest.splash)
        val ids = (latest.splash + latest.popups).map { it.id }
        kv.putObject(KEY_SHOWN, shown().filterKeys { it in ids })
        _popup.value = latest.popups.firstOrNull(::canShow)
    }

    /** 下载开屏图片给下次启动用，删掉已下线的。单独一步，放在空闲时做 */
    suspend fun prepareSplashImages() {
        val wanted = kv.getObject<List<Promotion>>(KEY_SPLASH).orEmpty().filter { it.endMs == 0L || clock.nowMillis() < it.endMs }
        val names = wanted.map { Paths.fileName(imagePath(it)) }
        files.list(imageDir).filter { it !in names }.forEach { files.delete(Paths.join(imageDir, it)) }
        for (p in wanted) {
            val path = imagePath(p)
            if (files.exists(path)) continue
            // 先下到临时名字，检查过再改名：下次启动不会用到半张图或坏的图
            val part = "$path.part"
            val ok = download(p.imageUrl, part) is AppResult.Success && files.size(part).let { it > 0 && (p.imageBytes == 0L || it == p.imageBytes) }
            if (!ok || !files.move(part, path)) files.delete(part)
        }
    }

    /** 在有效期内，也没有超过次数。排队等了一阵的弹窗，轮到时再问一次 */
    fun canShow(p: Promotion): Boolean {
        val now = clock.nowMillis()
        val s = shown()[p.id] ?: Shown()
        return p.isActive(now) && (p.maxTimes == 0 || s.times < p.maxTimes) && now - s.lastMs >= p.intervalHours * 3_600_000L
    }

    private fun markShown(p: Promotion) {
        val all = shown()
        kv.putObject(KEY_SHOWN, all + (p.id to Shown((all[p.id]?.times ?: 0) + 1, clock.nowMillis())))
    }

    private fun shown(): Map<String, Shown> = kv.getObject<Map<String, Shown>>(KEY_SHOWN).orEmpty()

    private fun imagePath(p: Promotion) = Paths.join(imageDir, Digest.md5Hex(p.imageUrl))

    private companion object {
        /** 不放进 `CacheDirs.all`：那里的文件 3 天后会被清理，而活动可能持续几周 */
        const val DIR = "splash"
        const val KEY_SPLASH = "promotion.splash"
        const val KEY_SHOWN = "promotion.shown"
    }
}
