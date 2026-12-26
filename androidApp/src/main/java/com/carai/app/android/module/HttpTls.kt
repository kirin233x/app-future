package com.carai.app.android.module

import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** 按域名的证书校验：额外信任的证书（自签名 / 内部 CA）和公钥固定。没有配置的域名用系统默认校验 */
internal object HttpTls {
    private val clients = ConcurrentHashMap<List<String>, OkHttpClient>()

    /** [certificates] PEM 文本，[pins] `sha256/<Base64>`；同样的配置复用同一个客户端 */
    fun client(base: OkHttpClient, host: String, certificates: List<String>, pins: List<String>): OkHttpClient =
        clients.getOrPut(listOf(host) + certificates + pins) {
            base.newBuilder().apply {
                if (certificates.isNotEmpty()) trust(base, host, certificates)
                if (pins.isNotEmpty()) certificatePinner(CertificatePinner.Builder().add(host, *pins.toTypedArray()).build())
            }.build()
        }

    /** 不校验证书和域名。正式包里 [trustEverything] 为 null，照常校验 */
    fun unverified(base: OkHttpClient): OkHttpClient {
        val trust = trustEverything() ?: return base
        return clients.getOrPut(listOf("*")) {
            base.newBuilder().sslSocketFactory(sslContext(trust).socketFactory, trust).hostnameVerifier { _, _ -> true }.build()
        }
    }

    private fun sslContext(trust: X509TrustManager) = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }

    private fun OkHttpClient.Builder.trust(base: OkHttpClient, host: String, certificates: List<String>) {
        val system = trustManager(null)
        val extra = trustManager(KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            val factory = CertificateFactory.getInstance("X.509")
            certificates.flatMap { factory.generateCertificates(it.trim().byteInputStream()) }.forEachIndexed { i, c -> setCertificateEntry("ca$i", c) }
        })
        val either = EitherTrustManager(system, extra)
        sslSocketFactory(sslContext(either).socketFactory, either)
        // 重定向到别的域名时，额外的证书不算数
        hostnameVerifier { name, session ->
            base.hostnameVerifier.verify(name, session) && (name.equals(host, ignoreCase = true) || system.trusts(session.peerCertificates.map { it as X509Certificate }))
        }
    }

    private fun X509TrustManager.trusts(chain: List<X509Certificate>) = try {
        checkServerTrusted(chain.toTypedArray(), chain[0].publicKey.algorithm)
        true
    } catch (_: CertificateException) {
        false
    }

    private fun trustManager(keyStore: KeyStore?): X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keyStore) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()

    /** 系统信任或在额外证书里，满足一个即可 */
    private class EitherTrustManager(private val system: X509TrustManager, private val extra: X509TrustManager) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = try {
            system.checkServerTrusted(chain, authType)
        } catch (_: CertificateException) {
            extra.checkServerTrusted(chain, authType)
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + extra.acceptedIssuers
    }
}
