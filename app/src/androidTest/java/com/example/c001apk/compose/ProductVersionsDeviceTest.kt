package com.example.c001apk.compose

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.ui.component.ItemCard
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProductVersionsDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun knownVersionStaysClickableWhileTabFailsAndRecovers() {
        val version = HomeFeedResponse.ProductConfig("42", "1", "12GB+256GB", null, null, null)
        val state = mutableStateOf<LoadingState<List<HomeFeedResponse.Data>>>(LoadingState.Loading)
        var opened: String? = null
        var compared = false
        compose.setContent {
            LazyColumn {
                ItemCard(
                    loadingState = state.value, loadMore = {}, isEnd = true,
                    onViewUser = {}, onViewFeed = { _, _ -> }, onOpenLink = { _, _ -> },
                    onCopyText = {}, onBlockUser = { _, _ -> }, onFollowUser = { _, _ -> },
                    productConfigRows = listOf(version),
                    onViewProductConfig = { opened = it.id },
                    onShowProductConfigComparison = { compared = true },
                )
            }
        }
        compose.onNodeWithText("12GB+256GB").assertIsDisplayed()
        compose.runOnIdle { state.value = LoadingState.Error("请求失败（HTTP 567）") }
        compose.onNodeWithText("请求失败（HTTP 567）").assertIsDisplayed()
        compose.onNodeWithText("参数").performClick()
        compose.onNodeWithText("配置对比").performClick()
        compose.runOnIdle {
            assertEquals("42", opened)
            assertEquals(true, compared)
            state.value = LoadingState.Empty
        }
        compose.onNodeWithText("12GB+256GB").assertIsDisplayed()
        val card = Gson().fromJson(
            """{"entityType":"card","entityTemplate":"productConfigList","title":"版本配置"}""",
            HomeFeedResponse.Data::class.java,
        )
        compose.runOnIdle { state.value = LoadingState.Success(listOf(card)) }
        compose.onAllNodesWithText("12GB+256GB").assertCountEquals(1)
        compose.onAllNodesWithText("版本配置").assertCountEquals(1)
    }
}
