package io.simplelogin.feature.aliaslist

import androidx.paging.LoadState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AliasListTest {
    @Test
    fun emptyListShowsInitialLoading() {
        assertTrue(shouldShowRefreshIndicator(LoadState.Loading, 0, false))
    }

    @Test
    fun backgroundRefreshDoesNotShowLoadingOverCachedRows() {
        assertFalse(shouldShowRefreshIndicator(LoadState.Loading, 20, false))
    }

    @Test
    fun manualRefreshShowsLoadingOverCachedRows() {
        assertTrue(shouldShowRefreshIndicator(LoadState.Loading, 20, true))
    }

    @Test
    fun completedRefreshHidesLoading() {
        assertFalse(shouldShowRefreshIndicator(LoadState.NotLoading(false), 20, true))
    }

    @Test
    fun failedRefreshHidesLoading() {
        assertFalse(shouldShowRefreshIndicator(LoadState.Error(Exception()), 20, true))
    }
}
