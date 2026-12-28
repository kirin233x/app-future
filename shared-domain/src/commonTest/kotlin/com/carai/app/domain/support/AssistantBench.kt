package com.carai.app.domain.support

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.datetime.Instant

/** 助手的完整测试环境：真实的业务图、登录好的车主、按剧本回答的大模型，并记下每一次写请求 */
class AssistantBench(cloud: Boolean = false, val clock: FixedClock = FixedClock(Instant.parse("2026-12-27T00:42:00Z")), val disk: InMemoryKeyValueStoreFactory = InMemoryKeyValueStoreFactory(), val secure: InMemorySecureStore = InMemorySecureStore()) {
    val backend = FaultyBackend(MockApi.install(MockHttpEngine(), clock))
    val llm = ScriptedLlm(backend)

    /** 控车接口收到的下发次数。查询是 GET，不算 */
    val controls: Int get() = writes.count { it.endsWith("/commands") }
    val writes = mutableListOf<String>()

    val graph = AppGraph(
        CoreGraph.forTest(clock = clock, kvFactory = disk, secureStore = secure, httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = llm.execute(request).also {
                if (request.method != HttpMethod.GET && "/chat/completions" !in request.url) writes += request.url.substringBefore('?')
            }
        }),
        AppConfig(useMockApi = false, llm = if (cloud) LlmConfig("https://llm.test", "k", "m") else LlmConfig("", "", "")),
    ).apply { onAppStart(GuardPages("login", "agreement", "bind")) }

    suspend fun signIn(user: String = "u1") {
        graph.sessionManager.login(Session("mock-token-$user", user = User(user, user)))
        listOf(Agreements.PRIVACY, Agreements.CAR_CONTROL).forEach { graph.agreements.accept(it) }
        graph.vehicles.refresh()
        writes.clear()
    }
}
