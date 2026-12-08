package com.carai.demo.android

import android.app.Application
import com.carai.demo.android.adapter.KRImageAdapter
import com.carai.demo.android.adapter.KRLogAdapter
import com.carai.demo.android.adapter.KRRouterAdapter
import com.carai.demo.android.adapter.KRThreadAdapter
import com.carai.demo.android.adapter.KRUncaughtExceptionHandlerAdapter
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager

class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Kuikly 要求宿主实现的适配器
        with(KuiklyRenderAdapterManager) {
            krImageAdapter = KRImageAdapter
            krLogAdapter = KRLogAdapter
            krUncaughtExceptionHandlerAdapter = KRUncaughtExceptionHandlerAdapter
            krRouterAdapter = KRRouterAdapter
            krThreadAdapter = KRThreadAdapter
        }
    }
}
