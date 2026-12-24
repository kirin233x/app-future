package com.carai.app.ui.order

import com.carai.app.ui.common.rememberLeaveGuard
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.map
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.order.Address
import com.carai.app.domain.order.Recipient
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.overlay.keyboardPadding
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 收货地址簿。参数：pick=1 时点一条把地址 id 交回上一页，否则点一条进入编辑 */
@Page(Pages.ADDRESSES)
internal class AddressesPage : AppPage() {
    @Composable
    override fun Content() {
        val pick = params.optInt("pick") == 1
        val scope = rememberSafeScope()
        val list = rememberResource(Unit) { graph.addressRepository.list() }
        fun edit(id: String) = scope.launch {
            val saved = Router.pushForResult<String>(Pages.ADDRESS_EDIT, mapOf("id" to id))
            // 选地址时新增的，直接用它
            if (pick && id.isEmpty() && saved != null) Router.back(saved) else list.reload()
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(if (pick) "选择收货地址" else "收货地址", topInset)
            Box(Modifier.weight(1f)) {
                StateView(list.loadState, onRetry = list::reload) {
                    val items = list.value.orEmpty()
                    if (items.isEmpty()) EmptyView("还没有收货地址", icon = AppIcons.LOCATION)
                    else LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(items, key = { it.id }) { a -> AddressCard(a, { if (pick) Router.back(a.id) else edit(a.id) }) { edit(a.id) } }
                    }
                }
            }
            BottomActionBar(bottomInset) { AppButton("新增地址", Modifier.fillMaxWidth()) { edit("") } }
        }
    }
}

@Composable
private fun AddressCard(address: Address, onClick: () -> Unit, onEdit: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    BodyText("${address.recipient.name}  ${address.recipient.phone}", maxLines = 1)
                    if (address.isDefault) Tag("默认")
                }
                HintText(address.recipient.address)
            }
            AppIconButton(AppIcons.EDIT, "编辑地址", onClick = onEdit)
        }
    }
}

/** 新增 / 编辑地址。参数：id 可选。保存后把地址 id 交回上一页 */
@Page(Pages.ADDRESS_EDIT)
internal class AddressEditPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val saved = rememberResource(id) { graph.addressRepository.list().map { l -> l.firstOrNull { it.id == id } ?: Address() } }
        var dirty by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg).keyboardPadding()) {
            AppTopBar(if (id.isEmpty()) "新增地址" else "编辑地址", topInset, onBack = rememberLeaveGuard(dirty))
            StateView(saved.loadState, onRetry = saved::reload) { saved.value?.let { a -> Form(a) { dirty = it } } }
        }
    }

    @Composable
    private fun Form(initial: Address, onDirty: (Boolean) -> Unit) {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        var to by remember { mutableStateOf(initial.recipient) }
        var isDefault by remember { mutableStateOf(initial.isDefault) }
        fun set(r: Recipient) { to = r }
        LaunchedEffect(to, isDefault) { onDirty(to != initial.recipient || isDefault != initial.isDefault) }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                item {
                    AppCard {
                        AppTextField(to.name, { set(to.copy(name = it)) }, "姓名", maxLength = 20)
                        AppTextField(to.phone, { set(to.copy(phone = it)) }, "手机号", maxLength = 11, keyboardType = KeyboardType.Number)
                        AppTextArea(to.address, { set(to.copy(address = it)) }, "省市区、街道、门牌号", maxLength = 100, minHeight = 64.dp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BodyText("设为默认地址", Modifier.weight(1f))
                            AppSwitch(isDefault, { isDefault = it })
                        }
                    }
                }
                if (initial.id.isNotEmpty()) item {
                    AppButton("删除地址", Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) {
                        scope.launch {
                            if (!overlay.confirm("删除这个地址？", confirmText = "删除")) return@launch
                            overlay.withLoading { graph.addressRepository.delete(initial.id) }.onSuccess { Router.back() }.onFailure { overlay.toast(it.userMessage) }
                        }
                    }
                }
            }
            BottomActionBar(bottomInset) {
                AppButton("保存", Modifier.fillMaxWidth()) {
                    scope.launch {
                        overlay.withLoading { graph.saveAddress(Address(initial.id, to, isDefault)) }.onSuccess { Router.back(it.id) }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
            }
        }
    }
}
