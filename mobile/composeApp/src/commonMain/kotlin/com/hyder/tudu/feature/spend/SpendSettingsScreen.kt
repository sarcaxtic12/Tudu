package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduDestructivePill
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.data.local.UserMerchantRuleEntity
import com.hyder.tudu.feature.settings.PaymentInstrumentConfig
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.OverspendHandling
import com.hyder.tudu.shared.SpendSettingsConfig
import com.hyder.tudu.shared.Temporal

private val DAILY_ALLOWANCE_PRESETS: List<Long?> = listOf(2_000L, 2_500L, 3_000L, 4_000L, 5_000L, null)
private val MONTHLY_CAP_PRESETS: List<Long?> = listOf(45_000L, 55_000L, 65_000L, 80_000L, 100_000L, null)
private val ROLLOVER_CEILING_PRESETS: List<Long?> = listOf(5_000L, 10_000L, null)
private val HOLD_RELEASE_HOURS_PRESETS: List<Int> = listOf(48, 72, 168)
private val ALLOWANCE_THRESHOLD_PRESETS: List<Int> = listOf(80, 90, 0)
private const val ACTIVE_DAYS_WEEKENDS = 0b1000001

/**
 * Dedicated full-screen Spend Settings route (`14_spend_settings`) with sticky header,
 * Predictive Back support, 5 grouped Obsidian sections, and an isolated destructive reset zone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpendSettingsScreen(
    config: SpendSettingsConfig,
    currentMonthlyBudgetMinor: Long,
    merchantRules: List<UserMerchantRuleEntity>,
    paymentInstruments: List<PaymentInstrumentConfig>,
    ignoreKeywords: List<String>,
    csvImportInProgress: Boolean,
    csvImportStatus: String?,
    onSave: (SpendSettingsConfig) -> Unit,
    onOpenBudgetCustomization: () -> Unit,
    onImportCibcCsv: () -> Unit,
    onOpenRawNotificationLog: () -> Unit,
    onAddMerchantRule: (merchantName: String, category: String) -> Unit,
    onDeleteMerchantRule: (ByteArray) -> Unit,
    onAddPaymentInstrument: (label: String, last4: String, kind: String) -> Unit,
    onRemovePaymentInstrument: (String) -> Unit,
    onAddIgnoreKeyword: (String) -> Unit,
    onRemoveIgnoreKeyword: (String) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onResetLedger: (syncToServer: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    var showResetConfirm by remember { mutableStateOf(false) }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = {
            if (showResetConfirm) {
                showResetConfirm = false
            } else {
                onBack()
            }
        },
    )

    var draft by remember(config) { mutableStateOf(config) }
    var showCategoriesPreview by remember { mutableStateOf(false) }
    var showMerchantRulesEditor by remember { mutableStateOf(false) }
    var showInstrumentsAndKeywordsEditor by remember { mutableStateOf(false) }

    var newRuleMerchant by remember { mutableStateOf("") }
    var newRuleCategory by remember { mutableStateOf(CORE_SPEND_CATEGORIES.first()) }
    var newInstrumentLabel by remember { mutableStateOf("") }
    var newInstrumentLast4 by remember { mutableStateOf("") }
    var newInstrumentKind by remember { mutableStateOf(PaymentInstrumentConfig.KIND_CREDIT_CARD) }
    var newIgnoreKeyword by remember { mutableStateOf("") }

    val currency = draft.currencyCode

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Header: Back Arrow + "Spend Settings" + "Save" Primary Pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgCanvas)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        TuduPill(
                            onClick = onBack,
                            size = TuduPillSize.MD,
                            variant = TuduPillVariant.GLASS,
                            leadingGlyph = TuduIconGlyph.ARROW_LEFT,
                            contentDescription = "Back to Spend",
                        )
                        BasicText(
                            text = "Spend Settings",
                            style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TuduPill(
                        onClick = { onSave(draft) },
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.PRIMARY,
                        label = "Save",
                        animationPreset = PillAnimationPreset.POP,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.borderHairline),
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = AppTheme.spacing.pageHorizontal,
                    end = AppTheme.spacing.pageHorizontal,
                    top = 16.dp,
                    bottom = 120.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // 1. Budget & Allowance
                item(key = "section_budget_allowance") {
                    TuduGroupedCard(sectionTitle = "Budget & Allowance") {
                        TuduSettingsRow(
                            title = "Primary currency",
                            subtitle = "Used across ledger and stats",
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val entries = CurrencyCode.entries
                                        val next = entries[(entries.indexOf(currency) + 1) % entries.size]
                                        draft = draft.copy(primaryCurrency = next.code)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = currency.label,
                                )
                            },
                        )

                        val dailyLabel = draft.dailyAllowanceMinor?.let {
                            MoneyFormatter.format(it, currency)
                        } ?: "Auto"
                        TuduSettingsRow(
                            title = "Daily allowance",
                            subtitle = "Base safe-to-spend target",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val idx = DAILY_ALLOWANCE_PRESETS.indexOf(draft.dailyAllowanceMinor)
                                        val next = DAILY_ALLOWANCE_PRESETS[(idx + 1) % DAILY_ALLOWANCE_PRESETS.size]
                                        draft = draft.copy(dailyAllowanceMinor = next)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = dailyLabel,
                                )
                            },
                        )

                        val effectiveMonthlyMinor = draft.monthlyCapMinor ?: currentMonthlyBudgetMinor.takeIf { it > 0L }
                        val monthlyLabel = effectiveMonthlyMinor?.let {
                            MoneyFormatter.format(it, currency)
                        } ?: "Unset"
                        TuduSettingsRow(
                            title = "Monthly cap",
                            subtitle = "Hard monthly spending ceiling",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val idx = MONTHLY_CAP_PRESETS.indexOf(draft.monthlyCapMinor)
                                        val next = MONTHLY_CAP_PRESETS[(idx + 1) % MONTHLY_CAP_PRESETS.size]
                                        draft = draft.copy(monthlyCapMinor = next)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = monthlyLabel,
                                )
                            },
                        )

                        val activeDaysPresetLabel = when (draft.activeDaysMask) {
                            Temporal.ACTIVE_DAYS_MON_FRI -> "Mon–Fri"
                            Temporal.ACTIVE_DAYS_ALL -> "Every day"
                            ACTIVE_DAYS_WEEKENDS -> "Weekends"
                            else -> "Custom"
                        }
                        TuduSettingsRow(
                            title = "Active budget days",
                            subtitle = "Days that accrue daily allowance (${formatActiveDaysSummary(draft.activeDaysMask)})",
                            showTopDivider = true,
                            onClick = onOpenBudgetCustomization,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val nextMask = when (draft.activeDaysMask) {
                                            Temporal.ACTIVE_DAYS_MON_FRI -> Temporal.ACTIVE_DAYS_ALL
                                            Temporal.ACTIVE_DAYS_ALL -> ACTIVE_DAYS_WEEKENDS
                                            ACTIVE_DAYS_WEEKENDS -> {
                                                onOpenBudgetCustomization()
                                                draft.activeDaysMask
                                            }
                                            else -> Temporal.ACTIVE_DAYS_MON_FRI
                                        }
                                        draft = draft.copy(activeDaysMask = nextMask)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = activeDaysPresetLabel,
                                )
                            },
                        )
                    }
                }

                // 2. Rollover Rules
                item(key = "section_rollover_rules") {
                    TuduGroupedCard(sectionTitle = "Rollover Rules") {
                        TuduSettingsRow(
                            title = "Carry unused ${currency.code} forward",
                            subtitle = "Add unspent balance to next day",
                            trailing = {
                                TuduSwitch(
                                    checked = draft.rolloverEnabled,
                                    onCheckedChange = { draft = draft.copy(rolloverEnabled = it) },
                                )
                            },
                        )

                        val ceilingLabel = draft.rolloverCeilingMinor?.let {
                            MoneyFormatter.format(it, currency)
                        } ?: "Unlimited"
                        TuduSettingsRow(
                            title = "Rollover ceiling",
                            subtitle = "Max carried balance per cycle",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val idx = ROLLOVER_CEILING_PRESETS.indexOf(draft.rolloverCeilingMinor)
                                        val next = ROLLOVER_CEILING_PRESETS[(idx + 1) % ROLLOVER_CEILING_PRESETS.size]
                                        draft = draft.copy(rolloverCeilingMinor = next)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = ceilingLabel,
                                )
                            },
                        )

                        val overspendPolicy = draft.overspendPolicy
                        TuduSettingsRow(
                            title = "Overspend handling",
                            subtitle = "When daily spend exceeds limit",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val next = if (overspendPolicy == OverspendHandling.DEDUCT_NEXT_DAY) {
                                            OverspendHandling.RESET_AT_CUTOFF
                                        } else {
                                            OverspendHandling.DEDUCT_NEXT_DAY
                                        }
                                        draft = draft.copy(overspendHandling = next.wireValue)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = overspendPolicy.label,
                                )
                            },
                        )
                    }
                }

                // 3. Pending Holds & Settlement
                item(key = "section_pending_holds") {
                    TuduGroupedCard(sectionTitle = "Pending Holds & Settlement") {
                        TuduSettingsRow(
                            title = "Auto-detect card holds",
                            subtitle = "Separate pre-auths like fuel pumps",
                            trailing = {
                                TuduSwitch(
                                    checked = draft.autoDetectCardHolds,
                                    onCheckedChange = { draft = draft.copy(autoDetectCardHolds = it) },
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "Require pending approval",
                            subtitle = "Hold in Pending tab until settled",
                            showTopDivider = true,
                            trailing = {
                                TuduSwitch(
                                    checked = draft.requirePendingApproval,
                                    onCheckedChange = { draft = draft.copy(requirePendingApproval = it) },
                                )
                            },
                        )

                        val holdWindowLabel = when (draft.holdAutoReleaseHours) {
                            48 -> "48h"
                            72 -> "72h"
                            168 -> "7 days"
                            else -> "${draft.holdAutoReleaseHours}h"
                        }
                        TuduSettingsRow(
                            title = "Hold auto-release window",
                            subtitle = "Clear stale holds automatically",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val idx = HOLD_RELEASE_HOURS_PRESETS.indexOf(draft.holdAutoReleaseHours)
                                        val next = HOLD_RELEASE_HOURS_PRESETS[(idx + 1) % HOLD_RELEASE_HOURS_PRESETS.size]
                                        draft = draft.copy(holdAutoReleaseHours = next)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = holdWindowLabel,
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "CIBC CSV Import",
                            subtitle = csvImportStatus ?: "Import CIBC statement rows into Pending",
                            leadingGlyph = TuduIconGlyph.UPLOAD,
                            showTopDivider = true,
                            onClick = if (csvImportInProgress) null else onImportCibcCsv,
                            trailing = {
                                TuduPill(
                                    onClick = onImportCibcCsv,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.GLASS,
                                    label = if (csvImportInProgress) "Importing..." else "Import",
                                    enabled = !csvImportInProgress,
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "Raw Notification Log",
                            subtitle = "Inspect captured CIBC & Wallet notifications",
                            leadingGlyph = TuduIconGlyph.INBOX,
                            showTopDivider = true,
                            onClick = onOpenRawNotificationLog,
                            trailing = {
                                TuduIcon(
                                    glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                    tint = colors.textMuted,
                                    size = 18.dp,
                                )
                            },
                        )
                    }
                }

                // 4. Categories & Rules
                item(key = "section_categories_rules") {
                    TuduGroupedCard(sectionTitle = "Categories & Rules") {
                        TuduSettingsRow(
                            title = "Expense categories",
                            subtitle = CORE_SPEND_CATEGORIES.take(5).joinToString(", "),
                            onClick = { showCategoriesPreview = !showCategoriesPreview },
                            trailing = {
                                BasicText(
                                    text = "${CORE_SPEND_CATEGORIES.size} active",
                                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                                )
                            },
                        )
                        if (showCategoriesPreview) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CORE_SPEND_CATEGORIES.forEach { cat ->
                                    TuduChip(text = cat, style = TuduChipStyle.NEUTRAL)
                                }
                            }
                        }

                        TuduSettingsRow(
                            title = "Merchant category rules",
                            subtitle = if (merchantRules.isEmpty()) {
                                "No custom merchant rules saved yet"
                            } else {
                                "${merchantRules.size} saved merchant rules"
                            },
                            showTopDivider = true,
                            onClick = { showMerchantRulesEditor = !showMerchantRulesEditor },
                            trailing = {
                                TuduIcon(
                                    glyph = if (showMerchantRulesEditor) TuduIconGlyph.CHEVRON_UP else TuduIconGlyph.CHEVRON_DOWN,
                                    tint = colors.textMuted,
                                    size = 16.dp,
                                )
                            },
                        )
                        if (showMerchantRulesEditor) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TuduTextField(
                                        value = newRuleMerchant,
                                        onValueChange = { newRuleMerchant = it },
                                        placeholder = "Merchant (e.g. Costco)",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TuduDropdown(
                                        selected = newRuleCategory,
                                        options = CORE_SPEND_CATEGORIES,
                                        optionLabel = { it },
                                        onSelect = { if (it != null) newRuleCategory = it },
                                        size = TuduPillSize.SM,
                                    )
                                }
                                TuduButton(
                                    text = "Add Rule",
                                    style = TuduButtonStyle.SECONDARY_GLASS,
                                    enabled = newRuleMerchant.trim().isNotEmpty(),
                                    onClick = {
                                        onAddMerchantRule(newRuleMerchant.trim(), newRuleCategory)
                                        newRuleMerchant = ""
                                    },
                                )
                                merchantRules.forEach { rule ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppTheme.shapes.subCard)
                                            .background(colors.bgSurface2, AppTheme.shapes.subCard)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            BasicText(
                                                text = rule.normalizedMerchant,
                                                style = AppTheme.typography.labelMd.copy(color = colors.textPrimary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            BasicText(
                                                text = rule.coreCategory,
                                                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                            )
                                        }
                                        TuduPill(
                                            onClick = { onDeleteMerchantRule(rule.id) },
                                            size = TuduPillSize.SM,
                                            variant = TuduPillVariant.GHOST,
                                            leadingGlyph = TuduIconGlyph.CLOSE,
                                            contentDescription = "Delete rule",
                                        )
                                    }
                                }
                            }
                        }

                        TuduSettingsRow(
                            title = "Payment instruments & ignore keywords",
                            subtitle = "${paymentInstruments.size} cards · ${ignoreKeywords.size} ignore keywords",
                            showTopDivider = true,
                            onClick = { showInstrumentsAndKeywordsEditor = !showInstrumentsAndKeywordsEditor },
                            trailing = {
                                TuduIcon(
                                    glyph = if (showInstrumentsAndKeywordsEditor) TuduIconGlyph.CHEVRON_UP else TuduIconGlyph.CHEVRON_DOWN,
                                    tint = colors.textMuted,
                                    size = 16.dp,
                                )
                            },
                        )
                        if (showInstrumentsAndKeywordsEditor) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                BasicText(
                                    text = "PAYMENT INSTRUMENTS",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TuduTextField(
                                        value = newInstrumentLabel,
                                        onValueChange = { newInstrumentLabel = it },
                                        placeholder = "Card label",
                                        singleLine = true,
                                        modifier = Modifier.weight(1.4f),
                                    )
                                    TuduTextField(
                                        value = newInstrumentLast4,
                                        onValueChange = { next ->
                                            if (next.length <= 4 && next.all { it.isDigit() }) {
                                                newInstrumentLast4 = next
                                            }
                                        },
                                        placeholder = "Last 4",
                                        singleLine = true,
                                        tabularNumerals = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(0.8f),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TuduPill(
                                        onClick = {
                                            val kinds = PaymentInstrumentConfig.VALID_KINDS
                                            val idx = kinds.indexOf(newInstrumentKind).coerceAtLeast(0)
                                            newInstrumentKind = kinds[(idx + 1) % kinds.size]
                                        },
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.TONAL,
                                        label = when (newInstrumentKind) {
                                            PaymentInstrumentConfig.KIND_DEBIT_INTERAC -> "Debit Interac"
                                            PaymentInstrumentConfig.KIND_VISA_DEBIT -> "Visa Debit"
                                            else -> "Credit Card"
                                        },
                                    )
                                    TuduPill(
                                        onClick = {
                                            if (newInstrumentLabel.trim().isNotEmpty() && newInstrumentLast4.length == 4) {
                                                onAddPaymentInstrument(
                                                    newInstrumentLabel.trim(),
                                                    newInstrumentLast4,
                                                    newInstrumentKind,
                                                )
                                                newInstrumentLabel = ""
                                                newInstrumentLast4 = ""
                                            }
                                        },
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.GLASS,
                                        leadingGlyph = TuduIconGlyph.PLUS,
                                        label = "Add Card",
                                        enabled = newInstrumentLabel.trim().isNotEmpty() && newInstrumentLast4.length == 4,
                                    )
                                }
                                paymentInstruments.forEach { inst ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppTheme.shapes.subCard)
                                            .background(colors.bgSurface2, AppTheme.shapes.subCard)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(
                                            text = "${inst.label} · ••${inst.last4} (${inst.kindDisplayLabel})",
                                            style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                                            modifier = Modifier.weight(1f),
                                        )
                                        TuduPill(
                                            onClick = { onRemovePaymentInstrument(inst.id) },
                                            size = TuduPillSize.SM,
                                            variant = TuduPillVariant.GHOST,
                                            leadingGlyph = TuduIconGlyph.CLOSE,
                                            contentDescription = "Remove card",
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                BasicText(
                                    text = "IGNORE KEYWORDS",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TuduTextField(
                                        value = newIgnoreKeyword,
                                        onValueChange = { newIgnoreKeyword = it },
                                        placeholder = "Keyword (e.g. e-Transfer)",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TuduPill(
                                        onClick = {
                                            if (newIgnoreKeyword.trim().isNotEmpty()) {
                                                onAddIgnoreKeyword(newIgnoreKeyword.trim())
                                                newIgnoreKeyword = ""
                                            }
                                        },
                                        size = TuduPillSize.SM,
                                        variant = TuduPillVariant.GLASS,
                                        label = "Add",
                                        enabled = newIgnoreKeyword.trim().isNotEmpty(),
                                    )
                                }
                                if (ignoreKeywords.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        ignoreKeywords.forEach { kw ->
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
                            }
                        }

                        TuduSettingsRow(
                            title = "Auto-tag by merchant",
                            subtitle = "Remember category per store",
                            showTopDivider = true,
                            trailing = {
                                TuduSwitch(
                                    checked = draft.autoTagByMerchant,
                                    onCheckedChange = { draft = draft.copy(autoTagByMerchant = it) },
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "Round-up spare change",
                            subtitle = "Track virtual savings in Stats",
                            showTopDivider = true,
                            trailing = {
                                TuduSwitch(
                                    checked = draft.roundUpSpareChange,
                                    onCheckedChange = { draft = draft.copy(roundUpSpareChange = it) },
                                )
                            },
                        )
                    }
                }

                // 5. Alerts & Export
                item(key = "section_alerts_export") {
                    TuduGroupedCard(sectionTitle = "Alerts & Export") {
                        val thresholdLabel = when (draft.allowanceThresholdPct) {
                            80 -> "At 80%"
                            90 -> "At 90%"
                            else -> "Off"
                        }
                        TuduSettingsRow(
                            title = "Allowance threshold alert",
                            subtitle = "Notify before daily cap hits",
                            trailing = {
                                TuduPill(
                                    onClick = {
                                        val idx = ALLOWANCE_THRESHOLD_PRESETS.indexOf(draft.allowanceThresholdPct)
                                        val next = ALLOWANCE_THRESHOLD_PRESETS[(idx + 1) % ALLOWANCE_THRESHOLD_PRESETS.size]
                                        draft = draft.copy(allowanceThresholdPct = next)
                                    },
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = thresholdLabel,
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "Weekly spend digest",
                            subtitle = "Sunday 8:00 PM summary",
                            showTopDivider = true,
                            trailing = {
                                TuduSwitch(
                                    checked = draft.weeklySpendDigest,
                                    onCheckedChange = { draft = draft.copy(weeklySpendDigest = it) },
                                )
                            },
                        )

                        TuduSettingsRow(
                            title = "Export ${currency.code} ledger",
                            subtitle = "Download settled & pending log",
                            showTopDivider = true,
                            trailing = {
                                TuduPill(
                                    onClick = onExportCsv,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = "CSV",
                                )
                                TuduPill(
                                    onClick = onExportJson,
                                    size = TuduPillSize.SM,
                                    variant = TuduPillVariant.TONAL,
                                    outlineColor = colors.borderOutline,
                                    label = "JSON",
                                )
                            },
                        )
                    }
                }

                // 6. Isolated Destructive Zone
                item(key = "section_destructive_reset") {
                    TuduDestructivePill(
                        label = "Reset Rollover & Spend Ledger",
                        onClick = { showResetConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Explicit Reset Confirmation Dialog Overlay
        if (showResetConfirm) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgOuter.copy(alpha = 0.76f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showResetConfirm = false },
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            shape = AppTheme.shapes.card,
                            baseColor = colors.bgSurface1.copy(alpha = 0.98f),
                            rimColor = colors.alertAccent.copy(alpha = 0.45f),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .navigationBarsPadding()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TuduIcon(glyph = TuduIconGlyph.WARNING, tint = colors.alertAccent, size = 20.dp)
                        BasicText(
                            text = "Reset Spend Ledger?",
                            style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
                        )
                    }
                    BasicText(
                        text = "Choose whether to clear spend transactions and rollover checkpoints on this device only, or also wipe Spend history on labserver.",
                        style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TuduButton(
                        text = "Local only (keep labserver)",
                        style = TuduButtonStyle.SECONDARY_GLASS,
                        onClick = {
                            showResetConfirm = false
                            onResetLedger(false)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TuduDestructivePill(
                        label = "Local + labserver",
                        onClick = {
                            showResetConfirm = false
                            onResetLedger(true)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TuduButton(
                        text = "Cancel",
                        style = TuduButtonStyle.GHOST,
                        onClick = { showResetConfirm = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
