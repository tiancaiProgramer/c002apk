package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse.Data
import com.example.c001apk.compose.logic.state.LoadingState
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CommentPagingTest {
    private fun reply(id: String) = Gson().fromJson(
        """{"id":"$id","fid":"42","entityType":"feed_reply","rid":0}""", Data::class.java
    )

    @Test fun cursorsIgnoreCardsAndSurviveFiltering() = runBlocking {
        val page = CommentPage(listOf(
            reply("1").copy(entityType = "ad"), reply("2"), reply("3"), reply("4"),
            reply("5").copy(entityTemplate = "noMoreDataCard"),
        ))
        assertEquals("2", page.first)
        assertEquals("4", page.last)
        assertTrue(page.ended)
        assertEquals(listOf("3"), page.visible { it.id != "3" }.map { it.id })
    }

    @Test fun stableIdsAndFilteredPreviews() = runBlocking {
        val parent = reply("1").copy(replyRows = listOf(reply("1"), reply("4"), reply("5"), reply("4")))
        val page = CommentPage(listOf(parent, reply("2"), reply("1"), reply("bad")))
        val rows = page.visible { it.id == "5" }
        assertEquals(listOf("1", "2"), rows.map { it.entityId })
        assertEquals(listOf("4"), rows.first().replyRows?.map { it.id })
        assertEquals(4, parent.replyRows?.size)
        assertFalse(page.ended)
    }

    @Test fun stopAtFirstUsefulPage() = runBlocking {
        var calls = 0
        loadCommentPages({ ++calls == 2 }) { fail() }
        assertEquals(2, calls)
    }

    @Test fun boundedWhenEverythingIsHiddenOrDuplicated() = runBlocking {
        var calls = 0
        var pauses = 0
        loadCommentPages({ calls++; false }) { pauses++ }
        assertEquals(3, calls)
        assertEquals(1, pauses)
    }

    @Test fun nestedLinkResolvesCorrectRootOnlyOnce() = runBlocking {
        val child = reply("9").copy(rid = 8L, rootReplyId = 7L)
        val calls = mutableListOf<String>()
        val result = resolveReplyAnchor("42", "9") {
            calls.add(it)
            LoadingState.Success(if (it == "9") child else reply("7").copy(replyRows = listOf(child)))
        }
        assertEquals(listOf("9", "7"), calls)
        assertEquals("7", result?.id)
        assertEquals(listOf("9"), result?.replyRows?.map { it.id })
    }

    @Test fun rejectWrongFeedAndInvalidLinks() = runBlocking {
        assertNull(resolveReplyAnchor("42", "invalid") { error("unexpected request") })
        assertNull(resolveReplyAnchor("42", "9") { LoadingState.Success(reply("8")) })
        assertNull(resolveReplyAnchor("42", "9") { LoadingState.Success(reply("9").copy(fid = "43")) })
        assertNull(resolveReplyAnchor("42", "9") {
            LoadingState.Success(if (it == "9") reply("9").copy(rid = 7L) else reply("7").copy(fid = "43"))
        })
    }
}
