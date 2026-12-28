package com.carai.app.domain.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 对话属于谁：哪次登录、哪辆车、对这辆车有哪些权限。[access] 变了说明权限变了 */
data class AssistantOwner(val userId: String? = null, val loginId: Long? = null, val vin: String? = null, val access: String = "") {
    /** 变成 [next] 时，以前的对话还能不能留。刚登录、刚绑上车可以：那之前没有查过别人的数据 */
    fun leftFor(next: AssistantOwner): Boolean =
        (userId != null && (userId != next.userId || loginId != next.loginId)) || (vin != null && (vin != next.vin || access != next.access))
}

/** [now] 随时取当前的；[changes] 在账号、车、权限可能变了的时候发出，内容不重要 */
class AssistantOwners(val changes: Flow<*> = emptyFlow<Unit>(), val now: () -> AssistantOwner = { AssistantOwner() })
