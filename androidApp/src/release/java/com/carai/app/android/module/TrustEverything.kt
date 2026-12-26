package com.carai.app.android.module

import javax.net.ssl.X509TrustManager

/** 正式包不支持跳过证书校验，调试包的实现在 src/debug */
internal fun trustEverything(): X509TrustManager? = null
