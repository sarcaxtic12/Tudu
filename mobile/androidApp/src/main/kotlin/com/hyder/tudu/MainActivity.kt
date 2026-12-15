package com.hyder.tudu

import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.hyder.tudu.app.AndroidPlatformHaptics
import com.hyder.tudu.app.TuduApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val reducedMotion = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
        val supportsGlassBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val haptics = AndroidPlatformHaptics { window?.decorView }

        setContent {
            TuduApp(
                haptics = haptics,
                systemReducedMotion = reducedMotion,
                supportsGlassBlur = supportsGlassBlur,
            )
        }
    }
}
