package com.hyder.tudu.app

import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.TransactionIngestSource

/**
 * Phase 0 Android platform bridge stubs.
 * Concrete Android 17 Foreground Service, NotificationListenerService, and EncryptedSharedPreferences
 * implementations land in Phases 1–3.
 */
class AndroidPlatformHaptics : AppHaptics {
    override fun perform(cue: HapticCue) {
        // Wired to View.performHapticFeedback / HapticFeedbackConstants in Phase 1.
    }
}

class AndroidLiveTimerBridge : LiveTimerBridge {
    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) {
        // Wired to specialUse ForegroundService + Notification.ProgressStyle in Phase 2.
    }

    override fun stop() {
        // Stops Live Updates ForegroundService in Phase 2.
    }
}

class AndroidTransactionIngestSource : TransactionIngestSource {
    override fun isCaptureEnabled(): Boolean = false
}

class InMemoryTokenStore : SecureTokenStore {
    private var token: String? = null
    override fun getApiToken(): String? = token
    override fun setApiToken(token: String) {
        this.token = token
    }

    override fun clearApiToken() {
        token = null
    }
}
