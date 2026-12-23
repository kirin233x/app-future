package com.carai.app.android.preview

import android.content.Context
import com.tencent.mmkv.MMKV
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** MMKV 依赖 so，JVM 上跑不了：预览时换成内存实现 */
@Implements(MMKV::class)
class ShadowMMKV {
    private var map: MutableMap<String, Any> = mutableMapOf()

    @Implementation fun decodeString(key: String, d: String?): String? = map[key] as? String ?: d
    @Implementation fun decodeInt(key: String, d: Int): Int = map[key] as? Int ?: d
    @Implementation fun decodeLong(key: String, d: Long): Long = map[key] as? Long ?: d
    @Implementation fun decodeBool(key: String, d: Boolean): Boolean = map[key] as? Boolean ?: d
    @Implementation fun decodeDouble(key: String, d: Double): Double = map[key] as? Double ?: d
    @Implementation fun encode(key: String, v: String?): Boolean { if (v == null) map.remove(key) else map[key] = v; return true }
    @Implementation fun encode(key: String, v: Int): Boolean { map[key] = v; return true }
    @Implementation fun encode(key: String, v: Long): Boolean { map[key] = v; return true }
    @Implementation fun encode(key: String, v: Boolean): Boolean { map[key] = v; return true }
    @Implementation fun encode(key: String, v: Double): Boolean { map[key] = v; return true }
    @Implementation fun containsKey(key: String): Boolean = key in map
    @Implementation fun removeValueForKey(key: String) { map.remove(key) }
    @Implementation fun allKeys(): Array<String>? = map.keys.toTypedArray()
    @Implementation fun clearAll() { map.clear() }

    companion object {
        private val stores = mutableMapOf<String, MutableMap<String, Any>>()
        fun store(id: String) = stores.getOrPut(id) { mutableMapOf() }

        @JvmStatic @Implementation fun initialize(context: Context): String = ""
        @JvmStatic @Implementation fun defaultMMKV(): MMKV = mmkvWithID("default")
        @JvmStatic @Implementation fun mmkvWithID(id: String): MMKV =
            Shadow.newInstanceOf(MMKV::class.java).also { Shadow.extract<ShadowMMKV>(it).map = store(id) }
    }
}
