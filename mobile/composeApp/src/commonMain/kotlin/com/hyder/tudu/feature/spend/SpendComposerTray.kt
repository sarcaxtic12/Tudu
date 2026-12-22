package com.hyder.tudu.feature.spend

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduDoublePillSelector
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.feature.settings.PaymentInstrumentConfig
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.tactile.compose.glass.curvedScrollEdgeFade
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.overlay.TuduAnchoredDropdownOverlay
import com.hyder.tudu.tactile.compose.shape.ProvideConcentricContainerRadius
import com.hyder.tudu.tactile.tokens.TactileTokens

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

    val canSubmit: Boolean
        get() = merchantInput.trim().isNotEmpty() && (parsedMinor ?: 0L) > 0L
}

/**
 * Footer toggle pill rendered inside [FloatingBottomNavBar]'s `composerFooterAction` slot
 * for the Spend D1 Log Expense sheet (`09_spend_log_expense`).
 * Highlights in `priorityContainer` / `priorityAccent` when pressed (`excluded == true`).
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
 * Phase 1's `36.dp` concentric frosted dock housing:
 * - Header: `Log expense` + top-right `Add` primary pill (visible when amount > 0).
 * - 2-col [TuduDoublePillSelector]: `Category` & `Account` (`CIBC`, `Google Wallet`, `Cash`, + user cards).
 * - 3-col input row: `Amount` (1fr, decimal numeric input, `tnum`) + `Merchant or note` (2fr).
 * - Footer `Exclude` pill is rendered in `FloatingBottomNavBar.composerFooterAction`.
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
    val buttonsMotion = LocalTuduAnimationEngine.current.buttons
    val reducedMotion = LocalTactileReducedMotion.current || AppTheme.motion.reducedMotion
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
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var categoryAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    var accountMenuOpen by remember { mutableStateOf(false) }
    var accountAnchorBounds by remember { mutableStateOf(Rect.Zero) }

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
            if ((parsedMinor ?: 0L) > 0L) {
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

        // 2-col TuduDoublePillSelector: Category & Account
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1.25f)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val bounds = coords.boundsInRoot()
                            if (categoryAnchorBounds != bounds) {
                                categoryAnchorBounds = bounds
                            }
                        }
                    },
            ) {
                TuduDoublePillSelector(
                    label = "Category",
                    value = shortCategoryDisplay(activeCategoryLabel),
                    onClick = { categoryMenuOpen = !categoryMenuOpen },
                    isCycle = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (categoryMenuOpen && categoryAnchorBounds != Rect.Zero) {
                    TuduAnchoredDropdownOverlay(
                        anchorBoundsInRoot = categoryAnchorBounds,
                        onDismissRequest = { categoryMenuOpen = false },
                    ) {
                        ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                            val categoryScrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 180.dp, max = 240.dp)
                                    .heightIn(max = 228.dp)
                                    .liquidGlassSurface(
                                        shape = AppTheme.shapes.popover,
                                        baseColor = colors.bgSurface1.copy(alpha = 0.90f),
                                        rimColor = colors.borderOutline,
                                        blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                        cornerRadius = TactileTokens.RadiusDp.popover.dp,
                                    )
                                    .curvedScrollEdgeFade(
                                        scrollState = categoryScrollState,
                                        topFade = 16.dp,
                                        bottomFade = 16.dp,
                                        topRamp = 10.dp,
                                        bottomRamp = 10.dp,
                                        edgeBlurRadius = 2.5.dp,
                                    )
                                    .verticalScroll(categoryScrollState)
                                    .padding(vertical = 6.dp),
                            ) {
                            CORE_SPEND_CATEGORIES.forEach { category ->
                                val isSelected = category.equals(activeCategoryLabel, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) {
                                            onSelectCategory(category)
                                            categoryMenuOpen = false
                                        }
                                        .background(if (isSelected) colors.bgSurface2 else colors.bgSurface1.copy(alpha = 0f))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = category,
                                        style = AppTheme.typography.bodySm.copy(
                                            color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isSelected) {
                                        TuduIcon(
                                            glyph = TuduIconGlyph.CHECK,
                                            tint = colors.sagePositive,
                                            size = 14.dp,
                                        )
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(0.95f)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val bounds = coords.boundsInRoot()
                            if (accountAnchorBounds != bounds) {
                                accountAnchorBounds = bounds
                            }
                        }
                    },
            ) {
                val activeAccountLabel = draft.accountLabel.ifBlank { "CIBC" }
                TuduDoublePillSelector(
                    label = "Account",
                    value = activeAccountLabel,
                    onClick = { accountMenuOpen = !accountMenuOpen },
                    isCycle = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (accountMenuOpen && accountAnchorBounds != Rect.Zero) {
                    TuduAnchoredDropdownOverlay(
                        anchorBoundsInRoot = accountAnchorBounds,
                        onDismissRequest = { accountMenuOpen = false },
                    ) {
                        ProvideConcentricContainerRadius(TactileTokens.RadiusDp.popover.dp) {
                            val accountScrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 172.dp, max = 232.dp)
                                    .heightIn(max = 228.dp)
                                    .liquidGlassSurface(
                                        shape = AppTheme.shapes.popover,
                                        baseColor = colors.bgSurface1.copy(alpha = 0.90f),
                                        rimColor = colors.borderOutline,
                                        blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                        cornerRadius = TactileTokens.RadiusDp.popover.dp,
                                    )
                                    .curvedScrollEdgeFade(
                                        scrollState = accountScrollState,
                                        topFade = 16.dp,
                                        bottomFade = 16.dp,
                                        topRamp = 10.dp,
                                        bottomRamp = 10.dp,
                                        edgeBlurRadius = 2.5.dp,
                                    )
                                    .verticalScroll(accountScrollState)
                                    .padding(vertical = 6.dp),
                            ) {
                                accountOptions.forEach { option ->
                                    val isSelected = option.equals(activeAccountLabel, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) {
                                                val matchedInstrument = paymentInstruments.firstOrNull {
                                                    "${it.label} ••${it.last4}" == option
                                                }
                                                onDraftChange {
                                                    it.copy(
                                                        accountLabel = option,
                                                        paymentInstrumentId = matchedInstrument?.id,
                                                    )
                                                }
                                                accountMenuOpen = false
                                            }
                                            .background(if (isSelected) colors.bgSurface2 else colors.bgSurface1.copy(alpha = 0f))
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        BasicText(
                                            text = option,
                                            style = AppTheme.typography.bodySm.copy(
                                                color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isSelected) {
                                            TuduIcon(
                                                glyph = TuduIconGlyph.CHECK,
                                                tint = colors.sagePositive,
                                                size = 14.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
