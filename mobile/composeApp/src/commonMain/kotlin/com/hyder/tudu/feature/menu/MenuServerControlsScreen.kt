package com.hyder.tudu.feature.menu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduChipFlowRow
import com.hyder.tudu.core.designsystem.TuduDestructivePill
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.HostServiceStatus
import com.hyder.tudu.shared.ServerHealthReport
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.shape.rememberConcentricOuterShape
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class TelemetryViewMode(val label: String) {
    LIVE("Live"),
    AVG_24H("24h Avg"),
}

private enum class RefreshIntervalPreset(val label: String, val seconds: Int?) {
    SEC_1("1s", 1),
    SEC_5("5s", 5),
    SEC_10("10s", 10),
    CUSTOM("Custom", null),
}

private enum class PowerActionKind(
    val title: String,
    val keyword: String,
    val warning: String,
    val confirmLabel: String,
) {
    RESTART_TUDU(
        title = "Restart Tudu Server?",
        keyword = "RESTART",
        warning = "Tudu API will briefly disconnect while systemd restarts tudu.service. Type RESTART to confirm.",
        confirmLabel = "Restart Tudu",
    ),
    REBOOT(
        title = "Reboot Host Server?",
        keyword = "REBOOT",
        warning = "All services on this host will go offline until the machine finishes rebooting. Type REBOOT to confirm.",
        confirmLabel = "Reboot Server",
    ),
    SHUTDOWN(
        title = "Power Off Host Server?",
        keyword = "SHUTDOWN",
        warning = "The host will power off completely and require physical or Wake-on-LAN intervention to turn back on. Type SHUTDOWN to confirm.",
        confirmLabel = "Power Off Server",
    ),
}

private data class PendingServiceConfirm(
    val unit: String,
    val friendlyLabel: String,
    val action: String,
)

private val FAN_LEVEL_OPTIONS: List<Pair<String, String>> = listOf(
    "auto" to "Auto",
    "off" to "Off",
    "low" to "Low",
    "medium" to "Medium",
    "high" to "High",
)

/**
 * Liquid Glass mobile Server Controls Screen:
 * - Host summary strip + `Live | 24h Avg` switcher
 * - 2-column Hardware Metrics grid (`tnum`)
 * - Fan Speed Control card (`Helper Connected` / `Setup Needed` + `Auto | Off | Low | Medium | High`)
 * - App & Backup card
 * - System Services card (protected services read-only; Stop/Kill prompt confirmation)
 * - Top Processes card (`tnum`)
 * - Server Power Controls (`Restart Tudu`, `Reboot Server`, `Power Off Server`) with exact typed confirmation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuServerControlsScreen(
    state: MenuUiState,
    onRefresh: () -> Unit,
    onSetFanSpeed: (String) -> Unit,
    onControlService: (unit: String, action: String) -> Unit,
    onTriggerServerBackup: () -> Unit,
    onRestartTudu: (confirmation: String) -> Unit,
    onRebootServer: (confirmation: String) -> Unit,
    onShutdownServer: (confirmation: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRefreshServerHealth: (silent: Boolean) -> Unit = { onRefresh() },
    onSetRefreshIntervalSeconds: (Int) -> Unit = {},
) {
    val colors = AppTheme.colors
    val popups = LocalTuduAnimationEngine.current.popups
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
    var viewMode by remember { mutableStateOf(TelemetryViewMode.LIVE) }
    var customRefreshExpanded by remember {
        mutableStateOf(state.serverRefreshIntervalSeconds !in setOf(1, 5, 10))
    }
    var customSecondsDraft by remember(state.serverRefreshIntervalSeconds) {
        mutableStateOf(state.serverRefreshIntervalSeconds.coerceIn(1, 300).toString())
    }
    var pendingServiceConfirm by remember { mutableStateOf<PendingServiceConfirm?>(null) }
    var pendingPowerAction by remember { mutableStateOf<PowerActionKind?>(null) }
    var powerConfirmText by remember { mutableStateOf("") }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = {
            when {
                pendingPowerAction != null -> {
                    pendingPowerAction = null
                    powerConfirmText = ""
                }
                pendingServiceConfirm != null -> pendingServiceConfirm = null
                else -> onBack()
            }
        },
    )

    val latestRefreshServerHealth by rememberUpdatedState(onRefreshServerHealth)

    LaunchedEffect(Unit) {
        if (state.serverHealthReport == null && !state.serverHealthLoading) {
            latestRefreshServerHealth(false)
        }
    }

    LaunchedEffect(state.serverRefreshIntervalSeconds) {
        val intervalMs = state.serverRefreshIntervalSeconds.coerceIn(1, 300) * 1000L
        while (true) {
            delay(intervalMs)
            latestRefreshServerHealth(true)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(colors.bgCanvas)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MenuSubScreenHeader(
                title = "Server Controls",
                onBack = onBack,
                trailing = if (state.serverHealthReport == null) {
                    {
                        TuduPill(
                            onClick = { onRefreshServerHealth(false) },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.SYNC,
                            label = if (state.serverHealthLoading) "Loading..." else "Refresh",
                            enabled = !state.serverHealthLoading,
                            animationPreset = PillAnimationPreset.POP,
                        )
                    }
                } else {
                    null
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
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                state.serverHealthError?.let { err ->
                    item(key = "server_error") {
                        TuduMatteCard(
                            containerColor = colors.alertContainer,
                            accentRailColor = colors.alertAccent,
                        ) {
                            BasicText(
                                text = "Unable to load server health",
                                style = AppTheme.typography.titleMd.copy(color = colors.alertAccent),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(
                                text = err,
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                }

                val report = state.serverHealthReport
                if (report == null && state.serverHealthLoading) {
                    item(key = "server_loading") {
                        TuduMatteCard(containerColor = colors.bgSurface1) {
                            BasicText(
                                text = "Fetching live telemetry from host...",
                                style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                            )
                        }
                    }
                } else if (report != null) {
                    // 1. Host Summary Strip + Live / 24h Avg Switcher
                    item(key = "server_host_summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TuduMatteCard(containerColor = colors.bgSurface1) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        BasicText(
                                            text = report.host.hostname,
                                            style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BasicText(
                                            text = "${report.host.platform}/${report.host.arch} · ${report.host.cpuCores} cores",
                                            style = AppTheme.typography.monoSm.tabular().copy(color = colors.textMuted),
                                        )
                                    }
                                    StatusBadge(
                                        text = "Up ${formatUptime(report.host.uptimeSec)}",
                                        bg = colors.sageContainer,
                                        fg = colors.sagePositive,
                                    )
                                }
                            }

                            TuduSegmentedSwitcher(
                                options = TelemetryViewMode.entries,
                                selectedOption = viewMode,
                                onSelect = { viewMode = it },
                                labelFor = { it.label },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            val selectedRefreshPreset = when {
                                customRefreshExpanded -> RefreshIntervalPreset.CUSTOM
                                state.serverRefreshIntervalSeconds == 1 -> RefreshIntervalPreset.SEC_1
                                state.serverRefreshIntervalSeconds == 5 -> RefreshIntervalPreset.SEC_5
                                state.serverRefreshIntervalSeconds == 10 -> RefreshIntervalPreset.SEC_10
                                else -> RefreshIntervalPreset.CUSTOM
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TuduSegmentedSwitcher(
                                    options = RefreshIntervalPreset.entries,
                                    selectedOption = selectedRefreshPreset,
                                    onSelect = { preset ->
                                        val presetSec = preset.seconds
                                        if (presetSec != null) {
                                            customRefreshExpanded = false
                                            onSetRefreshIntervalSeconds(presetSec)
                                        } else {
                                            customRefreshExpanded = true
                                        }
                                    },
                                    labelFor = { it.label },
                                    modifier = Modifier.weight(1f),
                                )
                                TuduPill(
                                    onClick = { onRefreshServerHealth(false) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GLASS,
                                    leadingGlyph = TuduIconGlyph.SYNC,
                                    label = if (state.serverHealthLoading) "Loading..." else "Refresh",
                                    enabled = !state.serverHealthLoading,
                                    animationPreset = PillAnimationPreset.POP,
                                )
                            }

                            AnimatedVisibility(
                                visible = selectedRefreshPreset == RefreshIntervalPreset.CUSTOM,
                                enter = fadeIn(
                                    animationSpec = popups.enterFadeSpring.toComposeSpec(reducedMotion),
                                ) + expandVertically(
                                    animationSpec = popups.enterSpatialSpring.toComposeSpec<IntSize>(reducedMotion),
                                ),
                                exit = fadeOut(
                                    animationSpec = popups.exitFadeSpring.toComposeSpec(reducedMotion),
                                ) + shrinkVertically(
                                    animationSpec = popups.exitSpatialSpring.toComposeSpec<IntSize>(reducedMotion),
                                ),
                            ) {
                                val parsedSeconds = customSecondsDraft.toIntOrNull()
                                val isValidCustom = parsedSeconds != null && parsedSeconds in 1..300
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TuduTextField(
                                        value = customSecondsDraft,
                                        onValueChange = { raw ->
                                            customSecondsDraft = raw.filter { it.isDigit() }.take(3)
                                        },
                                        placeholder = "1–300s",
                                        singleLine = true,
                                        tabularNumerals = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f),
                                    )
                                    TuduPill(
                                        onClick = {
                                            if (parsedSeconds != null && parsedSeconds in 1..300) {
                                                onSetRefreshIntervalSeconds(parsedSeconds)
                                                if (parsedSeconds in setOf(1, 5, 10)) {
                                                    customRefreshExpanded = false
                                                }
                                            }
                                        },
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.PRIMARY,
                                        label = "Apply",
                                        enabled = isValidCustom,
                                        animationPreset = PillAnimationPreset.POP,
                                    )
                                }
                            }
                        }
                    }

                    // 2. 2-Column Hardware Metrics Grid
                    item(key = "server_hardware_grid") {
                        HardwareMetricsGrid(report = report, viewMode = viewMode)
                    }

                    // 3. Fan Speed Control Card
                    item(key = "server_fan_control") {
                        val caps = report.capabilities
                        TuduGroupedCard(sectionTitle = "Fan Speed Control") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = "Mode: ${report.currentFanMode.replaceFirstChar { it.uppercase() }}",
                                        style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                    )
                                    StatusBadge(
                                        text = if (caps.hostControlAvailable) "Helper Connected" else "Setup Needed",
                                        bg = if (caps.hostControlAvailable) colors.sageContainer else colors.alertContainer,
                                        fg = if (caps.hostControlAvailable) colors.sagePositive else colors.alertAccent,
                                    )
                                }

                                TuduChipFlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalSpacing = 8.dp,
                                    verticalSpacing = 8.dp,
                                ) {
                                    FAN_LEVEL_OPTIONS.forEach { (level, label) ->
                                        val isActive = report.currentFanMode.equals(level, ignoreCase = true)
                                        TuduPill(
                                            onClick = { onSetFanSpeed(level) },
                                            size = TuduPillSize.SM,
                                            variant = if (isActive) TuduPillVariant.PRIMARY else TuduPillVariant.TONAL,
                                            label = label,
                                            selected = isActive,
                                            enabled = caps.fanControlSupported && !state.serverControlBusy,
                                            animationPreset = PillAnimationPreset.POP,
                                            compactVerticalApron = true,
                                        )
                                    }
                                }

                                if (!caps.fanControlSupported) {
                                    HelperSetupHint(
                                        reason = caps.reason ?: "Fan control is not supported on this host.",
                                    )
                                }
                            }
                        }
                    }

                    // 4. App & Backup Card
                    item(key = "server_app_backup") {
                        TuduGroupedCard(sectionTitle = "App & Backup") {
                            TuduSettingsRow(
                                title = "Tudu Server v${report.app.version}",
                                subtitle = "Up ${formatUptime(report.app.uptimeSec)} · Node ${report.app.nodeVersion}",
                                trailing = {
                                    TuduPill(
                                        onClick = onTriggerServerBackup,
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.TONAL,
                                        outlineColor = colors.borderOutline,
                                        leadingGlyph = TuduIconGlyph.DOWNLOAD,
                                        label = if (state.backupInProgress) "Saving..." else "Save Backup",
                                        enabled = !state.backupInProgress,
                                    )
                                },
                            )
                        }
                    }

                    // 5. System Services Card
                    item(key = "server_services") {
                        TuduGroupedCard(sectionTitle = "System Services (${report.runningServicesCount} running)") {
                            if (report.services.isEmpty()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                    BasicText(
                                        text = "No systemd services reported on this host.",
                                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                                    )
                                }
                            } else {
                                report.services.take(20).forEachIndexed { idx, svc ->
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(colors.borderHairline),
                                        )
                                    }
                                    ServiceRowItem(
                                        service = svc,
                                        hostControlAvailable = report.capabilities.hostControlAvailable,
                                        busy = state.serverControlBusy,
                                        onRestart = { onControlService(svc.unit, "restart") },
                                        onRequestStop = {
                                            pendingServiceConfirm = PendingServiceConfirm(
                                                unit = svc.unit,
                                                friendlyLabel = svc.friendlyLabel,
                                                action = "stop",
                                            )
                                        },
                                        onRequestKill = {
                                            pendingServiceConfirm = PendingServiceConfirm(
                                                unit = svc.unit,
                                                friendlyLabel = svc.friendlyLabel,
                                                action = "kill",
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 6. Top Processes Card
                    item(key = "server_processes") {
                        TuduGroupedCard(sectionTitle = "Top Processes") {
                            if (report.topProcesses.isEmpty()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                    BasicText(
                                        text = "No process list reported on this host.",
                                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                                    )
                                }
                            } else {
                                report.topProcesses.take(10).forEachIndexed { idx, proc ->
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(colors.borderHairline),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            BasicText(
                                                text = proc.command,
                                                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            BasicText(
                                                text = "PID ${proc.pid}",
                                                style = AppTheme.typography.monoSm.tabular().copy(color = colors.textMuted),
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            BasicText(
                                                text = "${formatOneDecimal(proc.cpuPercent)}%",
                                                style = AppTheme.typography.monoSm.tabular().copy(color = colors.textPrimary),
                                            )
                                            BasicText(
                                                text = "${(proc.rssBytes / (1024 * 1024)).coerceAtLeast(1)} MB",
                                                style = AppTheme.typography.monoSm.tabular().copy(color = colors.textSecondary),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7. Server Power Controls Card
                    item(key = "server_power_controls") {
                        val powerCardPadding = 12.dp
                        val powerCardShape = rememberConcentricOuterShape(
                            innerRadius = TuduPillSize.LG.visualHeight / 2,
                            padding = powerCardPadding,
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TuduGroupedCard(
                                sectionTitle = "Server Power Controls",
                                shape = powerCardShape,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(powerCardPadding),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    TuduDestructivePill(
                                        label = "Restart Tudu",
                                        leadingGlyph = TuduIconGlyph.SYNC,
                                        onClick = {
                                            powerConfirmText = ""
                                            pendingPowerAction = PowerActionKind.RESTART_TUDU
                                        },
                                        enabled = report.capabilities.hostControlAvailable && !state.serverControlBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    TuduDestructivePill(
                                        label = "Reboot Server",
                                        onClick = {
                                            powerConfirmText = ""
                                            pendingPowerAction = PowerActionKind.REBOOT
                                        },
                                        enabled = report.capabilities.hostControlAvailable && !state.serverControlBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    TuduDestructivePill(
                                        label = "Power Off Server",
                                        onClick = {
                                            powerConfirmText = ""
                                            pendingPowerAction = PowerActionKind.SHUTDOWN
                                        },
                                        enabled = report.capabilities.hostControlAvailable && !state.serverControlBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            if (!report.capabilities.hostControlAvailable) {
                                Box(modifier = Modifier.padding(horizontal = 4.dp)) {
                                    HelperSetupHint(
                                        reason = report.capabilities.reason ?: "Host helper unavailable for power controls.",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Confirmation Overlay for Service Stop / Kill
        pendingServiceConfirm?.let { svcConfirm ->
            val verb = svcConfirm.action.replaceFirstChar { it.uppercase() }
            MenuConfirmationOverlay(
                title = "$verb ${svcConfirm.friendlyLabel}?",
                body = "Are you sure you want to ${svcConfirm.action} systemd unit ${svcConfirm.unit}?",
                onDismiss = { pendingServiceConfirm = null },
            ) {
                TuduDestructivePill(
                    label = "$verb Service",
                    onClick = {
                        pendingServiceConfirm = null
                        onControlService(svcConfirm.unit, svcConfirm.action)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TuduPill(
                    onClick = { pendingServiceConfirm = null },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Typed Confirmation Overlay for Power Controls (RESTART / REBOOT / SHUTDOWN)
        pendingPowerAction?.let { power ->
            val matchesKeyword = powerConfirmText.trim() == power.keyword
            MenuConfirmationOverlay(
                title = power.title,
                body = power.warning,
                onDismiss = {
                    pendingPowerAction = null
                    powerConfirmText = ""
                },
            ) {
                TuduTextField(
                    value = powerConfirmText,
                    onValueChange = { powerConfirmText = it },
                    placeholder = "Type ${power.keyword}",
                    singleLine = true,
                )
                TuduDestructivePill(
                    label = power.confirmLabel,
                    enabled = matchesKeyword && !state.serverControlBusy,
                    onClick = {
                        val confirmed = powerConfirmText.trim()
                        pendingPowerAction = null
                        powerConfirmText = ""
                        when (power) {
                            PowerActionKind.RESTART_TUDU -> onRestartTudu(confirmed)
                            PowerActionKind.REBOOT -> onRebootServer(confirmed)
                            PowerActionKind.SHUTDOWN -> onShutdownServer(confirmed)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TuduPill(
                    onClick = {
                        pendingPowerAction = null
                        powerConfirmText = ""
                    },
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
private fun HardwareMetricsGrid(
    report: ServerHealthReport,
    viewMode: TelemetryViewMode,
) {
    val host = report.host
    val avg = report.averages24h
    val isLive = viewMode == TelemetryViewMode.LIVE

    val cpuVal = if (isLive) {
        "${formatOneDecimal(host.cpuUsagePercent)}%"
    } else {
        avg.avgCpuUsagePercent?.let { "${formatOneDecimal(it)}%" } ?: "—"
    }
    val cpuSub = if (isLive) {
        "Load ${formatOneDecimal(host.cpuLoad1m)} / ${formatOneDecimal(host.cpuLoad5m)}"
    } else {
        "${avg.sampleCount} samples · ${avg.windowHours}h"
    }

    val ramVal = if (isLive) {
        "${formatOneDecimal(host.memoryUsedPercent)}%"
    } else {
        avg.avgMemoryUsedPercent?.let { "${formatOneDecimal(it)}%" } ?: "—"
    }
    val ramSub = "${formatGiB(host.memoryUsedBytes)} / ${formatGiB(host.memoryTotalBytes)} GB"

    val tempVal = if (isLive) {
        host.cpuTempC?.let { "${formatOneDecimal(it)}°C" } ?: "—"
    } else {
        avg.avgCpuTempC?.let { "${formatOneDecimal(it)}°C" } ?: "—"
    }
    val minTemp = avg.minCpuTempC
    val maxTemp = avg.maxCpuTempC
    val tempSub = if (!isLive && minTemp != null && maxTemp != null) {
        "Min ${formatOneDecimal(minTemp)}° · Max ${formatOneDecimal(maxTemp)}°"
    } else {
        "CPU package"
    }

    val fanVal = if (isLive) {
        host.fanRpm?.let { "$it RPM" } ?: "—"
    } else {
        avg.avgFanRpm?.let { "$it RPM" } ?: "—"
    }
    val fanSub = "Mode: ${report.currentFanMode}"

    val diskVal = host.diskRootUsedPercent?.let { "${formatOneDecimal(it)}%" } ?: "—"
    val diskUsed = host.diskRootUsedBytes
    val diskTotal = host.diskRootTotalBytes
    val diskSub = if (diskUsed != null && diskTotal != null) {
        "${formatGiB(diskUsed)} / ${formatGiB(diskTotal)} GB"
    } else {
        "Root /"
    }

    val gpuName = host.gpuName
    val (powerLabel, powerVal, powerSub) = when {
        gpuName != null -> Triple(
            "GPU",
            host.gpuTempC?.let { "${formatOneDecimal(it)}°C" }
                ?: host.gpuUtilPercent?.let { "${formatOneDecimal(it)}%" }
                ?: "Active",
            gpuName,
        )
        host.batteryPercent != null -> Triple(
            "Power",
            "${host.batteryPercent}%",
            host.batteryStatus ?: if (host.acOnline == true) "AC Online" else "Battery",
        )
        else -> Triple(
            "Power",
            if (host.acOnline == true) "AC" else "Host",
            host.batteryStatus ?: "Mains power",
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(label = "CPU", value = cpuVal, subtitle = cpuSub, modifier = Modifier.weight(1f))
            MetricTile(label = "RAM", value = ramVal, subtitle = ramSub, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(label = "CPU Temp", value = tempVal, subtitle = tempSub, modifier = Modifier.weight(1f))
            MetricTile(label = "Fan", value = fanVal, subtitle = fanSub, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(label = "Disk /", value = diskVal, subtitle = diskSub, modifier = Modifier.weight(1f))
            MetricTile(label = powerLabel, value = powerVal, subtitle = powerSub, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    TuduMatteCard(
        modifier = modifier,
        containerColor = colors.bgSurface1,
        contentPadding = 14.dp,
    ) {
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(4.dp))
        BasicText(
            text = value,
            style = AppTheme.typography.headlineMd.tabular().copy(color = colors.textPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicText(
            text = subtitle,
            style = AppTheme.typography.labelSm.tabular().copy(color = colors.textSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceRowItem(
    service: HostServiceStatus,
    hostControlAvailable: Boolean,
    busy: Boolean,
    onRestart: () -> Unit,
    onRequestStop: () -> Unit,
    onRequestKill: () -> Unit,
) {
    val colors = AppTheme.colors
    val isActive = service.activeState.equals("active", ignoreCase = true)
    val stateBg = if (isActive) colors.sageContainer else colors.bgSurface2
    val stateFg = if (isActive) colors.sagePositive else colors.textMuted

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = service.friendlyLabel,
                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = service.unit,
                    style = AppTheme.typography.monoSm.tabular().copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (service.protected) {
                    StatusBadge(
                        text = "Protected",
                        bg = colors.bgSurface2,
                        fg = colors.textMuted,
                    )
                }
                StatusBadge(
                    text = service.activeState,
                    bg = stateBg,
                    fg = stateFg,
                )
            }
        }

        if (!service.protected && service.controllable && hostControlAvailable) {
            TuduChipFlowRow(
                horizontalSpacing = 6.dp,
                verticalSpacing = 6.dp,
            ) {
                TuduPill(
                    onClick = onRestart,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    label = "Restart",
                    enabled = !busy,
                    compactVerticalApron = true,
                )
                TuduPill(
                    onClick = onRequestStop,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.OUTLINED,
                    label = "Stop",
                    enabled = !busy,
                    compactVerticalApron = true,
                )
                TuduPill(
                    onClick = onRequestKill,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.DANGER,
                    label = "Kill",
                    enabled = !busy,
                    compactVerticalApron = true,
                )
            }
        }
    }
}

@Composable
private fun HelperSetupHint(reason: String) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(
            text = reason,
            style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
        )
        if (reason.contains("socket not found", ignoreCase = true)) {
            BasicText(
                text = "Run once on labserver: sudo bash ~/tudu/ops/setup-host-helper.sh",
                style = AppTheme.typography.monoSm.tabular().copy(color = colors.textSecondary),
            )
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    bg: Color,
    fg: Color,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg, CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        BasicText(
            text = text,
            style = AppTheme.typography.labelSm.tabular().copy(color = fg),
            maxLines = 1,
        )
    }
}

private fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10.0).roundToInt()
    val whole = tenths / 10
    val frac = kotlin.math.abs(tenths % 10)
    return "$whole.$frac"
}

private fun formatGiB(bytes: Long): String {
    val gib = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return formatOneDecimal(gib)
}

private fun formatUptime(uptimeSec: Long): String {
    val clamped = uptimeSec.coerceAtLeast(0L)
    val days = clamped / 86_400L
    val hours = (clamped % 86_400L) / 3600L
    val mins = (clamped % 3600L) / 60L
    return when {
        days > 0L -> "${days}d ${hours}h"
        hours > 0L -> "${hours}h ${mins}m"
        else -> "${mins}m"
    }
}
