package com.example.c001apk.compose.logic.model

import com.google.gson.Gson

/** The API can return feeds directly or inside its full-page columns card. */
fun List<HomeFeedResponse.Data>.expandFeedColumns(): List<HomeFeedResponse.Data> = flatMap { item ->
    if (item.entityTemplate == "verticalColumnsFullPageCard" && !item.entities.isNullOrEmpty()) {
        item.entities.orEmpty().filter { it.entityType == "feed" }.map { entity ->
            // Data and Entities share API field names; keep the ordinary feed/detail navigation model.
            columnFeedGson.fromJson(columnFeedGson.toJson(entity), HomeFeedResponse.Data::class.java)
        }
    } else listOf(item)
}

private val columnFeedGson = Gson()
