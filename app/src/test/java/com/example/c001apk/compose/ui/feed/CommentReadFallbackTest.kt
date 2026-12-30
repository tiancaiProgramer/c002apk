package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CommentReadFallbackTest {
    private val rejected = LoadingState.Error("请求方式错误(1)", 1030)
    private val page = LoadingState.Success(listOf("comment"))

    @Test fun normalResultsAndOtherFailuresNeverRequestHotReplies() = runBlocking {
        for (original in listOf(
            page, LoadingState.Empty, LoadingState.Error("验证码", 403),
            LoadingState.Error("HTTP 567"), LoadingState.Error("超时"),
        )) {
            val result = readCommentPage(1, "lastupdate_desc", false, false,
                { original }, { error("unexpected fallback") }) { assertFalse(it) }
            assertSame(original, result)
        }
    }

    @Test fun fallbackPaginatesAndRefreshRecoversFullList() = runBlocking {
        var usingHot = false
        for (order in listOf("lastupdate_desc", "popular")) {
            assertSame(page, readCommentPage(1, order, false, false,
                { rejected }, { page }) { usingHot = it })
            assertTrue(usingHot)
            assertSame(LoadingState.Empty, readCommentPage<String>(2, order, false, usingHot,
                { error("mixed pagination") }, { LoadingState.Empty }) { fail() })
            assertSame(page, readCommentPage(1, order, false, usingHot,
                { page }, { error("refresh must retry the normal list") }) { usingHot = it })
            assertFalse(usingHot)
        }
    }

    @Test fun unknownFiltersAndLaterPagesDoNotMixInHotReplies() = runBlocking {
        for ((order, author, number) in listOf(
            Triple("unknown", false, 1), Triple("", false, 1),
            Triple("lastupdate_desc", true, 1), Triple("lastupdate_desc", false, 2),
        )) {
            val result = readCommentPage<String>(number, order, author, false,
                { rejected }, { error("unexpected fallback") }) { fail() }
            assertEquals(1030, (result as LoadingState.Error).status)
        }
    }

    @Test fun emptyFallbackDoesNotClaimThereAreNoComments() = runBlocking {
        val result = readCommentPage<String>(1, "popular", false, false,
            { rejected }, { LoadingState.Empty }) { fail() }
        assertTrue(result is LoadingState.Error)
    }

    @Test fun supportedFiltersTryRegularFirstAndKeepTheirOwnPagination() = runBlocking {
        for ((order, author) in listOf("dateline_desc" to false, "" to true)) {
            var partial = false
            assertSame(page, readCommentPage(1, order, author, false,
                { page }, { error("should prefer full filter") }) { partial = it })
            assertFalse(partial)
            assertSame(page, readCommentPage(1, order, author, false,
                { rejected }, { page }) { partial = it })
            assertTrue(partial)
            assertSame(page, readCommentPage(2, order, author, true,
                { error("wrong cursor") }, { page }) { fail() })
        }
    }

    private fun row(id: String, uid: String, time: Int, type: String = "feed_reply") =
        Gson().fromJson("""{"entityType":"$type","id":"$id","uid":"$uid","dateline":$time}""",
            HomeFeedResponse.Data::class.java)

    @Test fun loadedLatestDeduplicatesAndPreservesServerCursors() {
        val rows = listOf(row("1", "a", 1), row("2", "b", 4), row("3", "a", 2))
        val result = filterLoadedReplies(rows, rows[0], row("4", "c", 3), null)
        assertEquals(listOf("2", "4", "3", "1"), result.map { it.id })
        assertEquals(listOf("1", "2", "3"), rows.map { it.id })
    }

    @Test fun loadedAuthorMatchesUidAndNeverTreatsAnUnknownAuthorAsEveryone() {
        val rows = listOf(row("1", "x", 1), row("2", "y", 3), row("3", "x", 2, "card"))
        val pin = row("4", "x", 5)
        assertEquals(listOf("4", "1"), filterLoadedReplies(rows, pin, null, "x").map { it.id })
        assertTrue(filterLoadedReplies(rows, pin, null, "").isEmpty())
        assertTrue(filterLoadedReplies(rows, pin, null, "z").isEmpty())
    }
}
