package com.carai.app.core.secure

import com.carai.app.core.storage.KeyValueStore

/**
 * SPI：系统级安全存储，只放少量敏感小数据（登录令牌、数据库密钥、数字钥匙凭证）。原生 KRSecureModule：
 * Android 用 Keystore 里的 AES 密钥加密后落盘，iOS 用 Keychain，鸿蒙用关键资产存储（Asset Store）。
 *
 * 同步调用，单次几毫秒到几十毫秒：启动时读一次放内存，不要在列表、动画里反复读。
 */
interface SecureStore {
    /** 不存在、或系统密钥失效（换锁屏密码、系统升级）导致解不开时返回 null */
    fun get(key: String): String?
    /** 返回是否真正写入：个别机型的系统密钥库会失败，调用方要处理 */
    fun put(key: String, value: String): Boolean
    fun remove(key: String)
    fun clear()
}

/**
 * iOS 的 Keychain 不随卸载清除：重装后第一次启动要清空，否则新用户会看到上一位用户的登录态。
 * [marker] 是随卸载一起消失的普通 KV。
 */
class InstallAwareSecureStore(private val delegate: SecureStore, private val marker: KeyValueStore) : SecureStore {
    private var checked = false

    private fun store(): SecureStore {
        if (!checked) {
            checked = true
            if (!marker.getBoolean(KEY, false)) {
                delegate.clear()
                marker.putBoolean(KEY, true)
            }
        }
        return delegate
    }

    override fun get(key: String): String? = store().get(key)
    override fun put(key: String, value: String): Boolean = store().put(key, value)
    override fun remove(key: String) = store().remove(key)
    override fun clear() = store().clear()

    private companion object {
        const val KEY = "secure.installed"
    }
}

/** 单测 / 预览。[broken] = true 模拟系统密钥库不可用 */
class InMemorySecureStore(var broken: Boolean = false) : SecureStore {
    val data = HashMap<String, String>()
    override fun get(key: String): String? = if (broken) null else data[key]
    override fun put(key: String, value: String): Boolean = !broken.also { if (!it) data[key] = value }
    override fun remove(key: String) { data.remove(key) }
    override fun clear() = data.clear()
}
