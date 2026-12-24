package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.community.Author
import com.carai.app.domain.community.Comment
import com.carai.app.domain.community.CreateCommentRequest
import com.carai.app.domain.community.CreatePostRequest
import com.carai.app.domain.community.FavoriteRequest
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.LikeRequest
import com.carai.app.domain.community.Post

/** 社区：每个频道一批固定帖子，点赞状态保存在内存 */
internal fun MockHttpEngine.installCommunity(clock: AppClock) {
    val texts = listOf(
        "周末自驾去山里露营，一箱电来回完全够用，晚上还能给投影仪供电。",
        "提车一个月用车报告：城市通勤百公里 13.2 度，比预期省。",
        "新手第一次用自动泊车，侧方位一把进，太省心了！",
        "分享一个车内收纳方案，后备箱空间利用率直接翻倍。",
        "国庆高速 1200 公里，充电排队经验和沿途服务区整理。",
    )
    val topics = listOf("自驾游", "用车心得", "智能驾驶", "改装", "充电攻略")
    val posts = HashMap<String, Post>()
    val channels = FeedChannel.entries.associate { ch ->
        val count = if (ch == FeedChannel.FOLLOWING) 6 else 45
        ch.id to (0 until count).map { i ->
            val id = "${ch.id}-$i"
            posts[id] = Post(
                id = id,
                author = Author(if (ch == FeedChannel.NEWS) "official" else "a${i % 7}", if (ch == FeedChannel.NEWS) "CarAI 官方" else "车主${1001 + i % 7}", badge = if (ch == FeedChannel.NEWS) "官方" else ""),
                content = texts[i % texts.size],
                images = List(listOf(1, 3, 0, 4, 2)[i % 5]) { n -> "https://picsum.photos/seed/$id-$n/600/${if (i % 2 == 0) 600 else 800}" },
                topic = topics[i % topics.size],
                likes = (i * 379) % 15_000, comments = (i * 13) % 60,
                createdAtMillis = clock.nowMillis() - i * 47 * 60_000L,
            )
            id
        }.toMutableList()
    }

    val followed = mutableSetOf("a0", "a1")
    installAuthor(posts, followed)
    // 收藏的帖子 id，后收藏的在后
    val favorites = mutableListOf<String>()
    // 新发的评论，排在固定评论前面
    val added = HashMap<String, List<Comment>>()
    var commentSeq = 0
    fun commentsOf(post: Post): List<Comment> {
        val mine = added[post.id].orEmpty()
        return mine + List(post.comments - mine.size) { i ->
            Comment("${post.id}-c$i", Author("c${i % 9}", "车主${2001 + i % 9}"), listOf("写得真好，收藏了", "同款车型，确实如此", "请问用的什么轮胎？")[i % 3], post.createdAtMillis + i * 60_000L)
        }
    }

    // 必须在同名后缀的路由之前登记，见 MockHttpEngine.route
    route(HttpMethod.GET, "/search/posts") { req ->
        val q = req.query("q").orEmpty()
        ok(posts.values.filter { q in it.content || q in it.topic || q in it.author.name }.sortedByDescending { it.createdAtMillis }.pageOf(req))
    }
    route(HttpMethod.GET, "/topics/posts") { req -> ok(posts.values.filter { it.topic == req.query("name") }.sortedByDescending { it.createdAtMillis }.pageOf(req)) }
    route(HttpMethod.GET, "/user/posts") { req -> req.authed { ok(posts.values.filter { it.mine }.sortedByDescending { it.createdAtMillis }.pageOf(req)) } }
    route(HttpMethod.GET, "/user/favorites") { req -> req.authed { ok(favorites.asReversed().mapNotNull { posts[it] }.pageOf(req)) } }
    route(HttpMethod.PUT, "/posts/{id}/favorite") { req ->
        req.authed {
            val post = posts[req.path("id")] ?: return@authed fail(40401, "帖子不存在或已删除")
            val on = req.body<FavoriteRequest>().favorited
            favorites.remove(post.id)
            if (on) favorites += post.id
            ok(post.copy(favorited = on).also { posts[post.id] = it })
        }
    }
    route(HttpMethod.DELETE, "/posts/{id}") { req ->
        req.authed {
            val post = posts[req.path("id")] ?: return@authed fail(40401, "帖子不存在或已删除")
            if (!post.mine) return@authed fail(40301, "只能删除自己的帖子")
            posts.remove(post.id)
            channels.values.forEach { it.remove(post.id) }
            ok(true)
        }
    }
    route(HttpMethod.GET, "/posts") { req ->
        val channel = req.query("channel")
        if (channel == FeedChannel.FOLLOWING.id) ok(posts.values.filter { it.author.id in followed }.sortedByDescending { it.createdAtMillis }.pageOf(req))
        else ok(channels[channel].orEmpty().map { posts.getValue(it) }.pageOf(req))
    }
    route(HttpMethod.POST, "/posts") { req ->
        req.authed {
            val r = req.body<CreatePostRequest>()
            val post = Post("mine-${posts.size}", Author("me", "我"), r.content, r.images, r.topic, mine = true, createdAtMillis = clock.nowMillis())
            posts[post.id] = post
            channels.getValue(FeedChannel.RECOMMEND.id).add(0, post.id)
            ok(post)
        }
    }
    route(HttpMethod.GET, "/posts/{id}") { req -> posts[req.path("id")]?.let { ok(it) } ?: fail(40401, "帖子不存在或已删除") }
    route(HttpMethod.GET, "/posts/{id}/comments") { req -> ok(posts[req.path("id")]?.let(::commentsOf).orEmpty().pageOf(req)) }
    route(HttpMethod.POST, "/posts/{id}/comments") { req ->
        req.authed {
            val post = posts[req.path("id")] ?: return@authed fail(40401, "帖子不存在或已删除")
            val r = req.body<CreateCommentRequest>()
            val target = r.replyToId?.let { id -> commentsOf(post).firstOrNull { it.id == id } ?: return@authed fail(40402, "评论已删除") }
            val comment = Comment("${post.id}-mine${commentSeq++}", Author("me", "我"), r.content, clock.nowMillis(), mine = true, replyTo = target?.author)
            added[post.id] = listOf(comment) + added[post.id].orEmpty()
            posts[post.id] = post.copy(comments = post.comments + 1)
            ok(comment)
        }
    }
    route(HttpMethod.DELETE, "/posts/{id}/comments/{comment}") { req ->
        req.authed {
            val post = posts[req.path("id")] ?: return@authed fail(40401, "帖子不存在或已删除")
            val mine = added[post.id].orEmpty()
            if (mine.none { it.id == req.path("comment") }) return@authed fail(40402, "评论不存在或已删除")
            added[post.id] = mine.filterNot { it.id == req.path("comment") }
            posts[post.id] = post.copy(comments = post.comments - 1)
            ok(true)
        }
    }
    route(HttpMethod.PUT, "/posts/{id}/like") { req ->
        req.authed {
            val post = posts[req.path("id")] ?: return@authed fail(40401, "帖子不存在或已删除")
            val liked = req.body<LikeRequest>().liked
            val delta = if (liked == post.liked) 0 else if (liked) 1 else -1
            ok(post.copy(liked = liked, likes = post.likes + delta).also { posts[post.id] = it })
        }
    }
}
