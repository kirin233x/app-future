package com.carai.app.core.storage

import com.carai.app.core.json.AppJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** 存取 @Serializable 对象（以 JSON 字符串存储）。解析失败返回 null。 */
inline fun <reified T> KeyValueStore.getObject(key: String, json: Json = AppJson): T? =
    getObject(key, serializer<T>(), json)

inline fun <reified T> KeyValueStore.putObject(key: String, value: T, json: Json = AppJson) =
    putObject(key, value, serializer<T>(), json)

fun <T> KeyValueStore.getObject(key: String, serializer: KSerializer<T>, json: Json = AppJson): T? {
    val text = getString(key) ?: return null
    return try {
        json.decodeFromString(serializer, text)
    } catch (_: Throwable) {
        null
    }
}

fun <T> KeyValueStore.putObject(key: String, value: T, serializer: KSerializer<T>, json: Json = AppJson) =
    putString(key, json.encodeToString(serializer, value))

/*
 * 属性委托，适合 Settings 类：
 * class UserPrefs(kv: KeyValueStore) {
 *     var darkMode by kv.boolean("dark_mode", false)
 *     var lastTab by kv.int("last_tab", 0)
 * }
 */
fun KeyValueStore.string(key: String, default: String = ""): ReadWriteProperty<Any?, String> = delegate(
    { getString(key) ?: default }, { putString(key, it) },
)

fun KeyValueStore.nullableString(key: String): ReadWriteProperty<Any?, String?> = delegate(
    { getString(key) }, { if (it == null) remove(key) else putString(key, it) },
)

fun KeyValueStore.int(key: String, default: Int = 0): ReadWriteProperty<Any?, Int> = delegate(
    { getInt(key, default) }, { putInt(key, it) },
)

fun KeyValueStore.long(key: String, default: Long = 0L): ReadWriteProperty<Any?, Long> = delegate(
    { getLong(key, default) }, { putLong(key, it) },
)

fun KeyValueStore.boolean(key: String, default: Boolean = false): ReadWriteProperty<Any?, Boolean> = delegate(
    { getBoolean(key, default) }, { putBoolean(key, it) },
)

fun KeyValueStore.double(key: String, default: Double = 0.0): ReadWriteProperty<Any?, Double> = delegate(
    { getDouble(key, default) }, { putDouble(key, it) },
)

private inline fun <T> delegate(crossinline get: () -> T, crossinline set: (T) -> Unit) =
    object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = get()
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = set(value)
    }
