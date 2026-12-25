package com.carai.app.core.web

import com.carai.app.core.bridge.NativeParams
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.flow.Flow

/** 网页所在的页面，方法里需要界面配合时用它，由容器组件实现 */
interface WebPageHost {
    fun toast(text: String)
    suspend fun confirm(title: String, message: String): Boolean
    /** 关闭网页；[result] 会作为 `Router.pushForResult` 的返回值交给打开它的页面 */
    fun close(result: Any?)
    /** 设置标题；空串 = 恢复显示网页自己的标题 */
    fun setTitle(title: String)
    /** 重新加载，如登录后 */
    fun reload()
    /** 用户离开网页前先问一句，[message] 说明原因；空串 = 不用问。网页重新加载或跳走后作废 */
    fun setLeaveHint(message: String)
}

/** 一次调用的上下文 */
class WebCall(val method: String, val params: NativeParams, val origin: String, val site: WebSite, val scene: WebScene, val page: WebPageHost)

/**
 * 网页能调用的一个方法。[handler] 的返回值会转成 JSON：AppResult（失败转成错误）、Map / List / 基础类型、JsonElement、Unit。
 * 需要告诉网页失败原因时抛 [WebCallException]。
 */
class WebMethod(val name: String, val scope: String, val description: String, val handler: suspend (WebCall) -> Any?)

/** 网页能订阅的事件，如主题变化。[source] 会先收到当前值 */
class WebTopic(val name: String, val scope: String, val description: String, val source: () -> Flow<Any?>)

class WebCallException(val code: String, override val message: String) : Exception(message)

/** 一个模块给网页提供的方法和事件，在 `AppGraph.web` 里登记 */
interface WebModule {
    val methods: List<WebMethod>
    val topics: List<WebTopic> get() = emptyList()
}

/** 打开网页前的决定 */
sealed interface WebOpenDecision {
    data object Proceed : WebOpenDecision
    /** 换成另一个地址继续（补参数、升级到 https） */
    data class Rewrite(val url: String) : WebOpenDecision
    data class Block(val message: String) : WebOpenDecision
}

/** 打开地址前依次经过；改写后的地址继续交给后面的拦截器 */
fun interface WebOpenInterceptor {
    fun intercept(url: String, site: WebSite, scene: WebScene): WebOpenDecision
}

/** 网页调用方法前依次经过；返回 null = 放行，返回错误 = 拒绝 */
fun interface WebCallInterceptor {
    suspend fun intercept(call: WebCall): AppError?
}

/**
 * 网页能力的登记表，进程级一份。方法由各模块注册，网页能不能用由 [WebPolicy] 和入口决定，
 * 所以打开网页时只需要给地址和入口名，不用传任何回调。
 */
class WebApi(val policy: WebPolicy, val calls: WebCallLog = WebCallLog()) {
    private val methods = LinkedHashMap<String, WebMethod>()
    private val topics = LinkedHashMap<String, WebTopic>()
    private val scenes = LinkedHashMap<String, WebScene>()
    private var openInterceptors: List<WebOpenInterceptor> = emptyList()
    private var callInterceptors: List<WebCallInterceptor> = emptyList()

    val allMethods: List<WebMethod> get() = methods.values.toList()
    val allTopics: List<WebTopic> get() = topics.values.toList()
    val allScenes: List<WebScene> get() = scenes.values.toList()

    fun register(vararg modules: WebModule) = modules.forEach { m ->
        m.methods.forEach { require(it.name !in methods) { "网页方法重名：${it.name}" }; methods[it.name] = it }
        m.topics.forEach { require(it.name !in topics) { "网页事件重名：${it.name}" }; topics[it.name] = it }
    }

    fun registerScenes(vararg items: WebScene) = items.forEach { scenes[it.id] = it }

    fun addOpenInterceptor(i: WebOpenInterceptor) { openInterceptors = openInterceptors + i }
    fun addCallInterceptor(i: WebCallInterceptor) { callInterceptors = callInterceptors + i }

    /**
     * 在全局方法之外，再加几个只有某一个网页能用的方法，不影响其他网页：
     * 网页作为组件嵌在页面里、方法要用到页面自己的状态时用它。独立打开的网页页面用 `page.close(result)` 把结果带回去就够了。
     */
    fun extend(module: WebModule): WebApi = WebApi(policy, calls).also { copy ->
        copy.methods += methods
        copy.topics += topics
        copy.scenes += scenes
        copy.openInterceptors = openInterceptors
        copy.callInterceptors = callInterceptors
        copy.register(module)
    }

    /** 没登记的入口按最严格的处理 */
    fun sceneOf(id: String?): WebScene = if (id.isNullOrEmpty()) DEFAULT else scenes[id] ?: WebScene(id, setOf(WebScopes.BASIC))

    fun scopesOf(site: WebSite, scene: WebScene): Set<String> = scene.scopes?.let { site.scopes intersect it } ?: site.scopes

    /** 依次执行打开拦截器，返回最终地址或拒绝原因 */
    fun prepare(url: String, scene: WebScene): WebOpenDecision {
        var current = url.trim()
        for (i in openInterceptors) {
            when (val d = i.intercept(current, policy.siteOf(current), scene)) {
                WebOpenDecision.Proceed -> Unit
                is WebOpenDecision.Rewrite -> current = d.url
                is WebOpenDecision.Block -> return d
            }
        }
        val site = policy.siteOf(current)
        return if (site.blocked) WebOpenDecision.Block("这个网站暂时不能打开") else WebOpenDecision.Rewrite(current)
    }

    internal fun method(name: String) = methods[name]
    internal fun topic(name: String) = topics[name]

    internal suspend fun invoke(method: WebMethod, call: WebCall): Any? {
        for (i in callInterceptors) i.intercept(call)?.let { return AppResult.Failure(it) }
        return method.handler(call)
    }

    companion object {
        /** 没有指定入口：只看网站规则 */
        val DEFAULT = WebScene("")
    }
}
