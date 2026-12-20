package com.hyder.tudu.feature.spend

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hyder.tudu.app.ComposerMode
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.TuduDropdown
import com.hyder.tudu.core.designsystem.TuduModeTogglePill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.feature.settings.PaymentInstrumentConfig

private val SPEND_CURRENCIES: List<String> = listOf("CAD", "USD", "EUR", "GBP")

@Immutable
data class SpendComposerDraft(
    val merchantInput: String = "",
    val amountInput: String = "",
    val currencyCode: String = "CAD",
    val paymentInstrumentId: String? = null,
    val notesInput: String = "",
    val excludeFromBudget: Boolean = false,
) {
    val parsedMinor: Long?
        get() = parseCadToMinor(amountInput)

    val canSubmit: Boolean
        get() = merchantInput.trim().isNotEmpty() && (parsedMinor ?: 0L) > 0L
}

/**
 * Bottom-anchored Spend Composer Card with Basic & Advanced modes.
 * - Header: "Log expense".
 * - Control row: `Category` [TuduDropdown] (bound to SharedDropdownState) + `Options` [TuduModeTogglePill].
 * - Basic mode: Merchant input + CAD Amount input (tabular numerals).
 * - Advanced mode: Smoothly expands Currency/FX [TuduDropdown], Payment Card [TuduDropdown],
 *   Notes field, and `Exclude from budget` [TuduSwitch].
 * - Submission & dismissal are handled by the bottom floating row's `Add` and `X` pills.
 */
@Composable
fun SpendComposerCard(
    draft: SpendComposerDraft,
    composerMode: ComposerMode,
    selectedCategory: String?,
    paymentInstruments: List<PaymentInstrumentConfig>,
    onSelectCategory: (String?) -> Unit,
    onToggleComposerMode: () -> Unit,
    onDraftChange: ((SpendComposerDraft) -> SpendComposerDraft) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val parsedMinor = draft.parsedMinor
    val selectedInstrument = paymentInstruments.firstOrNull { it.id == draft.paymentInstrumentId }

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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        BasicText(
            text = "Log expense",
            style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
        )

        // Control Row: Category Dropdown + Options Basic/Advanced Direct Mode Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduDropdown(
                selected = selectedCategory,
                options = CORE_SPEND_CATEGORIES,
                optionLabel = { it },
                onSelect = onSelectCategory,
                prefixLabel = "Category",
                noneLabel = "None",
                allowNone = true,
                openUpward = true,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
            )

            TuduModeTogglePill(
                prefixLabel = "Options",
                valueLabel = if (composerMode == ComposerMode.BASIC) "Basic" else "Advanced",
                onToggle = onToggleComposerMode,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
                selected = composerMode == ComposerMode.ADVANCED,
                contentDescription = if (composerMode == ComposerMode.BASIC) {
                    "Switch to Advanced options"
                } else {
                    "Switch to Basic options"
                },
            )
        }

        // Basic Mode Inputs: Merchant + Tabular CAD Amount
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduTextField(
                value = draft.merchantInput,
                onValueChange = { text -> onDraftChange { it.copy(merchantInput = text) } },
                placeholder = "Merchant (e.g. Farm Boy)",
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.weight(1.4f),
            )
            TuduTextField(
                value = draft.amountInput,
                onValueChange = { next ->
                    if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' || it == '$' }) {
                        onDraftChange { it.copy(amountInput = next) }
                    }
                },
                placeholder = "$ 0.00",
                singleLine = true,
                tabularNumerals = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (draft.canSubmit) onSubmit()
                    },
                ),
                trailingContent = {
                    BasicText(
                        text = draft.currencyCode,
                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }

        if (draft.amountInput.isNotBlank() && parsedMinor == null) {
            BasicText(
                text = "Enter a valid positive amount (up to 2 decimals)",
                style = AppTheme.typography.labelSm.copy(color = colors.financeOver),
            )
        }

        // Advanced Mode Expansion
        AnimatedVisibility(
            visible = composerMode == ComposerMode.ADVANCED,
            enter = expandVertically(animationSpec = expandSpec) + fadeIn(animationSpec = fadeEnterSpec),
            exit = shrinkVertically(animationSpec = shrinkSpec) + fadeOut(animationSpec = fadeExitSpec),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuduDropdown(
                        selected = draft.currencyCode,
                        options = SPEND_CURRENCIES,
                        optionLabel = { it },
                        onSelect = { code ->
                            if (code != null) {
                                onDraftChange { it.copy(currencyCode = code) }
                            }
                        },
                        prefixLabel = "Currency",
                        allowNone = false,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                    )

                    TuduDropdown(
                        selected = selectedInstrument,
                        options = paymentInstruments,
                        optionLabel = { "${it.label} · ••${it.last4}" },
                        onSelect = { instrument ->
                            onDraftChange { it.copy(paymentInstrumentId = instrument?.id) }
                        },
                        prefixLabel = "Card",
                        noneLabel = "None",
                        allowNone = true,
                        openUpward = true,
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GLASS,
                        footerContent = if (paymentInstruments.isEmpty()) {
                            {
                                BasicText(
                                    text = "Add payment cards in Settings",
                                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }

                TuduTextField(
                    value = draft.notesInput,
                    onValueChange = { notes -> onDraftChange { it.copy(notesInput = notes) } },
                    placeholder = "Notes (optional)...",
                    singleLine = false,
                    maxLines = 3,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = "Exclude from budget",
                            style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                        )
                        BasicText(
                            text = "Keep one-off large purchases out of daily pace",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TuduSwitch(
                        checked = draft.excludeFromBudget,
                        onCheckedChange = { checked ->
                            onDraftChange { it.copy(excludeFromBudget = checked) }
                        },
                    )
                }
            }
        }
    }
}
