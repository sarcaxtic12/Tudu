package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.app.AppBuildInfo
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.MenuDensityStyle
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.tactile.compose.glass.GlassClarity

private val MENU_STYLE_CYCLE = listOf(
    MenuDensityStyle.GROUPED_CARDS,
    MenuDensityStyle.COMPACT_LIST,
    MenuDensityStyle.MINIMAL,
)

private val THEME_POLARITY_CYCLE = listOf(
    ThemePolarity.DARK,
    ThemePolarity.LIGHT,
    ThemePolarity.SYSTEM,
)

private val GLASS_CLARITY_OPTIONS = listOf(
    GlassClarity.REGULAR,
    GlassClarity.TINTED,
    GlassClarity.SOLID,
)

private fun GlassClarity.displayLabel(): String = when (this) {
    GlassClarity.REGULAR -> "Regular"
    GlassClarity.TINTED -> "Tinted"
    GlassClarity.SOLID -> "Solid"
}

/**
 * Menu App Settings Screen (18_menu_settings):
 * - Appearance & Menu Style card: Menu style, Surface theme, High contrast, Reduced motion, Reduced transparency.
 * - Feedback & Badges card: Haptics & chimes, Dock badge counts.
 * - Device Permissions card: Notification Listener, Exact Alarms, Notifications / Live Updates, Battery Optimization.
 */
@Composable
fun MenuSettingsScreen(
    state: MenuUiState,
    onSelectMenuStyle: (MenuDensityStyle) -> Unit,
    onSelectPolarity: (ThemePolarity) -> Unit,
    onToggleHighContrast: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onToggleReducedTransparency: (Boolean) -> Unit,
    onToggleHapticsAndChimes: (Boolean) -> Unit,
    onToggleDockBadgeCounts: (Boolean) -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenExactAlarms: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSetGlassClarity: (GlassClarity) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
) {
    val colors = AppTheme.colors

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onBack,
    )

    LaunchedEffect(Unit) {
        onRefreshPermissions()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        MenuSubScreenHeader(
            title = "Settings",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 16.dp,
                bottom = 124.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // 1. Appearance & Menu Style
            item(key = "settings_appearance") {
                TuduGroupedCard(sectionTitle = "Appearance & Menu Style") {
                    TuduSettingsRow(
                        title = "Menu style",
                        subtitle = "Layout density for menu & dock",
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = MENU_STYLE_CYCLE.indexOf(state.menuStyle)
                                    val next = MENU_STYLE_CYCLE[(idx + 1) % MENU_STYLE_CYCLE.size]
                                    onSelectMenuStyle(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = state.menuStyle.displayLabel(),
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Surface theme",
                        subtitle = "Matte 2D contrast mode",
                        showTopDivider = true,
                        trailing = {
                            TuduPill(
                                onClick = {
                                    val idx = THEME_POLARITY_CYCLE.indexOf(state.polarity)
                                    val next = THEME_POLARITY_CYCLE[(idx + 1) % THEME_POLARITY_CYCLE.size]
                                    onSelectPolarity(next)
                                },
                                size = TuduPillSize.SM,
                                variant = TuduPillVariant.TONAL,
                                outlineColor = colors.borderOutline,
                                label = state.polarity.surfaceLabel(),
                            )
                        },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            BasicText(
                                text = "Glass clarity",
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                            )
                            BasicText(
                                text = "How much background shows through floating glass",
                                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                            )
                        }
                        TuduSegmentedSwitcher(
                            options = GLASS_CLARITY_OPTIONS,
                            selectedOption = state.glassClarity,
                            onSelect = onSetGlassClarity,
                            labelFor = { it.displayLabel() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    TuduSettingsRow(
                        title = "High contrast",
                        subtitle = "Sharpen outlines and text contrast",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.highContrast,
                                onCheckedChange = onToggleHighContrast,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Reduced motion",
                        subtitle = "Replace spring transitions with instant snaps",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.reducedMotion,
                                onCheckedChange = onToggleReducedMotion,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Reduced transparency",
                        subtitle = "Use more opaque surfaces over blurred glass",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.reducedTransparency,
                                onCheckedChange = onToggleReducedTransparency,
                            )
                        },
                    )
                }
            }

            // 2. Feedback & Badges
            item(key = "settings_feedback_badges") {
                TuduGroupedCard(sectionTitle = "Feedback & Badges") {
                    TuduSettingsRow(
                        title = "Haptics & chimes",
                        subtitle = "Tactile feedback on completions",
                        trailing = {
                            TuduSwitch(
                                checked = state.hapticsAndChimes,
                                onCheckedChange = onToggleHapticsAndChimes,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Dock badge counts",
                        subtitle = "Show pending items on dock",
                        showTopDivider = true,
                        trailing = {
                            TuduSwitch(
                                checked = state.dockBadgeCounts,
                                onCheckedChange = onToggleDockBadgeCounts,
                            )
                        },
                    )
                }
            }

            // 3. Device Permissions
            item(key = "settings_device_permissions") {
                val perms = state.permissions
                TuduGroupedCard(sectionTitle = "Device Permissions") {
                    TuduSettingsRow(
                        title = "Notification Listener",
                        subtitle = "Auto-capture CIBC & Google Wallet alerts",
                        trailing = {
                            PermissionStatusPill(
                                granted = perms.notificationListenerEnabled,
                                onClick = onOpenNotificationAccess,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Exact Alarms",
                        subtitle = "Fire task reminders at exact due times",
                        showTopDivider = true,
                        trailing = {
                            PermissionStatusPill(
                                granted = perms.exactAlarmsGranted,
                                onClick = onOpenExactAlarms,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Notifications & Live Updates",
                        subtitle = "Active Focus timer & spend alerts",
                        showTopDivider = true,
                        trailing = {
                            PermissionStatusPill(
                                granted = perms.notificationsGranted && perms.promotedLiveUpdatesAllowed,
                                onClick = onRequestNotifications,
                            )
                        },
                    )

                    TuduSettingsRow(
                        title = "Battery Optimization",
                        subtitle = "Keep background timer & sync reliable",
                        showTopDivider = true,
                        trailing = {
                            PermissionStatusPill(
                                granted = perms.batteryOptimizationIgnored,
                                grantedLabel = "Unrestricted",
                                missingLabel = "Allow",
                                onClick = onOpenBatteryOptimization,
                            )
                        },
                    )
                }
            }

            // 4. App Updates
            item(key = "settings_app_updates") {
                val downloadProgress = state.updateDownloadProgress
                val hasUpdate = state.availableUpdate != null
                val statusText = when {
                    downloadProgress != null -> "Downloading ${(downloadProgress * 100).toInt()}%"
                    state.updateStatusMessage != null -> state.updateStatusMessage
                    else -> "Installed: ${AppBuildInfo.DISPLAY_VERSION}"
                }
                TuduGroupedCard(sectionTitle = "App updates") {
                    TuduSettingsRow(
                        title = "Version ${AppBuildInfo.DISPLAY_VERSION}",
                        subtitle = statusText,
                        trailing = {
                            TuduPill(
                                onClick = if (hasUpdate) onInstallUpdate else onCheckForUpdates,
                                enabled = !state.updateCheckInProgress && downloadProgress == null,
                                size = TuduPillSize.SM,
                                variant = if (hasUpdate) TuduPillVariant.PRIMARY else TuduPillVariant.TONAL,
                                outlineColor = if (hasUpdate) null else colors.borderOutline,
                                label = when {
                                    downloadProgress != null -> "${(downloadProgress * 100).toInt()}%"
                                    hasUpdate -> "Update now"
                                    state.updateCheckInProgress -> "Checking..."
                                    else -> "Check for updates"
                                },
                            )
                        },
                    )

                    state.updateError?.let { errorMsg ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.borderHairline),
                        )
                        BasicText(
                            text = errorMsg,
                            style = AppTheme.typography.bodySm.copy(
                                color = colors.alertAccent,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusPill(
    granted: Boolean,
    onClick: () -> Unit,
    grantedLabel: String = "Granted",
    missingLabel: String = "Grant",
) {
    val colors = AppTheme.colors
    TuduPill(
        onClick = onClick,
        size = TuduPillSize.SM,
        variant = TuduPillVariant.TONAL,
        containerColor = if (granted) colors.sageContainer else colors.bgSurface2,
        contentColor = if (granted) colors.sagePositive else colors.textPrimary,
        outlineColor = if (granted) colors.sagePositive.copy(alpha = 0.35f) else colors.borderOutline,
        label = if (granted) grantedLabel else missingLabel,
    )
}
