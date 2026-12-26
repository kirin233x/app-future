package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp

/** 异常 / 空页面的类型：决定默认图标与文案 */
enum class ExceptionType(internal val icon: IconData, private val titleOf: () -> String, private val descriptionOf: () -> String) {
    EMPTY(AppIcons.EMPTY, { i18n("ui_empty") }, { "" }),
    NO_RESULT(AppIcons.SEARCH, { i18n("ui_no_result") }, { i18n("ui_no_result_hint") }),
    ERROR(AppIcons.ALERT, { i18n("ui_load_failed") }, { i18n("ui_error_hint") }),
    NO_NETWORK(AppIcons.NO_NETWORK, { i18n("ui_no_network") }, { i18n("ui_no_network_hint") }),
    NO_PERMISSION(AppIcons.LOCK, { i18n("ui_no_permission") }, { i18n("ui_no_permission_hint") }),
    NO_LOCATION(AppIcons.LOCATION, { i18n("ui_no_location") }, { i18n("ui_no_location_hint") }),
    MAINTENANCE(AppIcons.WRENCH, { i18n("ui_maintenance") }, { i18n("ui_maintenance_hint") }),
    ;

    internal val title: String get() = titleOf()
    internal val description: String get() = descriptionOf()
}

/**
 * 空 / 错误 / 无网络 / 无权限等整块占位：图标、标题、说明、操作按钮，全部居中。
 * ```
 * ExceptionView(ExceptionType.NO_NETWORK, actionText = "重新加载", onAction = { reload() })
 * ```
 * @param extra 按钮位置的自定义内容，传了就不显示默认按钮
 */
@Composable
fun ExceptionView(
    type: ExceptionType,
    modifier: Modifier = Modifier,
    title: String = type.title,
    description: String = type.description,
    icon: IconData = type.icon,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = AppDimens.space6, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ExceptionArt(icon, if (type == ExceptionType.EMPTY || type == ExceptionType.NO_RESULT) AppColors.textSecondary else AppColors.brand)
        Text(
            title, Modifier.padding(top = AppDimens.space4),
            style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        )
        if (description.isNotEmpty()) Text(
            description, Modifier.padding(top = AppDimens.space1).widthIn(max = 260.dp),
            style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.5f, color = AppColors.textSecondary, textAlign = TextAlign.Center),
        )
        when {
            extra != null -> Box(Modifier.padding(top = AppDimens.space5)) { extra() }
            actionText != null && onAction != null -> AppButton(actionText, Modifier.padding(top = AppDimens.space5).width(140.dp), variant = ButtonVariant.Secondary, onClick = onAction)
        }
    }
}

/** 图标坐在两层柔和的圆上，四周点缀几个小圆，不需要图片资源也不显得空 */
@Composable
private fun ExceptionArt(icon: IconData, tint: Color) {
    Box(Modifier.size(120.dp, 104.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(104.dp).clip(CircleShape).background(tint.copy(alpha = 0.06f)))
        Box(Modifier.size(76.dp).clip(CircleShape).background(tint.copy(alpha = 0.10f)))
        AppIcon(icon, size = 36.dp, tint = tint)
        Dot(48, -34, 8, tint.copy(alpha = 0.28f))
        Dot(-52, 20, 6, tint.copy(alpha = 0.22f))
        Dot(-40, -36, 4, tint.copy(alpha = 0.34f))
        Dot(44, 34, 5, tint.copy(alpha = 0.20f))
    }
}

@Composable
private fun Dot(x: Int, y: Int, size: Int, color: Color) =
    Box(Modifier.offset(x.dp, y.dp).size(size.dp).clip(CircleShape).background(color))

/** 错误 → 该显示哪种占位 */
internal fun AppError.exceptionType(): ExceptionType = when (this) {
    is AppError.Network -> ExceptionType.NO_NETWORK
    is AppError.PermissionDenied, is AppError.Unauthorized -> ExceptionType.NO_PERMISSION
    else -> ExceptionType.ERROR
}
