package com.carai.app.core.web

import com.carai.app.core.bridge.NativeApi.Companion.code
import com.carai.app.core.bridge.NativeApiException
import com.carai.app.core.bridge.NativeParams
import com.carai.app.core.json.asString
import com.carai.app.core.json.toJsonElement
import com.carai.app.core.json.AppJson
import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 一个网页容器的 JS 桥。容器组件负责三件事：地址变化时调 [onPage]、收到消息调 [onMessage]、提供 [evaluate]。
 *
 * @param localSite 显示 App 自带的 HTML 时的规则；null = 自带 HTML 不能调用任何方法
 *
 * 每个来源一个随机凭证，注入主页面后随每次调用带回：没有凭证（iframe、别的网站）的调用直接丢弃。
 */
class WebBridge(
    private val api: WebApi,
    private val scene: WebScene,
    private val page: WebPageHost,
    private val scope: CoroutineScope,
    private val clock: AppClock,
    private val localSite: WebSite? = null,
    private val evaluate: (script: String) -> Unit,
) {
    private val log = Logger("WebBridge")
    private val tokens = HashMap<String, String>()
    private var current: String? = null
    private var topics: Map<String, Job> = emptyMap()
    private var windowStart = 0L
    private var windowCalls = 0

    /** 当前页面的网站规则 */
    var site: WebSite = api.policy.siteOf("")
        private set

    /** 网页开始加载、加载完成、地址变化时都要调用；可以重复调用 */
    fun onPage(url: String) {
        // 自带 HTML 没有网址，location.origin 是字符串 "null"
        val local = localSite?.takeIf { url.isEmpty() || url == "about:blank" || url.startsWith("data:text/html") }
        val origin = if (local != null) "null" else WebPolicy.originOf(url)
        site = local ?: api.policy.siteOf(url)
        if (origin != current) {
            current = origin
            cancelTopics()
        }
        if (origin == null) return
        val token = tokens.getOrPut(origin) { Ids.uuid() }
        val scopes = api.scopesOf(site, scene)
        evaluate(WebSdk.install(origin, token, api.allMethods.filter { it.scope in scopes }.map { it.name }))
    }

    /** 网页发来的原始消息 */
    fun onMessage(raw: String) {
        if (raw.length > MAX_MESSAGE) return log.w("message too long: ${raw.length}")
        val m = runCatching { AppJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return
        val token = m["token"].asString() ?: return
        // 用凭证反查来源，不相信消息里自报的地址
        val origin = tokens.entries.firstOrNull { it.value == token }?.key ?: return log.w("message with unknown token")
        if (origin != current) return
        val id = m["id"].asString() ?: return
        val name = m["method"].asString().orEmpty()
        if (tooFast()) return answer(origin, token, id, fail("too_many_calls", "调用太频繁"))
        val params = NativeParams(m["params"] as? JsonObject ?: JsonObject(emptyMap()))
        scope.launch {
            val result = run(name, params, origin, token)
            record(name, params, origin, result["code"].asString())
            answer(origin, token, id, result)
        }
    }

    private fun record(name: String, params: NativeParams, origin: String, code: String?) {
        val topic = params.strOrNull("topic").orEmpty().take(MAX_NAME).takeIf { name == SUBSCRIBE || name == UNSUBSCRIBE }
        val needed = if (topic != null) api.topic(topic)?.scope else api.method(name)?.scope
        val detail = when {
            code != NOT_AVAILABLE -> ""
            needed == null -> "没有登记这个名字"
            else -> "没有权限，需要 $needed"
        }
        api.calls.add(WebCallRecord(clock.nowMillis(), origin, scene.id, name.take(MAX_NAME) + topic?.let { " $it" }.orEmpty(), code ?: "ok", detail))
    }

    private suspend fun run(name: String, params: NativeParams, origin: String, token: String): JsonObject {
        val site = site
        val scopes = api.scopesOf(site, scene)
        when (name) {
            SUBSCRIBE -> return subscribe(params, scopes, origin, token)
            UNSUBSCRIBE -> { params.strOrNull("topic")?.let { topics[it]?.cancel(); topics = topics - it }; return ok(JsonNull) }
        }
        // 不区分「没有这个方法」和「没有权限」，不让陌生网站探测
        val method = api.method(name)?.takeIf { it.scope in scopes } ?: return fail(NOT_AVAILABLE, "没有这个方法或没有权限：$name")
        return try {
            when (val r = api.invoke(method, WebCall(name, params, origin, site, scene, page))) {
                is AppResult.Failure -> fail(r.error.code, r.error.userMessage)
                is AppResult.Success<*> -> ok(json(r.value))
                else -> ok(json(r))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: WebCallException) {
            fail(e.code, e.message)
        } catch (e: NativeApiException) {
            fail(e.code, e.message)
        } catch (e: Throwable) {
            // 内部错误的细节不给网页
            log.e("$name failed", e)
            fail("error", "调用失败")
        }
    }

    private fun subscribe(params: NativeParams, scopes: Set<String>, origin: String, token: String): JsonObject {
        val name = params.strOrNull("topic").orEmpty()
        val topic = api.topic(name)?.takeIf { it.scope in scopes } ?: return fail(NOT_AVAILABLE, "没有这个事件或没有权限：$name")
        if (name !in topics) topics = topics + (name to scope.launch {
            topic.source().distinctUntilChanged().collect { evaluate(WebSdk.event(origin, token, name, json(it).toString())) }
        })
        return ok(JsonNull)
    }

    /** 容器销毁时调用 */
    fun dispose() {
        cancelTopics()
        current = null
        tokens.clear()
    }

    private fun cancelTopics() {
        topics.values.forEach { it.cancel() }
        topics = emptyMap()
    }

    private fun answer(origin: String, token: String, id: String, body: JsonObject) =
        evaluate(WebSdk.reply(origin, token, JsonObject(body + ("id" to AppJson.encodeToJsonElement(String.serializer(), id))).toString()))

    private fun tooFast(): Boolean {
        val now = clock.nowMillis()
        if (now - windowStart >= 1000) { windowStart = now; windowCalls = 0 }
        return ++windowCalls > MAX_CALLS_PER_SECOND
    }

    private fun json(value: Any?): JsonElement = if (value == null || value == Unit) JsonNull else value.toJsonElement()

    private fun ok(data: JsonElement) = buildJsonObject { put("ok", true); put("data", data) }
    private fun fail(code: String, message: String) = buildJsonObject { put("ok", false); put("code", code); put("message", message) }

    private companion object {
        const val SUBSCRIBE = "events.subscribe"
        const val UNSUBSCRIBE = "events.unsubscribe"
        const val NOT_AVAILABLE = "not_available"
        const val MAX_NAME = 60
        const val MAX_MESSAGE = 512 * 1024
        const val MAX_CALLS_PER_SECOND = 50
    }
}
