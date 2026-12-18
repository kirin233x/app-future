package com.carai.app.core.crypto

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Codec

enum class AesMode(val id: String) {
    /** 推荐：带认证，输出 = 密文 ‖ 16 字节 tag，iv 12 字节 */
    GCM("gcm"),
    /** 兼容老接口：PKCS7 填充，iv 16 字节 */
    CBC("cbc"),
}

/**
 * 对称 / 非对称加密的原生实现（SPI）：uikit 的 NativeCipherService → 原生 KRCryptoModule
 * （Android javax.crypto / iOS CryptoKit + CommonCrypto + Security / 鸿蒙 cryptoFramework）。
 * 入参出参都是原始字节；失败抛 [CryptoException]。
 */
interface CipherService {
    fun aesEncrypt(mode: AesMode, key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray
    fun aesDecrypt(mode: AesMode, key: ByteArray, iv: ByteArray, cipher: ByteArray): ByteArray

    /** RSA/ECB/PKCS1Padding 公钥加密；publicKey 为 X.509 SubjectPublicKeyInfo DER */
    fun rsaEncrypt(publicKey: ByteArray, plain: ByteArray): ByteArray

    /** 密码学安全随机数 */
    fun randomBytes(size: Int): ByteArray
}

class CryptoException(message: String) : Exception(message)

/**
 * 加解密门面。字符串入参按 UTF-8，二进制结果用 Base64 表示。
 * ```
 * val key = crypto.generateAesKey()                       // Base64，256 位
 * val enc = crypto.aesGcmEncrypt("hello", key)            // Base64(iv ‖ 密文 ‖ tag)
 * val dec = crypto.aesGcmDecrypt(enc.getOrThrow, key)     // "hello"
 * val pwd = crypto.rsaEncrypt("123456", serverPublicKeyPem)
 * Digest.sha256Hex("abc") / Digest.hmacSha256Hex(secret, body)   // 摘要见 Digest
 * ```
 */
class Crypto(private val cipher: CipherService) {

    fun randomBytes(size: Int): ByteArray = cipher.randomBytes(size)

    /** 生成 AES 密钥（Base64），bits = 128 / 192 / 256 */
    fun generateAesKey(bits: Int = 256): String = Codec.base64Encode(cipher.randomBytes(bits / 8))

    /** AES-GCM 加密，随机 12 字节 iv 拼在密文前：Base64(iv ‖ ciphertext ‖ tag) */
    fun aesGcmEncrypt(plain: String, keyBase64: String): AppResult<String> = run {
        val iv = cipher.randomBytes(12)
        val out = cipher.aesEncrypt(AesMode.GCM, Codec.base64Decode(keyBase64), iv, plain.encodeToByteArray())
        Codec.base64Encode(iv + out)
    }

    fun aesGcmDecrypt(encryptedBase64: String, keyBase64: String): AppResult<String> = run {
        val all = Codec.base64Decode(encryptedBase64)
        if (all.size < 12 + 16) throw CryptoException("密文长度不正确")
        cipher.aesDecrypt(AesMode.GCM, Codec.base64Decode(keyBase64), all.copyOfRange(0, 12), all.copyOfRange(12, all.size))
            .decodeToString()
    }

    /** AES-CBC/PKCS7（与服务端约定固定 iv 时用），结果 Base64 */
    fun aesCbcEncrypt(plain: String, keyBase64: String, ivBase64: String): AppResult<String> = run {
        Codec.base64Encode(cipher.aesEncrypt(AesMode.CBC, Codec.base64Decode(keyBase64), Codec.base64Decode(ivBase64), plain.encodeToByteArray()))
    }

    fun aesCbcDecrypt(encryptedBase64: String, keyBase64: String, ivBase64: String): AppResult<String> = run {
        cipher.aesDecrypt(AesMode.CBC, Codec.base64Decode(keyBase64), Codec.base64Decode(ivBase64), Codec.base64Decode(encryptedBase64))
            .decodeToString()
    }

    /** RSA 公钥加密（PKCS1 填充），publicKey 支持 PEM 或纯 Base64 的 X.509 公钥；结果 Base64 */
    fun rsaEncrypt(plain: String, publicKey: String): AppResult<String> = run {
        Codec.base64Encode(cipher.rsaEncrypt(Pem.decode(publicKey), plain.encodeToByteArray()))
    }

    private inline fun run(block: () -> String): AppResult<String> = try {
        AppResult.Success(block())
    } catch (e: Throwable) {
        AppResult.Failure(AppError.Platform("crypto", "加解密失败：${e.message}"))
    }
}

/** PEM / DER 工具 */
object Pem {
    /** 去掉 -----BEGIN ...----- 头尾与空白，返回 DER 字节 */
    fun decode(pemOrBase64: String): ByteArray =
        Codec.base64Decode(pemOrBase64.lines().filterNot { it.startsWith("-----") }.joinToString("").filterNot { it.isWhitespace() })

    /**
     * X.509 SubjectPublicKeyInfo → PKCS#1 RSAPublicKey（iOS SecKeyCreateWithData 需要 PKCS#1）。
     * 已经是 PKCS#1 时原样返回。
     */
    fun spkiToPkcs1(der: ByteArray): ByteArray {
        // SPKI: SEQUENCE { SEQUENCE { OID, NULL }, BIT STRING { 0x00, RSAPublicKey } }
        var p = 0
        fun readLen(): Int {
            val first = der[p++].toInt() and 0xFF
            if (first < 0x80) return first
            var len = 0
            repeat(first and 0x7F) { len = (len shl 8) or (der[p++].toInt() and 0xFF) }
            return len
        }
        if (der.isEmpty() || der[p++].toInt() != 0x30) return der
        readLen()
        if (der[p].toInt() != 0x30) return der // 外层 SEQUENCE 后直接是 INTEGER → 已是 PKCS#1
        p++
        val algLen = readLen()
        p += algLen
        if (der[p++].toInt() != 0x03) return der
        val bitLen = readLen()
        p++ // unused bits
        return der.copyOfRange(p, p + bitLen - 1)
    }
}

/** JVM 单测用：未接原生时调用即报错 */
object UnsupportedCipherService : CipherService {
    override fun aesEncrypt(mode: AesMode, key: ByteArray, iv: ByteArray, plain: ByteArray) = throw CryptoException("no native cipher")
    override fun aesDecrypt(mode: AesMode, key: ByteArray, iv: ByteArray, cipher: ByteArray) = throw CryptoException("no native cipher")
    override fun rsaEncrypt(publicKey: ByteArray, plain: ByteArray) = throw CryptoException("no native cipher")
    override fun randomBytes(size: Int): ByteArray = kotlin.random.Random.nextBytes(size)
}
