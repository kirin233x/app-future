package com.carai.app.android.adapter

import android.app.Activity
import android.content.Context
import android.util.Log
import com.carai.app.android.host.PageStack
import com.carai.app.android.crash.CrashCatcher
import com.tencent.kuikly.core.render.android.adapter.IKRLogAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRRouterAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRThreadAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRUncaughtExceptionHandlerAdapter
import org.json.JSONObject
import java.util.concurrent.Executors

object KRLogAdapter : IKRLogAdapter {
    override val asyncLogEnable: Boolean get() = true
    override fun i(tag: String, msg: String) { Log.i(tag, msg) }
    override fun d(tag: String, msg: String) { Log.d(tag, msg) }
    override fun e(tag: String, msg: String) { Log.e(tag, msg) }
}

/** Kuikly 自带 RouterModule 的落地。业务不直接用它（统一走 Router），这里转给同一个页面栈，保证栈记录完整 */
object KRRouterAdapter : IKRRouterAdapter {
    override fun openPage(context: Context, pageName: String, pageData: JSONObject) =
        PageStack.navigate(JSONObject().put("op", "push").put("page", pageName).put("params", pageData))

    override fun closePage(context: Context) { (context as? Activity)?.finish() }
}

object KRThreadAdapter : IKRThreadAdapter {
    private val pool by lazy { Executors.newFixedThreadPool(2) }
    override fun executeOnSubThread(task: () -> Unit) { pool.execute(task) }
}

object KRUncaughtExceptionHandlerAdapter : IKRUncaughtExceptionHandlerAdapter {
    override fun uncaughtException(throwable: Throwable) {
        Log.e("KRException", throwable.stackTraceToString())
        CrashCatcher.onKuiklyException(throwable)
    }
}
