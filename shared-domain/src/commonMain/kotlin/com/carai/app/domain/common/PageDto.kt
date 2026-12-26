package com.carai.app.domain.common

import com.carai.app.core.paging.Page
import kotlinx.serialization.Serializable

/** 列表接口统一的分页结构：游标分页，[nextCursor] 为空表示没有更多 */
@Serializable
data class PageDto<T>(val items: List<T> = emptyList(), val nextCursor: String? = null) {
    fun toPage(): Page<T> = Page(items, nextCursor)
}
