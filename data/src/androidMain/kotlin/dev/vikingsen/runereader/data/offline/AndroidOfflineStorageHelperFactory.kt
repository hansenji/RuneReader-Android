package dev.vikingsen.runereader.data.offline

import android.content.Context
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import kotlin.time.Clock

internal fun OfflineStorageHelper(
    context: Context,
    offlineCacheDao: OfflineCacheDao,
    preferencesManager: PreferencesManager,
    clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    minFreeDiskSpaceBytes: Long = OfflineStorageHelper.DEFAULT_MIN_FREE_DISK_SPACE_BYTES,
    usableSpaceProvider: (() -> Long)? = null,
): OfflineStorageHelper {
    val provider = AndroidAppStorageProvider(context)
    return OfflineStorageHelper(
        storageProvider = provider,
        offlineCacheDao = offlineCacheDao,
        preferencesManager = preferencesManager,
        clock = clock,
        minFreeDiskSpaceBytes = minFreeDiskSpaceBytes,
        usableSpaceProvider = usableSpaceProvider ?: {
            provider.usableSpaceBytes(provider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR)
        },
    )
}
