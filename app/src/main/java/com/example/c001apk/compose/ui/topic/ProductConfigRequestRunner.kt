package com.example.c001apk.compose.ui.topic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Owns the current sheet request so dismissed or superseded results cannot reopen it. */
internal class ProductConfigRequestRunner(
    private val scope: CoroutineScope,
    private val onState: (ProductConfigSheetState) -> Unit,
) {
    private var job: Job? = null
    private var retryAction: (() -> Unit)? = null

    fun load(
        title: String,
        failureMessage: String,
        request: suspend () -> ProductConfigSheetState,
    ) {
        job?.cancel()
        retryAction = null
        onState(ProductConfigSheetState.Loading(title))
        job = scope.launch {
            try {
                val result = request()
                currentCoroutineContext().ensureActive()
                onState(result)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                retryAction = { load(title, failureMessage, request) }
                onState(ProductConfigSheetState.Error(error.message ?: failureMessage))
            }
        }
    }

    fun retry() {
        retryAction?.invoke()
    }

    fun dismiss() {
        job?.cancel()
        job = null
        retryAction = null
        onState(ProductConfigSheetState.Hidden)
    }
}
