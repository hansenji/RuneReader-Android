package dev.vikingsen.runereader.core.network

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface AuthEvent {
    data class SessionExpired(val serverId: String) : AuthEvent
}

class AuthEventBus {
    private val mutableEvents = MutableSharedFlow<AuthEvent>(
        replay = 0,
        extraBufferCapacity = 16,
    )
    val events: SharedFlow<AuthEvent> = mutableEvents.asSharedFlow()

    suspend fun emit(event: AuthEvent) {
        mutableEvents.emit(event)
    }
}
