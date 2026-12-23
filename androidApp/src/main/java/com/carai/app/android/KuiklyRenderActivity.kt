package com.carai.app.android

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import com.carai.app.android.crash.PageErrorGuard
import com.carai.app.android.host.HostRuntime
import com.carai.app.android.host.RouteActivity
import com.carai.app.android.module.KRCryptoModule
import com.carai.app.android.module.KRFileModule
import com.carai.app.android.module.KRHttpModule
import com.carai.app.android.module.KRKVModule
import com.carai.app.android.module.KRLocationModule
import com.carai.app.android.module.KRPermissionModule
import com.carai.app.android.module.KRSystemModule
import com.carai.app.android.module.KRMediaModule
import com.carai.app.android.module.KRBiometricModule
import com.carai.app.android.module.KRTrackerModule
import com.carai.app.android.module.PermissionDispatcher
import com.carai.app.android.view.GlassBlurView
import com.carai.app.android.view.KRAppWebView
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderLog
import com.tencent.kuikly.core.render.android.context.KuiklyRenderCoreExecuteModeBase
import com.tencent.kuikly.core.render.android.css.ktx.toMap
import com.tencent.kuikly.core.render.android.exception.ErrorReason
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegator
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate

/**
 * Kuikly 页面容器，由 [com.carai.app.android.host.PageStack] 打开；主页见 [MainActivity]。
 * 每个页面都会带上全局配置（接口地址、大模型配置、机型、深色模式）；共享层已在 MainApplication 里由 HostRuntime 初始化。
 */
open class KuiklyRenderActivity : RouteActivity() {

    private lateinit var delegator: KuiklyRenderViewBaseDelegator

    private val errorGuard = PageErrorGuard(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 重建前已经被路由退栈（见 PageStack.closed）：不要再创建 Kuikly 页面
        if (isFinishing) return
        delegator = KuiklyRenderViewBaseDelegator(object : KuiklyRenderViewBaseDelegatorDelegate {
            override fun coreExecuteModeX(): KuiklyRenderCoreExecuteModeBase = KuiklyRenderCoreExecuteModeBase.JVM

            override fun onUnhandledException(
                throwable: Throwable,
                errorReason: ErrorReason,
                executeMode: KuiklyRenderCoreExecuteModeBase,
            ) {
                KuiklyRenderLog.e(TAG, "onUnhandledException $errorReason ${if (BuildConfig.DEBUG) throwable.stackTraceToString() else throwable.javaClass.name}")
                errorGuard.onError(throwable)
            }

            override fun onPageLoadComplete(isSucceed: Boolean, errorReason: ErrorReason?, executeMode: KuiklyRenderCoreExecuteModeBase) {
                errorGuard.loaded = isSucceed
            }

            /** 注册原生 Module：名字必须与共享层 Module.moduleName() 一致 */
            override fun registerExternalModule(kuiklyRenderExport: IKuiklyRenderExport) {
                super.registerExternalModule(kuiklyRenderExport)
                kuiklyRenderExport.moduleExport(KRKVModule.MODULE_NAME) { KRKVModule() }
                kuiklyRenderExport.moduleExport(KRHttpModule.MODULE_NAME) { KRHttpModule() }
                kuiklyRenderExport.moduleExport(KRFileModule.MODULE_NAME) { KRFileModule() }
                kuiklyRenderExport.moduleExport(KRTrackerModule.MODULE_NAME) { KRTrackerModule() }
                kuiklyRenderExport.moduleExport(KRPermissionModule.MODULE_NAME) { KRPermissionModule() }
                kuiklyRenderExport.moduleExport(KRLocationModule.MODULE_NAME) { KRLocationModule() }
                kuiklyRenderExport.moduleExport(KRCryptoModule.MODULE_NAME) { KRCryptoModule() }
                kuiklyRenderExport.moduleExport(KRSystemModule.MODULE_NAME) { KRSystemModule() }
                kuiklyRenderExport.moduleExport(KRMediaModule.MODULE_NAME) { KRMediaModule() }
                kuiklyRenderExport.moduleExport(KRBiometricModule.MODULE_NAME) { KRBiometricModule() }
            }

            /** 注册原生 View：名字必须与共享层 viewName() 一致（docs/modules/native-view.md） */
            override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
                super.registerExternalRenderView(kuiklyRenderExport)
                kuiklyRenderExport.renderViewExport(KRAppWebView.VIEW_NAME, { context -> KRAppWebView(context) })
                kuiklyRenderExport.renderViewExport(GlassBlurView.VIEW_NAME, { context -> GlassBlurView(context) })
            }
        })
        setContentView(R.layout.activity_kuikly)
        setupImmersive()
        val container = findViewById<ViewGroup>(R.id.kuikly_container)
        delegator.onAttach(container, "", pageName, createPageData())
    }

    private fun createPageData(): Map<String, Any> {
        val data = pageParams.toMap()
        // 全局配置与 AppRuntime 启动配置同一份（HostRuntime.globalConfig）
        data.putAll(HostRuntime.globalConfig(this).toMap())
        return data
    }

    @Suppress("DEPRECATION")
    private fun setupImmersive() {
        window.statusBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        PermissionDispatcher.onResult(requestCode)
    }

    override fun onResume() {
        super.onResume()
        delegator.onResume()
    }

    override fun onPause() {
        super.onPause()
        delegator.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::delegator.isInitialized) delegator.onDetach()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && delegator.onBackPressed()) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object { const val TAG = "KuiklyRenderActivity" }
}
