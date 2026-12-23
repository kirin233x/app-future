package com.carai.app.android

import android.app.Application
import com.carai.app.android.adapter.KRImageAdapter
import com.carai.app.android.adapter.KRLogAdapter
import com.carai.app.android.adapter.KRRouterAdapter
import com.carai.app.android.adapter.KRThreadAdapter
import com.carai.app.android.adapter.KRUncaughtExceptionHandlerAdapter
import com.carai.app.android.crash.CrashCatcher
import com.carai.app.android.host.HostRuntime
import com.carai.app.android.view.KRVideoAdapter
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager
import com.tencent.mmkv.MMKV

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 最先安装：后面任何一步初始化崩溃都要有记录
        CrashCatcher.install(this)
        // 原生 SDK 初始化放这里（MMKV 必须在任何 Kuikly 页面之前初始化）
        MMKV.initialize(this)
        // Kuikly 要求宿主实现的适配器
        with(KuiklyRenderAdapterManager) {
            krImageAdapter = KRImageAdapter(this@MainApplication)
            krLogAdapter = KRLogAdapter
            krUncaughtExceptionHandlerAdapter = KRUncaughtExceptionHandlerAdapter
            krRouterAdapter = KRRouterAdapter
            krThreadAdapter = KRThreadAdapter
            krVideoViewAdapter = KRVideoAdapter
        }
        // 共享层运行时：登录态 / 环境 / 埋点等在这里初始化一次，Kuikly 页面与原生页面共用（docs/guide/native-page.md）
        HostRuntime.start(this)
    }
}
