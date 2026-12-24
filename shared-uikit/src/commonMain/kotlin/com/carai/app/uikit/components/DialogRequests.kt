package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.overlay.reportKeyboard
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.graphics.SolidColor
import com.tencent.kuikly.compose.ui.platform.LocalSoftwareKeyboardController
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.core.views.LengthLimitType

/** `overlay.confirm` 的参数 */
data class ConfirmSpec(
    val title: String,
    val message: String = "",
    val confirmText: String = UiStrings.now.ok,
    /** null = 只有一个按钮 */
    val cancelText: String? = UiStrings.now.cancel,
    /** 删除、解绑等不可恢复的操作，主按钮变红 */
    val destructive: Boolean = false,
    val onResult: (Boolean) -> Unit = {},
)

/** `overlay.prompt` 的参数。[validate] 返回错误文案时不关闭弹窗 */
data class PromptSpec(
    val title: String,
    val message: String = "",
    val initial: String = "",
    val placeholder: String = UiStrings.now.enter,
    val maxLength: Int = 50,
    val confirmText: String = UiStrings.now.ok,
    /** 允许提交空内容（用来清空已填的值） */
    val allowEmpty: Boolean = false,
    val validate: (String) -> String? = { null },
)

@Composable
internal fun ConfirmRequestDialog(spec: ConfirmSpec, visible: Boolean, onResult: (Boolean) -> Unit, onHidden: () -> Unit) {
    val confirmStyle = if (spec.destructive) DialogActionStyle.DANGER else DialogActionStyle.PRIMARY
    AppDialog(
        visible, onDismiss = { onResult(false) }, title = spec.title, message = spec.message, onHidden = onHidden,
        actions = listOfNotNull(
            spec.cancelText?.let { DialogAction(it) { onResult(false) } },
            DialogAction(spec.confirmText, confirmStyle) { onResult(true) },
        ),
    )
}

@Composable
internal fun PromptRequestDialog(spec: PromptSpec, visible: Boolean, onResult: (String?) -> Unit, onHidden: () -> Unit) {
    var text by remember { mutableStateOf(spec.initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    AppDialog(
        visible, onDismiss = { onResult(null) }, title = spec.title, message = spec.message, dismissOnOutside = false, onHidden = onHidden,
        actions = listOf(
            DialogAction(UiStrings.current.cancel) { onResult(null) },
            DialogAction(spec.confirmText, DialogActionStyle.PRIMARY, enabled = spec.allowEmpty || text.isNotBlank()) {
                error = spec.validate(text)
                if (error == null) onResult(text)
            },
        ),
    ) {
        LaunchedEffect(visible) { if (visible) focus.requestFocus() else keyboard?.hide() }
        Box(
            Modifier.padding(top = AppDimens.space2).fillMaxWidth().height(AppDimens.buttonHeight)
                .clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg).padding(horizontal = AppDimens.space3),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text(spec.placeholder, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary))
            BasicTextField(
                text, { text = it; error = null }, Modifier.fillMaxWidth().focusRequester(focus).maxLength(spec.maxLength, LengthLimitType.CHARACTER).reportKeyboard(),
                singleLine = true, cursorBrush = SolidColor(AppColors.brand),
                textStyle = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary),
            )
        }
        error?.let { Text(it, Modifier.padding(horizontal = AppDimens.space1), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.danger)) }
    }
}
