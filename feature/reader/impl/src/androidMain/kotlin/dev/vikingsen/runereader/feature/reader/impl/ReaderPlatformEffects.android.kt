package dev.vikingsen.runereader.feature.reader.impl

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart

@Composable
internal actual fun ReaderBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
internal actual fun ReaderSystemBarsEffect(
    hideSystemBars: Boolean,
    useLightSystemBars: Boolean,
) {
    val view = LocalView.current
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view)
        }
    }

    if (controller != null) {
        SideEffect(controller, hideSystemBars, useLightSystemBars) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = useLightSystemBars
            controller.isAppearanceLightNavigationBars = useLightSystemBars
            if (hideSystemBars) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
internal actual fun ReaderScreenTimeoutEffect(
    timeout: ReaderScreenTimeout,
    interactionEvents: Flow<Unit>,
) {
    val view = LocalView.current

    LaunchedEffect(view, timeout, interactionEvents) {
        when (timeout) {
            ReaderScreenTimeout.SYSTEM_DEFAULT -> {
                view.keepScreenOn = false
            }
            ReaderScreenTimeout.NEVER -> {
                view.keepScreenOn = true
            }
            ReaderScreenTimeout.TWO_MINUTES,
            ReaderScreenTimeout.FIVE_MINUTES,
            ReaderScreenTimeout.TEN_MINUTES,
            -> {
                val delayMs = timeout.timeoutMs ?: return@LaunchedEffect
                interactionEvents
                    .onStart { emit(Unit) }
                    .collectLatest {
                        view.keepScreenOn = true
                        delay(delayMs)
                        view.keepScreenOn = false
                    }
            }
        }
    }

    DisposableEffect(view) {
        onDispose {
            view.keepScreenOn = false
        }
    }
}

internal actual val isHardwareBrightnessSupported: Boolean = true

@Composable
internal actual fun ReaderBrightnessEffect(
    enabled: Boolean,
    brightness: Float,
) {
    val view = LocalView.current
    val window = remember(view) {
        view.context.findActivity()?.window
    }

    LaunchedEffect(window, enabled, brightness) {
        window ?: return@LaunchedEffect
        val params = window.attributes
        params.screenBrightness = if (enabled) {
            brightness.coerceIn(0.01f, 1.0f)
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = params
    }

    DisposableEffect(window) {
        onDispose {
            window ?: return@onDispose
            val params = window.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = params
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
