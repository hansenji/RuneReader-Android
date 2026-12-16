package dev.vikingsen.runereader.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.vikingsen.runereader.AppNavViewModel
import dev.vikingsen.runereader.RuneReaderAppShell
import dev.vikingsen.runereader.coil.createRuneReaderImageLoader
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.di.sharedAppModules
import dev.vikingsen.runereader.theme.RuneReaderTheme
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import java.io.File

private const val DESKTOP_MEMORY_CACHE_MAX_BYTES = 256L * 1024 * 1024

fun main(args: Array<String>) {
    val koinApp = GlobalContext.getOrNull() ?: startKoin {
        modules(sharedAppModules)
    }.koin

    val storageProvider: AppStorageProvider = koinApp.get()
    val coilCacheDir = storageProvider.cacheDir / "coil_image_cache"
    SingletonImageLoader.setSafe { context ->
        createRuneReaderImageLoader(
            context = context,
            koin = koinApp,
            diskCacheDir = coilCacheDir,
            maxMemoryCacheBytes = DESKTOP_MEMORY_CACHE_MAX_BYTES,
        )
    }

    koinApp.get<AppSyncCoordinator>().apply {
        start()
        onAppForegrounded() // Desktop has no foreground observer, so resume unfinished downloads and sync at launch.
    }

    val initialFileArg = args.firstOrNull { it.isNotBlank() }?.let { raw ->
        val file = File(raw)
        if (file.exists()) file.toURI().toString() else raw
    }

    application {
        val rootViewModelStoreOwner = remember {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = ViewModelStore()
            }
        }
        val windowState = rememberWindowState(size = DpSize(1280.dp, 840.dp))
        Window(
            onCloseRequest = {
                rootViewModelStoreOwner.viewModelStore.clear()
                SingletonImageLoader.get(PlatformContext.INSTANCE).shutdown()
                stopKoin()
                exitApplication()
            },
            state = windowState,
            title = "Rune Reader",
        ) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides rootViewModelStoreOwner) {
                val appNavViewModel: AppNavViewModel = koinViewModel()
                val authState by appNavViewModel.authState.collectAsStateWithLifecycle()

                LaunchedEffect(initialFileArg) {
                    if (!initialFileArg.isNullOrBlank()) {
                        appNavViewModel.handleActionViewUri(initialFileArg)
                    }
                }

                RuneReaderTheme {
                    RuneReaderAppShell(
                        authState = authState,
                        sessionExpiredEvents = appNavViewModel.sessionExpiredEvents,
                        navEvents = appNavViewModel.navEvents,
                    )
                }
            }
        }
    }
}
