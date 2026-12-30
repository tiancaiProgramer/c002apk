package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.state.LoadingState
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

    @Test fun rejectedFiltersAndLaterPagesDoNotMixInHotReplies() = runBlocking {
        for ((order, author, number) in listOf(
            Triple("dateline_desc", false, 1), Triple("", true, 1),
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
}
