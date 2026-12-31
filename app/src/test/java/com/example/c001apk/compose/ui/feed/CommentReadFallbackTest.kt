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

    @Test fun defaultAppendsRecentOnlyAtEndAndNeverChangesPopularOrder() {
        for (page in 1..3) {
            assertFalse(includeRecentReplies("lastupdate_desc", false, page, false))
            assertTrue(includeRecentReplies("lastupdate_desc", false, page, true))
            assertFalse(includeRecentReplies("popular", false, page, true))
            assertEquals(page == 1, includeRecentReplies("dateline_desc", false, page, false))
            assertEquals(page == 1, includeRecentReplies("", true, page, true))
        }
    }

    private fun child(id: String, rid: Long, root: Long = 10) =
        row(id, "user", 1).copy(fid = "42", entityId = id, rid = rid, rootReplyId = root)

    @Test fun threadOnlyRequestsBoundedExplicitReferencesOutsidePreview() {
        val parent = child("10", 0).copy(recentReplyIds = "10,13,14,15,16,0,abc,17")
        val preview = listOf(child("11", 10), child("12", 11), child("13", 2), child("14", 2))
        assertEquals(listOf("2", "15", "16", "17"), threadReferences(parent, preview))
        val many = (1..9).map { child((it + 100).toString(), it.toLong()) }
        assertEquals(listOf("1","2","3","4","5"), threadReferences(parent, many))
    }

    @Test fun rejectsUnrelatedThreadsFeedsAndMismatchedIds() = runBlocking {
        val parent = child("10", 0).copy(recentReplyIds = "1,2,3,4,5")
        val rows = readThreadReferences("42", parent, emptyList()) {
            LoadingState.Success(when (it) {
                "1" -> child("1", 10, 88)
                "2" -> child("2", 10).copy(fid = "43")
                "3" -> child("6", 10)
                "4" -> child("4", 10, 0)
                else -> child("5", 4)
            })
        }
        assertEquals(listOf("4","5"), rows.map { it.id })
    }

    @Test fun keepsEarlierContextAndStopsAtError() = runBlocking {
        val parent = child("10", 0).copy(recentReplyIds = "1,2,3")
        val rows = readThreadReferences("42", parent, emptyList()) {
            when (it) {
                "1" -> LoadingState.Success(child("1", 10))
                "2" -> LoadingState.Error("captcha")
                else -> error("request after challenge")
            }
        }
        assertEquals(listOf("1"), rows.map { it.id })
    }

    private val deleted = LoadingState.Error("内容不存在或已被删除", -2)

    @Test fun deletedRecentDoesNotHideEarlierValidRows() = runBlocking {
        val seen = mutableListOf<String>()
        val rows = recentReplies("42", "1,2,3", emptySet()) {
            seen.add(it)
            if (it == "3") deleted else LoadingState.Success(child(it, 0, 0))
        }
        assertEquals(listOf("3","2","1"), seen)
        assertEquals(listOf("2","1"), rows.map { it.id })
    }

    @Test fun onlySkipExplicitlyDeletedDetails() = runBlocking {
        for (failure in listOf(LoadingState.Empty, LoadingState.Error("超时"),
            LoadingState.Error("验证码", -2), LoadingState.Error(deleted.errMsg, 403),
            LoadingState.Error(deleted.errMsg, 1030))) {
            val rows = recentReplies("42", "1,2", emptySet()) {
                check(it == "2")
                failure
            }
            assertTrue(rows.isEmpty())
        }
    }

    @Test fun missingQuoteDoesNotSuppressOtherChildrenOrUseNextBatchSlots() = runBlocking {
        val parent = child("10", 0).copy(recentReplyIds = "1,2,3,4,5")
        val preview = listOf(child("6", 7), child("8", 9))
        val attempted = mutableSetOf<String>()
        val rows = readThreadReferences("42", parent, preview, attempted) {
            attempted.add(it)
            if (it == "7" || it == "1") deleted else LoadingState.Success(child(it, 10))
        }
        assertEquals(listOf("7","9","1","2","3"), attempted.toList())
        assertEquals(listOf("9","2","3"), rows.map { it.id })
        assertEquals(listOf("4","5"), threadReferences(parent, preview + rows, attempted))
    }

    @Test fun recentParentWithNoPreviewStillOffersItsKnownReplies() = runBlocking {
        val parent = child("10", 0, 0).copy(replynum = "2", recentReplyIds = "7,8")
        val shown = recentReplies("42", "10", emptySet()) { LoadingState.Success(parent) }.single()
        assertEquals(2, shown.replyRowsMore)
        assertEquals(listOf("7","8"), threadReferences(shown, emptyList()))
        assertNull(parent.replyRowsMore)
    }

    @Test fun linkedPreviewRequiresMatchingFeedAndParent() {
        val direct = child("51", 10, 0)
        val nested = child("52", 51)
        val parent = child("10", 0, 0).copy(replyRows = listOf(
            direct, nested, direct, child("54", 10, 90), child("55", 10).copy(fid = "43")
        ))
        val detail = row("42", "user", 12, "feed").copy(
            replyMeRows = listOf(parent), topReplyRows = listOf(parent)
        )
        assertEquals(listOf("51", "52"), linkedThreadPreview("42", "10", detail).map { it.id })
        assertTrue(linkedThreadPreview("41", "10", detail).isEmpty())
        assertTrue(linkedThreadPreview("42", "11", detail).isEmpty())
        assertTrue(linkedThreadPreview("42", "0", detail).isEmpty())
    }

    @Test fun countWithoutPreviewOffersPermalinkWhenNoChildIdsArePresent() = runBlocking {
        val parent = child("10", 0, 0).copy(replynum = "1")
        val shown = recentReplies("42", "10", emptySet()) { LoadingState.Success(parent) }.single()
        assertEquals(1, shown.replyRowsMore)
    }
}
