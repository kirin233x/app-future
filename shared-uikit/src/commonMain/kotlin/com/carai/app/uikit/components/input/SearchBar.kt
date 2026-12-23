package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.AnimatedVisibility
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.animation.expandHorizontally
import com.tencent.kuikly.compose.animation.fadeIn
import com.tencent.kuikly.compose.animation.fadeOut
import com.tencent.kuikly.compose.animation.shrinkHorizontally
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.platform.LocalFocusManager
import com.tencent.kuikly.compose.ui.text.input.ImeAction
import com.tencent.kuikly.compose.ui.text.style.TextOverflow

/**
 * 搜索框。
 * - 首页顶部的「假搜索框」：给 [onClick]，只读，点击跳搜索页
 * - 真正输入：给 [onSearch]（键盘「搜索」键）；给 [onCancel] 时，聚焦或有内容会从右侧滑出「取消」
 * ```
 * SearchBar(q, { q = it }, placeholder = "搜索帖子", onSearch = { search(q) }, onCancel = { q = "" })
 * ```
 */
@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = UiStrings.current.search,
    onClick: (() -> Unit)? = null,
    onSearch: ((String) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    autoFocus: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    if (autoFocus && onClick == null) LaunchedEffect(Unit) { requester.requestFocus() }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .let { if (onClick != null) it.pressable(scale = 0.99f, onClick = onClick) else it.plainClick { requester.requestFocus() } }
                .height(AppDimens.buttonHeightM).clip(CircleShape).background(AppColors.subtleBg).padding(horizontal = AppDimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
        ) {
            AppIcon(AppIcons.SEARCH, size = AppDimens.iconS, tint = AppColors.textSecondary)
            if (onClick != null) {
                Text(value.ifEmpty { placeholder }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(AppFonts.caption, if (value.isEmpty()) AppColors.textHint else AppColors.textPrimary))
            } else {
                PlainTextField(
                    value, onValueChange, Modifier.weight(1f), placeholder, style = textStyle(AppFonts.caption),
                    imeAction = ImeAction.Search,
                    onImeAction = { focusManager.clearFocus(); onSearch?.invoke(value.trim()) },
                    focusRequester = requester, onFocusChange = { focused = it },
                )
                if (value.isNotEmpty()) ClearIcon { onValueChange("") }
            }
            trailing?.invoke()
        }
        if (onCancel != null) AnimatedVisibility(
            visible = focused || value.isNotEmpty(),
            enter = expandHorizontally(tween(AppMotion.NORMAL, easing = AppMotion.enter)) + fadeIn(tween(AppMotion.NORMAL)),
            exit = shrinkHorizontally(tween(AppMotion.NORMAL, easing = AppMotion.standard)) + fadeOut(tween(AppMotion.FAST)),
        ) {
            Text(
                UiStrings.current.cancel,
                Modifier.plainClick { focusManager.clearFocus(); onCancel() }.padding(start = AppDimens.space3, top = AppDimens.space2, bottom = AppDimens.space2),
                maxLines = 1,
                style = textStyle(AppFonts.body, AppColors.brand),
            )
        }
    }
}
