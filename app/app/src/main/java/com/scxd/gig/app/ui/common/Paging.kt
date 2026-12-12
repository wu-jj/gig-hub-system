package com.scxd.gig.app.ui.common

import com.scxd.gig.app.data.model.PageResult

/**
 * 分页列表的界面状态。
 *
 * 后端分页请求的 page 从 1 开始，响应里的 number 从 0 开始，
 * 这里统一存成 1 开始的页号，避免两套口径在界面层混用。
 */
data class PagedState<T>(
    val items: List<T> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 0,
    val totalElements: Long = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val loadMoreError: String? = null,
    val loaded: Boolean = false
) {
    val hasMore: Boolean get() = loaded && page < totalPages

    val isEmpty: Boolean get() = loaded && items.isEmpty() && error == null

    /** 首帧或刷新中且还没有任何数据：整页显示加载占位。 */
    val initialLoading: Boolean get() = loading && items.isEmpty()
}

/** 合并一页结果。第一页替换，其余页追加。 */
fun <T> PagedState<T>.withPage(result: PageResult<T>, requestedPage: Int): PagedState<T> {
    val merged = if (requestedPage <= 1) result.content else items + result.content
    return copy(
        items = merged,
        page = result.number + 1,
        totalPages = result.totalPages,
        totalElements = result.totalElements,
        loading = false,
        loadingMore = false,
        error = null,
        loadMoreError = null,
        loaded = true
    )
}

fun <T> PagedState<T>.failed(message: String, requestedPage: Int): PagedState<T> = if (requestedPage <= 1) {
    copy(loading = false, loadingMore = false, error = message, loaded = true)
} else {
    copy(loadingMore = false, loadMoreError = message)
}

fun <T> PagedState<T>.refreshing(): PagedState<T> = copy(loading = true, error = null, loadMoreError = null)

fun <T> PagedState<T>.loadingMore(): PagedState<T> = copy(loadingMore = true, loadMoreError = null)

/**
 * 前台刷新只重读已经展开的页，一次替换，避免清空列表导致滚动位置跳到顶部。
 * 首次查询、改变筛选和继续翻页仍使用原页长。服务端返回的总页数按请求页长计算，
 * 刷新多页后要还原成正常页长下的页号，防止下次加载更多跳页或重复。
 */
internal suspend fun <T> PagedState<T>.requestPage(
    page: Int,
    size: Int,
    preservePages: Boolean,
    query: suspend (Int, Int) -> Result<PageResult<T>>
): Result<PageResult<T>> {
    if (!preservePages || page != 1 || this.page <= 1) return query(page, size)
    val pages = this.page
    return query(1, pages * size).map { result ->
        val total = ((result.totalElements + size - 1) / size).toInt()
        val loadedPages = minOf(pages, total).coerceAtLeast(1)
        result.copy(
            number = loadedPages - 1,
            size = size,
            totalPages = total,
            first = loadedPages == 1,
            last = loadedPages >= total
        )
    }
}
