package com.carai.app.core

import com.carai.app.core.json.AppJson
import com.carai.app.core.kv.InMemoryKeyValueStoreFactory
import com.carai.app.core.kv.KeyValueStore
import com.carai.app.core.kv.KeyValueStoreFactory
import com.carai.app.core.kv.KvIds
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.Log
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import kotlinx.serialization.json.Json

/**
 * 基建层的依赖容器（手写 DI，不引入框架：三端 + 鸿蒙都能用、零反射）。
 * 由 shared-domain 的 AppGraph 持有；业务代码通过构造函数注入拿到需要的对象，不要到处访问全局单例。
 */
class CoreGraph(private val platform: PlatformServices) {
    val json: Json = AppJson
    val clock: AppClock get() = platform.clock
    val device: DeviceInfo get() = platform.deviceInfo
    val httpEngine: HttpEngine get() = platform.httpEngine

    private val kvCache = HashMap<String, KeyValueStore>()

    init {
        Log.sinks = listOfNotNull(platform.logSink ?: ConsoleLogSink)
    }

    /** 打开（并缓存）KV 存储实例 */
    fun kv(id: String = KvIds.DEFAULT): KeyValueStore = kvCache.getOrPut(id) { platform.kvFactory.open(id) }

    /** 创建 HTTP 客户端；拦截器顺序即执行顺序（外层在前） */
    fun httpClient(config: HttpConfig, interceptors: List<Interceptor> = emptyList()): HttpClient =
        HttpClient(httpEngine, config, interceptors, json)

    companion object {
        /** 单测 / 预览用：内存 KV + Mock 网络 */
        fun forTest(
            httpEngine: HttpEngine = MockHttpEngine(),
            kvFactory: KeyValueStoreFactory = InMemoryKeyValueStoreFactory(),
            clock: AppClock = SystemClock,
            deviceInfo: DeviceInfo = DeviceInfo(),
            logSink: LogSink? = ConsoleLogSink,
        ): CoreGraph = CoreGraph(object : PlatformServices {
            override val httpEngine = httpEngine
            override val kvFactory = kvFactory
            override val logSink = logSink
            override val deviceInfo = deviceInfo
            override val clock = clock
        })
    }
}
