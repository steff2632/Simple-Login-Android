package io.simplelogin.core.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncCoordinator @Inject constructor(
    private val connectivityObserver: NetworkStatus
) {
    fun refreshTriggers(): Flow<Unit> = merge(
        connectivityObserver.observe()
            .distinctUntilChanged()
            .drop(1)
            .filter { it }
            .map { Unit },
        foregroundEvents(ProcessLifecycleOwner.get().lifecycle)
    )

    internal fun foregroundEvents(lifecycle: Lifecycle): Flow<Unit> = callbackFlow {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> stopped = true
                Lifecycle.Event.ON_START -> {
                    // addObserver replays ON_START when the app is already foregrounded.
                    if (stopped) trySend(Unit)
                    stopped = false
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }
}
