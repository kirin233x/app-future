package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.domain.contract.Place
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 选一个地点：手机位置，或者搜索名称、地址。不给定位权限也能用。
 * 默认把 [Place] 交回上一页：`Router.pushForResult<Place>(Pages.PLACE_PICKER)`；参数 go=1 时选完直接导航或发送到车，q 直接搜索
 */
@Page(Pages.PLACE_PICKER)
internal class PlacePickerPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val navigateTo = rememberMapLauncher(graph)
        val places = graph.service.places
        val near = remember { places.recent() }
        val history = remember { graph.searchHistory("place") }
        val recent by history.items.collectAsState()
        var input by remember { mutableStateOf(params.optString("q")) }
        // 停下来不打字了才搜
        var keyword by remember { mutableStateOf("") }
        LaunchedEffect(input) {
            delay(if (input.isBlank()) 0 else TYPING_MS)
            keyword = input.trim()
        }
        val go = remember { params.optInt("go") == 1 }
        fun pick(place: Place) {
            if (keyword.isNotEmpty()) history.add(keyword)
            if (go) navigateTo(place) else Router.back(place)
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            Row(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(top = topInset.dp, end = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(AppIcons.BACK, i18n("search_back")) { Router.back() }
                SearchBar(input, { input = it }, Modifier.weight(1f), i18n("service_search_place"), onSearch = { keyword = it.trim() })
            }
            if (keyword.isEmpty()) Column(Modifier.padding(readablePadding(top = 16.dp)), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                // 去某地时，自己现在的位置没有意义
                if (!go) CellGroup {
                    ListItem(i18n("service_use_current_place"), icon = AppIcons.LOCATION, onClick = {
                        scope.launch { overlay.withLoading { places.locate() }.onSuccess(::pick).onFailure { overlay.showError(it) } }
                    })
                }
                if (recent.isNotEmpty()) {
                    TitleText(i18n("search_recent_searches"))
                    ChipGroup(recent, emptySet(), { s -> s.firstOrNull()?.let { input = recent[it] } })
                }
            } else Results(keyword, near, ::pick)
        }
    }

    @Composable
    private fun Results(keyword: String, near: Place?, onPick: (Place) -> Unit) {
        val found = rememberResource(keyword) { graph.service.places.search(keyword, near) }
        StateView(found.loadState, onRetry = found::reload) {
            val list = found.value.orEmpty()
            if (list.isEmpty()) return@StateView EmptyView(i18n("service_no_places"), icon = AppIcons.LOCATION)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp)) {
                item {
                    CellGroup {
                        list.forEach { p ->
                            // 知道手机在哪才写距离
                            ListItem(p.name, near?.let { Formats.distance(it.metersTo(p)) }.orEmpty(), subtitle = p.address, icon = AppIcons.LOCATION, showArrow = false, onClick = { onPick(p) })
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val TYPING_MS = 300L
    }
}
