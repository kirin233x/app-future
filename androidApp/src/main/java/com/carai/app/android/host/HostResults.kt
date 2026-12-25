package com.carai.app.android.host

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * 启动系统页面并拿回结果（相册、拍照等），不依赖宿主 Activity 转发 onActivityResult：
 * 用一个透明的 [ResultProxyActivity] 代为 startActivityForResult。Kuikly 页面、原生页面、宿主通道都能用。
 *
 * ```
 * HostResults.launch(context, intent) { resultCode, data -> ... }   // 回调在主线程
 * ```
 */
object HostResults {
    private var nextId = 1
    private val pending = HashMap<Int, (Int, Intent?, () -> Unit) -> Unit>()

    fun launch(context: Context, intent: Intent, onResult: (resultCode: Int, data: Intent?) -> Unit) =
        launchForFiles(context, intent) { code, data, release -> release(); onResult(code, data) }

    /**
     * 结果里有要读的文件时用。读文件的授权绑在代理页上，代理页一关系统就收回，所以读完后才能调 release（任意线程，只有第一次有效）。
     * 忘了调 release 会留下一个挡住点击的透明页面，务必放进 finally。
     */
    fun launchForFiles(context: Context, intent: Intent, onResult: (resultCode: Int, data: Intent?, release: () -> Unit) -> Unit) {
        HostRuntime.runOnMain {
            val id = nextId++
            pending[id] = onResult
            val proxy = Intent(context, ResultProxyActivity::class.java)
                .putExtra(ResultProxyActivity.EXTRA_ID, id)
                .putExtra(ResultProxyActivity.EXTRA_INTENT, intent)
            if (context !is Activity) proxy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(proxy)
        }
    }

    /** 没有人在等（进程被系统回收过）时直接 [release] */
    internal fun deliver(id: Int, resultCode: Int, data: Intent?, release: () -> Unit) {
        val waiting = pending.remove(id) ?: return release()
        waiting(resultCode, data, release)
    }
}

/** 透明代理页：启动目标 Intent，收到结果后回调，用完再关闭 */
class ResultProxyActivity : Activity(), OffStackActivity {
    private var id = 0
    private var delivered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getIntExtra(EXTRA_ID, 0)
        if (savedInstanceState != null) return // 进程内重建：等待结果
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<Intent>(EXTRA_INTENT)
        if (target == null) { finishWith(RESULT_CANCELED, null); return }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(target, REQUEST)
        } catch (e: Exception) {
            finishWith(RESULT_FIRST_USER, null) // 没有能处理的 App
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST) finishWith(resultCode, data)
    }

    override fun onDestroy() {
        if (!delivered && isFinishing) HostResults.deliver(id, RESULT_CANCELED, null) {}
        super.onDestroy()
    }

    private fun finishWith(resultCode: Int, data: Intent?) {
        delivered = true
        HostResults.deliver(id, resultCode, data) { runOnUiThread(::close) }
    }

    private fun close() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_ID = "carai.result.id"
        const val EXTRA_INTENT = "carai.result.intent"
        private const val REQUEST = 0xCA1
    }
}
