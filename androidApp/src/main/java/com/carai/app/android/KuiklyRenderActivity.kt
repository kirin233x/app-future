package com.carai.app.android

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.carai.app.android.crash.ErrorPage
import com.carai.app.android.host.HostRuntime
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
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderLog
import com.tencent.kuikly.core.render.android.context.KuiklyRenderCoreExecuteModeBase
import com.tencent.kuikly.core.render.android.css.ktx.toMap
import com.tencent.kuikly.core.render.android.exception.ErrorReason
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegator
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate
import org.json.JSONObject

/**
 * Kuikly 页面容器。默认打开首页 "home"。
 * 每个页面都会带上全局配置（接口地址、大模型配置、机型、深色模式）；共享层已在 MainApplication 里由 HostRuntime 初始化。
 */
class KuiklyRenderActivity : AppCompatActivity() {

    private lateinit var delegator: KuiklyRenderViewBaseDelegator

    private var loaded = false
    private var errorCount = 0
    private var errorPage: ErrorPage? = null

    private val pageName: String
        get() = intent.getStringExtra(KEY_PAGE_NAME).orEmpty().ifEmpty { DEFAULT_PAGE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        delegator = KuiklyRenderViewBaseDelegator(object : KuiklyRenderViewBaseDelegatorDelegate {
            override fun coreExecuteModeX(): KuiklyRenderCoreExecuteModeBase = KuiklyRenderCoreExecuteModeBase.JVM

            override fun onUnhandledException(
                throwable: Throwable,
                errorReason: ErrorReason,
                executeMode: KuiklyRenderCoreExecuteModeBase,
            ) {
                KuiklyRenderLog.e(TAG, "onUnhandledException $errorReason ${throwable.stackTraceToString()}")
                runOnUiThread { showErrorPage(throwable) }
            }

            override fun onPageLoadComplete(isSucceed: Boolean, errorReason: ErrorReason?, executeMode: KuiklyRenderCoreExecuteModeBase) {
                loaded = isSucceed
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
        })
        setContentView(R.layout.activity_kuikly)
        setupImmersive()
        val container = findViewById<ViewGroup>(R.id.kuikly_container)
        delegator.onAttach(container, "", pageName, createPageData())
    }

    /**
     * 首帧失败：页面是白的，一定要显示错误页。首帧之后的异常（多为点击回调）页面往往还能用：
     * 调试包显示堆栈便于发现，正式包只记录；同一页面反复出错才认为已经坏了。
     */
    private fun showErrorPage(e: Throwable) {
        errorCount++
        if (isFinishing || errorPage != null) return
        if (loaded && !BuildConfig.DEBUG && errorCount < 3) return
        val stack = if (BuildConfig.DEBUG) e.stackTraceToString() else null
        errorPage = ErrorPage(this, stack, onRetry = { recreate() }, onDismiss = {
            errorPage?.let { (it.parent as? ViewGroup)?.removeView(it) }
            errorPage = null
        }).also { addContentView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
    }

    private fun createPageData(): Map<String, Any> {
        val data = intent.getStringExtra(KEY_PAGE_DATA)?.let { JSONObject(it).toMap() } ?: mutableMapOf()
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
        delegator.onDetach()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && delegator.onBackPressed()) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val TAG = "KuiklyRenderActivity"
        private const val KEY_PAGE_NAME = "pageName"
        private const val KEY_PAGE_DATA = "pageData"
        const val DEFAULT_PAGE = "home"

        fun start(context: Context, pageName: String, pageData: JSONObject) {
            context.startActivity(Intent(context, KuiklyRenderActivity::class.java).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(KEY_PAGE_NAME, pageName)
                putExtra(KEY_PAGE_DATA, pageData.toString())
            })
        }
    }
}
