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

// A deleted item is local to that ID. Other failures must still stop the batch.
internal fun LoadingState<*>.isMissingReply(): Boolean =
    this is LoadingState.Error && status == -2 && errMsg == "内容不存在或已被删除"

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
        if (state.isMissingReply()) continue
        if (state !is LoadingState.Success) break
        val row = state.response
        if (row.entityType == "feed_reply" && row.id == id && row.fid == feedId &&
            row.rid == 0L && !row.entityId.isNullOrBlank()) {
            // A detail row may carry a count but no preview or "more" flag.
            val count = row.replynum?.toIntOrNull() ?: 0
            rows.add(if (count > 0 && row.replyRows.isNullOrEmpty() &&
                (row.replyRowsMore ?: 0) == 0) row.copy(replyRowsMore = count) else row)
        }
    }
    return rows
}

/** Default keeps the first page fast. Only append recent rows after the last hot page. */
internal fun includeRecentReplies(order: String, authorOnly: Boolean, page: Int, hotEmpty: Boolean) =
    if (authorOnly || order == "dateline_desc") page == 1
    else order == "lastupdate_desc" && hotEmpty

/** A normal comment permalink can contain inline rows omitted from the compact detail. */
internal fun linkedThreadPreview(
    feedId: String,
    parentId: String,
    detail: HomeFeedResponse.Data,
): List<HomeFeedResponse.Data> {
    if (detail.id != feedId || !parentId.isPublicId()) return emptyList()
    val root = parentId.toLong()
    return (detail.replyMeRows.orEmpty() + detail.topReplyRows.orEmpty() + detail.replyRows.orEmpty())
        .filter { it.id == parentId && (it.fid == null || it.fid == feedId) }
        .flatMap { it.replyRows.orEmpty() }
        .filter {
            it.id?.isPublicId() == true && it.id != parentId && it.entityType == "feed_reply" &&
                (it.fid == null || it.fid == feedId) &&
                (it.rootReplyId == root || ((it.rootReplyId ?: 0) == 0L && it.rid == root))
        }
        .distinctBy { it.id }
}

/** Only follow references already present in the open thread, one bounded batch at a time. */
internal fun threadReferences(
    parent: HomeFeedResponse.Data,
    children: List<HomeFeedResponse.Data>,
    attempted: Set<String> = emptySet(),
): List<String> {
    val known = children.mapTo(mutableSetOf(parent.id)) { it.id }
    val quotes = children.mapNotNull { it.rid?.toString() }
    val recent = parent.recentReplyIds.orEmpty().split(',').map { it.trim() }.takeLast(5)
    return (quotes + recent).distinct().filter { it.isPublicId() && it !in known && it !in attempted }.take(5)
}

internal suspend fun readThreadReferences(
    feedId: String,
    parent: HomeFeedResponse.Data,
    children: List<HomeFeedResponse.Data>,
    attempted: Set<String> = emptySet(),
    read: suspend (String) -> LoadingState<HomeFeedResponse.Data>,
): List<HomeFeedResponse.Data> {
    val root = parent.id?.takeIf { it.isPublicId() }?.toLong() ?: return emptyList()
    val rows = mutableListOf<HomeFeedResponse.Data>()
    for (id in threadReferences(parent, children, attempted)) {
        val state = read(id)
        if (state.isMissingReply()) continue
        if (state !is LoadingState.Success) break
        val row = state.response
        if (row.id != id || row.entityType != "feed_reply" || row.fid != feedId ||
            row.entityId.isNullOrBlank() || (row.rid ?: 0) <= 0) continue
        if (row.rootReplyId == root || (row.rid == root && (row.rootReplyId ?: 0) == 0L)) {
            rows.add(row)
        }
    }
    return rows
}
