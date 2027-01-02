package com.example.c001apk.compose.ui.home.feed

import androidx.lifecycle.viewModelScope
import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.logic.repository.BlackListRepo
import com.example.c001apk.compose.logic.repository.NetworkRepo
import com.example.c001apk.compose.logic.repository.UserPreferencesRepository
import com.example.c001apk.compose.ui.base.BaseViewModel
import com.example.c001apk.compose.ui.home.TabType
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/**
 * Created by bggRGjQaUbCoE on 2024/6/3
 */
@HiltViewModel(assistedFactory = HomeFeedViewModel.ViewModelFactory::class)
class HomeFeedViewModel @AssistedInject constructor(
    @Assisted val type: TabType = TabType.FEED,
    @Assisted("dataListUrl") var dataListUrl: String,
    @Assisted("dataListTitle") var dataListTitle: String,
    @Assisted("installTime") var installTime: String,
    networkRepo: NetworkRepo,
    blackListRepo: BlackListRepo,
    private val userPreferencesRepository: UserPreferencesRepository,
) : BaseViewModel(networkRepo, blackListRepo) {

    @AssistedFactory
    interface ViewModelFactory {
        fun create(
            type: TabType,
            @Assisted("dataListUrl") dataListUrl: String,
            @Assisted("dataListTitle") dataListTitle: String,
            @Assisted("installTime") installTime: String,
        ): HomeFeedViewModel
    }

    private val coolPicPager = CoolPicPager()

    init {
        if (installTime.isEmpty()) {
            installTime = System.currentTimeMillis().toString()
            setInstallTime()
        }
        fetchData()
    }

    override suspend fun customFetchData() = when (type) {
        TabType.COOLPIC -> flow {
            val result = coolPicPager.load(page,
                home = { networkRepo.getDataList(dataListUrl, dataListTitle, null, lastItem, page).first() },
                recommendations = { networkRepo.getCoolPic("", "recommend", page, lastItem).first() }
            )
            if (result is LoadingState.Success) {
                isEnd = result.response.none { it.entityType == "feed" }
            }
            emit(result)
        }

        TabType.FOLLOW, TabType.HOT ->
            networkRepo.getDataList(dataListUrl, dataListTitle, null, lastItem, page)

        TabType.FEED -> networkRepo.getHomeFeed(page, firstLaunch, installTime, null, null)

        else -> throw IllegalArgumentException("invalid type: ${type.name}")
    }

    override fun loadMore() {
        // A failed refresh can leave the previous page visible. Replace it on retry.
        if (type == TabType.COOLPIC && page == 1 && isEnd) refresh() else super.loadMore()
    }

    private fun setInstallTime() {
        viewModelScope.launch {
            userPreferencesRepository.setInstallTime(installTime)
        }
    }

    override fun handleLoadMore(response: List<HomeFeedResponse.Data>): List<HomeFeedResponse.Data> {
        return if (type == TabType.COOLPIC) response.distinctCoolPicRows()
        else response.distinctBy { it.entityId }
    }

}
