package com.carai.app.domain.upload

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.MultipartPart
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import kotlinx.serialization.Serializable

/** 图片用途，服务端据此决定审核规则、压缩规格和保存时长 */
enum class UploadScene(val id: String) { POST("post"), FEEDBACK("feedback"), AVATAR("avatar"), REVIEW("review"), WEB("web"), LOG("log") }

@Serializable
data class UploadedFile(val url: String)

interface UploadRepository {
    /** 上传一张本地图片，返回可访问的地址。[key] 幂等键，重传同一张时不变 */
    suspend fun image(path: String, scene: UploadScene, onProgress: (Float) -> Unit = {}, key: String = ""): AppResult<String>

    /** 上传日志文件，一次请求带上全部，返回一个地址 */
    suspend fun logs(paths: List<String>): AppResult<String>
}

class RemoteUploadRepository(private val http: HttpClient) : UploadRepository {
    override suspend fun image(path: String, scene: UploadScene, onProgress: (Float) -> Unit, key: String) =
        http.uploadFor<ApiEnvelope<UploadedFile>>("/files", listOf(MultipartPart.file("file", path), MultipartPart.field("scene", scene.id)), if (key.isEmpty()) emptyMap() else mapOf(IDEMPOTENCY_KEY_HEADER to key)) { onProgress(it.fraction) }
            .unwrap().map { it.url }

    override suspend fun logs(paths: List<String>) =
        http.uploadFor<ApiEnvelope<UploadedFile>>("/files", paths.map { MultipartPart.file("file", it) } + MultipartPart.field("scene", UploadScene.LOG.id))
            .unwrap().map { it.url }
}
