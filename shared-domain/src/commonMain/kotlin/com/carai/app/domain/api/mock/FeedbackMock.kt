package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.feedback.Feedback
import com.carai.app.domain.feedback.FeedbackRequest
import com.carai.app.domain.feedback.FeedbackStatus
import com.carai.app.domain.feedback.FeedbackType
import com.carai.app.domain.upload.UploadedFile

/** 意见反馈 */
internal fun MockHttpEngine.installFeedback(clock: AppClock) {
    val list = mutableListOf(
        Feedback("f1", FeedbackType.APP, "充电地图加载有点慢，要转好几秒", status = FeedbackStatus.REPLIED, reply = "感谢反馈，会在下个版本修复。", createdAtMillis = clock.nowMillis() - 3 * 86_400_000L),
        Feedback("f2", FeedbackType.VEHICLE, "高速上右侧车窗有风噪", status = FeedbackStatus.PROCESSING, createdAtMillis = clock.nowMillis() - 9 * 86_400_000L),
    )
    route(HttpMethod.GET, "/feedback") { req -> req.authed { ok(list.toList().pageOf(req)) } }
    route(HttpMethod.POST, "/feedback") { req ->
        req.authed {
            val r = req.body<FeedbackRequest>()
            ok(Feedback("f${list.size + 1}", r.type, r.content, r.images, createdAtMillis = clock.nowMillis()).also { list.add(0, it) })
        }
    }
}

/** 图片上传：反馈、发帖、评价共用 */
internal fun MockHttpEngine.installUpload() {
    var files = 0
    route(HttpMethod.POST, "/files") { req -> req.authed { ok(UploadedFile("https://picsum.photos/seed/upload-${++files}/600/600")) } }
}
