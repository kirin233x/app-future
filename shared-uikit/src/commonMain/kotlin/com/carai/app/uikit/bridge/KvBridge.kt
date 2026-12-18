package com.carai.app.uikit.bridge

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.KeyValueStoreFactory
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * KV 的 Kuikly 自定义 Module，原生侧由 MMKV 实现：
 * - Android: androidApp/src/main/java/com/carai/app/android/module/KRKVModule.kt
 * - iOS:     iosApp/iosApp/Modules/KRKVModule.m
 * - 鸿蒙:    ohosApp/entry/src/main/ets/kuikly/modules/KRKVModule.ets
 *
 * 协议：同步调用，参数 JSON `{id, key, type, value, default}`，返回值一律是字符串。
 * 修改协议时三端要一起改。
 */
class KvModule : Module() {
    override fun moduleName(): String = MODULE_NAME

    fun call(method: String, id: String, build: JSONObject.() -> Unit = {}): String =
        syncToNativeMethod(method, JSONObject().apply { put("id", id); build() }, null)

    companion object {
        const val MODULE_NAME = "KRKVModule"
        const val GET = "get"
        const val PUT = "put"
        const val CONTAINS = "contains"
        const val REMOVE = "remove"
        const val KEYS = "keys"
        const val CLEAR = "clear"

        const val T_STRING = "string"
        const val T_INT = "int"
        const val T_LONG = "long"
        const val T_BOOL = "bool"
        const val T_DOUBLE = "double"
    }
}

/** MMKV 支持的 [KeyValueStore]。每次调用同步走到原生，MMKV 本身是内存映射，开销很小。 */
class KuiklyKeyValueStore(override val id: String) : KeyValueStore {
    private val module: KvModule get() = KuiklyPlatform.module(KvModule.MODULE_NAME)

    private fun get(key: String, type: String, default: String): String =
        module.call(KvModule.GET, id) { put("key", key); put("type", type); put("default", default) }

    private fun put(key: String, type: String, value: String) {
        module.call(KvModule.PUT, id) { put("key", key); put("type", type); put("value", value) }
    }

    override fun getString(key: String): String? =
        if (contains(key)) get(key, KvModule.T_STRING, "") else null

    override fun putString(key: String, value: String) = put(key, KvModule.T_STRING, value)

    override fun getInt(key: String, default: Int): Int = get(key, KvModule.T_INT, default.toString()).toIntOrNull() ?: default
    override fun putInt(key: String, value: Int) = put(key, KvModule.T_INT, value.toString())

    override fun getLong(key: String, default: Long): Long = get(key, KvModule.T_LONG, default.toString()).toLongOrNull() ?: default
    override fun putLong(key: String, value: Long) = put(key, KvModule.T_LONG, value.toString())

    override fun getBoolean(key: String, default: Boolean): Boolean =
        when (get(key, KvModule.T_BOOL, if (default) "1" else "0")) {
            "1", "true" -> true
            "0", "false" -> false
            else -> default
        }

    override fun putBoolean(key: String, value: Boolean) = put(key, KvModule.T_BOOL, if (value) "1" else "0")

    override fun getDouble(key: String, default: Double): Double =
        get(key, KvModule.T_DOUBLE, default.toString()).toDoubleOrNull() ?: default

    override fun putDouble(key: String, value: Double) = put(key, KvModule.T_DOUBLE, value.toString())

    override fun contains(key: String): Boolean = module.call(KvModule.CONTAINS, id) { put("key", key) } == "1"

    override fun remove(key: String) {
        module.call(KvModule.REMOVE, id) { put("key", key) }
    }

    override fun keys(): Set<String> {
        val raw = module.call(KvModule.KEYS, id)
        if (raw.isBlank()) return emptySet()
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNullTo(LinkedHashSet()) { arr.optString(it) }
    }

    override fun clear() {
        module.call(KvModule.CLEAR, id)
    }
}

class KuiklyKeyValueStoreFactory : KeyValueStoreFactory {
    override fun open(id: String): KeyValueStore = KuiklyKeyValueStore(id)
}
