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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillPressFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.feature.spend.formatActiveDaysSummary
import com.hyder.tudu.shared.LateStartDefaultAction

private enum class DefaultBudgetModeOption(val wire: String, val label: String) {
    WEEKLY("WEEKLY", "Weekly"),
    MONTHLY("MONTHLY", "Monthly"),
}

private val SETTINGS_DAY_PILL_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")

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
    onSelectDefaultBudgetMode: (String) -> Unit,
    onToggleDefaultActiveDay: (Int) -> Unit,
    onLargePurchaseThresholdInputChange: (String) -> Unit,
    onSaveLargePurchaseThreshold: (String) -> Unit,
    onAddIgnoreKeyword: (String) -> Unit,
    onRemoveIgnoreKeyword: (String) -> Unit,
    onAddPaymentInstrument: (label: String, last4: String, kind: String) -> Unit,
    onRemovePaymentInstrument: (String) -> Unit,
    onImportCibcCsv: () -> Unit,
    onOpenRawNotificationLog: () -> Unit,
    onServerUrlChange: (String) -> Unit,
    onApiTokenChange: (String) -> Unit,
    onSaveCredentials: () -> Unit,
    onClearToken: () -> Unit,
    onTestHealth: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarms: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onResetRedactedCount: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    var ignoreKeywordDraft by remember { mutableStateOf("") }
    var instrumentLabelDraft by remember { mutableStateOf("") }
    var instrumentLast4Draft by remember { mutableStateOf("") }
    var instrumentKindDraft by remember { mutableStateOf(PaymentInstrumentConfig.KIND_DEBIT_INTERAC) }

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

                // 3. Spend Defaults & Capture
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    SectionTitle("SPEND DEFAULTS & CAPTURE")
                    Spacer(modifier = Modifier.height(10.dp))

                    // Default Budget Mode (Weekly | Monthly)
                    BasicText(
                        text = "Default Budget Mode",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val selectedBudgetMode = if (state.defaultBudgetModeWire.equals("WEEKLY", ignoreCase = true)) {
                        DefaultBudgetModeOption.WEEKLY
                    } else {
                        DefaultBudgetModeOption.MONTHLY
                    }
                    TuduSegmentedSwitcher(
                        options = DefaultBudgetModeOption.entries,
                        selectedOption = selectedBudgetMode,
                        onSelect = { onSelectDefaultBudgetMode(it.wire) },
                        labelFor = { it.label },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Default Active Days (7 S M T W T F S pills)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = "Default Active Days",
                                style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                            )
                            BasicText(
                                text = "Global default for new months",
                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                            )
                        }
                        BasicText(
                            text = formatActiveDaysSummary(state.defaultActiveDaysMask),
                            style = AppTheme.typography.labelSm.copy(color = colors.accentPrimary),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SETTINGS_DAY_PILL_LABELS.forEachIndexed { bitIndex, label ->
                            val bit = 1 shl bitIndex
                            val isActive = (state.defaultActiveDaysMask and bit) != 0
                            val interaction = remember(bitIndex) { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) colors.primaryAction else colors.bgSurface2,
                                        CircleShape,
                                    )
                                    .border(
                                        1.dp,
                                        if (isActive) colors.primaryAction else colors.borderHairline,
                                        CircleShape,
                                    )
                                    .pillPressFeedback(interaction)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        role = Role.Checkbox,
                                        onClick = { onToggleDefaultActiveDay(bit) },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = label,
                                    style = AppTheme.typography.labelMd.copy(
                                        color = if (isActive) colors.onPrimaryAction else colors.textSecondary,
                                    ),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Large-Purchase Auto-Exclude Threshold
                    BasicText(
                        text = "Large-Purchase Auto-Exclude Threshold",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Single charges above this amount (or 40% of monthly cap) auto-flag for exclusion",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduTextField(
                            value = state.largePurchaseThresholdInput,
                            onValueChange = { next ->
                                if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' || it == '$' }) {
                                    onLargePurchaseThresholdInputChange(next)
                                }
                            },
                            placeholder = "150.00",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            trailingContent = {
                                BasicText(
                                    text = "CAD",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TuduButton(
                            text = "Save",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            onClick = { onSaveLargePurchaseThreshold(state.largePurchaseThresholdInput) },
                        )
                    }
                    state.largePurchaseThresholdStatus?.let { msg ->
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = msg,
                            style = AppTheme.typography.labelSm.tabular().copy(
                                color = if (msg.startsWith("Saved")) colors.financeSafe else colors.financeOver,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Ignore Keywords
                    BasicText(
                        text = "Ignore Keywords",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Drop notifications matching these words before capture",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduTextField(
                            value = ignoreKeywordDraft,
                            onValueChange = { ignoreKeywordDraft = it },
                            placeholder = "e.g. e-Transfer, Payroll...",
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TuduButton(
                            text = "Add",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            enabled = ignoreKeywordDraft.trim().isNotEmpty(),
                            onClick = {
                                onAddIgnoreKeyword(ignoreKeywordDraft)
                                ignoreKeywordDraft = ""
                            },
                        )
                    }
                    if (state.ignoreKeywords.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.ignoreKeywords.forEach { kw ->
                                TuduChip(
                                    text = "$kw ×",
                                    style = TuduChipStyle.NEUTRAL,
                                    onClick = { onRemoveIgnoreKeyword(kw) },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Payment Instruments Mapping (CIBC Advantage Debit Interac / Visa Debit / Credit Card)
                    BasicText(
                        text = "Payment Instruments",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "Map CIBC Debit Interac, Visa Debit, and credit card last-4 digits",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduTextField(
                            value = instrumentLabelDraft,
                            onValueChange = { instrumentLabelDraft = it },
                            placeholder = "CIBC Advantage",
                            singleLine = true,
                            modifier = Modifier.weight(1.45f),
                        )
                        TuduTextField(
                            value = instrumentLast4Draft,
                            onValueChange = { next ->
                                val digits = next.filter { it.isDigit() }.take(4)
                                instrumentLast4Draft = digits
                            },
                            placeholder = "Last 4",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PaymentInstrumentConfig.VALID_KINDS.forEach { kind ->
                            val kindLabel = when (kind) {
                                PaymentInstrumentConfig.KIND_DEBIT_INTERAC -> "Debit Interac"
                                PaymentInstrumentConfig.KIND_VISA_DEBIT -> "Visa Debit"
                                PaymentInstrumentConfig.KIND_CREDIT_CARD -> "Credit Card"
                                else -> kind
                            }
                            TuduChip(
                                text = kindLabel,
                                style = if (instrumentKindDraft == kind) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                                onClick = { instrumentKindDraft = kind },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TuduButton(
                        text = "Add Payment Instrument",
                        style = TuduButtonStyle.SECONDARY_GLASS,
                        leadingGlyph = TuduIconGlyph.BANK,
                        enabled = instrumentLabelDraft.trim().isNotEmpty() && instrumentLast4Draft.length == 4,
                        onClick = {
                            onAddPaymentInstrument(
                                instrumentLabelDraft,
                                instrumentLast4Draft,
                                instrumentKindDraft,
                            )
                            instrumentLabelDraft = ""
                            instrumentLast4Draft = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.paymentInstruments.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.paymentInstruments.forEach { inst ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AppTheme.shapes.subCard)
                                        .background(colors.bgSurface1, AppTheme.shapes.subCard)
                                        .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        BasicText(
                                            text = "${inst.label} · ••${inst.last4}",
                                            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textPrimary),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BasicText(
                                            text = inst.kindDisplayLabel,
                                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    TuduChip(
                                        text = "Remove",
                                        style = TuduChipStyle.NEUTRAL,
                                        onClick = { onRemovePaymentInstrument(inst.id) },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    PermissionDivider()
                    Spacer(modifier = Modifier.height(4.dp))

                    // Monthly CIBC CSV Import & Raw Notification Capture Log
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduButton(
                            text = if (state.csvImportInProgress) "Importing..." else "Import CIBC CSV",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            leadingGlyph = TuduIconGlyph.UPLOAD,
                            enabled = !state.csvImportInProgress,
                            onClick = onImportCibcCsv,
                            modifier = Modifier.weight(1f),
                        )
                        TuduButton(
                            text = "Raw Capture Log",
                            style = TuduButtonStyle.SECONDARY_GLASS,
                            leadingGlyph = TuduIconGlyph.RECEIPT,
                            onClick = onOpenRawNotificationLog,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    state.csvImportStatus?.let { status ->
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = status,
                            style = AppTheme.typography.labelSm.tabular().copy(
                                color = if (status.startsWith("Imported:")) colors.financeSafe else colors.textSecondary,
                            ),
                        )
                    }
                }

                // 4. Server & Keystore Bearer Token + /api/health + Sync Now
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

                // 5. Android Setup Checklist
                TuduMatteCard(containerColor = colors.bgSurfaceLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionTitle("ANDROID SETUP CHECKLIST")
                        TuduChip(
                            text = "Refresh",
                            style = TuduChipStyle.NEUTRAL,
                            onClick = onRefreshPermissions,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    // 1. App Info (Restricted Settings for Android 15-17 sideloaded APKs)
                    ChecklistActionRow(
                        label = "App Info (Restricted Settings)",
                        subtitle = "Android 15–17: tap ⋮ → Allow restricted settings if Notification Access is greyed out",
                        actionText = "Open App Info",
                        onClick = onOpenAppInfoSettings,
                    )
                    PermissionDivider()

                    // 2. Notification Access (CIBC & Wallet)
                    PermissionStatusRow(
                        label = "Notification Access (CIBC & Wallet)",
                        subtitle = "Captures CIBC Mobile Banking & Google Wallet purchase alerts",
                        granted = state.permissions.notificationListenerEnabled,
                        onConfigure = onOpenNotificationAccess,
                    )
                    PermissionDivider()

                    // 3. Exact Alarms (Task Reminders)
                    PermissionStatusRow(
                        label = "Exact Alarms (Task Reminders)",
                        subtitle = "Precise block-end chime & high-priority reminders",
                        granted = state.permissions.exactAlarmsGranted,
                        onConfigure = onOpenExactAlarms,
                    )
                    PermissionDivider()

                    // 4. Notifications & Live Timer
                    PermissionStatusRow(
                        label = "Notifications & Live Timer",
                        subtitle = if (state.permissions.promotedLiveUpdatesAllowed) {
                            "Lock-screen Live Updates & task reminders active"
                        } else {
                            "Notifications enabled; Live Updates restricted"
                        },
                        granted = state.permissions.notificationsGranted,
                        onConfigure = onRequestNotifications,
                    )
                    PermissionDivider()

                    // 5. Battery Optimization (Unrestricted)
                    PermissionStatusRow(
                        label = "Battery Optimization (Unrestricted)",
                        subtitle = "Unrestricted background Focus timer & alert capture",
                        granted = state.permissions.batteryOptimizationIgnored,
                        onConfigure = onOpenBatteryOptimization,
                    )

                    // Subtle troubleshooting hint banner when redacted notifications detected
                    if (state.redactedNotificationCount > 0) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppTheme.shapes.subCard)
                                .background(colors.bgSurface1, AppTheme.shapes.subCard)
                                .border(1.dp, colors.financeWarn.copy(alpha = 0.45f), AppTheme.shapes.subCard)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    TuduIcon(
                                        glyph = TuduIconGlyph.WARNING,
                                        tint = colors.financeWarn,
                                        size = 15.dp,
                                    )
                                    BasicText(
                                        text = "${state.redactedNotificationCount} Redacted Alert${if (state.redactedNotificationCount == 1) "" else "s"} Detected",
                                        style = AppTheme.typography.labelMd.tabular().copy(color = colors.financeWarn),
                                    )
                                }
                                TuduChip(
                                    text = "Dismiss",
                                    style = TuduChipStyle.NEUTRAL,
                                    onClick = onResetRedactedCount,
                                )
                            }
                            BasicText(
                                text = "Android masked sensitive CIBC alert text (OTP protection). Check CIBC alert display settings or Android lock-screen sensitive notification settings.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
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
private fun ChecklistActionRow(
    label: String,
    subtitle: String,
    actionText: String,
    onClick: () -> Unit,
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
            text = actionText,
            style = TuduChipStyle.GLASS_PILL,
            onClick = onClick,
        )
    }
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
            text = if (granted) "Granted" else "Needs Action",
            style = if (granted) TuduChipStyle.NEUTRAL else TuduChipStyle.PRIORITY_PIN,
            dotColor = if (granted) colors.financeSafe else colors.financeWarn,
            onClick = onConfigure,
        )
    }
}
