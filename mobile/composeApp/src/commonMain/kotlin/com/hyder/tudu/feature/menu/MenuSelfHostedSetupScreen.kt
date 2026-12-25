package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.tabular

/**
 * Self-Hosted Setup Screen:
 * - Sticky header: Back arrow, `Self-Hosted Setup`, live Sync status pill.
 * - `Self-Hosted Server` connection card (Base URL, Keystore Token, Save, Test Connection, Sync Now, Resync All, Clear stored token).
 * - `Keystore credentials` hardware-backed status card.
 */
@Composable
fun MenuSelfHostedSetupScreen(
    state: MenuUiState,
    onServerUrlChange: (String) -> Unit,
    onApiTokenChange: (String) -> Unit,
    onSaveCredentials: () -> Unit,
    onClearToken: () -> Unit,
    onTestConnection: () -> Unit,
    onSyncNow: () -> Unit,
    onForceBootstrapResync: () -> Unit,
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

    val (syncPillText, syncPillBg, syncPillFg) = when (state.syncStatus) {
        MenuSyncStatus.SYNCED -> Triple("Synced", colors.sageContainer, colors.sagePositive)
        MenuSyncStatus.WAITING_TO_SYNC -> Triple(
            if (state.pendingSyncCount > 0) "Waiting (${state.pendingSyncCount})" else "Waiting to sync",
            colors.priorityContainer,
            colors.priorityAccent,
        )
        MenuSyncStatus.OFFLINE -> Triple("Offline", colors.alertContainer, colors.alertAccent)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        MenuSubScreenHeader(
            title = "Self-Hosted Setup",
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
            // 1. Self-Hosted Server Connection
            item(key = "self_hosted_server") {
                TuduGroupedCard(sectionTitle = "Self-Hosted Server") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BasicText(
                            text = "Server Base URL",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduTextField(
                            value = state.serverBaseUrl,
                            onValueChange = onServerUrlChange,
                            placeholder = "https://your-host.ts.net:10000",
                            singleLine = true,
                        )

                        BasicText(
                            text = "Keystore Bearer Token",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduTextField(
                            value = state.apiTokenInput,
                            onValueChange = onApiTokenChange,
                            placeholder = if (state.hasStoredToken) {
                                "Token saved in Keystore (enter new to replace)"
                            } else {
                                "Bearer API token"
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TuduPill(
                                onClick = onSaveCredentials,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.GLASS,
                                label = "Save",
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                            TuduPill(
                                onClick = onTestConnection,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.GLASS,
                                label = if (state.healthCheckInProgress) "Testing..." else "Test Connection",
                                enabled = !state.healthCheckInProgress,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TuduPill(
                                onClick = onSyncNow,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.PRIMARY,
                                leadingGlyph = TuduIconGlyph.SYNC,
                                label = if (state.syncInProgress) "Syncing..." else "Sync Now",
                                enabled = !state.syncInProgress,
                                animationPreset = PillAnimationPreset.POP,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                            TuduPill(
                                onClick = onForceBootstrapResync,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.OUTLINED,
                                label = "Resync All",
                                enabled = !state.syncInProgress,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (state.hasStoredToken) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .height(1.dp)
                                    .background(colors.borderHairline),
                            )
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                TuduPill(
                                    onClick = onClearToken,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GHOST,
                                    contentColor = colors.alertAccent,
                                    label = "Clear stored token",
                                )
                            }
                        }

                        state.healthStatusMessage?.let { msg ->
                            BasicText(
                                text = msg,
                                style = AppTheme.typography.bodySm.tabular().copy(
                                    color = when (state.healthCheckOk) {
                                        true -> colors.sagePositive
                                        false -> colors.alertAccent
                                        null -> colors.textSecondary
                                    },
                                ),
                            )
                        }
                        state.syncStatusMessage?.let { msg ->
                            val isError = state.healthCheckOk == false ||
                                msg.contains("fail", ignoreCase = true) ||
                                msg.contains("error", ignoreCase = true) ||
                                msg.contains("unavailable", ignoreCase = true)
                            BasicText(
                                text = msg,
                                style = AppTheme.typography.bodySm.tabular().copy(
                                    color = if (isError) colors.alertAccent else colors.textSecondary,
                                ),
                            )
                        }
                    }
                }
            }

            // 2. Keystore Credentials Status
            item(key = "self_hosted_keystore") {
                TuduGroupedCard(sectionTitle = "Credentials") {
                    TuduSettingsRow(
                        title = "Keystore credentials",
                        subtitle = if (state.hasStoredToken) {
                            "Hardware-backed bearer token stored"
                        } else {
                            "No API token configured"
                        },
                        trailing = {
                            BasicText(
                                text = if (state.hasStoredToken) "Active" else "Unset",
                                style = AppTheme.typography.labelSm.copy(
                                    color = if (state.hasStoredToken) colors.sagePositive else colors.textMuted,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}
