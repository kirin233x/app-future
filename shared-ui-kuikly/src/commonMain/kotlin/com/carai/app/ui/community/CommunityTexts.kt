package com.carai.app.ui.community

import com.carai.app.core.i18n.text

internal object CommunityTexts {
    val profile by text(zh = "作者主页", en = "Profile")
    fun youBlocked(name: String) = text(zh = "你已屏蔽 $name", en = "You blocked $name").value
    val unblock by text(zh = "解除屏蔽", en = "Unblock")
    val noPosts by text(zh = "还没有发布过动态", en = "No posts yet")
    fun authorStats(posts: String, followers: String, following: String) = text(zh = "$posts 动态 · $followers 粉丝 · $following 关注", en = "$posts posts · $followers followers · $following following").value
    val following by text(zh = "已关注", en = "Following")
    val follow by text(zh = "关注", en = "Follow")
    val newPost by text(zh = "发帖", en = "New post")
    val followingLoginHint by text(zh = "登录后查看你关注的车主", en = "Sign in to see owners you follow")
    val pickPost by text(zh = "选一篇帖子，在这里阅读", en = "Pick a post to read it here")
    val like by text(zh = "赞", en = "Like")
    val notFollowing by text(zh = "还没有关注的人", en = "You aren't following anyone yet")
    fun followStats(posts: String, followers: String) = text(zh = "$posts 动态 · $followers 粉丝", en = "$posts posts · $followers followers").value
    val posts by text(zh = "动态", en = "Posts")
    val nothingSaved by text(zh = "还没有收藏", en = "Nothing saved yet")
    val explorePosts by text(zh = "去社区看看", en = "Explore posts")
    val createPost by text(zh = "去发布", en = "Create a post")
    fun replyTo(name: String) = text(zh = "回复 $name", en = "Reply to $name").value
    val writeComment by text(zh = "写评论", en = "Write a comment")
    val commentHint by text(zh = "友善的评论会让人心情变好", en = "A kind comment can make someone's day")
    val confirmDeleteComment by text(zh = "删除这条评论？", en = "Delete this comment?")
    val deleted by text(zh = "已删除", en = "Deleted")
    val post by text(zh = "帖子详情", en = "Post")
    val confirmDeletePost by text(zh = "删除这条动态？", en = "Delete this post?")
    val cannotUndo by text(zh = "删除后不能恢复", en = "This can't be undone")
    val shareTitle by text(zh = "CarAI 社区", en = "CarAI Community")
    val noComments by text(zh = "还没有评论", en = "No comments yet")
    fun commentCount(count: String) = text(zh = "评论 $count", en = "Comments $count").value
    fun repliedTo(name: String) = text(zh = " 回复 $name", en = " replied to $name").value
    val replySuffix by text(zh = " · 回复", en = " · Reply")
    val saySomething by text(zh = "说点什么…", en = "Say something…")
    val replaceDraft by text(zh = "保存草稿（替换上一篇）", en = "Save draft (replaces the previous one)")
    val saveDraft by text(zh = "保存草稿", en = "Save draft")
    val dontSave by text(zh = "不保存", en = "Don't save")
    val confirmKeepDraft by text(zh = "要保留写了一半的内容吗？", en = "Keep what you've written?")
    val posted by text(zh = "已发布", en = "Posted")
    val newPostTitle by text(zh = "发动态", en = "New post")
    val shareYourStory by text(zh = "分享你的用车故事", en = "Share your story")
    val addTopic by text(zh = "添加话题", en = "Add topic")
    val topicEmpty by text(zh = "还没有人聊这个话题", en = "No one has posted about this yet")
    val joinTopic by text(zh = "参与话题", en = "Join the topic")
}
