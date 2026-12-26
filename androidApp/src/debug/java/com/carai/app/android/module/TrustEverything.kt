package com.carai.app.android.module

import android.annotation.SuppressLint
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** 接受任何证书。只编进调试包：正式包里连这段代码都没有，应用市场的安全扫描也不会报 */
@SuppressLint("CustomX509TrustManager")
internal fun trustEverything(): X509TrustManager? = object : X509TrustManager {
    @SuppressLint("TrustAllX509TrustManager")
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit

    @SuppressLint("TrustAllX509TrustManager")
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
