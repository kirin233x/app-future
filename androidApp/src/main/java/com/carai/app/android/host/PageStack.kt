package com.carai.app.android.host

import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.MainActivity
import com.carai.app.android.NativeDemoActivity
import com.carai.app.android.R
import com.carai.app.android.module.KRPermissionModule
import com.carai.app.host.AppHost
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Android 页面栈：执行共享层的导航指令（协议见 docs/modules/bridge.md 的 navigate），规则与 core 的 RouteStack.reduce 一致。
 *
 * 一页 = 一个 Activity（Kuikly 页全是 KuiklyRenderActivity，靠 [EXTRA_ID] 区分）。退多页时把中间的 Activity 先 finish、
 * 栈顶最后 finish，系统只播放一次从栈顶到目标页的转场。页面开关都由 [callbacks] 感知，所以系统返回键、原生页面自己 finish、
 * 第三方 SDK 的 Activity 都在账上；每次变化后经 `router.sync` 回报。只在主线程使用。
 *
 * 新增原生页面：在 [intentFor] 里加分支。
 */
object PageStack {
    const val EXTRA_ID = "carai.route.id"
    const val EXTRA_PAGE = "carai.route.page"
    const val EXTRA_PARAMS = "carai.route.params"
    private const val EXTRA_TRANSITION = "carai.route.transition"
    private const val STATE_STACK = "carai.route.stack"

    /** [activity] 为 null：正在启动，或被系统回收（返回到它时系统会重建） */
    private class Entry(val id: String, val page: String) { var activity: Activity? = null }

    private val entries = ArrayList<Entry>()
    /** 已经退栈、但当时没有 Activity 实例的页面：等系统（重）建它时立即关闭 */
    private val closed = HashSet<String>()
    private var ack = 0
    /** replace / 重建主页时，旧页面跟着新页面的打开动画走，而不是播放自己的关闭动画 */
    private var closingWith: Transition? = null

    val pages: List<String> get() = entries.map { it.page }

    // ---------------------------------------------------------------- 指令

    fun navigate(c: JSONObject) {
        when (c.optString("op")) {
            "push" -> open(c, replace = false)
            "replace" -> open(c, replace = true)
            "back" -> if (!c.has("from") || indexOf(c.optString("from")) >= 0) popTo((entries.size - 1 - c.optInt("delta", 1)).coerceAtLeast(0))
            "backTo" -> popTo(indexOf(c.optString("target")))
            "main" -> {
                val i = entries.indexOfFirst { it.page == c.optString("page") }
                if (i >= 0) popTo(i) else start(Entry(c.optString("id"), c.optString("page")), JSONObject(), Transition.FADE, close = entries.toList())
            }
        }
        ack = c.optInt("seq", ack)
        sync()
    }

    private fun open(c: JSONObject, replace: Boolean) {
        val page = c.optString("page")
        if (page == "native/app_settings") {
            // 系统设置不属于本 App 的页面栈
            KRPermissionModule.openAppSettings(caller())
            if (replace) popTo(entries.size - 2)
            return
        }
        start(
            Entry(c.optString("id").ifEmpty { newId() }, page), c.optJSONObject("params") ?: JSONObject(),
            Transition.of(c.optString("transition")), close = if (replace) entries.takeLast(1) else emptyList(),
        )
    }

    private fun start(entry: Entry, params: JSONObject, transition: Transition, close: List<Entry>) {
        val from = caller()
        val intent = intentFor(from, entry.page)
            .putExtra(EXTRA_ID, entry.id).putExtra(EXTRA_PAGE, entry.page)
            .putExtra(EXTRA_PARAMS, params.toString()).putExtra(EXTRA_TRANSITION, transition.id)
        entries.removeAll(close.toSet())
        entries.add(entry)
        from.startActivity(intent)
        (from as? Activity)?.let(transition::applyOpen)
        closingWith = transition
        close.forEach(::close)
        closingWith = null
    }

    private fun intentFor(context: Context, page: String): Intent {
        val target = when {
            page == MainActivity.PAGE -> MainActivity::class.java
            page.startsWith("native/") -> NativeDemoActivity::class.java
            else -> KuiklyRenderActivity::class.java
        }
        return Intent(context, target).apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    private fun popTo(index: Int) {
        if (index < 0 || index >= entries.size - 1) return
        val removed = entries.drop(index + 1)
        entries.removeAll(removed.toSet())
        removed.forEach(::close)
    }

    private fun close(e: Entry) {
        val a = e.activity
        if (a == null) closed += e.id else if (!a.isFinishing) a.finish()
    }

    private fun caller(): Context = entries.lastOrNull()?.activity ?: HostRuntime.currentActivity ?: HostRuntime.app
    private fun indexOf(id: String) = entries.indexOfFirst { it.id == id }
    private fun newId() = UUID.randomUUID().toString()

    // ---------------------------------------------------------------- 生命周期

    internal val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is OffStackActivity || activity.isFinishing) return
            // 进程被系统杀掉后从最近任务恢复：下面的页面要等返回时才重建，先按保存的记录还原
            if (entries.isEmpty()) savedInstanceState?.getString(STATE_STACK)?.let(::restore)
            val id = savedInstanceState?.getString(EXTRA_ID) ?: activity.intent.getStringExtra(EXTRA_ID) ?: newId()
            activity.intent.putExtra(EXTRA_ID, id)
            if (closed.remove(id)) {
                activity.finish()
                return
            }
            val entry = entries.firstOrNull { it.id == id }
                ?: Entry(id, (activity as? RouteActivity)?.pageName ?: "native/${activity.javaClass.simpleName}").also(entries::add)
            entry.activity = activity
            sync()
        }

        override fun onActivityPaused(activity: Activity) { if (activity.isFinishing) onClosed(activity) }

        override fun onActivityDestroyed(activity: Activity) {
            if (activity.isFinishing) onClosed(activity) else entries.firstOrNull { it.activity === activity }?.activity = null
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
            if (activity is OffStackActivity) return
            outState.putString(EXTRA_ID, activity.intent.getStringExtra(EXTRA_ID))
            outState.putString(STATE_STACK, json().toString())
        }

        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
    }

    private fun onClosed(activity: Activity) {
        if (entries.removeAll { it.activity === activity }) sync()
    }

    private fun restore(raw: String) {
        val a = JSONArray(raw)
        for (i in 0 until a.length()) a.getJSONObject(i).let { entries += Entry(it.getString("id"), it.getString("page")) }
    }

    private fun json() = JSONArray().apply { entries.forEach { put(JSONObject().put("id", it.id).put("page", it.page)) } }

    private fun sync() = AppHost.call("router.sync", JSONObject().put("ack", ack).put("entries", json()).toString()) {}

    /** 页面关闭（代码、返回键、手势）时的反向转场，由 [RouteActivity.finish] 调用 */
    internal fun applyClose(activity: Activity) {
        val replacing = closingWith
        if (replacing != null) replacing.applyOpen(activity)
        else Transition.of(activity.intent.getStringExtra(EXTRA_TRANSITION)).applyClose(activity)
    }

    // ---------------------------------------------------------------- 外部链接

    /**
     * 推送点击、扫码、外部 App 等拿到链接后调用（原生侧入口）。[source]：push / h5 / scan / link，写进埋点。
     * App 在后台时先切回前台；没有页面时先启动主页，共享层等主页入栈后再打开目标页。
     */
    fun openLink(context: Context, url: String, source: String) {
        val task = entries.firstNotNullOfOrNull { it.activity }?.taskId
        if (task == null) {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks.firstOrNull { @Suppress("DEPRECATION") it.taskInfo.id == task }?.moveToFront()
        }
        AppHost.call("router.openUrl", JSONObject().put("url", url).put("source", source).toString()) {}
    }

    private enum class Transition(val id: String, val openEnter: Int, val openExit: Int, val closeEnter: Int, val closeExit: Int) {
        SLIDE("slide", R.anim.route_slide_open_enter, R.anim.route_slide_open_exit, R.anim.route_slide_close_enter, R.anim.route_slide_close_exit),
        BOTTOM("bottom", R.anim.route_bottom_enter, R.anim.route_hold, R.anim.route_hold, R.anim.route_bottom_exit),
        FADE("fade", R.anim.route_fade_enter, R.anim.route_hold, R.anim.route_hold, R.anim.route_fade_exit),
        NONE("none", 0, 0, 0, 0);

        @Suppress("DEPRECATION")
        fun applyOpen(a: Activity) = a.overridePendingTransition(openEnter, openExit)

        @Suppress("DEPRECATION")
        fun applyClose(a: Activity) = a.overridePendingTransition(closeEnter, closeExit)

        companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SLIDE }
    }
}

/** 不算页面的 Activity（透明代理、链接入口） */
interface OffStackActivity

/** 由路由打开的页面的基类：Kuikly 容器与原生页面都继承它，保证返回时播放反向转场 */
abstract class RouteActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        applyOrientation(resources.configuration)
        super.onCreate(savedInstanceState)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientation(newConfig)
    }

    private var lockedOrientation: Int? = null

    /** 页面主动要求的方向（KRSystemModule.setOrientation）；null = 默认策略 */
    fun lockOrientation(orientation: Int?) {
        lockedOrientation = orientation
        applyOrientation(resources.configuration)
    }

    /** 普通手机竖屏；折叠屏展开、平板可以任意旋转（与 iOS / 鸿蒙一致）。需要横屏的页面自己覆盖 */
    protected open fun applyOrientation(c: Configuration) {
        val wanted = lockedOrientation
            ?: if (c.smallestScreenWidthDp >= 600) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        // 透明 / 分屏等状态下部分系统会拒绝锁方向
        if (requestedOrientation != wanted) runCatching { requestedOrientation = wanted }
    }

    open val pageName: String get() = intent.getStringExtra(PageStack.EXTRA_PAGE).orEmpty()
    open val pageParams: JSONObject get() = intent.getStringExtra(PageStack.EXTRA_PARAMS)?.let(::JSONObject) ?: JSONObject()

    override fun finish() {
        super.finish()
        PageStack.applyClose(this)
    }
}
