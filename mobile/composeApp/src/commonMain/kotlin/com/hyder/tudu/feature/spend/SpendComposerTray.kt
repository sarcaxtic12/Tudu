package com.hyder.tudu.feature.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduDoublePillDropdown
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.feature.menu.PaymentInstrumentConfig
import com.hyder.tudu.shared.CurrencyCode

private val DEFAULT_SPEND_ACCOUNTS: List<String> = listOf("CIBC", "Google Wallet", "Cash")

@Immutable
data class SpendComposerDraft(
    val merchantInput: String = "",
    val amountInput: String = "",
    val currencyCode: String = "CAD",
    val accountLabel: String = "CIBC",
    val paymentInstrumentId: String? = null,
    val notesInput: String = "",
    val excludeFromBudget: Boolean = false,
) {
    val parsedMinor: Long?
        get() = parseCadToMinor(amountInput)

    /** Matches header `Add` CTA & TuduApp submit (blank merchant falls back to selected category). */
    val canSubmit: Boolean
        get() = (parsedMinor ?: 0L) > 0L
}

/**
 * Footer toggle pill rendered inside [FloatingBottomNavBar]'s `composerFooterAction` slot
 * for the Spend D1 Log Expense sheet (`09_spend_log_expense`).
 */
@Composable
fun SpendComposerExcludeFooterButton(
    excluded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val bg = if (excluded) colors.priorityContainer else colors.bgSurface1
    val fg = if (excluded) colors.priorityAccent else colors.textMuted
    val border = if (excluded) colors.borderOutline else colors.borderHairline

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = AppTheme.spacing.minTouchTarget)
            .semantics {
                contentDescription = if (excluded) {
                    "Excluded from daily budget"
                } else {
                    "Exclude from daily budget"
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 36.dp)
                .pillMotionFeedback(
                    interactionSource = interactionSource,
                    preset = PillAnimationPreset.POP,
                    shape = CircleShape,
                )
                .clip(CircleShape)
                .background(bg, CircleShape)
                .border(1.dp, border, CircleShape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "Exclude",
                style = AppTheme.typography.labelSm.copy(color = fg),
                maxLines = 1,
            )
        }
    }
}

/**
 * Bottom-anchored D1 Spend Log Expense Sheet (`09_spend_log_expense`) rendered inside
 * the `36.dp` concentric frosted dock housing using universal [TuduDoublePillDropdown].
 */
@Composable
fun SpendComposerCard(
    draft: SpendComposerDraft,
    selectedCategory: String?,
    paymentInstruments: List<PaymentInstrumentConfig>,
    onSelectCategory: (String?) -> Unit,
    onDraftChange: ((SpendComposerDraft) -> SpendComposerDraft) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val parsedMinor = draft.parsedMinor
    val currency = CurrencyCode.fromWire(draft.currencyCode)
    val activeCategoryLabel = selectedCategory?.takeIf { it.isNotBlank() } ?: CORE_SPEND_CATEGORIES.first()

    val accountOptions = remember(paymentInstruments) {
        buildList {
            addAll(DEFAULT_SPEND_ACCOUNTS)
            paymentInstruments.forEach { inst ->
                val label = "${inst.label} ••${inst.last4}"
                if (label !in this) add(label)
            }
        }
    }
    val activeAccountLabel = draft.accountLabel.ifBlank { accountOptions.first() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header: "Log expense" + top-right "Add" primary pill (visible when amount > 0)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "Log expense",
                style = AppTheme.typography.headlineMd.copy(color = colors.textPrimary),
            )
            if (draft.canSubmit) {
                TuduPill(
                    onClick = onSubmit,
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Add",
                    animationPreset = PillAnimationPreset.POP,
                    contentDescription = "Add expense",
                )
            }
        }

        // 2-col zero-recomposition TuduDoublePillDropdown: Category & Account
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduDoublePillDropdown(
                label = "Category",
                selected = activeCategoryLabel,
                options = CORE_SPEND_CATEGORIES,
                valueLabel = { shortCategoryDisplay(it) },
                optionLabel = { it },
                onSelect = { onSelectCategory(it) },
                checkTint = colors.sagePositive,
                popoverWidth = 220.dp,
                maxMenuHeight = 228.dp,
                modifier = Modifier.weight(1.25f),
            )

            TuduDoublePillDropdown(
                label = "Account",
                selected = activeAccountLabel,
                options = accountOptions,
                valueLabel = { it },
                onSelect = { option ->
                    val matchedInstrument = paymentInstruments.firstOrNull {
                        "${it.label} ••${it.last4}" == option
                    }
                    onDraftChange {
                        it.copy(
                            accountLabel = option,
                            paymentInstrumentId = matchedInstrument?.id,
                        )
                    }
                },
                checkTint = colors.sagePositive,
                popoverWidth = 210.dp,
                maxMenuHeight = 228.dp,
                modifier = Modifier.weight(1f),
            )
        }

        // 3-col input row: Amount (1fr, decimal numeric, tnum) + Merchant or note (2fr)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduTextField(
                value = draft.amountInput,
                onValueChange = { next ->
                    if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' || it == '$' || it == '€' || it == '£' }) {
                        onDraftChange { it.copy(amountInput = next) }
                    }
                },
                placeholder = "${currency.symbol}0.00",
                singleLine = true,
                tabularNumerals = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.weight(1f),
            )

            TuduTextField(
                value = draft.merchantInput,
                onValueChange = { text -> onDraftChange { it.copy(merchantInput = text) } },
                placeholder = "Merchant or note...",
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (draft.canSubmit) onSubmit()
                    },
                ),
                modifier = Modifier.weight(2f),
            )
        }

        if (draft.amountInput.isNotBlank() && parsedMinor == null) {
            BasicText(
                text = "Enter a valid positive amount (up to 2 decimals)",
                style = AppTheme.typography.labelSm.copy(color = colors.alertAccent),
            )
        }
    }
}

private fun shortCategoryDisplay(category: String): String = when (category) {
    "Dining & Coffee" -> "Dining"
    "Transit & Auto" -> "Transit"
    "Utilities & Bills" -> "Utilities"
    "Health & Pharmacy" -> "Health"
    "Personal Care" -> "Personal"
    else -> category
}
