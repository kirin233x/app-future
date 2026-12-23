package com.carai.app.android

import android.content.Intent
import android.os.Bundle
import org.json.JSONObject

/**
 * App 入口，固定显示主页。只有它（和 [DeepLinkActivity]）对外导出，并且不读外部传来的页面名 / 参数，
 * 避免别的 App 绕过路由直接打开内部页面。
 */
class MainActivity : KuiklyRenderActivity() {
    override val pageName: String get() = PAGE
    override val pageParams: JSONObject get() = JSONObject()

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.AppTheme) // 启动图到此为止
        // 从应用市场 / 安装器点「打开」后再点桌面图标，系统会在已有页面上再叠一个入口页：直接关掉，露出原来的页面
        if (!isTaskRoot && intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) finish()
        super.onCreate(savedInstanceState)
    }

    companion object { const val PAGE = "home" }
}
