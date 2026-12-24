package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.community.Author
import com.carai.app.domain.community.AuthorProfile
import com.carai.app.domain.community.FollowRequest
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.ReportRequest

/** 作者主页、关注、举报；帖子与关注名单和社区共用 */
internal fun MockHttpEngine.installAuthor(posts: Map<String, Post>, followed: MutableSet<String>) {
    fun postsOf(id: String) = posts.values.filter { it.author.id == id }.sortedByDescending { it.createdAtMillis }
    fun profile(id: String): AuthorProfile {
        val list = postsOf(id)
        // 只评论过、没发过帖的作者
        val author = list.firstOrNull()?.author ?: Author(id, "车主${2001 + (id.drop(1).toIntOrNull() ?: 0)}")
        val on = id in followed
        return AuthorProfile(author, "热爱自驾，记录用车日常", followers = 128 + id.length * 37 + if (on) 1 else 0, following = 56, posts = list.size, followed = on)
    }
    route(HttpMethod.GET, "/authors/{id}") { req -> ok(profile(req.path("id"))) }
    route(HttpMethod.GET, "/authors/{id}/posts") { req -> ok(postsOf(req.path("id")).pageOf(req)) }
    route(HttpMethod.PUT, "/authors/{id}/follow") { req ->
        req.authed {
            val id = req.path("id")
            if (req.body<FollowRequest>().followed) followed += id else followed -= id
            ok(profile(id))
        }
    }
    route(HttpMethod.GET, "/user/following") { req -> req.authed { ok(followed.map(::profile).pageOf(req)) } }
    route(HttpMethod.POST, "/reports") { req -> req.authed { req.body<ReportRequest>(); ok(true) } }
}
