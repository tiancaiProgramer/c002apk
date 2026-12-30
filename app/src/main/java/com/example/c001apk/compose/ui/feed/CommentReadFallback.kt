package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse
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
    val supportsHot = if (authorOnly) listType.isEmpty()
                      else listType in setOf("lastupdate_desc", "popular", "dateline_desc")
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

/** A view over available replies only. Keep raw server order intact for pagination. */
internal fun filterLoadedReplies(
    replies: List<HomeFeedResponse.Data>,
    pinned: HomeFeedResponse.Data?,
    mine: HomeFeedResponse.Data?,
    authorUid: String?,
): List<HomeFeedResponse.Data> {
    return (listOfNotNull(pinned, mine) + replies)
        .filter { !it.id.isNullOrBlank() && it.entityType == "feed_reply" }
        .distinctBy { it.id }
        .filter { authorUid == null || (authorUid.isNotBlank() && it.uid == authorUid) }
        .sortedByDescending { it.dateline }
}

/** Only use the short, explicit list supplied by this feed. Never enumerate reply IDs. */
internal suspend fun recentReplies(
    feedId: String,
    ids: String?,
    alreadyVisible: Set<String?>,
    read: suspend (String) -> LoadingState<HomeFeedResponse.Data>,
): List<HomeFeedResponse.Data> {
    val missing = ids.orEmpty().split(',').map { it.trim() }.filter { it.isPublicId() }
        .distinct().takeLast(5).asReversed().filterNot { it in alreadyVisible }
    val rows = mutableListOf<HomeFeedResponse.Data>()
    for (id in missing) {
        val state = read(id)
        if (state !is LoadingState.Success) break
        val row = state.response
        if (row.entityType == "feed_reply" && row.id == id && row.fid == feedId &&
            row.rid == 0L && row.entityId != null) rows.add(row)
    }
    return rows
}
