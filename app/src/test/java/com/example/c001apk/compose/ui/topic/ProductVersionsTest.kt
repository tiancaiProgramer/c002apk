package com.example.c001apk.compose.ui.topic

import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductVersionsTest {
    private val version = HomeFeedResponse.ProductConfig("1", "10", "256GB", null, null, null)
    private val card = Gson().fromJson(
        """{"entityTemplate":"productConfigList","configRows":[{"id":"2","title":"512GB"}]}""",
        HomeFeedResponse.Data::class.java,
    )

    @Test fun usableLayoutSurvivesMissingOrDifferentTabData() {
        val layout = listOf(version)
        assertEquals(layout, productVersions(layout, emptyList()))
        assertEquals(layout, productVersions(layout, listOf(card)))
    }

    @Test fun cardSuppliesMissingVersionsForDetailsAndComparison() {
        assertEquals("2", productVersions(emptyList(), listOf(card)).single().id)
        assertEquals("2", productVersions(listOf(version.copy(id = "")), listOf(card)).single().id)
        assertTrue(productVersions(emptyList(), emptyList()).isEmpty())
    }
}
