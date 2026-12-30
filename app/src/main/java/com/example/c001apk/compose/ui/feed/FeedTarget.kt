package com.example.c001apk.compose.ui.feed

/** Keep a comment anchor out of the feed ID used by pagination, history and writes. */
@ConsistentCopyVisibility
internal data class FeedTarget private constructor(val feedId: String, val replyId: String?) {
    val route: String get() = feedId + (replyId?.let { "&rid=$it" } ?: "")

    companion object {
        fun parse(value: String): FeedTarget? {
            val parts = value.substringBefore('#').replaceFirst('?', '&').split('&')
            val feed = parts.first().trimEnd('/').takeIf { it.isPublicId() } ?: return null
            val reply = parts.drop(1).singleOrNull { it.startsWith("rid=") }
                ?.removePrefix("rid=")?.takeIf { it.isPublicId() }
            return FeedTarget(feed, reply)
        }
    }
}

internal fun String.isPublicId(): Boolean =
    length in 1..19 && all { it in '0'..'9' } && (toLongOrNull() ?: 0L) > 0
