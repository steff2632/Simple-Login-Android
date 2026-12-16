package io.simplelogin.core.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncCoordinatorTest {
    private val coordinator = SyncCoordinator(object : NetworkStatus {
        override fun observe(): Flow<Boolean> = flowOf(true)
        override fun isOnline(): Boolean = true
    })

    @Test
    fun registeringWhileForegroundedDoesNotRefresh() = runTest {
        val owner = TestLifecycleOwner()
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var refreshes = 0
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.foregroundEvents(owner.lifecycle).collect { refreshes++ }
        }

        assertEquals(0, refreshes)
        assertEquals(1, owner.lifecycle.observerCount)
        job.cancelAndJoin()
        assertEquals(0, owner.lifecycle.observerCount)
    }

    @Test
    fun firstStartDoesNotDuplicateTheInitialPagerRefresh() = runTest {
        val owner = TestLifecycleOwner()
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        var refreshes = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.foregroundEvents(owner.lifecycle).collect { refreshes++ }
        }

        owner.lifecycle.currentState = Lifecycle.State.RESUMED

        assertEquals(0, refreshes)
    }

    @Test
    fun returningFromBackgroundRefreshesOncePerReturn() = runTest {
        val owner = TestLifecycleOwner()
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var refreshes = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.foregroundEvents(owner.lifecycle).collect { refreshes++ }
        }

        repeat(2) { index ->
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            assertEquals(index, refreshes)
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            assertEquals(index + 1, refreshes)
        }
    }

    @Test
    fun pauseWithoutBackgroundingDoesNotRefresh() = runTest {
        val owner = TestLifecycleOwner()
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var refreshes = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.foregroundEvents(owner.lifecycle).collect { refreshes++ }
        }

        owner.lifecycle.currentState = Lifecycle.State.STARTED
        owner.lifecycle.currentState = Lifecycle.State.RESUMED

        assertEquals(0, refreshes)
    }

    private class TestLifecycleOwner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }
}
