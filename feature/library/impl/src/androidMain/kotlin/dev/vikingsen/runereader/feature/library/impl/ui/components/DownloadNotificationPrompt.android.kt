package dev.vikingsen.runereader.feature.library.impl.ui.components

import dev.vikingsen.runereader.feature.library.impl.resources.*

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.core.content.ContextCompat

/**
 * Wraps a user-initiated download action with an optional one-time POST_NOTIFICATIONS prompt
 * on Android 13+ (API 33+) if notifications are not yet granted and the user has not been prompted.
 * Downloads always proceed regardless of whether the user allows or declines notifications.
 */
@Composable
internal actual fun rememberDownloadWithNotificationPrompt(
    hasPrompted: Boolean?,
    onMarkPrompted: () -> Unit,
): (startDownload: () -> Unit) -> Unit = rememberDownloadWithNotificationPrompt(
    hasPrompted = hasPrompted,
    onMarkPrompted = onMarkPrompted,
    sdkInt = Build.VERSION.SDK_INT,
    isPermissionGranted = null,
    requestPermission = null,
)

@Composable
internal fun rememberDownloadWithNotificationPrompt(
    hasPrompted: Boolean?,
    onMarkPrompted: () -> Unit,
    sdkInt: Int = Build.VERSION.SDK_INT,
    isPermissionGranted: (() -> Boolean)? = null,
    requestPermission: (((Boolean) -> Unit) -> Unit)? = null,
): (startDownload: () -> Unit) -> Unit {
    val context = LocalContext.current
    val latestHasPrompted by rememberUpdatedState(hasPrompted)
    val latestOnMarkPrompted by rememberUpdatedState(onMarkPrompted)

    var promptedLocally by remember { mutableStateOf(false) }
    var showRationaleDialog by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<(() -> Unit)?>(null) }

    val runPendingDownload = {
        val action = pendingDownload
        pendingDownload = null
        action?.invoke()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        runPendingDownload()
    }

    if (showRationaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showRationaleDialog = false
                promptedLocally = true
                latestOnMarkPrompted()
                runPendingDownload()
            },
            title = {
                Text(text = stringResource(Res.string.download_notifications_dialog_title))
            },
            text = {
                Text(text = stringResource(Res.string.download_notifications_dialog_message))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRationaleDialog = false
                        promptedLocally = true
                        latestOnMarkPrompted()
                        if (requestPermission != null) {
                            requestPermission { runPendingDownload() }
                        } else if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runPendingDownload()
                        }
                    },
                ) {
                    Text(text = stringResource(Res.string.download_notifications_dialog_allow))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRationaleDialog = false
                        promptedLocally = true
                        latestOnMarkPrompted()
                        runPendingDownload()
                    },
                ) {
                    Text(text = stringResource(Res.string.download_notifications_dialog_not_now))
                }
            },
        )
    }

    return remember(context, sdkInt, isPermissionGranted, requestPermission) {
        { startDownload: () -> Unit ->
            val permissionGranted = isPermissionGranted?.invoke() ?: (
                sdkInt < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                )
            val shouldPrompt = sdkInt >= Build.VERSION_CODES.TIRAMISU &&
                !permissionGranted &&
                !promptedLocally &&
                latestHasPrompted == false

            if (shouldPrompt) {
                pendingDownload = startDownload
                showRationaleDialog = true
            } else {
                startDownload()
            }
        }
    }
}
