package com.carai.app.android.module

import android.app.Activity
import android.content.Intent
import com.carai.app.android.ScanActivity
import com.carai.app.android.host.HostResults
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/** 扫码 Module（异步单次）。协议见 docs/modules/bridge.md；相机权限由共享层先申请 */
class KRScanModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        if (method != "scan") return super.call(method, params, callback)
        val ctx = hostActivity ?: appContext
        HostResults.launch(ctx, Intent(ctx, ScanActivity::class.java)) { code, data ->
            val text = data?.getStringExtra(ScanActivity.EXTRA_TEXT)
            ModuleSupport.reply(
                callback,
                when {
                    code == Activity.RESULT_OK && !text.isNullOrEmpty() -> ModuleSupport.ok("text" to text)
                    code == Activity.RESULT_FIRST_USER -> ModuleSupport.fail("unavailable", "相机不可用")
                    else -> ModuleSupport.fail("cancelled", "已取消")
                },
            )
        }
        return null
    }

    companion object {
        const val MODULE_NAME = "KRScanModule"
    }
}
