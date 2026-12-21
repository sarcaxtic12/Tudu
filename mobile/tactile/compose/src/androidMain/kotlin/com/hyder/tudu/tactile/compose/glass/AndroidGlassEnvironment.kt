package com.hyder.tudu.tactile.compose.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.util.function.Consumer

private const val API_36 = 36
private const val HIGH_TEXT_CONTRAST_KEY = "high_text_contrast_enabled"
private const val THERMAL_HEADROOM_MIN_INTERVAL_MS = 10_000L
private const val THERMAL_HEADROOM_POLL_INTERVAL_MS = 15_000L
private const val THERMAL_HEADROOM_FORECAST_SECONDS = 10

/**
 * Observes Android thermal status, rate-limited (`>= 10s`) thermal headroom, cross-window blur
 * support, power-save mode, and high-contrast text accessibility setting to resolve the live
 * [GlassRenderTier].
 */
@Composable
fun rememberAndroidGlassRenderTier(
    clarity: GlassClarity,
    reducedTransparency: Boolean,
): GlassRenderTier {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext ?: context }
    val powerManager = remember(appContext) {
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val windowManager = remember(appContext) {
        appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }
    val accessibilityManager = remember(appContext) {
        appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }

    var thermalStatus by remember(powerManager) {
        mutableIntStateOf(powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE)
    }
    var thermalHeadroom by remember(powerManager) {
        mutableFloatStateOf(Float.NaN)
    }
    var supportsBlur by remember(windowManager) {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager != null) {
                Api31WindowBlurHelper.isCrossWindowBlurEnabled(windowManager)
            } else {
                false
            },
        )
    }
    var isPowerSaveMode by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode ?: false)
    }
    var isHighContrastText by remember(appContext, accessibilityManager) {
        mutableStateOf(readHighContrastText(appContext, accessibilityManager))
    }

    DisposableEffect(powerManager) {
        if (powerManager == null) {
            onDispose { }
        } else {
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                thermalStatus = status
            }
            powerManager.addThermalStatusListener(listener)
            onDispose {
                powerManager.removeThermalStatusListener(listener)
            }
        }
    }

    LaunchedEffect(powerManager) {
        if (powerManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@LaunchedEffect
        }
        var lastSampleElapsedMs = 0L
        while (true) {
            val nowMs = SystemClock.elapsedRealtime()
            if (lastSampleElapsedMs == 0L || nowMs - lastSampleElapsedMs >= THERMAL_HEADROOM_MIN_INTERVAL_MS) {
                thermalHeadroom = Api30ThermalHelper.getThermalHeadroom(
                    powerManager = powerManager,
                    forecastSeconds = THERMAL_HEADROOM_FORECAST_SECONDS,
                )
                lastSampleElapsedMs = nowMs
            }
            delay(THERMAL_HEADROOM_POLL_INTERVAL_MS)
        }
    }

    DisposableEffect(windowManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager != null) {
            val listener = Consumer<Boolean> { enabled ->
                supportsBlur = enabled
            }
            Api31WindowBlurHelper.addCrossWindowBlurEnabledListener(windowManager, listener)
            onDispose {
                Api31WindowBlurHelper.removeCrossWindowBlurEnabledListener(windowManager, listener)
            }
        } else {
            onDispose { }
        }
    }

    DisposableEffect(appContext, powerManager) {
        if (powerManager == null) {
            onDispose { }
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    isPowerSaveMode = powerManager.isPowerSaveMode
                }
            }
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Api33ReceiverHelper.registerNotExported(appContext, receiver, filter)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
            onDispose {
                try {
                    appContext.unregisterReceiver(receiver)
                } catch (_: IllegalArgumentException) {
                    // Already unregistered.
                }
            }
        }
    }

    DisposableEffect(appContext, accessibilityManager) {
        val resolver = appContext.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isHighContrastText = readHighContrastText(appContext, accessibilityManager)
            }
        }
        val uri = Settings.Secure.getUriFor(HIGH_TEXT_CONTRAST_KEY)
        if (uri != null) {
            try {
                resolver.registerContentObserver(uri, false, observer)
            } catch (_: SecurityException) {
                // Ignore if restricted on managed profile.
            }
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: IllegalArgumentException) {
                // Ignore if not registered.
            }
        }
    }

    return resolveEffectiveGlassTier(
        apiLevel = Build.VERSION.SDK_INT,
        supportsBlur = supportsBlur,
        thermalHeadroom = thermalHeadroom,
        isSevereThermal = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE,
        isModerateThermal = thermalStatus == PowerManager.THERMAL_STATUS_MODERATE,
        isPowerSaveMode = isPowerSaveMode,
        isHighContrastText = isHighContrastText,
        reducedTransparency = reducedTransparency,
        clarity = clarity,
    )
}

private fun readHighContrastText(
    context: Context,
    accessibilityManager: AccessibilityManager?,
): Boolean {
    if (Build.VERSION.SDK_INT >= API_36 && accessibilityManager != null) {
        return Api36AccessibilityHelper.isHighContrastTextEnabled(accessibilityManager)
    }
    return try {
        Settings.Secure.getInt(context.contentResolver, HIGH_TEXT_CONTRAST_KEY, 0) == 1
    } catch (_: SecurityException) {
        false
    }
}

private object Api30ThermalHelper {
    fun getThermalHeadroom(powerManager: PowerManager, forecastSeconds: Int): Float = try {
        powerManager.getThermalHeadroom(forecastSeconds)
    } catch (_: Throwable) {
        Float.NaN
    }
}

private object Api31WindowBlurHelper {
    fun isCrossWindowBlurEnabled(windowManager: WindowManager): Boolean =
        windowManager.isCrossWindowBlurEnabled

    fun addCrossWindowBlurEnabledListener(windowManager: WindowManager, listener: Consumer<Boolean>) {
        windowManager.addCrossWindowBlurEnabledListener(listener)
    }

    fun removeCrossWindowBlurEnabledListener(windowManager: WindowManager, listener: Consumer<Boolean>) {
        windowManager.removeCrossWindowBlurEnabledListener(listener)
    }
}

private object Api33ReceiverHelper {
    fun registerNotExported(context: Context, receiver: BroadcastReceiver, filter: IntentFilter) {
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    }
}

private object Api36AccessibilityHelper {
    fun isHighContrastTextEnabled(accessibilityManager: AccessibilityManager): Boolean = try {
        accessibilityManager.isHighContrastTextEnabled
    } catch (_: Throwable) {
        false
    }
}
