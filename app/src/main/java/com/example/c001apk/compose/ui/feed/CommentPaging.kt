package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse.Data
import com.example.c001apk.compose.logic.state.LoadingState

// Adapted from KiritoXDone/c001apk v1.10.2 FeedViewModel (AGPL-3.0).
// The sheet keeps its own immutable target while the composer changes recipients.
internal class ReplyThread(val id: String, val uid: String, val parent: String?)

/** Cursors belong to the server page, before local filters and additional detail rows. */
internal class CommentPage(raw: List<Data>) {
    val ended = raw.any { it.entityTemplate == "noMoreDataCard" }
    private val comments = raw.filter {
        it.entityType == "feed_reply" && it.entityTemplate != "noMoreDataCard" &&
            it.id?.isPublicId() == true
    }
    val first = comments.firstOrNull()?.id
    val last = comments.lastOrNull()?.id

    suspend fun visible(blocked: suspend (Data) -> Boolean): List<Data> =
        comments.distinctBy { it.id }.filterNot { blocked(it) }.map { row ->
            val children = row.replyRows?.filter {
                it.entityType == "feed_reply" && it.id?.isPublicId() == true &&
                    it.id != row.id && !blocked(it)
            }?.distinctBy { it.id }
            row.copy(entityId = row.entityId?.takeIf { it.isNotBlank() } ?: row.id,
                replyRows = children)
        }
}

// A page containing only blocked or repeated comments must not trigger an endless scroll loop.
internal suspend fun loadCommentPages(
    next: suspend () -> Boolean,
    onPause: () -> Unit,
) {
    repeat(3) { if (next()) return }
    onPause()
}

/** Restore an explicit link only if both the target and its root belong to this feed. */
internal suspend fun resolveReplyAnchor(
    feedId: String,
    replyId: String,
    read: suspend (String) -> LoadingState<Data>,
): Data? {
    suspend fun lookup(id: String): Data? {
        if (!id.isPublicId()) return null
        return (read(id) as? LoadingState.Success)?.response?.takeIf {
            it.entityType == "feed_reply" && it.fid == feedId && it.id == id
        }
    }
    val child = lookup(replyId) ?: return null
    val rootId = (child.rootReplyId?.takeIf { it > 0 } ?: child.rid)?.takeIf { it > 0 }
        ?.toString() ?: return child
    if (rootId == replyId) return child
    val root = lookup(rootId)?.takeIf { (it.rid ?: 0L) == 0L } ?: return null
    return root.copy(replyRows = (root.replyRows.orEmpty() + child).distinctBy { it.id })
}
