package com.hyder.tudu

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.hyder.tudu.app.AndroidAppUpdateBridge
import com.hyder.tudu.app.AndroidCsvFilePickerBridge
import com.hyder.tudu.app.AndroidPlatformHaptics
import com.hyder.tudu.app.TuduApp
import com.hyder.tudu.core.designsystem.resolveIsDarkTheme
import com.hyder.tudu.tactile.compose.glass.rememberAndroidGlassRenderTier
import com.hyder.tudu.tactile.haptics.AndroidTactileHapticsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingCsvResultCallback: ((Result<String>?) -> Unit)? = null
    private var pendingCreateDocCallback: ((Uri?) -> Unit)? = null
    private var pendingOpenSnapshotCallback: ((Uri?) -> Unit)? = null
    private var pendingPickAvatarCallback: ((Uri?) -> Unit)? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            (application as TuduApplication).appController.menuViewModel.refreshPermissions()
        }

    private val openCsvDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val callback = pendingCsvResultCallback
            pendingCsvResultCallback = null
            if (uri == null) {
                callback?.invoke(null)
                return@registerForActivityResult
            }
            val app = application as TuduApplication
            app.appController.scope.launch(Dispatchers.IO) {
                val result = AndroidCsvFilePickerBridge.readCsvTextFromUri(app, uri)
                callback?.invoke(result)
            }
        }

    private val createExportDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val callback = pendingCreateDocCallback
            pendingCreateDocCallback = null
            callback?.invoke(uri)
        }

    private val openSnapshotDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val callback = pendingOpenSnapshotCallback
            pendingOpenSnapshotCallback = null
            callback?.invoke(uri)
        }

    private val pickAvatarLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val callback = pendingPickAvatarCallback
            pendingPickAvatarCallback = null
            callback?.invoke(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as TuduApplication
        val controller = app.appController
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = resolveIsDarkTheme(
            polarity = controller.menuViewModel.uiState.value.polarity,
            systemDark = systemDark,
        )
        applySystemBarStyle(initialDark)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        app.csvFilePickerBridge.attach(owner = this) { onResult ->
            pendingCsvResultCallback = onResult
            openCsvDocumentLauncher.launch(
                arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"),
            )
        }

        app.workspaceSnapshotBridge.attach(
            owner = this,
            onCreateDocument = { suggestedFileName, onResult ->
                pendingCreateDocCallback = onResult
                createExportDocumentLauncher.launch(suggestedFileName)
            },
            onOpenDocument = { mimeTypes, onResult ->
                pendingOpenSnapshotCallback = onResult
                openSnapshotDocumentLauncher.launch(mimeTypes)
            },
        )

        app.avatarPickerBridge.attach(owner = this) { onResult ->
            pendingPickAvatarCallback = onResult
            pickAvatarLauncher.launch("image/*")
        }

        val supportsGlassBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val tactileHapticsEngine = AndroidTactileHapticsEngine(
            context = applicationContext,
            viewProvider = { window?.decorView },
        )
        val haptics = AndroidPlatformHaptics(tactileHapticsEngine)
        val appUpdateBridge = AndroidAppUpdateBridge(applicationContext)

        setContent {
            TuduApp(
                controller = controller,
                haptics = haptics,
                supportsGlassBlur = supportsGlassBlur,
                tactileHaptics = haptics.tactileEngine,
                appUpdateBridge = appUpdateBridge,
                resolveGlassRenderTier = { clarity, reducedTransparency ->
                    rememberAndroidGlassRenderTier(
                        clarity = clarity,
                        reducedTransparency = reducedTransparency,
                    )
                },
                onResolvedDarkThemeChanged = { isDark ->
                    applySystemBarStyle(isDark)
                },
            )
        }
    }

    private fun applySystemBarStyle(isDark: Boolean) {
        val barStyle = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onResume() {
        super.onResume()
        (application as TuduApplication).appController.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        (application as TuduApplication).appController.onAppBackgrounded()
    }

    override fun onDestroy() {
        pendingCsvResultCallback = null
        pendingCreateDocCallback = null
        pendingOpenSnapshotCallback = null
        pendingPickAvatarCallback = null
        val app = application as TuduApplication
        app.csvFilePickerBridge.detach(owner = this)
        app.workspaceSnapshotBridge.detach(owner = this)
        app.avatarPickerBridge.detach(owner = this)
        super.onDestroy()
    }
}
