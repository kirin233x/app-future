package com.carai.app.android.module

import android.app.Application
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket
import kotlin.concurrent.thread

/** 真的起一个自签名证书的 HTTPS 服务来连。证书每次现场生成，仓库里不放私钥 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HttpTlsTest {
    private val dir: File = Files.createTempDirectory("tls").toFile()
    private val base = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
    private val server = Server(File(dir, "a.p12"))
    private val other = Server(File(dir, "b.p12"))

    private class Server(file: File) {
        private val store: KeyStore
        private val socket: SSLServerSocket
        val port get() = socket.localPort

        init {
            val tool = File(System.getProperty("java.home"), "bin/keytool").path
            val made = ProcessBuilder(
                tool, "-genkeypair", "-alias", "s", "-keyalg", "RSA", "-keysize", "2048", "-storetype", "PKCS12", "-keystore", file.path,
                "-storepass", PASS, "-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-validity", "2",
            ).redirectErrorStream(true).start()
            val output = made.inputStream.bufferedReader().readText()
            check(made.waitFor() == 0) { output }
            store = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, PASS.toCharArray()) } }
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, PASS.toCharArray()) }
            val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
            socket = context.serverSocketFactory.createServerSocket(0, 10, InetAddress.getByName("localhost")) as SSLServerSocket
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    // 客户端拒绝证书时握手会失败，继续等下一个连接
                    runCatching {
                        socket.accept().use { s ->
                            val reader = s.getInputStream().bufferedReader()
                            while (reader.readLine().orEmpty().isNotEmpty()) Unit
                            s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
                        }
                    }
                }
            }
        }

        private val cert get() = store.getCertificate("s")
        val pem get() = "-----BEGIN CERTIFICATE-----\n${Base64.getMimeEncoder().encodeToString(cert.encoded)}\n-----END CERTIFICATE-----"
        val pin get() = "sha256/" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded))
        fun close() = socket.close()
    }

    @After
    fun tearDown() {
        server.close()
        other.close()
        dir.deleteRecursively()
    }

    private fun get(client: OkHttpClient, port: Int = server.port) =
        client.newCall(Request.Builder().url("https://localhost:$port/").build()).execute().use { it.code }

    @Test
    fun selfSignedNeedsItsCertificate() {
        assertThrows(SSLException::class.java) { get(base) }
        assertEquals(200, get(HttpTls.client(base, "localhost", listOf(server.pem), emptyList())))
        assertThrows(SSLException::class.java) { get(HttpTls.client(base, "localhost", listOf(other.pem), emptyList())) }
        assertEquals(200, get(HttpTls.client(base, "localhost", listOf(other.pem, server.pem), emptyList())))
    }

    @Test
    fun pinsAreCheckedOnTopOfTrust() {
        assertEquals(200, get(HttpTls.client(base, "localhost", listOf(server.pem), listOf(other.pin, server.pin))))
        assertThrows(SSLException::class.java) { get(HttpTls.client(base, "localhost", listOf(server.pem), listOf(other.pin))) }
        assertThrows(SSLException::class.java) { get(HttpTls.client(base, "localhost", emptyList(), listOf(server.pin))) }
    }

    /** 调试包：什么证书都能连，但不影响没开跳过的客户端 */
    @Test
    fun unverifiedAcceptsAnythingAndIsIsolated() {
        assertEquals(200, get(HttpTls.unverified(base)))
        assertEquals(200, get(HttpTls.unverified(base), other.port))
        assertThrows(SSLException::class.java) { get(base) }
    }

    @Test
    fun extraCertificateIsNotTrustedForOtherHosts() {
        assertThrows(SSLException::class.java) { get(HttpTls.client(base, "inner.x.com", listOf(server.pem), emptyList())) }
    }

    private companion object {
        const val PASS = "changeit"
    }
}
