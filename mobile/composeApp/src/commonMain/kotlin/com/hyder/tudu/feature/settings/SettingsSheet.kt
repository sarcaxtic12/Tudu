package com.hyder.tudu.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.LateStartDefaultAction

/**
 * Shared Matte / Liquid Glass Settings Sheet accessible from the top-right Settings
 * button across Tasks, Focus, and Spend tabs.
 */
@Composable
fun SettingsSheet(
    state: SettingsUiState,
    onRefreshPermissions: () -> Unit,
    onSelectPolarity: (ThemePolarity) -> Unit,
    onToggleHighContrast: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onToggleReducedTransparency: (Boolean) -> Unit,
    onSelectCutoffHour: (Int) -> Unit,
    onSelectLateStartThreshold: (Int) -> Unit,
    onSelectLateStartDefaultAction: (LateStartDefaultAction) -> Unit,
    onSelectDefaultBreak: (Int) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onApiTokenChange: (String) -> Unit,
    onSaveCredentials: () -> Unit,
    onClearToken: () -> Unit,
    onTestHealth: () -> Unit,
    onSyncNow: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarms: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    LaunchedEffect(Unit) {
        onRefreshPermissions()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.40f), CircleShape),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Settings",
                    style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                )
                TuduButton(
                    text = "Done",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Appearance & Accessibility
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    SectionTitle("APPEARANCE & ACCESSIBILITY")
                    Spacer(modifier = Modifier.height(10.dp))
                    TuduSegmentedSwitcher(
                        options = listOf(ThemePolarity.SYSTEM, ThemePolarity.LIGHT, ThemePolarity.DARK),
                        selectedOption = state.polarity,
                        onSelect = onSelectPolarity,
                        labelFor = {
                            when (it) {
                                ThemePolarity.SYSTEM -> "System"
                                ThemePolarity.LIGHT -> "Light"
                                ThemePolarity.DARK -> "Dark"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsToggleRow("High Contrast", state.highContrast, onToggleHighContrast)
                    SettingsToggleRow("Reduced Motion", state.reducedMotion, onToggleReducedMotion)
                    SettingsToggleRow("Reduced Transparency", state.reducedTransparency, onToggleReducedTransparency)
                }

                // 2. Day Cutoff & Focus Rules
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    SectionTitle("DAY CUTOFF & FOCUS SCHEDULE")
                    Spacer(modifier = Modifier.height(10.dp))

                    BasicText(
                        text = "Logical Day Cutoff (Auto-Archive Hour)",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0, 2, 3, 4, 5, 6).forEach { hour ->
                            val label = "${hour.toString().padStart(2, '0')}:00"
                            TuduChip(
                                text = label,
                                style = if (state.logicalDayCutoffHour == hour) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { onSelectCutoffHour(hour) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(
                        text = "Late-Start Silent Threshold",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0, 5, 10, 15).forEach { mins ->
                            TuduChip(
                                text = if (mins == 0) "Always prompt" else "${mins}m",
                                style = if (state.lateStartSilentThresholdMinutes == mins) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { onSelectLateStartThreshold(mins) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(
                        text = "Late-Start Default Action",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LateStartDefaultAction.entries.forEach { action ->
                            TuduChip(
                                text = action.label,
                                style = if (state.lateStartDefaultAction == action) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { onSelectLateStartDefaultAction(action) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(
                        text = "Default Break Duration",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { mins ->
                            TuduChip(
                                text = "${mins}m",
                                style = if (state.defaultBreakMinutes == mins) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { onSelectDefaultBreak(mins) },
                            )
                        }
                    }
                }

                // 3. Server & Keystore Bearer Token + /api/health + Sync Now
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    SectionTitle("SERVER & SYNC (TAILSCALE FUNNEL :10000)")
                    Spacer(modifier = Modifier.height(10.dp))

                    TuduTextField(
                        value = state.serverBaseUrl,
                        onValueChange = onServerUrlChange,
                        placeholder = "https://your-host.ts.net:10000",
                        singleLine = true,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TuduTextField(
                        value = state.apiTokenInput,
                        onValueChange = onApiTokenChange,
                        placeholder = if (state.hasStoredToken) "Token saved in Keystore (enter new to replace)" else "Bearer API Token",
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduButton(
                            text = "Save",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            onClick = onSaveCredentials,
                            modifier = Modifier.weight(1f),
                        )
                        TuduButton(
                            text = if (state.healthCheckInProgress) "Testing..." else "Test /api/health",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            enabled = !state.healthCheckInProgress,
                            onClick = onTestHealth,
                            modifier = Modifier.weight(1.4f),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduButton(
                            text = if (state.syncInProgress) "Syncing..." else "Sync Now",
                            style = TuduButtonStyle.PRIMARY_MONOCHROME,
                            leadingGlyph = TuduIconGlyph.SYNC,
                            enabled = !state.syncInProgress,
                            onClick = onSyncNow,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.hasStoredToken) {
                            TuduButton(
                                text = "Clear Token",
                                style = TuduButtonStyle.GHOST,
                                onClick = onClearToken,
                            )
                        }
                    }

                    state.healthStatusMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(8.dp))
                        BasicText(
                            text = msg,
                            style = AppTheme.typography.labelMd.tabular().copy(
                                color = when (state.healthCheckOk) {
                                    true -> colors.financeSafe
                                    false -> colors.priorityUrgent
                                    null -> colors.textSecondary
                                },
                            ),
                        )
                    }
                    state.syncStatusMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = msg,
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
                        )
                    }
                }

                // 4. OS Permissions Status (Ready for Phase 4 Notification Access)
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionTitle("OS PERMISSIONS")
                        TuduChip(
                            text = "Refresh",
                            style = TuduChipStyle.NEUTRAL,
                            onClick = onRefreshPermissions,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionStatusRow(
                        label = "Notifications & Live Updates",
                        subtitle = if (state.permissions.promotedLiveUpdatesAllowed) "Lock-screen timer & task reminders" else "Notifications enabled; Live Updates restricted",
                        granted = state.permissions.notificationsGranted,
                        onConfigure = onRequestNotifications,
                    )
                    PermissionDivider()
                    PermissionStatusRow(
                        label = "Exact Alarms",
                        subtitle = "Precise block-end chime & high-priority reminders",
                        granted = state.permissions.exactAlarmsGranted,
                        onConfigure = onOpenExactAlarms,
                    )
                    PermissionDivider()
                    PermissionStatusRow(
                        label = "Battery Optimization",
                        subtitle = "Unrestricted background Focus timer reliability",
                        granted = state.permissions.batteryOptimizationIgnored,
                        onConfigure = onOpenBatteryOptimization,
                    )
                    PermissionDivider()
                    PermissionStatusRow(
                        label = "Notification Access (Phase 4 Spend)",
                        subtitle = "CIBC & Google Wallet capture listener (Phase 4)",
                        granted = state.permissions.notificationListenerEnabled,
                        onConfigure = onOpenNotificationAccess,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    BasicText(
        text = text,
        style = AppTheme.typography.labelSm.copy(color = AppTheme.colors.textMuted),
    )
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.bodyMd.copy(color = AppTheme.colors.textPrimary),
        )
        TuduSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(1.dp)
            .background(AppTheme.colors.borderHairline),
    )
}

@Composable
private fun PermissionStatusRow(
    label: String,
    subtitle: String,
    granted: Boolean,
    onConfigure: () -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = label,
                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
            )
            BasicText(
                text = subtitle,
                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        TuduChip(
            text = if (granted) "Granted" else "Configure",
            style = if (granted) TuduChipStyle.NEUTRAL else TuduChipStyle.PRIORITY_PIN,
            dotColor = if (granted) colors.financeSafe else colors.financeWarn,
            onClick = onConfigure,
        )
    }
}
