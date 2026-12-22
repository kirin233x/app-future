package com.carai.app.android.adapter

import android.app.Activity
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.Log
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.NativeDemoActivity
import com.carai.app.android.module.KRPermissionModule
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRLogAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRRouterAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRThreadAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRUncaughtExceptionHandlerAdapter
import org.json.JSONObject
import java.util.concurrent.Executors

/** Demo 不使用网络图片，图片适配器只做空实现 */
object KRImageAdapter : IKRImageAdapter {
    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) {
        callback(null)
    }
}

object KRLogAdapter : IKRLogAdapter {
    override val asyncLogEnable: Boolean get() = true
    override fun i(tag: String, msg: String) { Log.i(tag, msg) }
    override fun d(tag: String, msg: String) { Log.d(tag, msg) }
    override fun e(tag: String, msg: String) { Log.e(tag, msg) }
}

/**
 * 路由落地：`native/` 前缀的页面名打开原生页面（与 core 的 NativePages 对应），其余打开 Kuikly 容器。
 * 新增原生页面：在 [openNative] 里加一个分支。
 */
object KRRouterAdapter : IKRRouterAdapter {
    override fun openPage(context: Context, pageName: String, pageData: JSONObject) {
        if (pageName.startsWith("native/")) openNative(context, pageName.removePrefix("native/"), pageData)
        else KuiklyRenderActivity.start(context, pageName, pageData)
        // 共享层 RouteParams.REPLACE：用新页面替换当前页（登录 / 协议页完成后回到目标页）
        if (pageData.optString("_replace") == "1") (context as? Activity)?.finish()
    }

    private fun openNative(context: Context, name: String, pageData: JSONObject) {
        when (name) {
            "app_settings" -> KRPermissionModule.openAppSettings(context)
            else -> NativeDemoActivity.start(context, name, pageData)
        }
    }

    override fun closePage(context: Context) {
        (context as? Activity)?.finish()
    }
}

object KRThreadAdapter : IKRThreadAdapter {
    private val pool by lazy { Executors.newFixedThreadPool(2) }
    override fun executeOnSubThread(task: () -> Unit) { pool.execute(task) }
}

object KRUncaughtExceptionHandlerAdapter : IKRUncaughtExceptionHandlerAdapter {
    override fun uncaughtException(throwable: Throwable) {
        Log.e("KRException", throwable.stackTraceToString())
    }
}
