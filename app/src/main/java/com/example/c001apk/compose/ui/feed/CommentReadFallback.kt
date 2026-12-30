package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.state.LoadingState

/** Keep a fallback page sequence separate from the normal list and its cursors. */
internal suspend fun <T> readCommentPage(
    page: Int,
    listType: String,
    authorOnly: Boolean,
    usingHot: Boolean,
    regular: suspend () -> LoadingState<List<T>>,
    hot: suspend () -> LoadingState<List<T>>,
    setUsingHot: (Boolean) -> Unit,
): LoadingState<List<T>> {
    val supportsHot = !authorOnly && listType in setOf("lastupdate_desc", "popular")
    if (page > 1 && usingHot && supportsHot) return hot()

    val result = regular()
    if (page != 1) return result
    if (result !is LoadingState.Error || result.status != 1030) {
        if (result !is LoadingState.Error) setUsingHot(false)
        return result
    }
    if (!supportsHot) return LoadingState.Error("此筛选暂不可用（1030），可切换到热门", 1030)

    val fallback = hot()
    if (fallback is LoadingState.Success) setUsingHot(true)
    return if (fallback == LoadingState.Empty) {
        LoadingState.Error("完整评论暂不可用，暂无热门回复。点击重试", 1030)
    } else fallback
}
