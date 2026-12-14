package com.hyder.tudu.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduTheme

@Composable
fun TuduApp(
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    TuduTheme(darkTheme = darkTheme) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppTheme.colors.bgCanvas)
                .padding(AppTheme.spacing.pageHorizontal),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .clip(AppTheme.shapes.card)
                    .background(AppTheme.colors.bgSurface1)
                    .border(1.dp, AppTheme.colors.borderHairline, AppTheme.shapes.card)
                    .padding(AppTheme.spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "Tudu",
                    style = AppTheme.typography.headlineMd.copy(color = AppTheme.colors.textPrimary),
                )
                BasicText(
                    text = "Phase 0 foundation ready — Tasks, Focus, and Spend ship in Phases 1–4.",
                    style = AppTheme.typography.bodyMd.copy(color = AppTheme.colors.textSecondary),
                )
            }
        }
    }
}
