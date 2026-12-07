package dev.vikingsen.runereader

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dev.vikingsen.runereader.coil.createRuneReaderImageLoader
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.di.sharedAppModules
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.android.get
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

class RuneReaderApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        if (GlobalContext.getOrNull() == null) {
            startKoin {
                androidContext(this@RuneReaderApplication)
                modules(sharedAppModules)
            }
        }
        get<AppSyncCoordinator>().start()
    }

    override fun newImageLoader(context: Context): ImageLoader = createRuneReaderImageLoader(
        context = context,
        koin = getKoin(),
        diskCacheDir = context.cacheDir.resolve("coil_image_cache").toOkioPath(),
    )
}
