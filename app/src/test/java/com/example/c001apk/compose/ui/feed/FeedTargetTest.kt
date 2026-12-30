package com.example.c001apk.compose.ui.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.state.LoadingState
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FeedTargetTest {
    @Test fun separatesTheFeedFromTheCommentAnchor() {
        val target = requireNotNull(FeedTarget.parse("74406267?from=share&rid=611981180#comment"))
        assertEquals("74406267", target.feedId)
        assertEquals("611981180", target.replyId)
        assertEquals("74406267&rid=611981180", target.route)
        assertEquals(target, FeedTarget.parse(target.route))
        assertEquals("74406267", FeedTarget.parse("74406267/")?.route)
    }

    @Test fun doesNotForwardInvalidOrUnrelatedParameters() {
        for (query in listOf("rid=0", "rid=3&rid=4", "rid=1%26page=2", "grid=3", "rid=-2",
            "page=3", "rid=9223372036854775808", "rid=4/5", "rid=")) {
            assertEquals("11", FeedTarget.parse("11?$query")?.route)
        }
        assertNull(FeedTarget.parse("x?id=1"))
        assertNull(FeedTarget.parse("11/22?rid=3"))
        assertNull(FeedTarget.parse("0"))
    }

    private fun reply(id: String, fid: String = "42", parent: Int = 0) = LoadingState.Success(
        Gson().fromJson("""{"id":"$id","fid":"$fid","rid":$parent,
            "entityType":"feed_reply","entityId":"$id"}""", HomeFeedResponse.Data::class.java)
    )

    @Test fun requestsOnlyExplicitMissingRecentIds() = runBlocking {
        val seen = mutableListOf<String>()
        val rows = recentReplies("42", "1,2,3, 4,4,5,6,7,8,foo,0", setOf("6")) {
            seen.add(it)
            reply(it)
        }
        assertEquals(listOf("8","7","5","4"), seen)
        assertEquals(seen, rows.map { it.id })
        assertTrue(recentReplies("42", null, emptySet()) { error("unexpected request") }.isEmpty())
    }

    @Test fun cannotMixFeedsOrPromoteNestedReplies() = runBlocking {
        val rows = recentReplies("42", "1,2,3,4", emptySet()) {
            when (it) {
                "1" -> reply(it, fid = "17")
                "2" -> reply(it, parent = 7)
                "3" -> reply("9")
                else -> reply(it)
            }
        }
        assertEquals(listOf("4"), rows.map { it.id })
    }

    @Test fun stopsOnAnErrorWithoutLosingRows() = runBlocking {
        val rows = recentReplies("42", "1,2,3", emptySet()) {
            when (it) {
                "3" -> reply(it)
                "2" -> LoadingState.Error("需要验证")
                else -> error("request after error")
            }
        }
        assertEquals(listOf("3"), rows.map { it.id })
    }
}
