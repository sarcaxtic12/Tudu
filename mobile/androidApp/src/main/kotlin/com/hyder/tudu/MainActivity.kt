package com.hyder.tudu

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.hyder.tudu.app.AndroidPlatformHaptics
import com.hyder.tudu.app.TuduApp

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Status is dynamically re-queried via AndroidPermissionsBridge when Settings is visible.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val reducedMotion = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
        val supportsGlassBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val haptics = AndroidPlatformHaptics { window?.decorView }
        val baseDeps = (application as TuduApplication).appDependencies.copy(haptics = haptics)

        setContent {
            TuduApp(
                dependencies = baseDeps,
                systemReducedMotion = reducedMotion,
                supportsGlassBlur = supportsGlassBlur,
            )
        }
    }
}
