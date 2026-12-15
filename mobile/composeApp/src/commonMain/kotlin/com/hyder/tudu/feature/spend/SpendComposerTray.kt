package com.hyder.tudu.feature.spend

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.DockDetent
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduSwitch
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES

/**
 * Interactive Bottom Dock Composer for Tab 3 (Spend):
 * - D1 (DockDetent.HALF): Quick CAD log with Merchant, $ Amount, quick category strip, and Log button.
 * - D2 (DockDetent.FULL): Full expense composer adding all Core Categories, Notes, and Exclude from Budget toggle.
 */
@Composable
fun SpendComposerTray(
    detent: DockDetent,
    onExpandToFull: () -> Unit,
    onSubmit: (merchantName: String, amountMinor: Long, category: String, notes: String?, isExcludedLarge: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = AppTheme.colors
    val isFull = detent == DockDetent.FULL

    var merchantInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CORE_SPEND_CATEGORIES.first()) }
    var notesInput by remember { mutableStateOf("") }
    var excludeFromBudget by remember { mutableStateOf(false) }

    val parsedMinor = remember(amountInput) { parseCadToMinor(amountInput) }
    val canSubmit = merchantInput.trim().isNotEmpty() && parsedMinor != null && parsedMinor > 0L

    fun performSubmit() {
        val minor = parsedMinor ?: return
        val merchant = merchantInput.trim()
        if (merchant.isEmpty() || minor <= 0L) return
        onSubmit(
            merchant,
            minor,
            selectedCategory,
            notesInput.trim().takeIf { it.isNotEmpty() },
            excludeFromBudget,
        )
        merchantInput = ""
        amountInput = ""
        notesInput = ""
        excludeFromBudget = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = if (isFull) "Log CAD Expense" else "Quick CAD Log",
                style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isFull) {
                    TuduChip(
                        text = "More options",
                        style = TuduChipStyle.GLASS_PILL,
                        onClick = onExpandToFull,
                    )
                }
                TuduButton(
                    text = "Cancel",
                    style = TuduButtonStyle.GHOST,
                    onClick = onCancel,
                )
            }
        }

        // Merchant + Amount Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TuduTextField(
                value = merchantInput,
                onValueChange = { merchantInput = it },
                placeholder = "Merchant (e.g. Farm Boy)",
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.weight(1.45f),
            )
            TuduTextField(
                value = amountInput,
                onValueChange = { next ->
                    if (next.length <= 12 && next.all { it.isDigit() || it == '.' || it == ',' || it == '$' }) {
                        amountInput = next
                    }
                },
                placeholder = "$ 0.00",
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    if (canSubmit) performSubmit()
                }),
                trailingContent = {
                    BasicText(
                        text = "CAD",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }

        if (amountInput.isNotBlank() && parsedMinor == null) {
            BasicText(
                text = "Enter a valid positive CAD amount (up to 2 decimals)",
                style = AppTheme.typography.labelSm.copy(color = colors.financeOver),
            )
        }

        // Quick Category strip (always visible in HALF for quick pick, full header in FULL)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isFull) {
                BasicText(
                    text = "CATEGORY",
                    style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CORE_SPEND_CATEGORIES.forEach { category ->
                    val isSelected = selectedCategory == category
                    TuduChip(
                        text = category,
                        style = if (isSelected) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                        onClick = { selectedCategory = category },
                    )
                }
            }
        }

        // Full Composer (D2) extra fields
        if (isFull) {
            TuduTextField(
                value = notesInput,
                onValueChange = { notesInput = it },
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
                        text = "Exclude from Budget",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textPrimary),
                    )
                    BasicText(
                        text = "File under Excluded Large Purchases so daily pace stays calm",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                TuduSwitch(
                    checked = excludeFromBudget,
                    onCheckedChange = { excludeFromBudget = it },
                )
            }
        }

        // Primary Save CTA
        val ctaText = if (parsedMinor != null && parsedMinor > 0L) {
            "Log ${formatCadMinor(parsedMinor, includeCurrencyCode = true)}"
        } else {
            "Log Expense"
        }
        TuduButton(
            text = ctaText,
            style = TuduButtonStyle.PRIMARY_MONOCHROME,
            enabled = canSubmit,
            onClick = ::performSubmit,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}
