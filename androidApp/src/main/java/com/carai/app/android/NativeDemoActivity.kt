package com.carai.app.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.carai.app.android.module.PermissionDispatcher
import com.carai.app.core.permission.Permission
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.api.MockApi
import com.carai.app.host.AppHost
import com.carai.app.ui.router.Pages
import com.carai.app.ui.runtime.AppRuntime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 原生页面 + 共享逻辑示例（页面名 `native/profile`，其它 `native/xxx` 也落到这里）。
 *
 * Android 宿主本身就是 Kotlin，可以直接用共享层的 Kotlin API（[AppRuntime.graph]，主线程）：
 * 登录态、环境、主题与 Kuikly 页面是同一份，任何一边改动另一边立即同步。
 * 同一套能力也可以走 JSON 接口 [AppHost.call]（iOS / 鸿蒙原生页面用的方式），见「app.info」按钮。
 */
class NativeDemoActivity : AppCompatActivity() {
    private val graph get() = AppRuntime.graph
    /** 跟随页面生命周期的协程（跑在主线程，onDestroy 取消） */
    private val scope = AppRuntime.newScope()
    private lateinit var status: TextView
    private lateinit var output: TextView
    private var enterTime = 0L

    private val pageName: String get() = "native/" + intent.getStringExtra("name").orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 120, 48, 48)
        }
        root.addView(TextView(this).apply { text = "Android 原生页面（$pageName）"; textSize = 20f })
        root.addView(TextView(this).apply { text = "参数：${intent.getStringExtra("params")}"; textSize = 12f; setTextColor(Color.GRAY) })
        status = TextView(this).apply { textSize = 15f; setPadding(0, 24, 0, 24) }
        root.addView(status)

        button(root, "Mock 登录（13812345678 / ${MockApi.MOCK_SMS_CODE}）") {
            scope.launch {
                graph.login("13812345678", MockApi.MOCK_SMS_CODE)
                    .onSuccess { show("登录成功：${it.user.nickname}") }
                    .onFailure { show("登录失败：${it.userMessage}") }
            }
        }
        button(root, "退出登录") { graph.logout() }
        button(root, "切换深浅色") {
            val next = if (graph.core.theme.isDark.value) ThemeMode.LIGHT else ThemeMode.DARK
            graph.core.theme.setMode(next)
        }
        button(root, "埋点 click（native_demo_btn）") {
            graph.core.tracker.click("native_demo_btn", mapOf("page" to pageName))
            show("已上报，看 Logcat 的 Tracker / KRTracker")
        }
        button(root, "申请相机权限（共享层 PermissionManager）") {
            scope.launch {
                graph.core.permissions.require(Permission.CAMERA)
                    .onSuccess { show("相机权限：已授权") }
                    .onFailure { show("相机权限：${it.userMessage}") }
            }
        }
        button(root, "打开 Kuikly 页面「个人资料」（需登录，走路由拦截器）") { graph.core.router.open(Pages.PROFILE) }
        button(root, "JSON 接口 AppHost.call(\"app.info\")") {
            AppHost.call("app.info", "{}") { show(JSONObject(it).toString(2)) }
        }
        button(root, "返回") { finish() }
        output = TextView(this).apply { textSize = 12f; setPadding(0, 24, 0, 0) }
        root.addView(output)
        setContentView(ScrollView(this).apply { addView(root) })

        // 订阅共享状态：Kuikly 页面里登录 / 退出 / 切主题，这里会同步刷新
        scope.launch {
            combine(graph.sessionManager.state, graph.env.current, graph.core.theme.isDark) { s, env, dark ->
                val user = s?.takeIf { graph.sessionManager.isLoggedIn }?.user
                "登录态：${user?.let { "${it.nickname}（${com.carai.app.core.mask.Masker.phone(it.phone)}）" } ?: "未登录"}\n" +
                    "环境：${env.name}  ${env.apiBaseUrl}\n主题：${if (dark) "深色" else "浅色"}"
            }.collect { status.text = it }
        }
    }

    private fun button(root: LinearLayout, label: String, onClick: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener { onClick() }
        })
    }

    private fun show(text: String) {
        output.text = text
    }

    override fun onResume() {
        super.onResume()
        enterTime = graph.clock.nowMillis()
        graph.core.tracker.pageView(pageName)
    }

    override fun onPause() {
        super.onPause()
        graph.core.tracker.pageLeave(pageName, graph.clock.nowMillis() - enterTime)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** 原生页面里发起的权限申请，结果同样转给 PermissionDispatcher */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        PermissionDispatcher.onResult(requestCode)
    }

    companion object {
        fun start(context: Context, name: String, params: JSONObject) {
            context.startActivity(Intent(context, NativeDemoActivity::class.java).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("name", name)
                putExtra("params", params.toString())
            })
        }
    }
}
