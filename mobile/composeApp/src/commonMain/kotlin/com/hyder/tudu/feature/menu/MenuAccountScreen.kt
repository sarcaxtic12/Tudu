package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduDestructivePill
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.Temporal

/**
 * Menu Account Screen (16_menu_account):
 * - Sticky header: Back arrow, `Account`, live Sync status pill.
 * - Local Storage card (real Room DB size readout + safe Clear Cache action).
 * - Backup & Restore card (Last server backup, Local snapshot Export .json, Import workspace .json).
 * - Danger Zone: Clear Completed & Archive (explicit local vs synced dialog) & Reset Local Workspace (two-step confirmation).
 */
@Composable
fun MenuAccountScreen(
    state: MenuUiState,
    onTriggerServerBackup: () -> Unit,
    onExportWorkspaceJson: () -> Unit,
    onImportWorkspaceJson: () -> Unit,
    onClearCache: () -> Unit,
    onClearCompletedAndArchive: (syncTombstonesToServer: Boolean) -> Unit,
    onResetLocalWorkspace: () -> Unit,
    onRefreshDbSize: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showClearArchiveDialog by remember { mutableStateOf(false) }
    var resetConfirmStep by remember { mutableStateOf(0) } // 0 = hidden, 1 = warning, 2 = final confirm

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = {
            when {
                resetConfirmStep > 0 -> resetConfirmStep = 0
                showClearArchiveDialog -> showClearArchiveDialog = false
                showClearCacheDialog -> showClearCacheDialog = false
                else -> onBack()
            }
        },
    )

    LaunchedEffect(Unit) {
        onRefreshDbSize()
    }

    val (syncPillText, syncPillBg, syncPillFg) = when (state.syncStatus) {
        MenuSyncStatus.SYNCED -> Triple("Synced", colors.sageContainer, colors.sagePositive)
        MenuSyncStatus.WAITING_TO_SYNC -> Triple(
            if (state.pendingSyncCount > 0) "Waiting (${state.pendingSyncCount})" else "Waiting to sync",
            colors.priorityContainer,
            colors.priorityAccent,
        )
        MenuSyncStatus.OFFLINE -> Triple("Offline", colors.alertContainer, colors.alertAccent)
    }

    Box(modifier = modifier.fillMaxSize().background(colors.bgCanvas)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MenuSubScreenHeader(
                title = "Account",
                onBack = onBack,
                trailing = {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(syncPillBg, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = syncPillText,
                            style = AppTheme.typography.labelSm.tabular().copy(color = syncPillFg),
                        )
                    }
                },
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = AppTheme.spacing.pageHorizontal,
                    end = AppTheme.spacing.pageHorizontal,
                    top = 16.dp,
                    bottom = 48.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // 1. Local Storage
                item(key = "account_local_storage") {
                    TuduGroupedCard(sectionTitle = "Local Storage") {
                        TuduSettingsRow(
                            title = "Local database",
                            subtitle = "Encrypted on device · ${state.formattedDbSize}",
                            trailing = {
                                BasicText(
                                    text = state.formattedDbSize,
                                    style = AppTheme.typography.monoSm.tabular().copy(color = colors.textSecondary),
                                )
                            },
                        )
                        TuduSettingsRow(
                            title = "Clear local cache",
                            subtitle = "Remove synced local history; server data stays intact",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = { showClearCacheDialog = true },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = if (state.clearCacheInProgress) "Clearing..." else "Clear Cache",
                                    enabled = !state.clearCacheInProgress,
                                )
                            },
                        )
                    }
                }

                // 2. Backup & Restore
                item(key = "account_backup_restore") {
                    val lastBackupText = state.lastBackupAtUtc?.let { utc ->
                        "Last server backup · ${Temporal.computeLogicalDate(utc, Temporal.DEFAULT_TZ_IANA, 0)}"
                    } ?: "No server backup triggered yet"

                    TuduGroupedCard(sectionTitle = "Backup & Restore") {
                        TuduSettingsRow(
                            title = "Server SQLite backup",
                            subtitle = state.backupStatusMessage ?: lastBackupText,
                            trailing = {
                                TuduPill(
                                    onClick = onTriggerServerBackup,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = if (state.backupInProgress) "Running..." else "Backup",
                                    enabled = !state.backupInProgress,
                                )
                            },
                        )
                        TuduSettingsRow(
                            title = "Local snapshot",
                            subtitle = state.snapshotStatusMessage ?: "Export full workspace as .json",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = onExportWorkspaceJson,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = "Export",
                                    enabled = !state.snapshotInProgress,
                                )
                            },
                        )
                        TuduSettingsRow(
                            title = "Import workspace",
                            subtitle = "Restore from .json backup",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = onImportWorkspaceJson,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = "Import",
                                    enabled = !state.snapshotInProgress,
                                )
                            },
                        )
                    }
                }

                // 3. Danger Zone
                item(key = "account_danger_zone") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BasicText(
                            text = "Danger Zone",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        TuduPill(
                            onClick = { showClearArchiveDialog = true },
                            size = TuduPillSize.LG,
                            variant = TuduPillVariant.GLASS,
                            label = "Clear Completed & Archive",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TuduDestructivePill(
                            label = "Reset Local Workspace & Profile",
                            onClick = { resetConfirmStep = 1 },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        state.dangerStatusMessage?.let { msg ->
                            BasicText(
                                text = msg,
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Confirmation Dialog: Safe Clear Cache
        if (showClearCacheDialog) {
            MenuConfirmationOverlay(
                title = "Clear Local Cache?",
                body = "Removes already-synced cached history from this device and reclaims SQLite space. Your server data and any unsynced local edits are completely untouched.",
                onDismiss = { showClearCacheDialog = false },
            ) {
                TuduPill(
                    onClick = {
                        showClearCacheDialog = false
                        onClearCache()
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Clear Cache",
                    modifier = Modifier.fillMaxWidth(),
                )
                TuduPill(
                    onClick = { showClearCacheDialog = false },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Confirmation Dialog: Clear Completed & Archive (Local vs Synced)
        if (showClearArchiveDialog) {
            MenuConfirmationOverlay(
                title = "Clear Completed & Archive",
                body = "Choose whether to remove completed and archived tasks only on this device, or also sync deletions to labserver.",
                onDismiss = { showClearArchiveDialog = false },
            ) {
                TuduPill(
                    onClick = {
                        showClearArchiveDialog = false
                        onClearCompletedAndArchive(false)
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Clear Locally Only",
                    modifier = Modifier.fillMaxWidth(),
                )
                TuduDestructivePill(
                    label = "Clear & Sync Deletes to labserver",
                    onClick = {
                        showClearArchiveDialog = false
                        onClearCompletedAndArchive(true)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TuduPill(
                    onClick = { showClearArchiveDialog = false },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Two-Step Confirmation Dialog: Reset Local Workspace & Profile
        if (resetConfirmStep > 0) {
            MenuConfirmationOverlay(
                title = if (resetConfirmStep == 1) {
                    "Reset Local Workspace?"
                } else {
                    "Confirm Local Reset"
                },
                body = if (resetConfirmStep == 1) {
                    "This clears your local Keystore token, profile, preferences, and local Room database cache on this device. Your labserver database will NOT be wiped."
                } else {
                    "Step 2 of 2: Are you sure? Unsynced local edits on this device will be permanently lost."
                },
                onDismiss = { resetConfirmStep = 0 },
            ) {
                if (resetConfirmStep == 1) {
                    TuduDestructivePill(
                        label = "Continue to Step 2",
                        onClick = { resetConfirmStep = 2 },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    TuduDestructivePill(
                        label = "Reset Local Workspace Now",
                        onClick = {
                            resetConfirmStep = 0
                            onResetLocalWorkspace()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TuduPill(
                    onClick = { resetConfirmStep = 0 },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun MenuConfirmationOverlay(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .liquidGlassSurface(
                    shape = AppTheme.shapes.card,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderOutline,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = title,
                style = AppTheme.typography.headlineSm.copy(color = colors.textPrimary),
            )
            BasicText(
                text = body,
                style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
            )
            Spacer(modifier = Modifier.height(4.dp))
            actions()
        }
    }
}
