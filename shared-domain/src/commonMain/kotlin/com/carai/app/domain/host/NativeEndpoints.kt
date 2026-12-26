package com.carai.app.domain.host

import com.carai.app.core.bridge.NativeApi
import com.carai.app.core.bridge.NativeApiException
import com.carai.app.core.bridge.NativeParams
import com.carai.app.core.env.AppEnvironment
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.asString
import com.carai.app.core.json.toKotlin
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.map
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteTransition
import com.carai.app.core.storage.KvIds
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.Session
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * 原生页面可调用的共享逻辑接口（[NativeApi] 的默认登记表）。接口清单与返回结构见 docs/modules/native-api.md。
 *
 * 新增接口：在这里 `api.register("vehicle.list") { graph.vehicleRepository.list() }`，三端原生页面立刻可用，
 * 宿主侧不需要改任何胶水代码。返回值不要包含 token 等敏感信息。
 */
object NativeEndpoints {
    fun register(api: NativeApi, graph: AppGraph) {
        val core = graph.core

        // ---- App
        api.register("app.info") {
            val d = core.device
            mapOf(
                "platform" to d.platformName, "osVersion" to d.osVersion, "appVersion" to d.appVersion,
                "deviceModel" to d.deviceModel, "versionCode" to d.versionCode, "brand" to d.brand, "channel" to d.channel, "debug" to graph.config.debug,
                "apis" to api.apis.sorted(), "topics" to api.topicNames.sorted(),
            )
        }

        // ---- 登录态（单一数据源：SessionManager）
        api.register("session.get") { sessionJson(graph.sessionManager.current) }
        api.topic("session") { graph.sessionManager.state.map { s -> sessionJson(s?.takeIf { graph.sessionManager.isLoggedIn }) } }
        api.register("auth.sendCode") { p -> graph.sendSmsCode(p.str("phone")) }
        api.register("auth.login") { p -> graph.login(p.str("phone"), p.str("code")).map { sessionJson(it) } }
        api.register("auth.logout") { graph.logout() }

        // ---- 环境
        api.register("env.get") { envJson(graph) }
        api.topic("env") { graph.env.current.map { envJson(graph) } }
        api.register("env.switch") { p ->
            if (!graph.env.switchTo(p.str("id"))) throw NativeApiException("env_locked", i18n("host_env_locked"))
            envJson(graph)
        }

        // ---- 主题
        api.register("theme.get") { themeJson(core.theme.mode.value, core.theme.isDark.value) }
        api.topic("theme") { combine(core.theme.mode, core.theme.isDark) { m, d -> themeJson(m, d) } }
        api.register("theme.set") { p -> core.theme.setMode(ThemeMode.of(p.str("mode"))) }

        // ---- 语言（原生页面自己的文案按 language 选择）
        api.register("i18n.get") { mapOf("language" to core.i18n.language.value.tag) }
        api.topic("i18n") { core.i18n.language.map { mapOf("language" to it.tag) } }

        // ---- 崩溃：原生捕获到「进程没有退出」的异常（Kuikly 页面异常）后写文件，再调用它立即入库
        api.register("crash.import") { core.crash.importNative(live = true) }
        api.register("crash.breadcrumb") { p -> core.crash.breadcrumb(p.str("type"), p.str("message")) }

        // ---- 埋点（与 Kuikly 页面同一个 Tracker：公共参数、userId 自动带上）
        api.register("tracker.track") { p -> core.tracker.track(p.str("name"), p.map("params")) }
        api.register("tracker.click") { p -> core.tracker.click(p.str("id"), p.map("params")) }
        api.register("tracker.pageView") { p -> core.tracker.pageView(p.str("page")) }
        api.register("tracker.pageLeave") { p -> core.tracker.pageLeave(p.str("page"), p.long("durationMs")) }

        // ---- 路由（经过同一套拦截器与前置条件：登录 / 协议 / 绑车）
        val router = core.router
        fun transition(p: NativeParams) = RouteTransition.of(p.strOrNull("transition"))
        api.register("router.push") { p -> router.push(p.str("page"), p.map("params"), transition(p)) }
        api.register("router.replace") { p -> router.replace(p.str("page"), p.map("params"), transition(p)) }
        api.register("router.pushForResult") { p -> router.pushForResult(p.str("page"), p.map("params"), transition(p)) }
        api.register("router.back") { p -> router.back(p.raw["result"]?.toKotlin()) }
        api.register("router.backTo") { p -> p.strOrNull("page")?.let(router::backTo) ?: router.backTo(p.int("delta", 1)) }
        api.register("router.toMain") { p -> router.toMain(p.strOrNull("tab")) }
        api.register("router.openUrl") { p -> router.openUrl(p.str("url"), p.strOrNull("source")?.let(LinkSource::of) ?: LinkSource.APP) }
        // 宿主专用：回报原生页面栈
        api.register("router.sync") { p ->
            val entries = (p.raw["entries"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            router.onHostStack(p.int("ack"), entries.map { RouteEntry(it["id"].asString().orEmpty(), it["page"].asString().orEmpty()) })
        }

        // ---- 桌面小组件：系统在后台要求刷新时调用（先 launch("widget")）。没同意隐私协议不联网
        api.register("widget.refresh") { if (graph.agreements.isAccepted(Agreements.PRIVACY)) graph.car.widget.refresh() }

        // ---- KV（与 Kuikly 页面共用 MMKV 实例）
        api.register("kv.get") { p -> core.kv(p.strOrNull("id") ?: KvIds.DEFAULT).getString(p.str("key")) }
        api.register("kv.put") { p -> core.kv(p.strOrNull("id") ?: KvIds.DEFAULT).putString(p.str("key"), p.str("value")) }
        api.register("kv.remove") { p -> core.kv(p.strOrNull("id") ?: KvIds.DEFAULT).remove(p.str("key")) }
    }

    /** 不含 token；手机号脱敏 */
    private fun sessionJson(s: Session?): Map<String, Any?>? = s?.let {
        mapOf(
            "userId" to it.user.id,
            "nickname" to it.user.nickname,
            "phone" to Masker.phone(it.user.phone),
            "avatar" to it.user.avatar,
            "expiresAtMillis" to it.expiresAtMillis,
        )
    }

    private fun envJson(graph: AppGraph): Map<String, Any?> {
        val env = graph.env
        fun AppEnvironment.json() = mapOf("id" to id, "name" to name, "apiBaseUrl" to apiBaseUrl)
        return env.current.value.json() + mapOf("switchable" to env.switchable, "all" to env.environments.map { it.json() })
    }

    private fun themeJson(mode: ThemeMode, dark: Boolean) = mapOf("mode" to mode.id, "dark" to dark)
}
