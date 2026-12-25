package com.example.c001apk.compose.ui.topic

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.ui.component.CommonScreen
import com.example.c001apk.compose.util.ReportType
import com.example.c001apk.compose.util.makeToast

/**
 * Created by bggRGjQaUbCoE on 2024/6/9
 */
@Composable
fun TopicContentScreen(
    refreshState: Boolean,
    resetRefreshState: () -> Unit,
    entityType: String,
    id: String?,
    url: String,
    title: String,
    productTitle: String,
    productLogo: String?,
    productConfigRows: List<HomeFeedResponse.ProductConfig>,
    productSheetTopPadding: Dp,
    sortType: ProductSortType,
    paddingValues: PaddingValues,
    onViewUser: (String) -> Unit,
    onViewFeed: (String, Boolean) -> Unit,
    onOpenLink: (String, String?) -> Unit,
    onCopyText: (String?) -> Unit,
    onReport: (String, ReportType) -> Unit,
    isScrollingUp: ((Boolean) -> Unit)? = null,
) {

    val viewModel =
        hiltViewModel<TopicContentViewModel, TopicContentViewModel.ViewModelFactory>(key = title) { factory ->
            factory.create(url, title)
        }

    val comparisonSelections by viewModel.productComparisonSelections.collectAsStateWithLifecycle()
    val selectedComparisonIds = comparisonSelections.mapNotNullTo(linkedSetOf()) { it.config.id }

    if (entityType == "product" && title == "讨论") {
        LaunchedEffect(sortType) {
            if (sortType != viewModel.sortType) {
                viewModel.sortType = sortType
                viewModel.title = when (sortType) {
                    ProductSortType.REPLY -> "最近回复"
                    ProductSortType.HOT -> "热度排序"
                    ProductSortType.DATELINE -> "最新发布"
                }
                viewModel.url = "/page?url=/product/feedList?type=feed&id=$id&" + when (sortType) {
                    ProductSortType.REPLY -> "ignoreEntityById=1"
                    ProductSortType.HOT -> "listType=rank_score"
                    ProductSortType.DATELINE -> "ignoreEntityById=1&listType=dateline_desc"
                }
                viewModel.refresh()
            }
        }
    }

    val versions = if (entityType == "product" && title == "参数") {
        val cards = (viewModel.loadingState as? LoadingState.Success)?.response.orEmpty()
        productVersions(productConfigRows, cards)
    } else emptyList()

    CommonScreen(
        viewModel = viewModel,
        useTradeGrid = url.contains("ershou", ignoreCase = true),
        refreshState = refreshState,
        resetRefreshState = resetRefreshState,
        paddingValues = paddingValues,
        onViewUser = onViewUser,
        onViewFeed = onViewFeed,
        onOpenLink = onOpenLink,
        onCopyText = onCopyText,
        onReport = onReport,
        isScrollingUp = isScrollingUp,
        productConfigRows = versions,
        selectedProductConfigIds = selectedComparisonIds,
        onViewProductConfig = viewModel::showProductConfig,
        onToggleProductConfigComparison = {
            viewModel.toggleGlobalProductComparison(it, productTitle, productLogo)
        },
        onShowProductConfigComparison = {
            viewModel.showCurrentProductConfigComparison(versions, productTitle, productLogo)
        },
        onShowGlobalProductComparison = viewModel::showGlobalProductComparison,
        onToggleProductEntityComparison = { viewModel.toggleGlobalProductComparison(it) },
    )

    ProductConfigSheet(
        state = viewModel.productConfigSheetState,
        topPadding = productSheetTopPadding,
        onDismiss = viewModel::dismissProductConfigSheet,
        onRetry = viewModel::retryProductConfig,
        onRemoveComparison = viewModel::removeGlobalProductComparison,
    )

    val context = LocalContext.current
    viewModel.toastText?.let{
        viewModel.resetToastText()
        context.makeToast(it)
    }

}

// The product layout and the parameters tab are fetched independently.
internal fun productVersions(
    layout: List<HomeFeedResponse.ProductConfig>,
    cards: List<HomeFeedResponse.Data>,
): List<HomeFeedResponse.ProductConfig> {
    if (layout.any { !it.id.isNullOrBlank() }) return layout
    return cards.firstOrNull { it.entityTemplate == "productConfigList" }
        ?.configRows.orEmpty().ifEmpty { layout }
}
