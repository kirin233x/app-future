package com.carai.app.core.storage

/**
 * 键值存储接口。生产实现是各端原生 MMKV（shared-ui-kuikly 的 KuiklyKeyValueStore → Kuikly 自定义 Module「KRKVModule」）。
 *
 * - 同一个 key 读写要用同一类型（MMKV 按类型编码，类型不一致读出来是错的）
 * - 适合配置、开关、token、小对象缓存；大数据 / 列表请用文件或数据库
 * - 调用是同步的，必须在 Kuikly 线程（页面代码、Compose 协程默认就在 Kuikly 线程）
 */
interface KeyValueStore {
    /** 存储实例 ID（对应 MMKV 的 mmapID），不同业务用不同 ID 隔离 */
    val id: String

    fun getString(key: String): String?
    fun putString(key: String, value: String)

    fun getInt(key: String, default: Int = 0): Int
    fun putInt(key: String, value: Int)

    fun getLong(key: String, default: Long = 0L): Long
    fun putLong(key: String, value: Long)

    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)

    fun getDouble(key: String, default: Double = 0.0): Double
    fun putDouble(key: String, value: Double)

    fun contains(key: String): Boolean
    fun remove(key: String)
    fun keys(): Set<String>
    fun clear()
}

/** 按 ID 打开存储实例（SPI，由平台层提供） */
fun interface KeyValueStoreFactory {
    fun open(id: String): KeyValueStore
}

/** 按设备存的，换账号也还在。属于某个账号的用 [AccountStores] */
object KvIds {
    /** 默认存储 */
    const val DEFAULT = "app_default"
    /** 登录态（退出登录时整体清空） */
    const val SESSION = "app_session"
    /** 用户设置 */
    const val SETTINGS = "app_settings"
    /** 业务数据缓存（CacheStore；「清除缓存」整体清空，不影响登录态和设置） */
    const val CACHE = "app_cache"
    /** 离线写队列、图片上传队列（不随「清除缓存」清空） */
    const val OFFLINE = "app_offline"
    /** 安全存储的安装标记（InstallAwareSecureStore） */
    const val SECURE_MARK = "app_secure_mark"
    /** 搜索历史（RecentList） */
    const val RECENT = "app_recent"
    /** 崩溃记录与面包屑（CrashReporter） */
    const val CRASH = "app_crash"
}
