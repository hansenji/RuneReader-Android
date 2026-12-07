package dev.vikingsen.runereader.data.network

import dev.vikingsen.runereader.domain.network.NetworkMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class JvmNetworkMonitor(
    initialOnline: Boolean = true,
    override val isUnmetered: Boolean = true,
) : NetworkMonitor {
    private val _isOnline = MutableStateFlow(initialOnline)
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()
}
