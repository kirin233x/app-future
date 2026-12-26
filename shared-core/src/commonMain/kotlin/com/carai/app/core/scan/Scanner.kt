package com.carai.app.core.scan

import com.carai.app.core.i18n.tr
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import kotlinx.coroutines.CancellationException

class ScanException(val code: String, message: String) : Exception(message)

/** SPI：原生 KRScanModule 打开全屏扫码页，返回码的文本；用户取消返回 null，失败抛 [ScanException] */
interface CodeScanner {
    suspend fun scan(): String?
}

/** 扫到的内容。码是任何人都能印的，一律按不可信输入处理 */
sealed interface ScanContent {
    val raw: String

    /** 本 App 或网页链接：交给路由（只能打开对外开放的页面） */
    data class Link(override val raw: String) : ScanContent
    /** 车架号：绑车用 */
    data class Vin(override val raw: String) : ScanContent
    data class Text(override val raw: String) : ScanContent

    companion object {
        // VIN 固定 17 位，不含 I / O / Q
        private val VIN = Regex("^[A-HJ-NPR-Z0-9]{17}$")
        private val LINK = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.+")

        fun parse(raw: String): ScanContent {
            val text = raw.trim()
            return when {
                LINK.matches(text) -> Link(text)
                VIN.matches(text.uppercase()) -> Vin(text.uppercase())
                else -> Text(text)
            }
        }
    }
}

/**
 * 扫码门面：先申请相机权限，再打开扫码页。用户取消返回 `AppError.Cancelled`。
 * ```
 * core.scanner.scan().onSuccess { when (it) { is ScanContent.Link -> openLink(it.raw); ... } }
 * ```
 */
class ScanService(private val scanner: CodeScanner, private val permissions: PermissionManager) {
    suspend fun scan(): AppResult<ScanContent> {
        val granted = permissions.require(Permission.CAMERA)
        if (granted is AppResult.Failure) return granted
        return try {
            val text = scanner.scan()?.takeIf { it.isNotBlank() } ?: return AppResult.Failure(AppError.Cancelled())
            AppResult.Success(text).map(ScanContent::parse)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ScanException) {
            AppResult.Failure(AppError.Platform(e.code, e.message ?: tr("扫码失败", "Couldn't scan")))
        } catch (e: Throwable) {
            AppResult.Failure(AppError.Unknown(e.message ?: tr("扫码失败", "Couldn't scan"), e))
        }
    }
}

class FakeCodeScanner(var result: String? = "carai://home?tab=service") : CodeScanner {
    override suspend fun scan(): String? = result
}
