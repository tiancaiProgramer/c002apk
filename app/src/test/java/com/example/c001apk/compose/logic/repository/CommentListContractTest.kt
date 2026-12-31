package com.example.c001apk.compose.logic.repository

import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.network.ApiService
import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.ui.feed.readCommentPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Offline contract tests. No real account, request credentials, or network calls. */
class CommentListContractTest {
    private val rejected = """{"status":1030,"error":null,"message":"请求方式错误(1)"}"""

    private fun repo(body: (HttpUrl) -> String): NetworkRepo {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder().request(request).code(200).message("OK")
                .protocol(Protocol.HTTP_1_1)
                .body(body(request.url).toResponseBody()).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://example.invalid/")
            .client(client).addConverterFactory(GsonConverterFactory.create())
            .build().create(ApiService::class.java)
        return NetworkRepo(api, api, api, api)
    }

    private fun rows(range: IntRange, parent: Int = 0) =
        range.joinToString(prefix = """{"status":1,"data":[""", postfix = "]}") {
            """{"entityType":"feed_reply","id":$it,"entityId":$it,"fid":42,"rid":$parent,"rrid":$parent}"""
        }

    private suspend fun NetworkRepo.main(page: Int, first: String?, last: String?) =
        getFeedContentReply("42", "dateline_desc", page, first, last, 1, "feed", 0, 0).first()

    @Test fun fullPagesDoNotFallBackOrTruncateAt36() = runBlocking {
        val calls = mutableListOf<HttpUrl>()
        val api = repo { url ->
            calls.add(url)
            when (url.queryParameter("page")) {
                "1" -> rows(1..30)
                "2" -> rows(31..60)
                else -> rows(IntRange.EMPTY)
            }
        }
        val seen = mutableListOf<String>()
        repeat(3) { index ->
            val first = seen.getOrNull(seen.size - 30)
            val state = readCommentPage<HomeFeedResponse.Data>(
                index + 1, "dateline_desc", false, false,
                regular = { api.main(index + 1, first, seen.lastOrNull()) },
                hot = { error("fallback on a successful page") },
                setUsingHot = { check(!it) },
            )
            if (index == 2) assertEquals(LoadingState.Empty, state)
            else seen.addAll((state as LoadingState.Success).response.map { it.id!! })
        }
        assertEquals((1..60).map { it.toString() }, seen)
        assertEquals(listOf(null, "1", "31"), calls.map { it.queryParameter("firstItem") })
        assertEquals(listOf(null, "30", "60"), calls.map { it.queryParameter("lastItem") })
    }

    @Test fun twoThreadPagesReturn22ChildrenAndThenEnd() = runBlocking {
        val calls = mutableListOf<HttpUrl>()
        val api = repo { url ->
            calls.add(url)
            when (url.queryParameter("page")) {
                "1" -> rows(101..120, 7)
                "2" -> rows(121..122, 7)
                else -> rows(IntRange.EMPTY)
            }
        }
        val children = mutableListOf<HomeFeedResponse.Data>()
        for (page in 1..3) {
            val result = api.getReply2Reply("7", page, children.lastOrNull()?.id).first()
            if (page == 3) assertEquals(LoadingState.Empty, result)
            else children.addAll((result as LoadingState.Success).response)
        }
        assertEquals((101..122).map { it.toString() }, children.map { it.id })
        assertTrue(children.all { it.rootReplyId == 7L })
        assertTrue(calls.all { it.queryParameter("id") == "7" && it.queryParameter("feedType") == "feed_reply" })
        assertEquals(listOf(null, "120", "122"), calls.map { it.queryParameter("lastItem") })
    }

    @Test fun businessRejectionIsNotAnEmptyPageOrCaptcha() = runBlocking {
        val api = repo { rejected }
        val results = listOf(api.main(1, null, null), api.getReply2Reply("7", 1, null).first())
        for (result in results) assertEquals(1030, (result as LoadingState.Error).status)
    }

    @Test fun successfulRefreshAfter1030ReplacesTheLimitedPage() = runBlocking {
        var calls = 0
        val api = repo { if (++calls == 1) rejected else rows(1..20) }
        var partial = false
        var fallbackCalls = 0
        suspend fun refresh() = readCommentPage<HomeFeedResponse.Data>(
            1, "lastupdate_desc", false, partial,
            regular = { api.getFeedContentReply("42", "lastupdate_desc", 1, null, null, 1, "feed", 0, 0).first() },
            hot = { fallbackCalls++; LoadingState.Success(emptyList()) },
            setUsingHot = { partial = it },
        )
        refresh()
        assertTrue(partial)
        assertEquals(20, (refresh() as LoadingState.Success).response.size)
        assertEquals(false, partial)
        assertEquals(1, fallbackCalls)
    }
}
