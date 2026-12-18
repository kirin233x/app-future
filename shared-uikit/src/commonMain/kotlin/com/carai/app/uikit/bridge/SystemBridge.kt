package com.carai.app.uikit.bridge

import com.carai.app.core.platform.SystemService
import com.carai.app.core.router.Navigator
import com.tencent.kuikly.core.module.RouterModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 系统能力 Module（异步，只发不收；鸿蒙窗口 API 必须在 UI 线程）。三端 KRSystemModule。
 *
 * | 方法 | 参数 |
 * |---|---|
 * | setStatusBarStyle | {darkContent:bool} |
 * | openAppSettings | {} |
 * | copyToClipboard | {text} |
 *
 * 系统深色模式由宿主写进 pageData 的 `isDarkMode`（"1"/"0"）。
 */
class SystemModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRSystemModule" }
}

class NativeSystemService : SystemService {
    private fun post(method: String, vararg p: Pair<String, Any?>) {
        if (!KuiklyPlatform.hasPager) return
        KuiklyPlatform.module<SystemModule>(SystemModule.MODULE_NAME).post(method, jsonOf(*p))
    }
    override fun setStatusBarDarkContent(darkContent: Boolean) = post("setStatusBarStyle", "darkContent" to darkContent)
    override fun openAppSettings() = post("openAppSettings")
    override fun copyToClipboard(text: String) = post("copyToClipboard", "text" to text)
}

/**
 * core [Navigator] 的 Kuikly 实现：走 Kuikly 自带 RouterModule → 各端宿主的 RouterAdapter。
 * 宿主按页面名分流：`native/` 前缀开原生页面，其余新开一个 Kuikly 容器。
 */
class KuiklyNavigator : Navigator {
    override fun open(page: String, params: Map<String, Any?>) {
        val data = JSONObject()
        params.forEach { (k, v) ->
            when (v) {
                null -> Unit
                is String, is Int, is Long, is Double, is Boolean -> data.put(k, v)
                else -> data.put(k, v.toString())
            }
        }
        router().openPage(page, data)
    }

    override fun back() = router().closePage()

    private fun router(): RouterModule = KuiklyPlatform.module(RouterModule.MODULE_NAME)
}
