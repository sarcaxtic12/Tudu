package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.app.AppBuildInfo
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.ReleaseChangelogEntry

/**
 * Dedicated Menu Updates & Changelogs Screen:
 * - Shows installed app version, update availability, download progress, and install action.
 * - Renders detailed per-release changelogs fetched from `/api/v1/app/latest-release` (`CHANGELOG.md`).
 */
@Composable
fun MenuUpdatesScreen(
    state: MenuUiState,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onBack,
    )

    val hasServerConfig = state.serverBaseUrl.isNotBlank() && state.hasStoredToken
    LaunchedEffect(hasServerConfig) {
        if (state.changelogs.isEmpty() && !state.updateCheckInProgress && hasServerConfig) {
            onCheckForUpdates()
        }
    }

    val downloadProgress = state.updateDownloadProgress
    val availableUpdate = state.availableUpdate
    val hasUpdate = availableUpdate != null
    val isReadyToInstall = hasUpdate && state.isUpdateDownloaded

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        MenuSubScreenHeader(
            title = "Updates",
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
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // 1. Version & Update Status Card
            item(key = "updates_status_card", contentType = "updates_status") {
                val statusSubtitle = when {
                    downloadProgress != null -> "Downloading update (${(downloadProgress * 100).toInt()}%)"
                    isReadyToInstall -> "Version v${availableUpdate.version} downloaded · Ready to install"
                    hasUpdate -> "Version v${availableUpdate.version} is available to download"
                    state.updateStatusMessage != null -> state.updateStatusMessage
                    !hasServerConfig -> "Connect to your server in Self-Hosted Setup to check updates"
                    else -> "Installed version ${AppBuildInfo.DISPLAY_VERSION}"
                }

                TuduGroupedCard(sectionTitle = "Software version") {
                    TuduSettingsRow(
                        title = "Tudu ${AppBuildInfo.DISPLAY_VERSION}",
                        subtitle = statusSubtitle,
                        leadingGlyph = TuduIconGlyph.DOWNLOAD,
                        trailing = {
                            TuduPill(
                                onClick = if (hasUpdate) onInstallUpdate else onCheckForUpdates,
                                enabled = !state.updateCheckInProgress && downloadProgress == null,
                                size = TuduPillSize.SM,
                                variant = if (hasUpdate) TuduPillVariant.PRIMARY else TuduPillVariant.GLASS,
                                animationPreset = PillAnimationPreset.POP,
                                label = when {
                                    downloadProgress != null -> "${(downloadProgress * 100).toInt()}%"
                                    isReadyToInstall -> "Install"
                                    hasUpdate -> "Update now"
                                    state.updateCheckInProgress -> "Checking..."
                                    else -> "Check now"
                                },
                            )
                        },
                    )

                    if (downloadProgress != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(colors.bgSurface3, CircleShape),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(downloadProgress.coerceIn(0f, 1f))
                                    .clip(CircleShape)
                                    .background(colors.slateFocus, CircleShape),
                            )
                        }
                    }

                    if (hasUpdate && availableUpdate.sizeBytes != null && availableUpdate.sizeBytes!! > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.borderHairline),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "Release package",
                                style = AppTheme.typography.labelMd.copy(color = colors.textMuted),
                            )
                            BasicText(
                                text = "${availableUpdate.tag ?: "v${availableUpdate.version}"} · ${formatBytesReadable(availableUpdate.sizeBytes!!)}",
                                style = AppTheme.typography.monoSm.tabular().copy(color = colors.textSecondary),
                            )
                        }
                    }

                    state.updateError?.let { errorMsg ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.borderHairline),
                        )
                        BasicText(
                            text = errorMsg,
                            style = AppTheme.typography.bodySm.copy(color = colors.alertAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // 2. Detailed Changelog Section Header
            item(key = "updates_changelog_header", contentType = "updates_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "What's new & changelogs",
                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    )
                    if (state.changelogs.isNotEmpty()) {
                        BasicText(
                            text = "${state.changelogs.size} releases",
                            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                        )
                    }
                }
            }

            if (state.changelogs.isEmpty()) {
                item(key = "updates_changelog_empty", contentType = "updates_empty") {
                    TuduMatteCard(containerColor = colors.bgSurface1) {
                        BasicText(
                            text = if (state.updateCheckInProgress) {
                                "Loading release notes..."
                            } else {
                                "No release notes loaded yet"
                            },
                            style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = if (hasServerConfig) {
                                "Tap Check now above to pull the latest release notes and changelog history from your server."
                            } else {
                                "Configure your server in Self-Hosted Setup to receive over-the-air updates and detailed changelogs."
                            },
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                        )
                    }
                }
            } else {
                items(
                    items = state.changelogs,
                    key = { "changelog_${it.version}_${it.date}" },
                    contentType = { "changelog_card" },
                ) { entry ->
                    ChangelogReleaseCard(
                        entry = entry,
                        isCurrentInstalled = entry.version.removePrefix("v") == AppBuildInfo.VERSION_NAME,
                        isLatestAvailable = availableUpdate?.version?.removePrefix("v") == entry.version.removePrefix("v"),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangelogReleaseCard(
    entry: ReleaseChangelogEntry,
    isCurrentInstalled: Boolean,
    isLatestAvailable: Boolean,
) {
    val colors = AppTheme.colors
    val versionTag = if (entry.version.startsWith("v", ignoreCase = true)) entry.version else "v${entry.version}"

    TuduMatteCard(containerColor = colors.bgSurface1) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isLatestAvailable) colors.slateContainer else colors.bgSurface2,
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (isLatestAvailable) colors.slateFocus.copy(alpha = 0.5f) else colors.borderOutline,
                            CircleShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    BasicText(
                        text = versionTag,
                        style = AppTheme.typography.monoSm.tabular().copy(
                            color = if (isLatestAvailable) colors.slateFocus else colors.textPrimary,
                        ),
                    )
                }
                if (isCurrentInstalled) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.sageContainer, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        BasicText(
                            text = "Installed",
                            style = AppTheme.typography.labelSm.copy(color = colors.sagePositive),
                        )
                    }
                } else if (isLatestAvailable) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.priorityContainer, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        BasicText(
                            text = "Available",
                            style = AppTheme.typography.labelSm.copy(color = colors.priorityAccent),
                        )
                    }
                }
            }
            if (entry.date.isNotBlank()) {
                BasicText(
                    text = entry.date,
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                )
            }
        }

        if (entry.title.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = entry.title,
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
            )
        }

        if (entry.changes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                entry.changes.forEach { change ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(colors.textMuted, CircleShape),
                        )
                        BasicText(
                            text = change,
                            style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
