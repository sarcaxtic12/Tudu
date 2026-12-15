package com.hyder.tudu.app

import androidx.compose.ui.window.ComposeUIViewController
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.LiveTimerBridge
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.TransactionIngestSource
import com.hyder.tudu.shared.sync.ServerEndpointProvider
import platform.UIKit.UIViewController

/**
 * Compilable iOS foundation stubs so future iOS builds require zero refactoring in commonMain.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    TuduApp(haptics = IosPlatformHapticsStub())
}

class IosPlatformHapticsStub : AppHaptics {
    override fun perform(cue: HapticCue) = Unit
}

class IosLiveTimerBridgeStub : LiveTimerBridge {
    override fun startOrUpdate(blockTitle: String, remainingSeconds: Long, isOvertime: Boolean) = Unit
    override fun stop() = Unit
}

class IosTransactionIngestSourceStub : TransactionIngestSource {
    override fun isCaptureEnabled(): Boolean = false
}

class IosSecureTokenStoreStub : SecureTokenStore, ServerEndpointProvider {
    override fun getApiToken(): String? = null
    override fun setApiToken(token: String) = Unit
    override fun clearApiToken() = Unit
    override fun getBaseUrl(): String? = null
}
