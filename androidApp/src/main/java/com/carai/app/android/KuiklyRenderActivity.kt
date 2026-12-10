package com.carai.app.android

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import com.carai.app.android.module.KRKVModule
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
 * 每个页面都会带上全局配置（接口地址、大模型配置、机型），共享层的 BasePage 用它初始化 AppGraph。
 */
class KuiklyRenderActivity : AppCompatActivity() {

    private lateinit var delegator: KuiklyRenderViewBaseDelegator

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
            }

            /** 注册原生 Module：名字必须与共享层 Module.moduleName() 一致 */
            override fun registerExternalModule(kuiklyRenderExport: IKuiklyRenderExport) {
                super.registerExternalModule(kuiklyRenderExport)
                kuiklyRenderExport.moduleExport(KRKVModule.MODULE_NAME) { KRKVModule() }
            }
        })
        setContentView(R.layout.activity_kuikly)
        setupImmersive()
        val container = findViewById<ViewGroup>(R.id.kuikly_container)
        delegator.onAttach(container, "", pageName, createPageData())
    }

    private fun createPageData(): Map<String, Any> {
        val data = intent.getStringExtra(KEY_PAGE_DATA)?.let { JSONObject(it).toMap() } ?: mutableMapOf()
        data["apiBaseUrl"] = BuildConfig.API_BASE_URL
        data["useMockApi"] = BuildConfig.USE_MOCK_API.toString()
        data["debug"] = BuildConfig.DEBUG.toString()
        data["deviceModel"] = "${Build.MANUFACTURER} ${Build.MODEL}"
        data["llmBaseUrl"] = BuildConfig.LLM_BASE_URL
        data["llmApiKey"] = BuildConfig.LLM_API_KEY
        data["llmModel"] = BuildConfig.LLM_MODEL
        return data
    }

    @Suppress("DEPRECATION")
    private fun setupImmersive() {
        window.statusBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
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
                putExtra(KEY_PAGE_NAME, pageName)
                putExtra(KEY_PAGE_DATA, pageData.toString())
            })
        }
    }
}
