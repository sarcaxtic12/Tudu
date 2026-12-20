package com.hyder.tudu.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduHelpPopover
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduSlider
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.feature.spend.formatActiveDaysSummary
import com.hyder.tudu.shared.LateStartDefaultAction
import kotlin.math.roundToInt

private enum class DefaultBudgetModeOption(val wire: String, val label: String) {
    WEEKLY("WEEKLY", "Weekly"),
    MONTHLY("MONTHLY", "Monthly"),
}

private enum class SettingsSection {
    APPEARANCE,
    SCHEDULE_FOCUS,
    SPENDING_AUTO_LOG,
    SERVER_SYNC,
    ANDROID_PERMISSIONS,
}

private val SETTINGS_DAY_PILL_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")
private val LATE_START_GRACE_STEPS = listOf(0, 5, 10, 15)
private val DEFAULT_BREAK_STEPS = listOf(5, 10, 15)

private fun lateStartActionPlainLabel(action: LateStartDefaultAction): String = when (action) {
    LateStartDefaultAction.ASK -> "Ask me each time"
    LateStartDefaultAction.SHIFT_WINDOW -> "Push end time back"
    LateStartDefaultAction.TRIM_BREAKS -> "Shorten breaks"
    LateStartDefaultAction.SCALE_BLOCKS -> "Shorten focus blocks"
}

private fun paymentInstrumentKindLabel(kind: String): String = when (kind) {
    PaymentInstrumentConfig.KIND_DEBIT_INTERAC -> "Debit Interac"
    PaymentInstrumentConfig.KIND_VISA_DEBIT -> "Visa Debit"
    PaymentInstrumentConfig.KIND_CREDIT_CARD -> "Credit Card"
    else -> kind
}

@Composable
private fun settingsRowLabelStyle(): TextStyle =
    AppTheme.typography.bodyLg.copy(
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = AppTheme.colors.textPrimary,
    )

/**
 * Shared flat-section Liquid Glass Settings Sheet accessible from the top-right Settings
 * button across Tasks, Focus, and Spend tabs.
 *
 * Uses 5 collapsible accordion sections separated by crisp 1dp hairlines with zero nested
 * cards-within-cards. Only Appearance is expanded by default.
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

    var expandedSections by remember {
        mutableStateOf(setOf(SettingsSection.APPEARANCE))
    }

    fun toggleSection(section: SettingsSection) {
        expandedSections = if (section in expandedSections) {
            expandedSections - section
        } else {
            expandedSections + section
        }
    }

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
                .fillMaxHeight(0.90f)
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Grab handle
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.40f), CircleShape),
                )
            }

            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Settings",
                    style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                )
                TuduPill(
                    onClick = onClose,
                    label = "Done",
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    animationPreset = PillAnimationPreset.POP,
                )
            }

            SettingsHairlineDivider()

            // Flat Collapsible Accordion Sections
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // 1. Appearance (expanded by default)
                SettingsAccordionSection(
                    title = "Appearance",
                    helpTitle = "Appearance",
                    helpBody = "Choose light, dark, or system theme, and tune contrast, motion, and glass translucency. Changes apply immediately.",
                    expanded = SettingsSection.APPEARANCE in expandedSections,
                    onToggle = { toggleSection(SettingsSection.APPEARANCE) },
                ) {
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
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsToggleRow(
                        label = "High contrast",
                        helper = "Sharpen outlines and text contrast",
                        checked = state.highContrast,
                        onCheckedChange = onToggleHighContrast,
                    )
                    SettingsToggleRow(
                        label = "Reduced motion",
                        helper = "Replace spring transitions with instant snaps",
                        checked = state.reducedMotion,
                        onCheckedChange = onToggleReducedMotion,
                    )
                    SettingsToggleRow(
                        label = "Reduced transparency",
                        helper = "Use more opaque surfaces over blurred glass",
                        checked = state.reducedTransparency,
                        onCheckedChange = onToggleReducedTransparency,
                    )
                }

                SettingsHairlineDivider()

                // 2. Schedule & Focus (collapsed by default)
                SettingsAccordionSection(
                    title = "Schedule & Focus",
                    helpTitle = "Schedule & Focus",
                    helpBody = "Control when your daily task list resets, how late-starting focus sessions adjust, and your default break length.",
                    expanded = SettingsSection.SCHEDULE_FOCUS in expandedSections,
                    onToggle = { toggleSection(SettingsSection.SCHEDULE_FOCUS) },
                ) {
                    val cutoffClamped = state.logicalDayCutoffHour.coerceIn(0, 6)
                    TuduSlider(
                        value = cutoffClamped.toFloat(),
                        onValueChange = { onSelectCutoffHour(it.roundToInt().coerceIn(0, 6)) },
                        valueRange = 0f..6f,
                        steps = 5,
                        label = "Day resets at",
                        valueText = "${cutoffClamped.toString().padStart(2, '0')}:00",
                    )
                    BasicText(
                        text = "Completed tasks archive automatically after this hour.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val graceIndex = LATE_START_GRACE_STEPS.indexOf(state.lateStartSilentThresholdMinutes)
                        .let { idx -> if (idx >= 0) idx else 1 }
                    val graceMinutes = LATE_START_GRACE_STEPS[graceIndex]
                    TuduSlider(
                        value = graceIndex.toFloat(),
                        onValueChange = { next ->
                            val idx = next.roundToInt().coerceIn(0, LATE_START_GRACE_STEPS.lastIndex)
                            onSelectLateStartThreshold(LATE_START_GRACE_STEPS[idx])
                        },
                        valueRange = 0f..3f,
                        steps = 2,
                        label = "Late-start grace window",
                        valueText = if (graceMinutes == 0) "Always ask" else "${graceMinutes}m",
                    )
                    BasicText(
                        text = "Wait this long past your start time before prompting to adjust the timeline.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    BasicText(
                        text = "When a block starts late",
                        style = settingsRowLabelStyle(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TuduDropdown(
                        selected = state.lateStartDefaultAction,
                        options = LateStartDefaultAction.entries,
                        optionLabel = ::lateStartActionPlainLabel,
                        onSelect = { chosen ->
                            if (chosen != null) onSelectLateStartDefaultAction(chosen)
                        },
                        fillWidth = true,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val breakIndex = DEFAULT_BREAK_STEPS.indexOf(state.defaultBreakMinutes)
                        .let { idx -> if (idx >= 0) idx else 1 }
                    val breakMinutes = DEFAULT_BREAK_STEPS[breakIndex]
                    TuduSlider(
                        value = breakIndex.toFloat(),
                        onValueChange = { next ->
                            val idx = next.roundToInt().coerceIn(0, DEFAULT_BREAK_STEPS.lastIndex)
                            onSelectDefaultBreak(DEFAULT_BREAK_STEPS[idx])
                        },
                        valueRange = 0f..2f,
                        steps = 1,
                        label = "Break length",
                        valueText = "${breakMinutes}m",
                    )
                }

                SettingsHairlineDivider()

                // 3. Spending & Auto-Log (collapsed by default)
                SettingsAccordionSection(
                    title = "Spending & Auto-Log",
                    helpTitle = "Spending & Auto-Log",
                    helpBody = "Set your default budget cycle, active spending days, large-purchase filter, ignored alert words, and linked payment cards.",
                    expanded = SettingsSection.SPENDING_AUTO_LOG in expandedSections,
                    onToggle = { toggleSection(SettingsSection.SPENDING_AUTO_LOG) },
                ) {
                    BasicText(
                        text = "Budget mode",
                        style = settingsRowLabelStyle(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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

                    Spacer(modifier = Modifier.height(16.dp))

                    // Active days (7 equal-width circular TuduPills that never overflow)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            BasicText(
                                text = "Active days",
                                style = settingsRowLabelStyle(),
                            )
                            BasicText(
                                text = "Default spending days for new months",
                                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicText(
                            text = formatActiveDaysSummary(state.defaultActiveDaysMask),
                            style = AppTheme.typography.labelMd.copy(color = colors.accentPrimary),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SETTINGS_DAY_PILL_LABELS.forEachIndexed { bitIndex, label ->
                            val bit = 1 shl bitIndex
                            val isActive = (state.defaultActiveDaysMask and bit) != 0
                            TuduPill(
                                onClick = { onToggleDefaultActiveDay(bit) },
                                size = TuduPillSize.SM,
                                variant = if (isActive) TuduPillVariant.PRIMARY else TuduPillVariant.TONAL,
                                label = label,
                                selected = isActive,
                                animationPreset = PillAnimationPreset.POP,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Large-purchase auto-exclude threshold
                    BasicText(
                        text = "Large-purchase auto-exclude",
                        style = settingsRowLabelStyle(),
                    )
                    BasicText(
                        text = "Charges above this amount (or 40% of your monthly cap) auto-flag for exclusion.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                            tabularNumerals = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            trailingContent = {
                                BasicText(
                                    text = "CAD",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TuduPill(
                            onClick = { onSaveLargePurchaseThreshold(state.largePurchaseThresholdInput) },
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            label = "Save",
                        )
                    }
                    state.largePurchaseThresholdStatus?.let { msg ->
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = msg,
                            style = AppTheme.typography.bodySm.tabular().copy(
                                color = if (msg.startsWith("Saved")) colors.financeSafe else colors.financeOver,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Ignore keywords
                    BasicText(
                        text = "Ignore keywords",
                        style = settingsRowLabelStyle(),
                    )
                    BasicText(
                        text = "Skip bank alerts containing these words before capture.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                        TuduPill(
                            onClick = {
                                onAddIgnoreKeyword(ignoreKeywordDraft)
                                ignoreKeywordDraft = ""
                            },
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            label = "Add",
                            enabled = ignoreKeywordDraft.trim().isNotEmpty(),
                        )
                    }
                    if (state.ignoreKeywords.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.ignoreKeywords.forEach { kw ->
                                TuduPill(
                                    onClick = { onRemoveIgnoreKeyword(kw) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    trailingGlyph = TuduIconGlyph.CLOSE,
                                    label = kw,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Payment instruments (flat rows separated by hairlines + TuduDropdown for kind)
                    BasicText(
                        text = "Payment instruments",
                        style = settingsRowLabelStyle(),
                    )
                    BasicText(
                        text = "Match CIBC Debit Interac, Visa Debit, and credit card last-4 digits.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                                instrumentLast4Draft = next.filter { it.isDigit() }.take(4)
                            },
                            placeholder = "Last 4",
                            singleLine = true,
                            tabularNumerals = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuduDropdown(
                            selected = instrumentKindDraft,
                            options = PaymentInstrumentConfig.VALID_KINDS,
                            optionLabel = ::paymentInstrumentKindLabel,
                            onSelect = { chosen ->
                                if (chosen != null) instrumentKindDraft = chosen
                            },
                            prefixLabel = "Type",
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                        )
                        TuduPill(
                            onClick = {
                                onAddPaymentInstrument(
                                    instrumentLabelDraft,
                                    instrumentLast4Draft,
                                    instrumentKindDraft,
                                )
                                instrumentLabelDraft = ""
                                instrumentLast4Draft = ""
                            },
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.BANK,
                            label = "Add",
                            enabled = instrumentLabelDraft.trim().isNotEmpty() && instrumentLast4Draft.length == 4,
                        )
                    }
                    if (state.paymentInstruments.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        state.paymentInstruments.forEachIndexed { idx, inst ->
                            if (idx > 0) SettingsHairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    BasicText(
                                        text = "${inst.label} · ••${inst.last4}",
                                        style = settingsRowLabelStyle().tabular(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    BasicText(
                                        text = inst.kindDisplayLabel,
                                        style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                TuduPill(
                                    onClick = { onRemovePaymentInstrument(inst.id) },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.OUTLINED,
                                    label = "Remove",
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    SettingsHairlineDivider()
                    Spacer(modifier = Modifier.height(14.dp))

                    // CIBC CSV import & Raw capture log
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TuduPill(
                            onClick = onImportCibcCsv,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.UPLOAD,
                            label = if (state.csvImportInProgress) "Importing..." else "Import CIBC CSV",
                            enabled = !state.csvImportInProgress,
                            modifier = Modifier.weight(1f),
                        )
                        TuduPill(
                            onClick = onOpenRawNotificationLog,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.RECEIPT,
                            label = "Raw Capture Log",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    state.csvImportStatus?.let { status ->
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = status,
                            style = AppTheme.typography.bodySm.tabular().copy(
                                color = if (status.startsWith("Imported:")) colors.financeSafe else colors.textSecondary,
                            ),
                        )
                    }
                }

                SettingsHairlineDivider()

                // 4. Server Sync (collapsed by default)
                SettingsAccordionSection(
                    title = "Server Sync",
                    helpTitle = "Server Sync",
                    helpBody = "Connect to your private Tudu server over Tailscale Funnel to back up and sync tasks, focus blocks, and spending.",
                    expanded = SettingsSection.SERVER_SYNC in expandedSections,
                    onToggle = { toggleSection(SettingsSection.SERVER_SYNC) },
                ) {
                    BasicText(
                        text = "Server URL",
                        style = settingsRowLabelStyle(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TuduTextField(
                        value = state.serverBaseUrl,
                        onValueChange = onServerUrlChange,
                        placeholder = "https://your-host.ts.net:10000",
                        singleLine = true,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(
                        text = "API token",
                        style = settingsRowLabelStyle(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TuduTextField(
                        value = state.apiTokenInput,
                        onValueChange = onApiTokenChange,
                        placeholder = if (state.hasStoredToken) "Token saved in Keystore (enter new to replace)" else "Bearer API token",
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TuduPill(
                            onClick = onSaveCredentials,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            label = "Save",
                            modifier = Modifier.weight(1f),
                        )
                        TuduPill(
                            onClick = onTestHealth,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            label = if (state.healthCheckInProgress) "Testing..." else "Test connection",
                            enabled = !state.healthCheckInProgress,
                            modifier = Modifier.weight(1.3f),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TuduPill(
                            onClick = onSyncNow,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.PRIMARY,
                            leadingGlyph = TuduIconGlyph.SYNC,
                            label = if (state.syncInProgress) "Syncing..." else "Sync now",
                            enabled = !state.syncInProgress,
                            animationPreset = PillAnimationPreset.POP,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.hasStoredToken) {
                            TuduPill(
                                onClick = onClearToken,
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.OUTLINED,
                                label = "Clear token",
                            )
                        }
                    }

                    state.healthStatusMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(10.dp))
                        BasicText(
                            text = msg,
                            style = AppTheme.typography.bodySm.tabular().copy(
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
                            style = AppTheme.typography.bodySm.tabular().copy(color = colors.textSecondary),
                        )
                    }
                }

                SettingsHairlineDivider()

                // 5. Android Permissions (collapsed by default)
                SettingsAccordionSection(
                    title = "Android Permissions",
                    helpTitle = "Android Permissions",
                    helpBody = "Grant system permissions so Tudu can read CIBC & Google Wallet alerts, ring exact focus alarms, and stay active in the background.",
                    expanded = SettingsSection.ANDROID_PERMISSIONS in expandedSections,
                    onToggle = { toggleSection(SettingsSection.ANDROID_PERMISSIONS) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TuduPill(
                            onClick = onRefreshPermissions,
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            leadingGlyph = TuduIconGlyph.SYNC,
                            label = "Refresh status",
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    // 1. App Info (Restricted Settings)
                    ChecklistActionRow(
                        label = "App info (Restricted settings)",
                        subtitle = "Android 15–17: tap ⋮ → Allow restricted settings if Notification Access is greyed out.",
                        actionText = "Open",
                        onClick = onOpenAppInfoSettings,
                    )
                    SettingsHairlineDivider()

                    // 2. Notification Access (CIBC & Wallet)
                    PermissionStatusRow(
                        label = "Notification access (CIBC & Wallet)",
                        subtitle = "Captures CIBC Mobile Banking & Google Wallet purchase alerts.",
                        granted = state.permissions.notificationListenerEnabled,
                        onConfigure = onOpenNotificationAccess,
                    )
                    SettingsHairlineDivider()

                    // 3. Exact Alarms (Task Reminders)
                    PermissionStatusRow(
                        label = "Exact alarms (Task reminders)",
                        subtitle = "Precise block-end chime and high-priority reminders.",
                        granted = state.permissions.exactAlarmsGranted,
                        onConfigure = onOpenExactAlarms,
                    )
                    SettingsHairlineDivider()

                    // 4. Notifications & Live Timer
                    PermissionStatusRow(
                        label = "Notifications & Live Timer",
                        subtitle = if (state.permissions.promotedLiveUpdatesAllowed) {
                            "Lock-screen Live Updates and task reminders are active."
                        } else {
                            "Notifications enabled; lock-screen Live Updates are restricted."
                        },
                        granted = state.permissions.notificationsGranted,
                        onConfigure = onRequestNotifications,
                    )
                    SettingsHairlineDivider()

                    // 5. Battery Optimization (Unrestricted)
                    PermissionStatusRow(
                        label = "Battery optimization (Unrestricted)",
                        subtitle = "Keeps the background Focus timer and alert capture reliable.",
                        granted = state.permissions.batteryOptimizationIgnored,
                        onConfigure = onOpenBatteryOptimization,
                    )

                    // Flat redacted-alerts warning row (zero nested card)
                    if (state.redactedNotificationCount > 0) {
                        SettingsHairlineDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    TuduIcon(
                                        glyph = TuduIconGlyph.WARNING,
                                        tint = colors.financeWarn,
                                        size = 16.dp,
                                    )
                                    BasicText(
                                        text = "${state.redactedNotificationCount} redacted alert${if (state.redactedNotificationCount == 1) "" else "s"} detected",
                                        style = settingsRowLabelStyle().tabular().copy(color = colors.financeWarn),
                                    )
                                }
                                TuduPill(
                                    onClick = onResetRedactedCount,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.OUTLINED,
                                    label = "Dismiss",
                                )
                            }
                            BasicText(
                                text = "Android masked sensitive CIBC alert text (OTP protection). Check CIBC alert display settings or Android lock-screen sensitive notification settings.",
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsAccordionSection(
    title: String,
    helpTitle: String,
    helpBody: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val chevronRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.resolve(motion.standardFast),
        label = "settingsAccordionChevron_$title",
    )

    val expandSpec: FiniteAnimationSpec<IntSize> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.spatialDefault.dampingRatio,
            stiffness = motion.spatialDefault.stiffness,
        )
    }
    val shrinkSpec: FiniteAnimationSpec<IntSize> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.standardDefault.dampingRatio,
            stiffness = motion.standardDefault.stiffness,
        )
    }
    val fadeEnterSpec: FiniteAnimationSpec<Float> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.effectsDefault.dampingRatio,
            stiffness = motion.effectsDefault.stiffness,
        )
    }
    val fadeExitSpec: FiniteAnimationSpec<Float> = if (motion.reducedMotion) {
        snap()
    } else {
        spring(
            dampingRatio = motion.effectsFast.dampingRatio,
            stiffness = motion.effectsFast.stiffness,
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .clickable(
                    interactionSource = remember(title) { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onToggle,
                )
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                BasicText(
                    text = title,
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                )
                TuduHelpPopover(
                    title = helpTitle,
                    body = helpBody,
                )
            }
            TuduIcon(
                glyph = TuduIconGlyph.CHEVRON_DOWN,
                tint = colors.textSecondary,
                size = 18.dp,
                modifier = Modifier.graphicsLayer {
                    rotationZ = chevronRotationState.value
                },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = expandSpec) + fadeIn(animationSpec = fadeEnterSpec),
            exit = shrinkVertically(animationSpec = shrinkSpec) + fadeOut(animationSpec = fadeExitSpec),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 16.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsHairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AppTheme.colors.borderHairline),
    )
}

@Composable
private fun SettingsToggleRow(
    label: String,
    helper: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = label,
                style = settingsRowLabelStyle(),
            )
            BasicText(
                text = helper,
                style = AppTheme.typography.bodySm.copy(color = AppTheme.colors.textMuted),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        TuduSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = label,
                style = settingsRowLabelStyle(),
            )
            BasicText(
                text = subtitle,
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        TuduPill(
            onClick = onClick,
            size = TuduPillSize.SM,
            variant = TuduPillVariant.GLASS,
            label = actionText,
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = label,
                style = settingsRowLabelStyle(),
            )
            BasicText(
                text = subtitle,
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        TuduPill(
            onClick = onConfigure,
            size = TuduPillSize.SM,
            variant = if (granted) TuduPillVariant.TONAL else TuduPillVariant.GLASS,
            label = if (granted) "Granted" else "Needs action",
            contentColor = if (granted) colors.financeSafe else colors.financeWarn,
            badgeDot = !granted,
            badgeColor = colors.financeWarn,
        )
    }
}
