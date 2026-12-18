package com.carai.app.core.storage

/** 内存实现：单测、预览、平台能力未安装时的兜底。进程结束即丢失。 */
class InMemoryKeyValueStore(override val id: String = KvIds.DEFAULT) : KeyValueStore {
    private val map = LinkedHashMap<String, Any>()

    override fun getString(key: String): String? = map[key] as? String
    override fun putString(key: String, value: String) { map[key] = value }
    override fun getInt(key: String, default: Int): Int = map[key] as? Int ?: default
    override fun putInt(key: String, value: Int) { map[key] = value }
    override fun getLong(key: String, default: Long): Long = map[key] as? Long ?: default
    override fun putLong(key: String, value: Long) { map[key] = value }
    override fun getBoolean(key: String, default: Boolean): Boolean = map[key] as? Boolean ?: default
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
    override fun getDouble(key: String, default: Double): Double = map[key] as? Double ?: default
    override fun putDouble(key: String, value: Double) { map[key] = value }
    override fun contains(key: String): Boolean = map.containsKey(key)
    override fun remove(key: String) { map.remove(key) }
    override fun keys(): Set<String> = map.keys.toSet()
    override fun clear() = map.clear()
}

class InMemoryKeyValueStoreFactory : KeyValueStoreFactory {
    private val stores = HashMap<String, InMemoryKeyValueStore>()
    override fun open(id: String): KeyValueStore = stores.getOrPut(id) { InMemoryKeyValueStore(id) }
}
