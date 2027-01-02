package com.example.c001apk.compose.ui.home.feed

import com.example.c001apk.compose.logic.model.HomeFeedResponse.Data
import com.example.c001apk.compose.logic.model.expandFeedColumns
import com.example.c001apk.compose.logic.state.LoadingState

internal class CoolPicPager {
    private var useRecommendations = false

    suspend fun load(
        page: Int,
        home: suspend () -> LoadingState<List<Data>>,
        recommendations: suspend () -> LoadingState<List<Data>>,
    ): LoadingState<List<Data>> {
        // Keep the cursor on the same endpoint until the next refresh.
        if (page == 1) useRecommendations = false
        if (useRecommendations) return recommendations().expanded()

        val result = home().expanded()
        if (page != 1 || result is LoadingState.Error || result is LoadingState.Loading) return result
        val rows = (result as? LoadingState.Success)?.response.orEmpty()
        if (rows.any { it.entityType == "feed" }) return result

        val headers = rows.filter { it.entityType == "card" && it.entityTemplate != "noMoreDataCard" }
        val extra = recommendations().expanded()
        return when (extra) {
            is LoadingState.Success -> {
                useRecommendations = true
                LoadingState.Success(headers + extra.response)
            }
            LoadingState.Empty -> if (headers.isEmpty()) extra else LoadingState.Success(headers)
            // Only a successful page may advance the cursor in BaseViewModel.
            is LoadingState.Error, LoadingState.Loading -> extra
        }
    }

    private fun LoadingState<List<Data>>.expanded(): LoadingState<List<Data>> {
        if (this !is LoadingState.Success) return this
        val rows = response.expandFeedColumns().filterNot { it.entityTemplate == "verticalColumnsFullPageCard" }
        return if (rows.isEmpty()) LoadingState.Empty else LoadingState.Success(rows)
    }
}

internal fun List<Data>.distinctCoolPicRows(): List<Data> =
    map { row ->
        // ItemCard uses entityId as part of its Compose key, even for nested feeds.
        if (row.entityType == "feed" && row.entityId.isNullOrBlank() && !row.id.isNullOrBlank())
            row.copy(entityId = "feed_${row.id}")
        else row
    }.distinctBy { row ->
        val key = if (row.entityType == "feed") row.id?.takeIf { it.isNotBlank() } else null
        row.entityType to (key ?: row.entityId ?: row.id ?: row.entityTemplate)
    }
