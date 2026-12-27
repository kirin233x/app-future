package com.carai.app.core.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 并发去重：同一个 key 正在执行时，后来者等它的结果，不重复执行。只合并「同时进行」的调用，不缓存结果。
 * 第一个调用者被取消（页面关闭）时，由等待者中的一个接手重新执行，不会连带失败。
 *
 * 数据刚变过时，等一个变化之前就开始的执行会拿到旧结果：先 [forget]，之后的调用者不再等旧的。
 */
class SingleFlight<T> {
    private val mutex = Mutex()
    private val running = HashMap<String, CompletableDeferred<Result<T>?>>()

    suspend fun run(key: String, block: suspend () -> T): T {
        while (true) {
            var leader = false
            val slot = mutex.withLock {
                running[key]?.takeIf { !it.isCompleted }
                    ?: CompletableDeferred<Result<T>?>().also { leader = true; running[key] = it }
            }
            if (!leader) {
                // null = 领头的被取消了，重新竞争
                val shared = slot.await() ?: continue
                return shared.getOrThrow()
            }
            return lead(key, slot, block)
        }
    }

    /** 正在执行的照常返回给已经在等的人，新来的重新执行。[key] 为 null 时是全部 */
    suspend fun forget(key: String? = null) = mutex.withLock { if (key == null) running.clear() else running.remove(key); Unit }

    private suspend fun lead(key: String, slot: CompletableDeferred<Result<T>?>, block: suspend () -> T): T {
        var result: Result<T>? = null
        try {
            return block().also { result = Result.success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            result = Result.failure(e)
            throw e
        } finally {
            // 协程可能已取消，不能挂起等锁：先通知等待者；没抢到锁也没关系，已完成的槽位会被下一次调用替换
            slot.complete(result)
            if (mutex.tryLock()) {
                try { if (running[key] === slot) running.remove(key) } finally { mutex.unlock() }
            }
        }
    }
}

/**
 * 相同的 GET 同时发出时只请求一次（多个组件同时要用户信息、同一列表重复刷新）。放在加请求头的拦截器之后，不同用户 / 语言不会混用。
 * 写操作结束后发出的 GET 不会和之前的合并；别处改了数据（推送、车端执行完指令）时，请求带上 [FRESH]。
 */
class DedupeInterceptor : Interceptor {
    private val flights = SingleFlight<HttpResponse>()

    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val fresh = HEADER in chain.request.headers
        val r = if (fresh) chain.request.newBuilder().removeHeader(HEADER).build() else chain.request
        if (r.method != HttpMethod.GET) return try { chain.proceed(r) } finally { withContext(NonCancellable) { flights.forget() } }
        if (r.downloadTo != null || r.onProgress != null || r.sink != null) return chain.proceed(r)
        val key = "${r.url}\n${r.headers}"
        if (fresh) flights.forget(key)
        return flights.run(key) { chain.proceed(r) }
    }

    companion object {
        private const val HEADER = "X-Fresh"
        /** GET 请求带上它：不等已经在路上的相同请求。只在 App 内部使用，不会发给服务端 */
        val FRESH: Map<String, String> = mapOf(HEADER to "true")
    }
}
