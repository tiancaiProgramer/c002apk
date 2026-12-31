package com.example.c001apk.compose.ui.feed

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.example.c001apk.compose.constant.Constants.EMPTY_STRING
import com.example.c001apk.compose.logic.model.FeedArticleContentBean
import com.example.c001apk.compose.logic.model.FeedEntity
import com.example.c001apk.compose.logic.model.HomeFeedResponse
import com.example.c001apk.compose.logic.repository.BlackListRepo
import com.example.c001apk.compose.logic.repository.HistoryFavoriteRepo
import com.example.c001apk.compose.logic.repository.NetworkRepo
import com.example.c001apk.compose.logic.state.FooterState
import com.example.c001apk.compose.logic.state.LoadingState
import com.example.c001apk.compose.ui.base.BaseViewModel
import com.example.c001apk.compose.ui.base.LikeType
import com.example.c001apk.compose.ui.history.HistoryType
import com.example.c001apk.compose.util.CookieUtil
import com.example.c001apk.compose.util.ArticleContentParser
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * Created by bggRGjQaUbCoE on 2024/6/6
 */
@HiltViewModel(assistedFactory = FeedViewModel.ViewModelFactory::class)
class FeedViewModel @AssistedInject constructor(
    @Assisted route: String,
    @Assisted var isViewReply: Boolean,
    networkRepo: NetworkRepo,
    blackListRepo: BlackListRepo,
    private val historyFavoriteRepo: HistoryFavoriteRepo,
) : BaseViewModel(networkRepo, blackListRepo) {

    @AssistedFactory
    interface ViewModelFactory {
        fun create(id: String, isViewReply: Boolean): FeedViewModel
    }

    var routeId = route
        private set
    private var target = FeedTarget.parse(route)
    val linkedReplyId: String? get() = target?.replyId
    val id: String get() = target?.feedId.orEmpty()

    var feedState by mutableStateOf<LoadingState<HomeFeedResponse.Data>>(LoadingState.Loading)
        private set

    var itemSize = 2

    lateinit var replyType: String
    private var discussMode: Int = 1
    var listType: String = "lastupdate_desc"
    var feedType: String = "feed"
    private var blockStatus = 0
    var fromFeedAuthor = 0

    private var topId: String? = null
    private var meId: String? = null
    private var recentIds: String? = null
    private val recentCache = java.util.concurrent.ConcurrentHashMap<String, HomeFeedResponse.Data>()
    private var hotFinished = false
    private var hotFirst: String? = null
    private var hotLast: String? = null

    var articleList: List<FeedArticleContentBean>? = null

    private var feedJob: Job? = null
    private var anchorJob: Job? = null

    var replyCount by mutableStateOf("0")
    var isFav by mutableStateOf(false)
    var isBlocked by mutableStateOf(false)

    private suspend fun recordHistory(
        username: String,
        avatar: String,
        device: String,
        message: String,
        pubDate: String,
        type: HistoryType = HistoryType.HISTORY
    ) {
        when (type) {
            HistoryType.FAV -> historyFavoriteRepo.insertFavorite(
                FeedEntity(id, feedUid, username, avatar, device, message, pubDate)
            )

            HistoryType.HISTORY -> historyFavoriteRepo.insertHistory(
                FeedEntity(id, feedUid, username, avatar, device, message, pubDate)
            )
        }

    }

    private fun fetchFeedData() {
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            val requested = target
            if (requested == null) {
                feedState = LoadingState.Error("无效的动态链接")
                isRefreshing = false
                return@launch
            }
            networkRepo.getFeedContent("/v6/feed/detail?id=${requested.route}")
                .collect { state ->
                    if (requested != target) return@collect
                    if (state is LoadingState.Success) {
                        val response = state.response

                        recentCache.clear()
                        recentIds = response.recentReplyIds
                        feedUid = response.uid.orEmpty()
                        feedUsername = response.username.orEmpty()
                        replyCount = response.replynum.orEmpty()
                        feedTypeName = response.feedTypeName.orEmpty()
                        feedType = response.feedType.orEmpty()

                        articleList = kotlinx.coroutines.withContext(Dispatchers.Default) {
                            ArticleContentParser.parse(response.messageRawOutput)
                        }
                        itemSize = 2
                        if (!articleList.isNullOrEmpty()) {

                            if (!response.messageCover.isNullOrEmpty()) itemSize++
                            if (!response.messageTitle.isNullOrEmpty() || !response.title.isNullOrEmpty()) itemSize++
                            if (response.targetRow != null || !response.relationRows.isNullOrEmpty())
                                itemSize++
                            itemSize += articleList?.size ?: 0
                        }

                        response.topReplyRows = CommentPage(response.topReplyRows.orEmpty()).visible(::blocked)
                        response.replyMeRows = CommentPage(response.replyMeRows.orEmpty()).visible(::blocked)
                        if (!response.topReplyRows.isNullOrEmpty()) {
                            response.topReplyRows?.getOrNull(0)?.let { reply ->
                                topId = reply.id
                                val unameTag = when (reply.uid) {
                                    feedUid -> " [楼主]"
                                    else -> EMPTY_STRING
                                }
                                reply.username = "${reply.username}$unameTag [置顶]"
                                if (!reply.replyRows.isNullOrEmpty()) {
                                    reply.replyRows = reply.replyRows?.map {
                                        inlineReply(it, reply.uid)
                                    }
                                }
                            }
                        }
                        if (!response.replyMeRows.isNullOrEmpty()) {
                            response.replyMeRows?.getOrNull(0)?.let { reply ->
                                meId = reply.id
                                if (!reply.replyRows.isNullOrEmpty()) {
                                    reply.replyRows = reply.replyRows?.map {
                                        inlineReply(it, reply.uid)
                                    }
                                }
                            }
                        }
                        feedState = state
                        fetchData()
                        resolveAnchor(requested)

                        if (CookieUtil.recordHistory && !historyFavoriteRepo.checkHistory(id)) {
                            recordHistory(
                                username = response.username.orEmpty(),
                                avatar = response.userAvatar.orEmpty(),
                                device = response.deviceTitle.orEmpty(),
                                message = with(response.message.orEmpty()) {
                                    if (this.length > 150) this.substring(0, 150) else this
                                },
                                pubDate = response.dateline.toString()
                            )
                        }
                        isFav = historyFavoriteRepo.checkFavorite(id)
                        isBlocked = blackListRepo.checkUid(feedUid)
                    } else {
                        feedState = state
                        isRefreshing = false
                    }
                }
        }
    }

    lateinit var feedUid: String
    lateinit var feedUsername: String
    var feedTypeName by mutableStateOf(EMPTY_STRING)

    var usingHotReplies by mutableStateOf(false)
        private set

    val filteringLoadedReplies: Boolean
        get() = usingHotReplies && (fromFeedAuthor == 1 || listType == "dateline_desc")

    val visibleReplyState by derivedStateOf {
        val state = loadingState
        if (filteringLoadedReplies && state is LoadingState.Success) {
            val feed = (feedState as? LoadingState.Success)?.response
            LoadingState.Success(filterLoadedReplies(
                state.response, feed?.topReplyRows?.firstOrNull(), feed?.replyMeRows?.firstOrNull(),
                if (fromFeedAuthor == 1) feed?.uid.orEmpty() else null,
            ))
        } else state
    }

    private var commentJob: Job? = null

    private suspend fun blocked(row: HomeFeedResponse.Data): Boolean =
        blackListRepo.checkUid(row.fromuid?.takeIf { it.isNotBlank() } ?: row.uid.orEmpty()) ||
            blackListRepo.checkTopic(row.tags + row.ttitle + row.relationRows?.firstOrNull()?.title)

    private fun stopComments() {
        commentJob?.cancel()
        commentJob = null
        isLoadMore = false
        isRefreshing = false
    }

    override fun fetchData() {
        if (commentJob?.isActive == true || target == null) return
        commentJob = viewModelScope.launch {
            try {
                loadCommentPages(next = { loadCommentPage() }) {
                    isEnd = true
                    footerState = FooterState.Error("连续多页没有新评论，点击继续")
                }
            } finally {
                if (isActive) {
                    isLoadMore = false
                    isRefreshing = false
                }
            }
        }
    }

    private suspend fun loadCommentPage(): Boolean {
        val state = customFetchData().first { it !is LoadingState.Loading }
        when (state) {
            LoadingState.Empty -> {
                isEnd = true
                if (page == 1) loadingState = state
                footerState = if (page > 1) FooterState.End else FooterState.Success
            }
            is LoadingState.Error -> {
                isEnd = true
                if (loadingState is LoadingState.Success) footerState = FooterState.Error(state.errMsg)
                else loadingState = state
            }
            is LoadingState.Success -> {
                val raw = CommentPage(state.response)
                val newRows = handleResponse(raw.visible(::blocked))
                val previous = if (page == 1) emptyList()
                    else (loadingState as? LoadingState.Success)?.response.orEmpty()
                val merged = (previous + newRows).distinctBy { it.id }
                firstItem = raw.first ?: firstItem
                lastItem = raw.last ?: lastItem
                page++
                isEnd = if (usingHotReplies) hotFinished else raw.ended
                loadingState = LoadingState.Success(merged)
                footerState = if (isEnd) FooterState.End else FooterState.Success
                return isEnd || merged.size > previous.size
            }
            LoadingState.Loading -> Unit
        }
        return true
    }

    private fun resolveAnchor(requested: FeedTarget) {
        val rid = requested.replyId ?: return
        if (meId != null || topId == rid) return
        anchorJob = viewModelScope.launch {
            val root = resolveReplyAnchor(requested.feedId, rid) {
                networkRepo.getReplyDetail(it).first()
            } ?: return@launch
            val row = CommentPage(listOf(root)).visible(::blocked).singleOrNull() ?: return@launch
            val feed = (feedState as? LoadingState.Success)?.response ?: return@launch
            if (requested != target || !feed.replyMeRows.isNullOrEmpty() || row.id == topId) return@launch
            val anchor = handleResponse(listOf(row)).firstOrNull() ?: return@launch
            meId = anchor.id
            feedState = LoadingState.Success(feed.copy(replyMeRows = listOf(anchor)))
            if (listType == "lastupdate_desc") {
                (loadingState as? LoadingState.Success)?.let { current ->
                    loadingState = LoadingState.Success(current.response.filterNot { it.id == meId })
                }
            }
        }
    }

    override suspend fun customFetchData() = flow {
        val requested = target ?: return@flow
        val feedId = requested.feedId
        val requestPage = page
        val order = listType
        val author = fromFeedAuthor
        val result = readCommentPage(
            page = requestPage,
            listType = order,
            authorOnly = author != 0,
            usingHot = usingHotReplies,
            regular = {
                networkRepo.getFeedContentReply(
                    feedId, order, requestPage, firstItem, lastItem, discussMode,
                    feedType, blockStatus, author
                ).first()
            },
            hot = {
                if (hotFinished && requestPage > 1) return@readCommentPage LoadingState.Empty
                val hot = networkRepo.getHotReplies(
                    feedId, requestPage, hotFirst.takeIf { requestPage > 1 },
                    hotLast.takeIf { requestPage > 1 }, discussMode
                ).first()
                if (hot is LoadingState.Success && requested == target &&
                    order == listType && author == fromFeedAuthor) {
                    // Adding recent rows must not alter the server's popular-list cursors.
                    val raw = CommentPage(hot.response)
                    hotFirst = raw.first ?: hotFirst
                    hotLast = raw.last ?: hotLast
                    hotFinished = raw.ended
                }
                if (includeRecentReplies(order, author == 1, requestPage, hotFinished || hot == LoadingState.Empty) &&
                    (hot is LoadingState.Success || hot == LoadingState.Empty) && requested == target &&
                    order == listType && author == fromFeedAuthor) {
                    val popular = (hot as? LoadingState.Success)?.response.orEmpty()
                    val visible = popular.mapTo(mutableSetOf(topId, meId)) { it.id }
                    if (requestPage > 1) {
                        (loadingState as? LoadingState.Success)?.response?.mapTo(visible) { it.id }
                    }
                    hotFinished = hotFinished || hot == LoadingState.Empty
                    val recent = recentReplies(feedId, recentIds, visible) { rid ->
                        if (requested != target) LoadingState.Empty
                        else recentCache[rid]?.let { LoadingState.Success(it.copy()) }
                            ?: kotlinx.coroutines.withTimeoutOrNull(2500L) {
                                networkRepo.getReplyDetail(rid).first()
                            } ?: LoadingState.Empty
                    }
                    if (requested == target) {
                        // Cache only raw, validated rows. The renderer decorates its copies.
                        recent.forEach { row -> row.id?.let { recentCache[it] = row.copy() } }
                    }
                    if (recent.isEmpty()) hot else LoadingState.Success(popular + recent)
                } else hot
            },
            setUsingHot = {
                if (requested == target && order == listType && author == fromFeedAuthor) usingHotReplies = it
            },
        )
        if (requested == target && order == listType && author == fromFeedAuthor) emit(result)
    }

    private var isSwitchingOrder = false

    fun changeReplyOrder(order: String, authorOnly: Boolean) {
        stopComments()
        isSwitchingOrder = true
        listType = order
        fromFeedAuthor = if (authorOnly) 1 else 0
        usingHotReplies = false
        loadingState = LoadingState.Loading
        footerState = FooterState.Success
    }

    override fun handleResponse(response: List<HomeFeedResponse.Data>): List<HomeFeedResponse.Data> {
        response.forEach { item ->
            item.username =
                "${item.username}${if (item.uid == feedUid) " [楼主]" else EMPTY_STRING}"
            if (!item.replyRows.isNullOrEmpty()) {
                item.replyRows = item.replyRows?.map {
                    inlineReply(it, item.uid)
                }
            }
        }

        return response.distinctBy { it.id }
            .filterNot {
                if (listType == "lastupdate_desc")
                    it.id in listOf(topId, meId)
                else false
            }
    }

    var isPull = false
    override fun refresh() {
        if (!isRefreshing && !isLoadMore) {
            if (feedState is LoadingState.Success) {
                if (!isSwitchingOrder) recentCache.clear()
                isSwitchingOrder = false
                resetParams()
                isRefreshing = true
                fetchData()
            } else {
                if (isPull) {
                    isPull = false
                    viewModelScope.launch {
                        isRefreshing = true
                        delay(50)
                        isRefreshing = false
                    }
                }
                feedState = LoadingState.Loading
                fetchFeedData()
            }
        }
    }

    private fun inlineReply(reply: HomeFeedResponse.Data, parentUid: String?) = reply.copy(
        originalReplyMessage = reply.message.orEmpty(),
        message = generateMess(reply, feedUid, parentUid),
    )

    private fun generateMess(
        reply: HomeFeedResponse.Data,
        feedUid: String?,
        uid: String?
    ): String = run {
        val replyTag =
            when (reply.uid) {
                feedUid -> " [楼主] "
                uid -> " [层主] "
                else -> EMPTY_STRING
            }

        val rReplyTag =
            when (reply.ruid) {
                feedUid -> " [楼主] "
                uid -> " [层主] "
                else -> EMPTY_STRING
            }

        val rReplyUser =
            when (reply.ruid) {
                uid -> EMPTY_STRING
                else -> """<a class="feed-link-uname" href="/u/${reply.ruid}">${reply.rusername}${rReplyTag}</a>"""
            }

        val replyPic =
            when (reply.pic) {
                EMPTY_STRING -> EMPTY_STRING
                else -> """ <a class=\"feed-forward-pic\" href=${reply.pic}>查看图片(${reply.picArr?.size})</a>"""
            }

        """<a class="feed-link-uname" href="/u/${reply.uid}">${reply.username}${replyTag}</a>回复${rReplyUser}: ${reply.message}${replyPic}"""

    }

    var isSheet: Boolean = false
    var frid: String? = null
    lateinit var replyId: String
    lateinit var replyUid: String
    lateinit var replyName: String
    private var replyPage = 1
    private var replyLastItem: String? = null
    var isEndReply by mutableStateOf(false)
    private var threadJob: Job? = null
    private val attemptedReferences = mutableSetOf<String>()
    var moreReferences by mutableStateOf(false)
        private set
    private var isLoadMoreReply = false
    var replyLoadingState by mutableStateOf<LoadingState<List<HomeFeedResponse.Data>>>(LoadingState.Loading)
        private set
    var replyFooterState by mutableStateOf<FooterState>(FooterState.Success)
        private set

    private var activeThread by mutableStateOf<ReplyThread?>(null)
    val sheetHasParent: Boolean get() = activeThread?.parent != null

    fun openReplyThread(id: String, uid: String, frid: String?) {
        resetReplyState()
        activeThread = ReplyThread(id, uid, frid?.takeIf { it.isNotBlank() })
        fetchTotalReply()
    }

    private fun getReplyTop(thread: ReplyThread): HomeFeedResponse.Data? {
        val root = thread.parent ?: thread.id
        val feed = (feedState as? LoadingState.Success)?.response
        val parent = feed?.topReplyRows?.firstOrNull { it.id == root }
            ?: feed?.replyMeRows?.firstOrNull { it.id == root }
            ?: (loadingState as? LoadingState.Success)?.response?.find { it.id == root }
        return if (thread.parent == null) parent
        else parent?.replyRows?.find { it.id == thread.id }?.let {
            it.copy(message = it.originalReplyMessage ?: it.message)
        }
    }

    private fun fetchTotalReply() {
        val thread = activeThread ?: return
        threadJob?.cancel()
        threadJob = viewModelScope.launch {
            try {
                loadCommentPages(next = { loadThreadPage(thread) }) {
                    isEndReply = true
                    replyFooterState = FooterState.Error("连续多页没有新回复，点击继续")
                }
            } finally {
                if (thread === activeThread) isLoadMoreReply = false
            }
        }
    }

    private suspend fun loadThreadPage(thread: ReplyThread): Boolean {
        val state = networkRepo.getReply2Reply(thread.id, replyPage, replyLastItem)
            .first { it !is LoadingState.Loading }
        if (thread !== activeThread) return true
        when (state) {
            LoadingState.Empty -> {
                if (replyPage == 1) {
                    replyLoadingState = getReplyTop(thread)?.let {
                        LoadingState.Success(listOf(it))
                    } ?: state
                }
                replyFooterState = FooterState.End
                isEndReply = true
                moreReferences = false
            }
            is LoadingState.Error -> handleThreadError(thread, state)
            is LoadingState.Success -> {
                val raw = CommentPage(state.response)
                val children = raw.visible(::blocked).filterNot { it.id == thread.id }
                    .map { it.copy(username = generateName(it, thread.uid)) }
                if (thread !== activeThread) return true
                val previous = if (replyPage == 1) listOfNotNull(getReplyTop(thread))
                    else (replyLoadingState as? LoadingState.Success)?.response.orEmpty()
                val merged = (previous + children).distinctBy { it.id }
                moreReferences = false
                replyLastItem = raw.last ?: replyLastItem
                replyPage++
                isEndReply = raw.ended
                replyLoadingState = LoadingState.Success(merged)
                replyFooterState = if (raw.ended) FooterState.End else FooterState.Success
                return raw.ended || merged.size > previous.size
            }
            LoadingState.Loading -> Unit
        }
        return true
    }

    private suspend fun handleThreadError(thread: ReplyThread, state: LoadingState.Error) {
        val requestedId = thread.id
        isEndReply = true
        if (state.status == 1030 && replyPage == 1 &&
            replyLoadingState !is LoadingState.Success) {
            val parent = getReplyTop(thread)
            var preview = parent?.replyRows.orEmpty()
            if (parent != null && preview.isEmpty() && thread.parent == null &&
                (parent.replynum?.toIntOrNull() ?: 0) > 0 && requestedId.isPublicId()) {
                val feedId = id
                val detail = networkRepo.getFeedContent(
                    "/v6/feed/detail?id=$feedId&rid=$requestedId"
                ).first()
                if (thread !== activeThread || feedId != id) return
                if (detail !is LoadingState.Success) {
                    replyLoadingState = if (detail is LoadingState.Error) detail else state
                    return
                }
                preview = CommentPage(linkedThreadPreview(feedId, requestedId, detail.response))
                    .visible(::blocked)
            }
            val hasReferences = parent != null && thread.parent == null &&
                threadReferences(parent, preview).isNotEmpty()
            if (parent != null && (preview.isNotEmpty() || hasReferences)) {
                val replies = preview.map {
                    it.copy(
                        username = generateName(it, thread.uid),
                        message = it.originalReplyMessage ?: it.message,
                    )
                }
                replyLoadingState = LoadingState.Success(listOf(parent) + replies)
                if (hasReferences && replies.size < (parent.replynum?.toIntOrNull() ?: Int.MAX_VALUE)) {
                    appendReferences(thread, parent, replies)
                } else {
                    replyFooterState = partialThreadFooter(replies.size)
                }
            } else {
                replyLoadingState = state
            }
        } else if (replyLoadingState is LoadingState.Success) {
            val size = (replyLoadingState as? LoadingState.Success)?.response.orEmpty().size - 1
            replyFooterState = if (state.status == 1030 && replyPage == 1)
                partialThreadFooter(size) else FooterState.Error(state.errMsg)
        } else {
            replyLoadingState = state
        }
    }

    private fun generateName(data: HomeFeedResponse.Data, uid: String): String = run {
        val replyTag =
            when (data.uid) {
                feedUid -> " [楼主] "
                uid -> " [层主] "
                else -> EMPTY_STRING
            }

        val rReplyTag =
            when (data.ruid) {
                feedUid -> " [楼主] "
                uid -> " [层主] "
                else -> EMPTY_STRING
            }

        if (data.ruid == "0")
            """<a class="feed-link-uname" href="/u/${data.uid}">${data.username}$replyTag</a>"""
        else
            """<a class="feed-link-uname" href="/u/${data.uid}">${data.username}$replyTag</a>回复<a class="feed-link-uname" href="/u/${data.rusername}">${data.rusername}$rReplyTag</a>"""
    }

    private fun partialThreadFooter(count: Int) = FooterState.Error(
        if (count == 0) "回复暂不可用，点击重试完整列表"
        else "已加载 ${count} 条回复，点击重试完整列表"
    )

    private suspend fun appendReferences(thread: ReplyThread, parent: HomeFeedResponse.Data, children: List<HomeFeedResponse.Data>) {
        val requestedFeed = id
        val uid = thread.uid
        moreReferences = false
        replyFooterState = FooterState.Loading
        var interrupted = false
        val added = readThreadReferences(requestedFeed, parent, children, attemptedReferences) { rid ->
            attemptedReferences.add(rid)
            val result = kotlinx.coroutines.withTimeoutOrNull(2500L) {
                networkRepo.getReplyDetail(rid).first()
            } ?: LoadingState.Empty
            interrupted = result !is LoadingState.Success && !result.isMissingReply()
            result
        }.filterNot { blocked(it) }
        if (requestedFeed != id || thread !== activeThread) return
        val current = (replyLoadingState as? LoadingState.Success)?.response ?: return
        if (current.firstOrNull()?.id != parent.id) return
        val merged = (current.drop(1) + added.map {
            it.copy(username = generateName(it, uid))
        }).distinctBy { it.id }.sortedBy { it.dateline }
        replyLoadingState = LoadingState.Success(listOf(current.first()) + merged)
        moreReferences = !interrupted && threadReferences(parent, merged, attemptedReferences).isNotEmpty()
        replyFooterState = partialThreadFooter(merged.size)
    }

    fun loadReferences() {
        val thread = activeThread ?: return
        if (!moreReferences || threadJob?.isActive == true) return
        val current = (replyLoadingState as? LoadingState.Success)?.response ?: return
        val parent = current.firstOrNull() ?: return
        threadJob = viewModelScope.launch {
            appendReferences(thread, parent, current.drop(1))
        }
    }

    fun resetReplyState() {
        activeThread = null
        threadJob?.cancel()
        attemptedReferences.clear()
        moreReferences = false
        replyPage = 1
        isLoadMoreReply = false
        isEndReply = false
        replyLastItem = null
        replyLoadingState = LoadingState.Loading
        replyFooterState = FooterState.Success
    }

    fun loadMoreReply() {
        if (activeThread != null && !isLoadMoreReply && threadJob?.isActive != true) {
            isLoadMoreReply = true
            if (replyLoadingState is LoadingState.Success) {
                replyFooterState = FooterState.Loading
            } else {
                replyLoadingState = LoadingState.Loading
            }
            fetchTotalReply()
        }
    }

    override fun handleLikeResponse(id: String, like: Int, count: String?): Boolean? {
        return if (id in listOf(this.id, topId, meId)) {
            var response = (feedState as LoadingState.Success).response
            val isLike = if (like == 1) 0 else 1
            when (id) {
                this.id -> {
                    response = response.copy(
                        likenum = count,
                        userAction = HomeFeedResponse.UserAction(isLike)
                    )
                }

                topId -> {
                    response.topReplyRows?.getOrNull(0)?.let {
                        response = response.copy(
                            topReplyRows = listOf(
                                it.copy(
                                    likenum = count,
                                    userAction = HomeFeedResponse.UserAction(isLike)
                                )
                            )
                        )
                    }

                }

                meId -> {
                    response.replyMeRows?.getOrNull(0)?.let {
                        response = response.copy(
                            replyMeRows = listOf(
                                it.copy(
                                    likenum = count,
                                    userAction = HomeFeedResponse.UserAction(isLike)
                                )
                            )
                        )
                    }

                }
            }
            feedState = LoadingState.Success(response)
            true
        } else null
    }

    fun blockUser() {
        viewModelScope.launch(Dispatchers.IO) {
            if (isBlocked)
                blackListRepo.deleteUid(feedUid)
            else
                blackListRepo.saveUid(feedUid)
            isBlocked = !isBlocked
        }
    }

    fun onFav() {
        viewModelScope.launch(Dispatchers.IO) {
            if (isFav) {
                historyFavoriteRepo.deleteFavorite(id)
            } else {
                val response = (feedState as LoadingState.Success).response
                recordHistory(
                    username = response.username.orEmpty(),
                    avatar = response.userAvatar.orEmpty(),
                    device = response.deviceTitle.orEmpty(),
                    message = with(response.message.orEmpty()) {
                        if (this.length > 150) this.substring(0, 150) else this
                    },
                    pubDate = response.dateline.toString(),
                    type = HistoryType.FAV
                )
            }
            isFav = !isFav
        }
    }

    override fun handleBlockUser(
        uid: String,
        response: List<HomeFeedResponse.Data>
    ): List<HomeFeedResponse.Data>? {
        var feedResponse = (feedState as LoadingState.Success).response
        feedResponse.topReplyRows?.getOrNull(0)?.let { reply ->
            feedResponse = if (reply.uid == uid)
                feedResponse.copy(topReplyRows = null)
            else
                feedResponse.copy(
                    topReplyRows = listOf(
                        reply.copy(
                            replyRows = reply.replyRows?.filterNot { it.uid == uid }
                        )
                    )
                )
        }
        feedResponse.replyMeRows?.getOrNull(0)?.let { reply ->
            feedResponse = if (reply.uid == uid)
                feedResponse.copy(replyMeRows = null)
            else
                feedResponse.copy(
                    replyMeRows = listOf(
                        reply.copy(
                            replyRows = reply.replyRows?.filterNot { it.uid == uid }
                        )
                    )
                )
        }
        feedState = LoadingState.Success(feedResponse)
        return if (frid.isNullOrEmpty()) null
        else response.map { item ->
            if (item.id == frid) {
                item.copy(replyRows = item.replyRows?.filterNot { it.uid == uid })
            } else item
        }
    }

    fun onBlockReplyUser(uid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            blackListRepo.saveUid(uid)

            if (replyLoadingState is LoadingState.Success) {
                val response =
                    (replyLoadingState as LoadingState.Success).response.filterNot { it.uid == uid }
                replyLoadingState = LoadingState.Success(response)
            }
        }
    }

    fun onDeleteRely(id: String, deleteType: LikeType) {
        val url = if (deleteType == LikeType.FEED) "/v6/feed/deleteFeed"
        else "/v6/feed/deleteReply"
        viewModelScope.launch(Dispatchers.IO) {
            networkRepo.postDelete(url, id)
                .collect { result ->
                    val response = result.getOrNull()
                    if (response != null) {
                        if (!response.message.isNullOrEmpty()) {
                            toastText = response.message
                        } else if (response.data?.count == "删除成功") {
                            toastText = response.data.count
                            val dataList =
                                (replyLoadingState as LoadingState.Success).response.filterNot { it.id == id }
                            replyLoadingState = LoadingState.Success(dataList)
                        }
                    } else {
                        toastText = result.exceptionOrNull()?.message ?: "response is null"
                        result.exceptionOrNull()?.printStackTrace()
                    }
                }
        }
    }

    fun onLikeReply(id: String, like: Int, likeType: LikeType) {
        val isLike = when (likeType) {
            LikeType.FEED -> if (like == 1) "unlike" else "like"
            LikeType.REPLY -> if (like == 1) "unLikeReply" else "likeReply"
        }
        val likeUrl = "/v6/feed/$isLike"
        viewModelScope.launch(Dispatchers.IO) {
            networkRepo.postLike(likeUrl, id)
                .collect { result ->
                    val response = result.getOrNull()
                    if (response != null) {
                        if (response.data != null) {
                            if (!response.message.isNullOrEmpty()) {
                                toastText = response.message
                            } else if (handleLikeResponse(id, like, response.data.count) == null) {
                                val dataList =
                                    (replyLoadingState as LoadingState.Success).response.map {
                                        if (it.id == id) {
                                            it.copy(
                                                likenum = response.data.count,
                                                userAction = it.userAction?.copy(like = if (like == 1) 0 else 1)
                                            )
                                        } else it
                                    }
                                replyLoadingState = LoadingState.Success(dataList)
                            }
                        }
                    } else {
                        toastText = result.exceptionOrNull()?.message ?: "response is null"
                        result.exceptionOrNull()?.printStackTrace()
                    }
                }
        }
    }

    fun updateReply(data: HomeFeedResponse.Data) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isSheet) {
                isSheet = false
                val reply = data.copy(username = generateName(data, replyUid))
                var response = (replyLoadingState as? LoadingState.Success)?.response ?: emptyList()
                val position = response.map { it.id }.indexOf(replyId)
                response = response.toMutableList().also {
                    it.add(position + 1, reply)
                }
                replyLoadingState = LoadingState.Success(response)
            } else {
                val reply = inlineReply(data, replyUid)
                if ((frid ?: replyId) in listOf(topId, meId)) {
                    var feedResponse = (feedState as LoadingState.Success).response
                    if ((frid ?: replyId) == topId)
                        feedResponse.topReplyRows?.getOrNull(0)?.let {
                            feedResponse = feedResponse.copy(
                                topReplyRows = listOf(
                                    it.copy(
                                        replyRows = (it.replyRows ?: emptyList()) + listOf(reply)
                                    )
                                )
                            )
                        }
                    else
                        feedResponse.replyMeRows?.getOrNull(0)?.let {
                            feedResponse = feedResponse.copy(
                                replyMeRows = listOf(
                                    it.copy(
                                        replyRows = (it.replyRows ?: emptyList()) + listOf(reply)
                                    )
                                )
                            )
                        }
                    feedState = LoadingState.Success(feedResponse)
                } else {
                    var response = (loadingState as? LoadingState.Success)?.response ?: emptyList()
                    response = if (replyType == "feed") {
                        listOf(data) + response
                    } else {
                        response.map { item ->
                            if (item.id == (frid ?: replyId)) {
                                item.copy(
                                    replyRows = (item.replyRows ?: emptyList()) + listOf(reply)
                                )
                            } else item
                        }
                    }
                    loadingState = LoadingState.Success(response)
                }
            }
        }
    }

    override fun handleDeleteResponse(
        id: String,
        response: List<HomeFeedResponse.Data>
    ): List<HomeFeedResponse.Data>? {
        return if (!frid.isNullOrEmpty()) {
            when (frid) {
                topId, meId -> {
                    var feedResponse = (feedState as LoadingState.Success).response
                    if (frid == topId)
                        feedResponse.topReplyRows?.getOrNull(0)?.let { reply ->
                            feedResponse = feedResponse.copy(
                                topReplyRows = listOf(
                                    reply.copy(replyRows = reply.replyRows?.filterNot { it.id == id })
                                )
                            )
                        }
                    else
                        feedResponse.replyMeRows?.getOrNull(0)?.let { reply ->
                            feedResponse = feedResponse.copy(
                                replyMeRows = listOf(
                                    reply.copy(replyRows = reply.replyRows?.filterNot { it.id == id })
                                )
                            )
                        }
                    feedState = LoadingState.Success(feedResponse)
                    null
                }

                else -> {
                    response.map { item ->
                        if (item.id == frid)
                            item.copy(replyRows = item.replyRows?.filterNot { it.id == id })
                        else item
                    }
                }
            }
        } else {
            if (id in listOf(topId, meId)) {
                var feedResponse = (feedState as LoadingState.Success).response
                feedResponse = if (id == topId)
                    feedResponse.copy(topReplyRows = null)
                else
                    feedResponse.copy(replyMeRows = null)
                feedState = LoadingState.Success(feedResponse)
                null
            } else super.handleDeleteResponse(id, response)
        }
    }

    fun refresh(id: String, isViewReply: Boolean) {
        usingHotReplies = false
        topId = null
        meId = null
        recentIds = null
        isSwitchingOrder = false
        recentCache.clear()
        routeId = id
        target = FeedTarget.parse(id)
        this.isViewReply = isViewReply
        resetParams()
        isRefreshing = false
        articleList = null
        itemSize = 2
        resetState()
        refresh()
    }

    private fun resetParams() {
        page = 1
        isEnd = false
        isLoadMore = false
        hotFinished = false
        hotFirst = null
        hotLast = null
        firstItem = null
        lastItem = null
    }

    fun resetState() {
        feedJob?.cancel()
        anchorJob?.cancel()
        stopComments()
        resetReplyState()
        footerState = FooterState.Success
        feedTypeName = EMPTY_STRING
        feedState = LoadingState.Loading
        loadingState = LoadingState.Loading
    }

    init {
        fetchFeedData()
    }
}
