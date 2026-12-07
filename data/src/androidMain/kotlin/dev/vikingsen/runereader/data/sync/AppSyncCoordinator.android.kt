package dev.vikingsen.runereader.data.sync

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal actual fun registerAppForegroundObserver(
    scope: CoroutineScope,
    onForeground: () -> Unit,
) {
    scope.launch(Dispatchers.Main.immediate) {
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onStart(owner: LifecycleOwner) {
                        onForeground()
                    }
                },
            )
        }
    }
}
