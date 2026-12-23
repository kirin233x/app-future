package com.carai.app.android.module

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 安全存储 Module（同步）。协议见 docs/modules/bridge.md。
 * AES-256-GCM 密钥在 Android Keystore 里生成且不可导出，密文放 SharedPreferences（allowBackup=false，不会被备份到别的设备）。
 */
class KRSecureModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        val key = a.optString("key")
        val sp = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return when (method) {
            "get" -> read(key)?.let { ModuleSupport.ok("value" to it) } ?: ModuleSupport.fail("missing", "")
            "put" -> try {
                // commit：返回成功就必须已经落盘，否则进程被杀会丢登录态
                if (sp.edit().putString(key, encrypt(a.optString("value"))).commit()) ModuleSupport.ok() else ModuleSupport.fail("io", "write failed")
            } catch (e: Exception) {
                Log.w(TAG, "encrypt failed", e)
                ModuleSupport.fail("keystore", e.message.orEmpty())
            }
            "remove" -> { sp.edit().remove(key).apply(); ModuleSupport.ok() }
            "clear" -> { sp.edit().clear().apply(); ModuleSupport.ok() }
            else -> return super.call(method, params, callback)
        }.toString()
    }

    /** 密钥失效（系统升级、恢复出厂数据迁移）后永远解不开，删掉密文当作没有 */
    private fun read(key: String): String? {
        val sp = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val raw = sp.getString(key, null) ?: return null
        return try {
            decrypt(raw)
        } catch (e: Exception) {
            Log.w(TAG, "decrypt failed", e)
            sp.edit().remove(key).apply()
            null
        }
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val body = cipher.doFinal(text.toByteArray())
        return Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(raw: String): String {
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        return String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE))
    }

    private fun secretKey(): SecretKey = synchronized(KRSecureModule::class.java) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    companion object {
        const val MODULE_NAME = "KRSecureModule"
        private const val TAG = "KRSecureModule"
        private const val FILE = "carai_secure"
        private const val ALIAS = "carai.secure.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
    }
}
