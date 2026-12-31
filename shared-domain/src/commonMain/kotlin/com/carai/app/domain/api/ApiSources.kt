package com.carai.app.domain.api

import com.carai.app.core.log.Logger
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.domain.AppConfig

/**
 * 每个业务的接口走真服务器还是 Mock，迁移期间一个一个换。业务清单在 [MockApi.install]。
 *
 * - `useMockApi = false`：全部走真服务器，下面的都不起作用。正式包必须是这样
 * - `useMockApi = true`：默认全部 Mock，[AppConfig.realApis] 里列出的走真服务器
 * - 调试包可以在调试面板里改，重启 App 生效；之后配置文件有变化时，以配置文件为准
 */
class ApiSources(private val kv: KeyValueStore, private val config: AppConfig, private val real: HttpEngine, createMock: () -> MockHttpEngine) {
    private val log = Logger("ApiSources")
    private val mock by lazy(createMock)
    private val configured = config.realApis.sorted().joinToString(",")

    val businesses: List<String> get() = if (config.useMockApi) mock.groups else emptyList()

    /** 配置里写了、但没有这个业务，多半是写错了 */
    val unknown: Set<String> get() = if (config.useMockApi) config.realApis - businesses.toSet() else emptySet()

    /** 这次启动走真服务器的业务，运行中不变 */
    val active: Set<String> by lazy { selected() }

    val engine: HttpEngine by lazy {
        if (unknown.isNotEmpty()) log.e("realApis 里没有这些业务：$unknown，可以写的是 $businesses")
        when {
            !config.useMockApi -> real
            active.isEmpty() -> mock
            else -> MixedApiEngine(mock, real, active).also { log.i("走真服务器的业务：$active") }
        }
    }

    fun isMock(business: String): Boolean {
        if (!config.useMockApi) return false
        require(business in businesses) { "unknown business: $business" }
        return business !in active
    }

    /** 下次启动走真服务器的业务 */
    fun selected(): Set<String> {
        val saved = if (config.debug) kv.getString(SELECTED).orEmpty().split('|') else emptyList()
        val ids = if (saved.size == 2 && saved[0] == configured) saved[1].split(',').toSet() else config.realApis
        return businesses.filterTo(linkedSetOf()) { it in ids }
    }

    fun select(business: String, real: Boolean) {
        if (!config.debug) return
        val next = if (real) selected() + business else selected() - business
        kv.putString(SELECTED, "$configured|${next.joinToString(",")}")
    }

    /**
     * 和上次启动比，来源变了就回调一次：缓存和登录态是另一个来源的，不能接着用。只在调试包里做。
     * [onChange] 的参数是登录是不是也变了
     */
    fun checkChanged(onChange: (loginChanged: Boolean) -> Unit) {
        if (!config.debug) return
        val now = if (config.useMockApi) active.joinToString(",") else ALL
        val last = kv.getString(LAST)
        if (last == now) return
        kv.putString(LAST, now)
        if (last != null) onChange(loginIsReal(last) != loginIsReal(now))
    }

    private fun loginIsReal(sources: String) = sources == ALL || MockApi.AUTH in sources.split(',')

    private companion object {
        const val SELECTED = "api_real_selected"
        const val LAST = "api_real_last"
        const val ALL = "*"
    }
}

/** 只有 [realIds] 里的业务会碰到真服务器；认不出属于哪个业务的请求也留在本地，不会误发 */
internal class MixedApiEngine(private val mock: MockHttpEngine, private val real: HttpEngine, private val realIds: Set<String>) : HttpEngine {
    private val log = Logger("ApiSources")

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val business = mock.groupOf(request)
        if (business == null) log.w("${request.method} ${request.url.substringBefore('?')} 没有登记 Mock，不知道属于哪个业务，没有发出去。改了接口路径要同时改 Mock")
        if (business == null || business !in realIds) return mock.execute(request)
        if (MockApi.AUTH in realIds) return real.execute(request)
        // 登录还是 Mock：令牌是假的，不发给真服务器；真服务器要求登录时也不能按 401 处理，否则会把假登录退掉
        val response = real.execute(request.newBuilder().removeHeader("Authorization").build())
        if (response.status != 401) return response
        log.w("$business 的真接口要登录，但登录还是 Mock：把 ${MockApi.AUTH} 也换成真接口")
        return HttpResponse(403, response.headers, response.body)
    }
}
