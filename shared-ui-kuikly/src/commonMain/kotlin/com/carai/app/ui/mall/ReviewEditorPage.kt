package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.mall.CreateReviewRequest
import com.carai.app.domain.mall.SubmitReviewUseCase
import com.carai.app.domain.order.Order
import com.carai.app.domain.upload.UploadScene
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.CommonTexts
import com.carai.app.ui.common.pickPhotos
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.order.OrderItemRow
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.RatingBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.Uploader
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.components.rememberUploaderState
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 评价订单里的商品。参数：id=订单 id */
@Page(Pages.REVIEW_EDITOR)
internal class ReviewEditorPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val order = rememberResource(id) { graph.mall.orderRepository.order(id) }
        var rating by remember { mutableStateOf(0) }
        var content by remember { mutableStateOf("") }
        var anonymous by remember { mutableStateOf(false) }
        var submitting by remember { mutableStateOf(false) }
        val photos = rememberUploaderState(SubmitReviewUseCase.MAX_IMAGES) { path, progress -> graph.uploadRepository.image(path, UploadScene.REVIEW, progress) }

        fun submit(o: Order) {
            when {
                photos.isUploading -> return overlay.toast(CommonTexts.imagesUploading)
                photos.hasFailed -> return overlay.toast(CommonTexts.imagesFailed)
            }
            scope.launch {
                submitting = true
                graph.mall.submitReview(o, CreateReviewRequest(rating, content, photos.urls, anonymous))
                    .onSuccess { overlay.toast(MallTexts.reviewPosted); Router.back() }.onFailure { overlay.toast(it.userMessage) }
                submitting = false
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(CommonTexts.reviewProducts, topInset, onBack = rememberLeaveGuard(rating > 0 || content.isNotBlank() || photos.items.isNotEmpty()))
            Box(Modifier.weight(1f)) {
                StateView(order.loadState, onRetry = order::reload) {
                    val o = order.value ?: return@StateView
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item(key = "goods") { AppCard { OrderItemRow(o.imageUrl, o.title, o.spec, o.count, o.unitCents) } }
                        item(key = "rating") {
                            AppCard(MallTexts.rating, subtitle = RATING_TEXTS.getOrNull(rating - 1) ?: MallTexts.ratingHint) { RatingBar(rating.toFloat(), size = 32.dp) { rating = it.toInt() } }
                        }
                        item(key = "content") {
                            AppCard(MallTexts.review) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AppTextArea(content, { content = it }, MallTexts.reviewHint, maxLength = SubmitReviewUseCase.MAX_LENGTH, minHeight = 120.dp)
                                    Uploader(photos, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { scope.launch { photos.add(pickPhotos(graph, overlay, photos.remaining)) } }
                                }
                            }
                        }
                        item(key = "anonymous") { CellGroup { SwitchItem(MallTexts.postAnonymously, anonymous, { anonymous = it }, description = MallTexts.anonymousHint) } }
                    }
                }
            }
            BottomActionBar(bottomInset) {
                val o = order.value
                AppButton(if (o?.reviewed == true) MallTexts.reviewed else CommonTexts.post, Modifier.fillMaxWidth(), loading = submitting, enabled = rating > 0 && o?.reviewable == true) { o?.let(::submit) }
            }
        }
    }

    private companion object { val RATING_TEXTS = listOf(MallTexts.terrible, MallTexts.poor, MallTexts.fair, MallTexts.good, MallTexts.excellent) }
}
