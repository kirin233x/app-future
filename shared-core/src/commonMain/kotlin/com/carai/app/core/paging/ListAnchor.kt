package com.carai.app.core.paging

import com.carai.app.core.json.AppJson
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 列表看到哪一项。[id] 是最上面那一项，[offset] 是它被滑出去的像素，[size] 是它的高度（换了排版后高度不同，按比例算）；
 * [before]（由近到远）、[after] 是它前后的几项，它被删掉时用来找最近的。
 */
@Serializable
data class ListAnchor(val id: String, val offset: Int = 0, val size: Int = 0, val before: List<String> = emptyList(), val after: List<String> = emptyList()) {
    /** 在现在的列表里对应第几项、滑出多少；一项都没有了返回 null */
    fun locate(ids: List<String>): Pair<Int, Int>? {
        val index = ids.withIndex().associate { it.value to it.index }
        index[id]?.let { return it to offset }
        for (d in 0 until maxOf(before.size, after.size)) {
            after.getOrNull(d)?.let(index::get)?.let { return it to 0 }
            before.getOrNull(d)?.let(index::get)?.let { return it to 0 }
        }
        return null
    }

    /** 列表已经加载过了这个位置，再往下加载也不会找到 [id] */
    fun passed(ids: List<String>): Boolean = ids.toSet().let { s -> id in s || after.any { it in s } }

    /** 高度变成 [now] 以后，滑出去多少还是看到同一处。只差几个像素是重新排版的误差，照原样 */
    fun offsetFor(now: Int): Int = if (size <= 0 || now <= 0 || abs(now - size) * 20 < size) offset else (offset.toLong() * now / size).toInt()

    fun encode(): String = AppJson.encodeToString(this)

    companion object {
        private const val AROUND = 10

        fun of(ids: List<String>, index: Int, offset: Int, size: Int = 0): ListAnchor? {
            val id = ids.getOrNull(index) ?: return null
            return ListAnchor(id, offset, size, ids.subList(maxOf(0, index - AROUND), index).asReversed().toList(), ids.drop(index + 1).take(AROUND))
        }

        fun decode(raw: String): ListAnchor? = runCatching { AppJson.decodeFromString<ListAnchor>(raw) }.getOrNull()
    }
}

/**
 * [anchor] 在这份列表里是第几项、滑出多少。还没加载到就接着往下加载，最多 [maxPages] 页；一直没有就找离它最近的，都没有返回 null。
 * 正在刷新时等刷新完。
 */
suspend fun <T> Paginator<T>.locate(anchor: ListAnchor, idOf: (T) -> Any, maxPages: Int = 5): Pair<Int, Int>? {
    fun ids() = state.value.items.map { idOf(it).toString() }
    var pages = 0
    while (!anchor.passed(ids()) && pages++ < maxPages) {
        loadMore()
        if (state.first { it.append != AppendStatus.LOADING && !it.refreshing }.append != AppendStatus.IDLE) break
    }
    return anchor.locate(ids())
}

/**
 * 回到 [anchor]：[scrollTo] 把列表滚过去。正好在刷新时，先用手上的内容回去，新内容来了再对一次。
 * [touched] 挂起到用户自己开始滑，之后不再动列表，也不再为它加载。
 */
suspend fun <T> Paginator<T>.comeBack(anchor: ListAnchor, idOf: (T) -> Any, touched: suspend () -> Unit, scrollTo: suspend (index: Int, offset: Int) -> Unit) = coroutineScope {
    suspend fun go() { locate(anchor, idOf)?.let { (index, offset) -> scrollTo(index, offset) } }
    val work = launch {
        val now = state.first { it.loaded || it.isInitialError }
        go()
        if (now.refreshing) { state.first { !it.refreshing }; go() }
    }
    val watch = launch { touched(); work.cancel() }
    work.join()
    watch.cancel()
}
