package com.example.c001apk.compose.ui.home.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse.Data
import com.example.c001apk.compose.logic.state.LoadingState
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CoolPicPagerTest {
    private fun row(json: String) = Gson().fromJson(json, Data::class.java)
    private val header = row("""{"entityType":"card","entityTemplate":"iconScrollCard"}""")
    private val feed = row("""{"entityType":"feed","id":"1"}""")

    @Test fun recommendationFailureDoesNotAdvancePastFirstPage() = runBlocking {
        val pager = CoolPicPager()
        val home = LoadingState.Success(listOf(header))
        val failure = LoadingState.Error("offline")
        assertEquals(failure, pager.load(1, { home }, { failure }))
        val retry = pager.load(1, { home }, { LoadingState.Success(listOf(feed)) })
        assertEquals(LoadingState.Success(listOf(header, feed)), retry)
        assertEquals(failure, pager.load(2, { error("wrong source") }, { failure }))
        assertEquals(LoadingState.Empty, pager.load(2, { error("wrong source") }, { LoadingState.Empty }))
    }

    @Test fun deduplicatesMixedIdentifiersAcrossPages() {
        val first = feed.copy(entityId = "feed:1")
        assertEquals(listOf(header, first), listOf(header, first, feed).distinctCoolPicRows())
    }

    @Test fun nestedFeedsRetainTagsAndCounts() = runBlocking {
        val card = row("""{"entityType":"card","entityTemplate":"verticalColumnsFullPageCard",
            "entities":[{"entityType":"feed","id":"1","replynum":23,"tags":"example",
            "ttitle":"壁纸","likenum":"42","forwardnum":5,"favnum":9,"commentnum":2}]}""")
        val result = CoolPicPager().load(1, { LoadingState.Success(listOf(card)) }, { error("fallback") })
        val item = (result as LoadingState.Success).response.single()
        assertEquals(listOf("23","example","壁纸","42","5","9","2"),
            listOf(item.replynum,item.tags,item.ttitle,item.likenum,item.forwardnum,item.favnum,item.commentnum))
    }

    @Test fun expandsColumnsAndKeepsDistinctFeedsWithoutEntityIds() = runBlocking {
        val columns = row("""{"entityType":"card","entityTemplate":"verticalColumnsFullPageCard",
            "entities":[{"entityType":"feed","id":"1","picArr":["a.jpg"]},
                        {"entityType":"feed","id":"2"}]}""")
        val result = CoolPicPager().load(1,
            { LoadingState.Success(listOf(header, columns, feed)) },
            { error("Unexpected fallback") })
        val rows = (result as LoadingState.Success).response.distinctCoolPicRows()
        assertEquals(listOf(null, "1", "2"), rows.map { it.id })
        assertEquals(listOf("feed_1", "feed_2"), rows.drop(1).map { it.entityId })
        assertEquals(listOf("a.jpg"), rows[1].picArr)
    }

    @Test fun keepsCategoriesAndUsesSameSourceUntilRefresh() = runBlocking {
        val pager = CoolPicPager()
        val pictures = LoadingState.Success(listOf(feed))
        val first = pager.load(1, { LoadingState.Success(listOf(header)) }, { pictures })
        assertEquals(LoadingState.Success(listOf(header, feed)), first)
        assertEquals(LoadingState.Empty, pager.load(2, { error("Wrong cursor") }, { LoadingState.Empty }))
        assertEquals(pictures, pager.load(1, { pictures }, { error("Unexpected fallback") }))
    }

    @Test fun fallsBackForEmptyPageButPreservesServerErrors() = runBlocking {
        val pager = CoolPicPager()
        val pictures = LoadingState.Success(listOf(feed))
        assertEquals(pictures, pager.load(1, { LoadingState.Empty }, { pictures }))
        val failure = LoadingState.Error("server")
        assertEquals(failure, pager.load(1, { failure }, { error("Unexpected fallback") }))
    }
}
