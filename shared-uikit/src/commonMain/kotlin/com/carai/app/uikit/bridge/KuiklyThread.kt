package com.carai.app.uikit.bridge

/*
 * 标记「当前线程是 Kuikly 线程」：BasePage 的生命周期回调（一定跑在 Kuikly 线程）里调用 markKuiklyThread。
 * RoutingChannel 据此决定原生调用走 Kuikly 通道还是宿主通道。
 * 实现：Android 用 java.lang.ThreadLocal，iOS / 鸿蒙用 @ThreadLocal 对象。
 */
internal expect fun markKuiklyThread()

internal expect fun isKuiklyThread(): Boolean
