package com.carai.app.domain.contract

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 内容的作者：帖子、评论、商品评价共用。匿名时 [id] 为空 */
@Serializable
data class Author(val id: String, val name: String, val avatar: String = "", val badge: String = "")

@Serializable
enum class ReportTarget { @SerialName("post") POST, @SerialName("comment") COMMENT, @SerialName("author") AUTHOR, @SerialName("review") REVIEW }

@Serializable
enum class ReportReason(private val textId: String) {
    @SerialName("spam") SPAM(textId = "report_reason_spam"), @SerialName("abuse") ABUSE(textId = "report_reason_abuse"), @SerialName("illegal") ILLEGAL(textId = "report_reason_illegal"),
    @SerialName("false_info") FALSE_INFO(textId = "report_reason_false_info"), @SerialName("infringement") INFRINGEMENT(textId = "report_reason_infringement"), @SerialName("other") OTHER(textId = "report_reason_other");

    val title: String get() = i18n(textId)
}

/** 社区模块对外提供的能力。用 `graph.communityApi`；举报、屏蔽的菜单直接用 `ui/common` 的 `rememberModeration` */
interface CommunityApi {
    suspend fun report(target: ReportTarget, targetId: String, reason: ReportReason): AppResult<Unit>
}
