package com.carai.app.domain.user

import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.feedback.FeedbackRepository
import com.carai.app.domain.feedback.FeedbackSkill
import com.carai.app.domain.feedback.FeedbackViewModel
import com.carai.app.domain.feedback.RemoteFeedbackRepository
import com.carai.app.domain.feedback.SubmitFeedbackUseCase
import kotlinx.coroutines.CoroutineScope

/** 我的：个人资料、积分、浏览记录、意见反馈 */
class UserGraph(private val ctx: ModuleContext) : ModuleGraph() {
    private val core = ctx.core

    /** 对外接口 */
    val browsingApi: BrowsingApi get() = browsing

    /** 浏览记录，只存在本机 */
    val browsing by lazy { BrowsingHistory(core.accounts, core.clock, ctx.session) }
    val userRepository: UserRepository by lazy { RemoteUserRepository(ctx.apiClient) }
    val feedbackRepository: FeedbackRepository by lazy { RemoteFeedbackRepository(ctx.apiClient) }

    val updateProfile get() = UpdateProfileUseCase(userRepository, ctx.session)
    val submitFeedback get() = SubmitFeedbackUseCase(feedbackRepository)

    /** [given]：预填的内容，没有就传空串 */
    fun feedbackViewModel(given: String, scope: CoroutineScope) = FeedbackViewModel(given, scope, core.drafts, submitFeedback, core.device, ctx.env, core.fileLog, ctx.uploads, core.tracer)

    override val skills get() = listOf(FeedbackSkill(), PointsSkill(userRepository))
}
