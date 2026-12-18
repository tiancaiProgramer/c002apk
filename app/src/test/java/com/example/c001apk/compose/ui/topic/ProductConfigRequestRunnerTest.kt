package com.example.c001apk.compose.ui.topic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class ProductConfigRequestRunnerTest {
    private fun details(title: String) = ProductConfigSheetState.Details(title, emptyList())

    @Test fun switchingSelectionCancelsOldRequestAndKeepsLatestResult() = runBlocking {
        val states = mutableListOf<ProductConfigSheetState>()
        val runner = ProductConfigRequestRunner(this, states::add)
        val oldReply = CompletableDeferred<Unit>()
        runner.load("old", "failed") {
            withContext(NonCancellable) { oldReply.await() }
            details("old")
        }
        yield()
        runner.load("new", "failed") { details("new") }
        yield()
        oldReply.complete(Unit)
        yield()
        assertEquals(details("new"), states.last())
        assertFalse(states.contains(details("old")))
    }

    @Test fun dismissCancelsRequestAndNeverReopensSheet() = runBlocking {
        val states = mutableListOf<ProductConfigSheetState>()
        val runner = ProductConfigRequestRunner(this, states::add)
        val cancelled = CompletableDeferred<Unit>()
        runner.load("phone", "failed") {
            try { awaitCancellation() } finally { cancelled.complete(Unit) }
        }
        yield()
        runner.dismiss()
        cancelled.await()
        assertEquals(ProductConfigSheetState.Hidden, states.last())
    }

    @Test fun retryRepeatsFailedRequestAndShowsLoadingAgain() = runBlocking {
        val states = mutableListOf<ProductConfigSheetState>()
        val runner = ProductConfigRequestRunner(this, states::add)
        var attempts = 0
        runner.load("phone", "failed") {
            if (++attempts == 1) error("timeout")
            details("phone")
        }
        yield()
        assertEquals(ProductConfigSheetState.Error("timeout"), states.last())
        runner.retry()
        assertEquals(ProductConfigSheetState.Loading("phone"), states.last())
        yield()
        assertEquals(details("phone"), states.last())
        assertEquals(2, attempts)
        runner.retry()
        yield()
        assertEquals(2, attempts)
    }

    @Test fun dismissClearsFailedRequestRetry() = runBlocking {
        var attempts = 0
        var state: ProductConfigSheetState = ProductConfigSheetState.Hidden
        val runner = ProductConfigRequestRunner(this) { state = it }
        runner.load("phone", "failed") { attempts++; error("timeout") }
        yield()
        runner.dismiss()
        runner.retry()
        yield()
        assertEquals(1, attempts)
        assertEquals(ProductConfigSheetState.Hidden, state)
    }

    @Test fun comparisonFailureRetriesSameSelectionAndMode() = runBlocking {
        var state: ProductConfigSheetState = ProductConfigSheetState.Hidden
        val runner = ProductConfigRequestRunner(this) { state = it }
        var attempts = 0
        val expected = ProductConfigSheetState.Comparison("my phones", ProductComparisonMode.CROSS_PRODUCT, emptyList())
        runner.load("compare", "failed") {
            if (++attempts == 1) error("offline")
            expected
        }
        yield()
        runner.retry()
        yield()
        assertEquals(expected, state)
    }
}
