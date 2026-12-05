package dev.vikingsen.runereader.domain.network

import kotlinx.coroutines.flow.StateFlow

interface NetworkMonitor {
    val isOnline: StateFlow<Boolean>
    val isUnmetered: Boolean
}
