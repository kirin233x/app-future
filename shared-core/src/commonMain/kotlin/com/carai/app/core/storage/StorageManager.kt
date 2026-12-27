package com.carai.app.core.storage

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.i18n.i18n
import com.carai.app.core.log.FileLogSink
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull

/** 占用空间的内容分类 */
enum class StorageKind(val clearable: Boolean) {
    /** 图片库的磁盘缓存（Android Glide、iOS SDWebImage、鸿蒙系统图片缓存） */
    IMAGE(clearable = true),
    /** 网页缓存，不含网页自己的登录状态 */
    WEB(clearable = true),
    /** 接口和业务数据缓存（`core.cache`） */
    DATA(clearable = true),
    /** 选图、下载、海报等临时文件，见 [CacheDirs] */
    TEMP(clearable = true),
    /** 日志文件（`core.fileLog`） */
    LOG(clearable = true),
    /** 其余：账号、设置、数据库等，不能清理 */
    OTHER(clearable = false),
}

/** `cacheDir` 下放临时文件的目录。新功能的临时文件也放这里登记的目录，才能被统计和自动清理 */
object CacheDirs {
    /** 选好的图片（已压缩）、视频和封面（原生 KRMediaModule） */
    const val PICKED = "picked"
    /** 拍照、录像的原文件（原生 KRMediaModule） */
    const val CAMERA = "camera"
    const val DOWNLOAD = "download"
    /** 录音 */
    const val AUDIO = "audio"
    /** 分享海报和海报里的图片 */
    const val SHARE = "share"

    val all = listOf(PICKED, CAMERA, DOWNLOAD, AUDIO, SHARE)
}

/** 占用情况，单位字节。[freeBytes] / [totalBytes] 是手机的剩余和总空间，取不到时为 0 */
data class StorageUsage(val sizes: Map<StorageKind, Long>, val freeBytes: Long, val totalBytes: Long) {
    val appBytes: Long get() = sizes.values.sum()
    fun of(kinds: Set<StorageKind>): Long = kinds.sumOf { sizes[it] ?: 0L }
}

/** 原生统计的结果：[dirs] 和传入的目录一一对应；[app] 是 App 占用的全部数据（不含安装包） */
data class NativeStorageUsage(val image: Long, val web: Long, val dirs: List<Long>, val app: Long, val free: Long, val total: Long)

/** SPI：原生 KRStorageModule。目录可能有上千个文件，统计和删除都在后台线程做 */
interface StorageService {
    suspend fun usage(dirs: List<String>): AppResult<NativeStorageUsage>

    /** 清空 [dirs] 里的文件（保留目录本身）；[olderThanMs] 大于 0 时只删这么久没改过的 */
    suspend fun clean(dirs: List<String>, olderThanMs: Long = 0, image: Boolean = false, web: Boolean = false): AppResult<Unit>
}

/** 存储空间：按分类统计占用、清理缓存。页面用 `graph.core.storage` */
class StorageManager(private val service: StorageService, private val files: FileSystem, private val cache: CacheStore, private val fileLog: FileLogSink, private val onImagesCleared: () -> Unit = {}) {
    private val tempDirs: List<String> get() = CacheDirs.all.map { Paths.join(files.cacheDir, it) }

    suspend fun usage(): AppResult<StorageUsage> {
        val r = when (val r = service.usage(tempDirs + fileLog.dir)) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> return r
        }
        if (r.dirs.size != tempDirs.size + 1) return AppResult.Failure(AppError.Platform("invalid", i18n("core_storage_failed")))
        val known = mapOf(
            StorageKind.IMAGE to r.image, StorageKind.WEB to r.web, StorageKind.DATA to cache.stats().chars.toLong(),
            StorageKind.TEMP to r.dirs.dropLast(1).sum(), StorageKind.LOG to r.dirs.last(),
        )
        return AppResult.Success(StorageUsage(known + (StorageKind.OTHER to (r.app - known.values.sum()).coerceAtLeast(0)), r.free, r.total))
    }

    suspend fun clear(kinds: Set<StorageKind>): AppResult<Unit> {
        if (StorageKind.DATA in kinds) cache.clear()
        if (StorageKind.LOG in kinds) fileLog.clear()
        val dirs = if (StorageKind.TEMP in kinds) tempDirs else emptyList()
        val image = StorageKind.IMAGE in kinds
        val web = StorageKind.WEB in kinds
        return if (dirs.isEmpty() && !image && !web) AppResult.Success(Unit) else service.clean(dirs, image = image, web = web).also { if (image) onImagesCleared() }
    }

    /** 删掉 3 天前的临时文件。启动后空闲时自动执行，用户不用管 */
    suspend fun cleanOldTempFiles(): AppResult<Unit> = service.clean(tempDirs, olderThanMs = TEMP_KEEP_MS)

    /** 存文件失败时调用：手机快满了就换成能看懂的原因。平时不查，统计空间要遍历目录 */
    suspend fun explain(error: AppError): AppError {
        if (error is AppError.Cancelled) return error
        val free = service.usage(emptyList()).getOrNull()?.freeBytes() ?: return error
        return if (free < LOW_SPACE) AppError.Platform(NO_SPACE, i18n("core_no_space")) else error
    }

    /** 取不到时返回 null */
    private fun NativeStorageUsage.freeBytes() = free.takeIf { total > 0 }

    companion object {
        const val NO_SPACE = "no_space"
        private const val TEMP_KEEP_MS = 3 * 86_400_000L
        private const val LOW_SPACE = 50L shl 20
    }
}

/** 单测 / 预览 */
class FakeStorageService(var usage: NativeStorageUsage? = null) : StorageService {
    /** 每次清理的参数：目录、天数限制、图片、网页 */
    val cleaned = mutableListOf<CleanCall>()

    data class CleanCall(val dirs: List<String>, val olderThanMs: Long, val image: Boolean, val web: Boolean)

    override suspend fun usage(dirs: List<String>): AppResult<NativeStorageUsage> =
        AppResult.Success(usage ?: NativeStorageUsage(86L shl 20, 12L shl 20, dirs.map { 3L shl 20 }, 160L shl 20, 48L shl 30, 256L shl 30))

    override suspend fun clean(dirs: List<String>, olderThanMs: Long, image: Boolean, web: Boolean): AppResult<Unit> {
        cleaned += CleanCall(dirs, olderThanMs, image, web)
        return AppResult.Success(Unit)
    }
}
