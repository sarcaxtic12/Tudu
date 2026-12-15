package com.hyder.tudu

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.hyder.tudu.app.AndroidPlatformHaptics
import com.hyder.tudu.app.TuduApp

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            (application as TuduApplication).appController.settingsViewModel.refreshPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val supportsGlassBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val haptics = AndroidPlatformHaptics { window?.decorView }
        val controller = (application as TuduApplication).appController

        setContent {
            TuduApp(
                controller = controller,
                haptics = haptics,
                supportsGlassBlur = supportsGlassBlur,
            )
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
}
