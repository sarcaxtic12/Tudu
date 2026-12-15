package com.hyder.tudu.app

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.TransactionIngestSource

/**
 * Android 17 (API 29-37) tactile haptics wired directly to View.performHapticFeedback.
 */
class AndroidPlatformHaptics(
    private val hostViewProvider: () -> View?,
) : AppHaptics {
    override fun perform(cue: HapticCue) {
        val view = hostViewProvider() ?: return
        val constant = when (cue) {
            HapticCue.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            HapticCue.SEGMENT_TICK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticCue.GESTURE_THRESHOLD -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.TOGGLE_ON -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.TOGGLE_OFF -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }
}

class AndroidLiveTimerBridge : LiveTimerBridge {
    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) {
        // Wired to specialUse ForegroundService + Notification.ProgressStyle in Phase 3/4.
    }

    override fun stop() = Unit
}

class AndroidTransactionIngestSource : TransactionIngestSource {
    override fun isCaptureEnabled(): Boolean = false
}
