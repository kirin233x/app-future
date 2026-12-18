package com.carai.app.android.module

import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import com.tencent.mmkv.MMKV
import org.json.JSONArray
import org.json.JSONObject

/**
 * 共享层 KeyValueStore 的原生实现（MMKV）。
 * 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt），三端必须保持一致：
 * 参数 JSON `{id, key, type, value, default}`，返回值一律为 String。
 */
class KRKVModule : KuiklyRenderBaseModule() {

    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val args = if (params.isNullOrEmpty()) JSONObject() else JSONObject(params)
        val kv = mmkv(args.optString("id"))
        val key = args.optString("key")
        return when (method) {
            "get" -> get(kv, key, args.optString("type"), args.optString("default"))
            "put" -> {
                put(kv, key, args.optString("type"), args.optString("value"))
                ""
            }
            "contains" -> if (kv.containsKey(key)) "1" else "0"
            "remove" -> {
                kv.removeValueForKey(key)
                ""
            }
            "keys" -> JSONArray((kv.allKeys() ?: emptyArray()).toList()).toString()
            "clear" -> {
                kv.clearAll()
                ""
            }
            else -> super.call(method, params, callback)
        }
    }

    private fun get(kv: MMKV, key: String, type: String, default: String): String = when (type) {
        "string" -> kv.decodeString(key, default) ?: default
        "int" -> kv.decodeInt(key, default.toIntOrNull() ?: 0).toString()
        "long" -> kv.decodeLong(key, default.toLongOrNull() ?: 0L).toString()
        "bool" -> if (kv.decodeBool(key, default == "1")) "1" else "0"
        "double" -> kv.decodeDouble(key, default.toDoubleOrNull() ?: 0.0).toString()
        else -> default
    }

    private fun put(kv: MMKV, key: String, type: String, value: String) {
        when (type) {
            "string" -> kv.encode(key, value)
            "int" -> kv.encode(key, value.toIntOrNull() ?: 0)
            "long" -> kv.encode(key, value.toLongOrNull() ?: 0L)
            "bool" -> kv.encode(key, value == "1")
            "double" -> kv.encode(key, value.toDoubleOrNull() ?: 0.0)
        }
    }

    private fun mmkv(id: String): MMKV =
        if (id.isEmpty()) MMKV.defaultMMKV() else MMKV.mmkvWithID(id)

    companion object {
        const val MODULE_NAME = "KRKVModule"
    }
}
