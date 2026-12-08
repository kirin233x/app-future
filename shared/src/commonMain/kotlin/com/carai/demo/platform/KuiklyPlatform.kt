package com.carai.demo.platform

import com.carai.genui.GenUiLog
import com.carai.genui.agent.HttpResult
import com.carai.genui.agent.LlmTransport
import com.tencent.kuikly.core.log.KLog
import com.tencent.kuikly.core.module.NetworkModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.timer.setTimeout

/** 用 Kuikly 的 NetworkModule 发请求：Android / iOS / 鸿蒙由各端渲染层实现，共享层无需网络库 */
class KuiklyLlmTransport(private val pager: Pager) : LlmTransport {
    override fun postJson(url: String, headers: Map<String, String>, body: String, callback: (HttpResult) -> Unit) {
        val module = pager.acquireModule<NetworkModule>(NetworkModule.MODULE_NAME)
        val headerJson = JSONObject().apply { headers.forEach { (k, v) -> put(k, v) } }
        val param = try {
            JSONObject(body)
        } catch (t: Throwable) {
            callback(HttpResult(false, "", "请求体序列化失败：${t.message}"))
            return
        }
        module.httpRequest(url, true, param, headerJson, null, 90) { data, success, errorMsg, response ->
            val status = response.statusCode?.let { " (HTTP $it)" } ?: ""
            callback(HttpResult(success, data.toString(), errorMsg + status))
        }
    }
}

/** 基于 Kuikly setTimeout 的调度，供车控状态机使用 */
fun kuiklyScheduler(pager: Pager): (Int, () -> Unit) -> Unit = { delayMs, block ->
    setTimeout(pager.pagerId, delayMs) { block() }
}

fun installKuiklyLog() {
    GenUiLog.sink = { level, tag, msg ->
        when (level) {
            "E" -> KLog.e("GenUI.$tag", msg)
            else -> KLog.i("GenUI.$tag", "[$level] $msg")
        }
    }
}
