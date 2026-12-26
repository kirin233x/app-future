package com.carai.app.domain.contract

import com.carai.app.core.result.AppResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 内容的作者：帖子、评论、商品评价共用。匿名时 [id] 为空 */
@Serializable
data class Author(val id: String, val name: String, val avatar: String = "", val badge: String = "")

@Serializable
enum class ReportTarget { @SerialName("post") POST, @SerialName("comment") COMMENT, @SerialName("author") AUTHOR, @SerialName("review") REVIEW }

@Serializable
enum class ReportReason(val title: String) {
    @SerialName("spam") SPAM("广告或垃圾信息"), @SerialName("abuse") ABUSE("辱骂、骚扰"), @SerialName("illegal") ILLEGAL("违法违规"),
    @SerialName("false_info") FALSE_INFO("不实信息"), @SerialName("infringement") INFRINGEMENT("侵犯隐私或版权"), @SerialName("other") OTHER("其他"),
}

/** 社区模块对外提供的能力。用 `graph.communityApi`；举报、屏蔽的菜单直接用 `ui/common` 的 `rememberModeration` */
interface CommunityApi {
    suspend fun report(target: ReportTarget, targetId: String, reason: ReportReason): AppResult<Unit>
}
