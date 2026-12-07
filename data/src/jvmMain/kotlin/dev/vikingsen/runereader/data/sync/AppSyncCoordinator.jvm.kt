package dev.vikingsen.runereader.data.sync

import kotlinx.coroutines.CoroutineScope

internal actual fun registerAppForegroundObserver(
    scope: CoroutineScope,
    onForeground: () -> Unit,
) {
    // Desktop window focus hooks can call AppSyncCoordinator.onAppForegrounded() directly.
}
