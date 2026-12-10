package com.carai.app.ui.router

import com.carai.app.ui.platform.KuiklyPlatform
import com.tencent.kuikly.core.module.RouterModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 页面名常量：与 @Page("xxx") 保持一致，宿主的默认首页也用这里的名字 */
object Pages {
    const val HOME = "home"
    const val LOGIN = "login"
    const val GENUI = "genui"
}

/**
 * 页面路由。打开 Kuikly 页由各端宿主的 RouterAdapter 实现（新开一个承载 Kuikly 的 Activity / VC / NavDestination）。
 * 需要跳原生页面时，宿主的 RouterAdapter 按 pageName 前缀（如 "native/xxx"）分流即可。
 */
object Router {
    fun open(page: String, params: Map<String, Any?> = emptyMap()) {
        val data = JSONObject()
        params.forEach { (k, v) -> if (v != null) data.put(k, v) }
        router().openPage(page, data)
    }

    fun back() = router().closePage()

    private fun router(): RouterModule = KuiklyPlatform.module(RouterModule.MODULE_NAME)
}
