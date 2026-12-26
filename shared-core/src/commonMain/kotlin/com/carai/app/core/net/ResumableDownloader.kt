package com.carai.app.core.net

import com.carai.app.core.crypto.Digest
import com.carai.app.core.log.Log
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.FileSystem
import kotlinx.coroutines.delay

/**
 * 断点续传。先写 `目标文件.part`，下完再改名，目标路径上不会出现半个文件；取消、断网、杀进程后再次调用都从断开处继续。
 *
 * 内容有没有变由服务端判断：把上次的 `ETag` / `Last-Modified` 放进 `If-Range`，变了服务端会返回完整内容。
 * 服务端两个都不给，就没法确认是同一个文件，只能从头下。
 */
class ResumableDownloader(private val files: FileSystem) {
    private val active = mutableSetOf<String>()

    /** 发一次请求：请求头、写到哪、从第几个字节开始接着写、收到响应头时的回调 */
    internal fun interface Fetch {
        suspend fun run(headers: Map<String, String>, part: String, offset: Long, onHeaders: (Map<String, String>) -> Unit): AppResult<HttpResponse>
    }

    internal suspend fun download(url: String, savePath: String, fetch: Fetch): AppResult<String> {
        if (!active.add(savePath)) return AppResult.Failure(AppError.Platform("busy", "这个文件正在下载"))
        try {
            return Task(url, savePath, fetch).run()
        } finally {
            active -= savePath
        }
    }

    private inner class Task(private val url: String, private val savePath: String, private val fetch: Fetch) {
        private val part = "$savePath.part"
        private val meta = "$savePath.part.meta"

        suspend fun run(): AppResult<String> {
            var farthest = 0L
            var failures = 0
            while (true) {
                val validator = savedValidator()
                if (validator == null) files.delete(part)
                val offset = files.size(part).coerceAtLeast(0)
                val range = if (validator == null || offset == 0L) emptyMap() else mapOf("Range" to "bytes=$offset-", "If-Range" to validator)
                val result = fetch.run(range, part, if (range.isEmpty()) 0 else offset, ::saveValidator)
                val error = when (result) {
                    is AppResult.Success -> check(result.value) ?: return finish()
                    is AppResult.Failure -> result.error
                }
                if (isRangeRejected(error)) discard()
                val size = files.size(part)
                // 有进展就一直续；超时、断线后没有多下到内容，连续几次才放弃
                if (size > farthest) { farthest = size; failures = 0 } else failures++
                if (!isRetryable(error) || failures >= MAX_FAILURES) return AppResult.Failure(error)
                Log.i("Http", "下载中断，已有 $size 字节，继续")
                delay(Backoff.delayMs(failures, RETRY_DELAY_MS))
            }
        }

        /** 大小对不上返回错误 */
        private fun check(response: HttpResponse): AppError? {
            val total = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: response.header("Content-Length")?.toLongOrNull()
            val size = files.size(part)
            return if (total == null || size == total) null else AppError.Network("下载不完整：$size / $total")
        }

        private fun finish(): AppResult<String> {
            if (!files.move(part, savePath)) return AppResult.Failure(AppError.Platform("io", "无法写入 $savePath"))
            files.delete(meta)
            return AppResult.Success(savePath)
        }

        private fun discard() {
            files.delete(part)
            files.delete(meta)
        }

        /** 弱 ETag（W/ 开头）不能用于续传 */
        private fun saveValidator(headers: Map<String, String>) {
            fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            val etag = header("ETag")?.takeIf { it.startsWith('"') }
            val validator = etag ?: header("Last-Modified")
            if (validator == null) files.delete(meta) else files.writeText(meta, key(isEtag = etag != null) + "\n" + validator)
        }

        private fun savedValidator(): String? {
            val (key, validator) = files.readText(meta)?.split('\n', limit = 2)?.takeIf { it.size == 2 } ?: return null
            return validator.takeIf { key == key(isEtag = it.startsWith('"')) }
        }

        /** ETag 能区分内容，下载地址里的签名参数变了也能续；只有修改时间时，地址必须完全一样 */
        private fun key(isEtag: Boolean) = Digest.sha256Hex(if (isEtag) url.substringBefore('?') else url)
    }

    private fun isRangeRejected(e: AppError) = e is AppError.Http && e.status == 416

    private fun isRetryable(e: AppError) = when (e) {
        is AppError.Network -> (e.cause as? NetworkException)?.retryable ?: true
        is AppError.Http -> e.status >= 500 || e.status == 416
        else -> false
    }

    private companion object {
        const val MAX_FAILURES = 3
        const val RETRY_DELAY_MS = 1_000L
    }
}
