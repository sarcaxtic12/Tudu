package com.hyder.tudu.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Immutable
data class TuduCalendarDate(
    val year: Int,
    val month: Int,
    val day: Int,
) {
    fun toIsoString(): String = formatIsoDate(year, month, day)
}

@Immutable
data class TuduClockTime(
    val hour24: Int,
    val minute: Int,
) {
    fun to24hString(): String = formatTime24h(hour24, minute)
    fun to12hString(): String = formatTime12h(hour24, minute)
}

private val MONTH_SHORT_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

private val MONTH_FULL_NAMES = arrayOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private val WEEKDAY_SHORT_LABELS = arrayOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")

private val TIME_QUICK_PRESETS: List<Pair<String, TuduClockTime>> = listOf(
    "9:00 AM" to TuduClockTime(9, 0),
    "12:00 PM" to TuduClockTime(12, 0),
    "5:30 PM" to TuduClockTime(17, 30),
    "8:00 PM" to TuduClockTime(20, 0),
)

// --- Pure Calendar & Time Helpers (100% deterministic, zero platform/M3 deps) ---

fun isLeapYear(year: Int): Boolean =
    (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

fun daysInMonth(year: Int, month: Int): Int {
    require(month in 1..12) { "Month must be in 1..12, got $month" }
    return when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }
}

/**
 * Returns 0 = Sunday .. 6 = Saturday for the 1st of the given Gregorian [year] and [month] (1..12).
 */
fun firstDayOfWeekInMonth(year: Int, month: Int): Int {
    require(month in 1..12) { "Month must be in 1..12, got $month" }
    val offsets = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
    val y = if (month < 3) year - 1 else year
    val raw = (y + y / 4 - y / 100 + y / 400 + offsets[month - 1] + 1) % 7
    return (raw + 7) % 7
}

fun parseIsoDate(iso: String?): TuduCalendarDate? {
    val clean = iso?.trim()?.takeIf { it.length == 10 && it[4] == '-' && it[7] == '-' } ?: return null
    val year = clean.substring(0, 4).toIntOrNull() ?: return null
    val month = clean.substring(5, 7).toIntOrNull() ?: return null
    val day = clean.substring(8, 10).toIntOrNull() ?: return null
    if (year !in 1..9999 || month !in 1..12) return null
    val maxDay = daysInMonth(year, month)
    if (day !in 1..maxDay) return null
    return TuduCalendarDate(year = year, month = month, day = day)
}

fun formatIsoDate(year: Int, month: Int, day: Int): String {
    require(month in 1..12) { "Month must be in 1..12, got $month" }
    val maxDay = daysInMonth(year, month)
    require(day in 1..maxDay) { "Day $day out of range 1..$maxDay for $year-$month" }
    val ys = year.toString().padStart(4, '0')
    val ms = month.toString().padStart(2, '0')
    val ds = day.toString().padStart(2, '0')
    return "$ys-$ms-$ds"
}

fun formatIsoDate(date: TuduCalendarDate): String = formatIsoDate(date.year, date.month, date.day)

/**
 * Formats an ISO-8601 `YYYY-MM-DD` date string into human-readable form (e.g. `Dec 20, 2026`).
 * Returns `null` if [iso] is null or invalid.
 */
fun formatHumanDate(iso: String?): String? {
    val parsed = parseIsoDate(iso) ?: return null
    val monthName = MONTH_SHORT_NAMES[parsed.month - 1]
    return "$monthName ${parsed.day}, ${parsed.year}"
}

private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = (year - if (month <= 2) 1 else 0).toLong()
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val m = month.toLong()
    val doy = (153 * (m + if (m > 2) -3 else 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097 + doe - 719468
}

private fun civilFromDays(z: Long): TuduCalendarDate {
    val shifted = z + 719468
    val era = (if (shifted >= 0) shifted else shifted - 146096) / 146097
    val doe = shifted - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (mp + if (mp < 10) 3 else -9).toInt()
    val finalYear = (y + if (m <= 2) 1 else 0).toInt()
    return TuduCalendarDate(year = finalYear, month = m, day = d)
}

fun addDaysToIsoDate(iso: String?, deltaDays: Int): String? {
    val parsed = parseIsoDate(iso) ?: return null
    val target = civilFromDays(daysFromCivil(parsed.year, parsed.month, parsed.day) + deltaDays.toLong())
    return target.toIsoString()
}

@OptIn(ExperimentalTime::class)
private fun currentUtcCalendarDate(): TuduCalendarDate {
    val seconds = Clock.System.now().epochSeconds
    val days = if (seconds >= 0L) seconds / 86_400L else (seconds - 86_399L) / 86_400L
    return civilFromDays(days)
}

fun parseTime24h(raw: String?): TuduClockTime? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = clean.split(":")
    if (parts.size !in 2..3) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (parts.size == 3) {
        val sec = parts[2].toIntOrNull() ?: return null
        if (sec !in 0..59) return null
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    return TuduClockTime(hour24 = hour, minute = minute)
}

fun formatTime24h(hour24: Int, minute: Int): String {
    require(hour24 in 0..23) { "hour24 must be in 0..23, got $hour24" }
    require(minute in 0..59) { "minute must be in 0..59, got $minute" }
    return "${hour24.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
}

fun toHour12AndPm(hour24: Int): Pair<Int, Boolean> {
    require(hour24 in 0..23) { "hour24 must be in 0..23, got $hour24" }
    val isPm = hour24 >= 12
    val h12 = when (val mod = hour24 % 12) {
        0 -> 12
        else -> mod
    }
    return h12 to isPm
}

fun toHour24(hour12: Int, isPm: Boolean): Int {
    require(hour12 in 1..12) { "hour12 must be in 1..12, got $hour12" }
    return when {
        !isPm && hour12 == 12 -> 0
        isPm && hour12 == 12 -> 12
        isPm -> hour12 + 12
        else -> hour12
    }
}

fun formatTime12h(hour24: Int, minute: Int): String {
    val (h12, isPm) = toHour12AndPm(hour24)
    val minStr = minute.toString().padStart(2, '0')
    val suffix = if (isPm) "PM" else "AM"
    return "$h12:$minStr $suffix"
}

fun formatTime12h(raw24h: String?): String? {
    val parsed = parseTime24h(raw24h) ?: return null
    return formatTime12h(parsed.hour24, parsed.minute)
}

// --- Universal Liquid Glass Date & Time Picker Fields and Modals ---

/**
 * Pill-shaped clickable Date picker trigger with [TuduIconGlyph.CALENDAR] and human-formatted date
 * (`Dec 20, 2026`, tabular numerals) or muted placeholder. Clicking opens [TuduDatePickerModal]
 * and never triggers a software keyboard.
 */
@Composable
fun TuduDatePickerField(
    valueIso: String?,
    placeholder: String = "Add date",
    onDateSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
    allowClear: Boolean = true,
    todayIso: String? = null,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    var showModal by remember { mutableStateOf(false) }

    val formatted = formatHumanDate(valueIso)
    val hasValue = formatted != null
    val displayText = formatted ?: placeholder
    val fg = when {
        !enabled -> colors.textMuted
        hasValue -> colors.textPrimary
        else -> colors.textMuted
    }
    val visualHeight = TuduPillSize.MD.visualHeight
    val minTouch = AppTheme.spacing.minTouchTarget
    val apronV = ((minTouch - visualHeight) / 2).coerceAtLeast(0.dp)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (label != null) {
            BasicText(
                text = label,
                style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = minTouch)
                .semantics {
                    contentDescription = if (label != null) "$label: $displayText" else displayText
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        haptics.lightTick()
                        showModal = true
                    },
                )
                .padding(vertical = apronV),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(visualHeight)
                    .pillMotionFeedback(
                        interactionSource = interactionSource,
                        preset = PillAnimationPreset.SETTLE,
                        enabled = enabled,
                        shape = CircleShape,
                    )
                    .liquidGlassSurface(
                        shape = CircleShape,
                        baseColor = if (hasValue) colors.bgSurface2.copy(alpha = 0.90f) else colors.bgSurface1.copy(alpha = 0.88f),
                        rimColor = if (hasValue) colors.borderOutline else colors.borderHairline,
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TuduIcon(
                    glyph = TuduIconGlyph.CALENDAR,
                    tint = if (hasValue && enabled) colors.textPrimary else colors.textMuted,
                    size = 16.dp,
                )
                BasicText(
                    text = displayText,
                    style = AppTheme.typography.labelMd.tabular().copy(color = fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showModal) {
        TuduDatePickerModal(
            initialIso = valueIso,
            todayIso = todayIso,
            onConfirm = { picked ->
                showModal = false
                onDateSelected(picked)
            },
            onDismiss = { showModal = false },
            allowClear = allowClear,
        )
    }
}

/**
 * Liquid Glass Calendar Dialog (`androidx.compose.ui.window.Dialog`) with month/year navigation,
 * quick chips (`Today`, `Tomorrow`, `Next week`, `Clear`), 7-column calendar grid with circular
 * selected-day pill and today outline ring, and `Cancel` / `Done` pills.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TuduDatePickerModal(
    initialIso: String?,
    todayIso: String?,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
    allowClear: Boolean = true,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val resolvedToday = remember(todayIso) { parseIsoDate(todayIso) ?: currentUtcCalendarDate() }
    val resolvedTodayIso = remember(resolvedToday) { resolvedToday.toIsoString() }
    val initialDate = remember(initialIso) { parseIsoDate(initialIso) }

    var selectedDate by remember(initialIso) { mutableStateOf(initialDate) }
    var displayYear by remember(initialIso, resolvedToday) {
        mutableIntStateOf((initialDate ?: resolvedToday).year)
    }
    var displayMonth by remember(initialIso, resolvedToday) {
        mutableIntStateOf((initialDate ?: resolvedToday).month)
    }

    val totalDays = daysInMonth(displayYear, displayMonth)
    val startOffset = firstDayOfWeekInMonth(displayYear, displayMonth)
    val monthHeaderText = "${MONTH_FULL_NAMES[displayMonth - 1]} $displayYear"
    val tomorrowIso = remember(resolvedTodayIso) { addDaysToIsoDate(resolvedTodayIso, 1) }
    val nextWeekIso = remember(resolvedTodayIso) { addDaysToIsoDate(resolvedTodayIso, 7) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 380.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                    borderWidth = 1.dp,
                    blurRadius = AppTheme.spacing.modalBackdropBlurRadius,
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Month & Year Header with < / > navigation
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TuduPill(
                    onClick = {
                        if (displayMonth == 1) {
                            displayMonth = 12
                            displayYear -= 1
                        } else {
                            displayMonth -= 1
                        }
                    },
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    leadingGlyph = TuduIconGlyph.CHEVRON_LEFT,
                    contentDescription = "Previous month",
                )
                BasicText(
                    text = monthHeaderText,
                    style = AppTheme.typography.titleLg.tabular().copy(color = colors.textPrimary),
                    maxLines = 1,
                )
                TuduPill(
                    onClick = {
                        if (displayMonth == 12) {
                            displayMonth = 1
                            displayYear += 1
                        } else {
                            displayMonth += 1
                        }
                    },
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    leadingGlyph = TuduIconGlyph.CHEVRON_RIGHT,
                    contentDescription = "Next month",
                )
            }

            // Quick chips: Today, Tomorrow, Next week, Clear
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TuduPill(
                    onClick = {
                        selectedDate = resolvedToday
                        displayYear = resolvedToday.year
                        displayMonth = resolvedToday.month
                    },
                    size = TuduPillSize.SM,
                    variant = TuduPillVariant.TONAL,
                    label = "Today",
                    selected = selectedDate == resolvedToday,
                )
                if (tomorrowIso != null) {
                    val tomorrowDate = parseIsoDate(tomorrowIso)
                    TuduPill(
                        onClick = {
                            if (tomorrowDate != null) {
                                selectedDate = tomorrowDate
                                displayYear = tomorrowDate.year
                                displayMonth = tomorrowDate.month
                            }
                        },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        label = "Tomorrow",
                        selected = selectedDate == tomorrowDate,
                    )
                }
                if (nextWeekIso != null) {
                    val nextWeekDate = parseIsoDate(nextWeekIso)
                    TuduPill(
                        onClick = {
                            if (nextWeekDate != null) {
                                selectedDate = nextWeekDate
                                displayYear = nextWeekDate.year
                                displayMonth = nextWeekDate.month
                            }
                        },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        label = "Next week",
                        selected = selectedDate == nextWeekDate,
                    )
                }
                if (allowClear) {
                    TuduPill(
                        onClick = { selectedDate = null },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.OUTLINED,
                        label = "Clear",
                        selected = selectedDate == null,
                    )
                }
            }

            // 7-column weekday header
            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAY_SHORT_LABELS.forEach { dayLabel ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = dayLabel,
                            style = AppTheme.typography.labelSm.copy(
                                color = colors.textMuted,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }

            // 7-column calendar grid
            val totalCells = startOffset + totalDays
            val rowCount = (totalCells + 6) / 7
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (row in 0 until rowCount) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val dayNum = cellIndex - startOffset + 1
                            if (dayNum in 1..totalDays) {
                                val cellDate = TuduCalendarDate(displayYear, displayMonth, dayNum)
                                val isSelected = selectedDate == cellDate
                                val isToday = resolvedToday == cellDate
                                val cellInteraction = remember(cellDate) { MutableInteractionSource() }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clickable(
                                            interactionSource = cellInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClick = {
                                                haptics.lightTick()
                                                selectedDate = cellDate
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .pillMotionFeedback(
                                                interactionSource = cellInteraction,
                                                preset = PillAnimationPreset.POP,
                                                shape = CircleShape,
                                            )
                                            .clip(CircleShape)
                                            .background(
                                                color = if (isSelected) colors.primaryAction else Color.Transparent,
                                                shape = CircleShape,
                                            )
                                            .then(
                                                if (isToday && !isSelected) {
                                                    Modifier.border(1.5.dp, colors.accentPrimary, CircleShape)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = dayNum.toString(),
                                            style = AppTheme.typography.labelMd.tabular().copy(
                                                color = if (isSelected) colors.onPrimaryAction else colors.textPrimary,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f).height(42.dp))
                            }
                        }
                    }
                }
            }

            // Footer: Cancel / Done pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TuduPill(
                    onClick = onDismiss,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                )
                Spacer(modifier = Modifier.width(8.dp))
                TuduPill(
                    onClick = { onConfirm(selectedDate?.toIsoString()) },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Done",
                    animationPreset = PillAnimationPreset.POP,
                )
            }
        }
    }
}

/**
 * Pill-shaped clickable Time picker trigger with [TuduIconGlyph.CLOCK] and 12h formatted time
 * (`5:30 PM`, tabular numerals) or muted placeholder. Clicking opens [TuduTimePickerModal].
 */
@Composable
fun TuduTimePickerField(
    value24h: String?,
    placeholder: String = "Add time",
    onTimeSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    allowClear: Boolean = true,
) {
    val colors = AppTheme.colors
    val haptics = LocalTuduHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    var showModal by remember { mutableStateOf(false) }

    val formatted = formatTime12h(value24h)
    val hasValue = formatted != null
    val displayText = formatted ?: placeholder
    val fg = when {
        !enabled -> colors.textMuted
        hasValue -> colors.textPrimary
        else -> colors.textMuted
    }
    val visualHeight = TuduPillSize.MD.visualHeight
    val minTouch = AppTheme.spacing.minTouchTarget
    val apronV = ((minTouch - visualHeight) / 2).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minTouch)
            .semantics { contentDescription = displayText }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptics.lightTick()
                    showModal = true
                },
            )
            .padding(vertical = apronV),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(visualHeight)
                .pillMotionFeedback(
                    interactionSource = interactionSource,
                    preset = PillAnimationPreset.SETTLE,
                    enabled = enabled,
                    shape = CircleShape,
                )
                .liquidGlassSurface(
                    shape = CircleShape,
                    baseColor = if (hasValue) colors.bgSurface2.copy(alpha = 0.90f) else colors.bgSurface1.copy(alpha = 0.88f),
                    rimColor = if (hasValue) colors.borderOutline else colors.borderHairline,
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TuduIcon(
                glyph = TuduIconGlyph.CLOCK,
                tint = if (hasValue && enabled) colors.textPrimary else colors.textMuted,
                size = 16.dp,
            )
            BasicText(
                text = displayText,
                style = AppTheme.typography.labelMd.tabular().copy(color = fg),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showModal) {
        TuduTimePickerModal(
            initial24h = value24h,
            onConfirm = { picked ->
                showModal = false
                onTimeSelected(picked)
            },
            onDismiss = { showModal = false },
            allowClear = allowClear,
        )
    }
}

/**
 * Liquid Glass Time Picker Dialog (`androidx.compose.ui.window.Dialog`) with quick presets
 * (`9:00 AM`, `12:00 PM`, `5:30 PM`, `8:00 PM`), Hour (`1..12`) and Minute (`00..59`, `-5`/`+5`
 * and `-1`/`+1`) controls, `AM`/`PM` segmented toggle, `Clear`, and `Cancel` / `Done` pills.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TuduTimePickerModal(
    initial24h: String?,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
    allowClear: Boolean = true,
) {
    val colors = AppTheme.colors
    val parsedInitial = remember(initial24h) { parseTime24h(initial24h) }
    val defaultTime = parsedInitial ?: TuduClockTime(9, 0)
    val (initH12, initPm) = remember(defaultTime) { toHour12AndPm(defaultTime.hour24) }

    var hour12 by remember(initial24h) { mutableIntStateOf(initH12) }
    var minute by remember(initial24h) { mutableIntStateOf(defaultTime.minute) }
    var isPm by remember(initial24h) { mutableStateOf(initPm) }

    val currentHour24 = toHour24(hour12, isPm)
    val currentTime24h = formatTime24h(currentHour24, minute)
    val currentTime12h = formatTime12h(currentHour24, minute)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 380.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                    borderWidth = 1.dp,
                    blurRadius = AppTheme.spacing.modalBackdropBlurRadius,
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header & live tabular readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Select time",
                    style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                )
                BasicText(
                    text = currentTime12h,
                    style = AppTheme.typography.headlineMd.tabular().copy(color = colors.accentPrimary),
                    maxLines = 1,
                )
            }

            // Quick presets
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TIME_QUICK_PRESETS.forEach { (presetLabel, presetTime) ->
                    val isSelected = currentHour24 == presetTime.hour24 && minute == presetTime.minute
                    TuduPill(
                        onClick = {
                            val (h12, pm) = toHour12AndPm(presetTime.hour24)
                            hour12 = h12
                            minute = presetTime.minute
                            isPm = pm
                        },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        label = presetLabel,
                        selected = isSelected,
                    )
                }
            }

            // Hour & Minute steppers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .matteSurface(
                        shape = AppTheme.shapes.card,
                        containerColor = colors.bgSurfaceLow,
                        borderColor = colors.borderHairline,
                    )
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                // Hour stepper (1..12)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "Hour",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    TuduPill(
                        onClick = { hour12 = if (hour12 >= 12) 1 else hour12 + 1 },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        leadingGlyph = TuduIconGlyph.CHEVRON_UP,
                        contentDescription = "Increase hour",
                    )
                    BasicText(
                        text = hour12.toString().padStart(2, '0'),
                        style = AppTheme.typography.displayLg.tabular().copy(color = colors.textPrimary),
                        maxLines = 1,
                    )
                    TuduPill(
                        onClick = { hour12 = if (hour12 <= 1) 12 else hour12 - 1 },
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        leadingGlyph = TuduIconGlyph.CHEVRON_DOWN,
                        contentDescription = "Decrease hour",
                    )
                }

                BasicText(
                    text = ":",
                    style = AppTheme.typography.displayLg.tabular().copy(color = colors.textMuted),
                )

                // Minute stepper (00..59, -5/+5 and -1/+1)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "Minute",
                        style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TuduPill(
                            onClick = { minute = (minute + 5) % 60 },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "+5",
                            contentDescription = "Add 5 minutes",
                        )
                        TuduPill(
                            onClick = { minute = (minute + 1) % 60 },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "+1",
                            contentDescription = "Add 1 minute",
                        )
                    }
                    BasicText(
                        text = minute.toString().padStart(2, '0'),
                        style = AppTheme.typography.displayLg.tabular().copy(color = colors.textPrimary),
                        maxLines = 1,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TuduPill(
                            onClick = { minute = (minute - 5 + 60) % 60 },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "-5",
                            contentDescription = "Subtract 5 minutes",
                        )
                        TuduPill(
                            onClick = { minute = (minute - 1 + 60) % 60 },
                            size = TuduPillSize.SM,
                            variant = TuduPillVariant.TONAL,
                            label = "-1",
                            contentDescription = "Subtract 1 minute",
                        )
                    }
                }
            }

            // AM / PM segmented switcher
            TuduSegmentedSwitcher(
                options = listOf(false, true),
                selectedOption = isPm,
                onSelect = { isPm = it },
                labelFor = { pm -> if (pm) "PM" else "AM" },
                modifier = Modifier.fillMaxWidth(),
            )

            // Footer: Clear?, Cancel, Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (allowClear) {
                    TuduPill(
                        onClick = { onConfirm(null) },
                        size = TuduPillSize.MD,
                        variant = TuduPillVariant.GHOST,
                        label = "Clear",
                        contentColor = colors.textSecondary,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TuduPill(
                    onClick = onDismiss,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GHOST,
                    label = "Cancel",
                )
                Spacer(modifier = Modifier.width(8.dp))
                TuduPill(
                    onClick = { onConfirm(currentTime24h) },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Done",
                    animationPreset = PillAnimationPreset.POP,
                )
            }
        }
    }
}
