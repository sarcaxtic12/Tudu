package com.hyder.tudu.feature.spend

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.pillMotionFeedback
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.shared.CategoryBreakdownItem
import com.hyder.tudu.tactile.compose.motion.LocalTactileReducedMotion
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.shared.CurrencyCode
import com.hyder.tudu.shared.DailyBudgetRow
import com.hyder.tudu.shared.MoneyFormatter
import com.hyder.tudu.shared.SixMonthColumnItem
import com.hyder.tudu.tactile.compose.motion.LocalTactileHaptics
import com.hyder.tudu.tactile.haptics.HapticToken
import kotlin.math.abs
import kotlin.math.roundToInt

private val SHORT_MONTH_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

/**
 * Calm, desaturated, CVD-safe 6-swatch palette derived strictly from [AppTheme.colors].
 */
@Composable
fun spendCategoryPalette(): List<Color> {
    val colors = AppTheme.colors
    return remember(colors) {
        listOf(
            colors.slateFocus,
            colors.sagePositive,
            colors.priorityAccent,
            colors.alertAccent,
            colors.textSecondary,
            colors.borderOutline,
        )
    }
}

/**
 * Exact integer minor-unit formatter with comma grouping (zero floating-point arithmetic).
 */
internal fun formatCadGrouped(
    amountMinor: Long,
    showPlus: Boolean = false,
    includeCurrencyCode: Boolean = false,
    currency: CurrencyCode = CurrencyCode.CAD,
): String = MoneyFormatter.format(
    minor = amountMinor,
    currency = currency,
    includeCode = includeCurrencyCode,
    showPlusSign = showPlus,
    useThousandsGrouping = true,
)

/**
 * Compact axis formatter (e.g. `$1.2k`, `$850`) computed with exact integer arithmetic.
 */
internal fun formatCompactCad(
    amountMinor: Long,
    currency: CurrencyCode = CurrencyCode.CAD,
): String {
    val absMinor = abs(amountMinor)
    val sign = if (amountMinor < 0L) "-" else ""
    val sym = currency.symbol
    return if (absMinor >= 100_000L) {
        val tenthsOfK = (absMinor + 5_000L) / 10_000L
        val whole = tenthsOfK / 10L
        val frac = tenthsOfK % 10L
        if (frac == 0L) "$sign$sym${whole}k" else "$sign$sym${whole}.${frac}k"
    } else {
        val dollars = (absMinor + 50L) / 100L
        "$sign$sym$dollars"
    }
}

internal fun formatMonthShort(monthKey: String): String {
    val parts = monthKey.split('-')
    val monthIdx = parts.getOrNull(1)?.toIntOrNull()?.minus(1) ?: return monthKey
    return SHORT_MONTH_NAMES.getOrNull(monthIdx) ?: monthKey
}

internal fun formatMonthYearLabel(monthKey: String): String {
    val parts = monthKey.split('-')
    val year = parts.getOrNull(0) ?: return monthKey
    val monthIdx = parts.getOrNull(1)?.toIntOrNull()?.minus(1) ?: return monthKey
    val monthName = SHORT_MONTH_NAMES.getOrNull(monthIdx) ?: return monthKey
    return "$monthName $year"
}

internal fun formatShortMonthDay(isoDate: String): String {
    val parts = isoDate.split('-')
    if (parts.size < 3) return isoDate
    val monthIdx = parts[1].toIntOrNull()?.minus(1) ?: return isoDate
    val day = parts[2].toIntOrNull() ?: return isoDate
    val monthName = SHORT_MONTH_NAMES.getOrNull(monthIdx) ?: return isoDate
    return "$monthName $day"
}

internal fun formatBasisPointsPercent(basisPoints: Int): String {
    if (basisPoints <= 0) return "0%"
    val rounded = (basisPoints + 50) / 100
    return if (rounded == 0) "<1%" else "$rounded%"
}

internal fun formatCategoryLabel(categoryId: String): String = when (categoryId.uppercase()) {
    "GROCERIES" -> "Groceries"
    "DINING" -> "Dining"
    "COFFEE" -> "Coffee"
    "TRANSPORT" -> "Transit & Auto"
    "SHOPPING" -> "Shopping"
    "ENTERTAINMENT" -> "Entertainment"
    "HEALTH" -> "Health"
    "UTILITIES" -> "Utilities"
    "SUBSCRIPTIONS" -> "Subscriptions"
    "TRAVEL" -> "Travel"
    "PERSONAL" -> "Personal"
    "NON_SPEND" -> "Non-Spend"
    "UNCATEGORIZED" -> "Uncategorized"
    else -> categoryId
        .lowercase()
        .split('_', ' ', '-')
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            token.replaceFirstChar { ch -> ch.uppercaseChar() }
        }
        .ifBlank { "Uncategorized" }
}

private fun DrawScope.drawDiagonalHatch(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    color: Color,
    stepPx: Float,
    strokeWidthPx: Float,
) {
    val width = right - left
    val height = bottom - top
    if (width <= 0f || height <= 0f || stepPx <= 0f) return
    var offset = -height
    val limit = width + height
    while (offset <= limit) {
        drawLine(
            color = color,
            start = Offset(left + offset, bottom),
            end = Offset(left + offset + height, top),
            strokeWidth = strokeWidthPx,
        )
        offset += stepPx
    }
}

/**
 * Chart 1: Horizontal Rollover Bullet Bar with expected-pace notch and 45-degree
 * diagonal-hatched overrun tail when monthly spend exceeds budget.
 */
@Composable
fun RolloverBulletBarChart(
    actualSpendMinor: Long,
    budgetMinor: Long,
    expectedPaceMinor: Long,
    isOverrun: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current

    val effectiveOverrun = isOverrun || (budgetMinor > 0L && actualSpendMinor > budgetMinor)
    val scaleMaxMinor = maxOf(budgetMinor, actualSpendMinor, expectedPaceMinor, 1L)
    val targetActualFraction = (actualSpendMinor.coerceAtLeast(0L).toFloat() / scaleMaxMinor.toFloat())
        .coerceIn(0f, 1f)
    val budgetFraction = if (budgetMinor > 0L) {
        (budgetMinor.toFloat() / scaleMaxMinor.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val expectedFraction = (expectedPaceMinor.coerceAtLeast(0L).toFloat() / scaleMaxMinor.toFloat())
        .coerceIn(0f, 1f)

    val animatedActualFractionState = animateFloatAsState(
        targetValue = targetActualFraction,
        animationSpec = animationEngine.pages.contentFadeSpring.toComposeSpec(reducedMotion),
        label = "rolloverBulletActual",
    )

    val fillColor = when {
        effectiveOverrun -> colors.alertAccent
        expectedPaceMinor > 0L && actualSpendMinor > expectedPaceMinor -> colors.priorityAccent
        budgetMinor > 0L && actualSpendMinor * 100L >= budgetMinor * 90L -> colors.priorityAccent
        else -> colors.slateFocus
    }

    val accessibilityLabel = buildString {
        append("Monthly budget pace bar. ")
        append("${formatCadGrouped(actualSpendMinor)} spent of ${formatCadGrouped(budgetMinor)} target.")
        if (expectedPaceMinor > 0L) {
            append(" Expected pace ${formatCadGrouped(expectedPaceMinor)}.")
        }
        if (effectiveOverrun) {
            append(" Over budget.")
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp)
            .semantics {
                contentDescription = accessibilityLabel
            }
            .drawWithCache {
                val trackHeightPx = 10.dp.toPx()
                val trackTop = (size.height - trackHeightPx) / 2f
                val trackBottom = trackTop + trackHeightPx
                val trackRadius = trackHeightPx / 2f
                val trackCorner = CornerRadius(trackRadius, trackRadius)
                val notchWidthPx = 2.dp.toPx()
                val notchHeightPx = 16.dp.toPx()
                val notchTop = (size.height - notchHeightPx) / 2f
                val notchCorner = CornerRadius(notchWidthPx / 2f, notchWidthPx / 2f)
                val hatchStepPx = 5.dp.toPx()
                val hatchStrokePx = 1.4.dp.toPx()
                val dividerWidthPx = 1.dp.toPx()

                val trackClipPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = trackTop,
                            right = size.width,
                            bottom = trackBottom,
                            cornerRadius = trackCorner,
                        ),
                    )
                }

                onDrawBehind {
                    drawRoundRect(
                        color = colors.bgSurface3,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeightPx),
                        cornerRadius = trackCorner,
                    )

                    val actualX = (animatedActualFractionState.value * size.width).coerceIn(0f, size.width)
                    val budgetX = (budgetFraction * size.width).coerceIn(0f, size.width)

                    clipPath(trackClipPath) {
                        if (effectiveOverrun && budgetMinor > 0L && actualX > budgetX) {
                            if (budgetX > 0f) {
                                drawRect(
                                    color = colors.financeOver.copy(alpha = 0.85f),
                                    topLeft = Offset(0f, trackTop),
                                    size = Size(budgetX, trackHeightPx),
                                )
                            }
                            drawRect(
                                color = colors.financeOverHatch,
                                topLeft = Offset(budgetX, trackTop),
                                size = Size(actualX - budgetX, trackHeightPx),
                            )
                            clipRect(
                                left = budgetX,
                                top = trackTop,
                                right = actualX,
                                bottom = trackBottom,
                            ) {
                                drawDiagonalHatch(
                                    left = budgetX,
                                    top = trackTop,
                                    right = actualX,
                                    bottom = trackBottom,
                                    color = colors.financeOver,
                                    stepPx = hatchStepPx,
                                    strokeWidthPx = hatchStrokePx,
                                )
                            }
                            drawLine(
                                color = colors.financeOver,
                                start = Offset(budgetX, trackTop),
                                end = Offset(budgetX, trackBottom),
                                strokeWidth = dividerWidthPx,
                            )
                        } else if (actualX > 0f) {
                            drawRect(
                                color = fillColor,
                                topLeft = Offset(0f, trackTop),
                                size = Size(actualX, trackHeightPx),
                            )
                        }
                    }

                    if (expectedPaceMinor > 0L) {
                        val notchCenterX = (expectedFraction * size.width)
                            .coerceIn(notchWidthPx / 2f, size.width - notchWidthPx / 2f)
                        drawRoundRect(
                            color = colors.textHero,
                            topLeft = Offset(notchCenterX - notchWidthPx / 2f, notchTop),
                            size = Size(notchWidthPx, notchHeightPx),
                            cornerRadius = notchCorner,
                        )
                    }
                }
            },
    )
}

/**
 * Chart 2: Interactive Cumulative Daily Spend Pace Chart with fixed top anti-occlusion
 * scrub readout strip, horizontal drag/tap scrubbing, optional Last Month ghost curve,
 * and TalkBack non-touch day-stepping custom actions.
 */
@Composable
fun CumulativeSpendPaceChart(
    dailyPace: List<DailyBudgetRow>,
    budgetCapMinor: Long,
    showLastMonthCurve: Boolean,
    lastMonthCumulativeMinor: List<Long> = emptyList(),
    currency: CurrencyCode = CurrencyCode.CAD,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors

    if (dailyPace.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(AppTheme.shapes.subCard)
                .background(colors.bgSurfaceLow, AppTheme.shapes.subCard)
                .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "No daily spend pace recorded yet",
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
        }
        return
    }

    val defaultIndex = remember(dailyPace) {
        val lastSpendIdx = dailyPace.indexOfLast {
            it.operatingSpendMinor > 0L || it.offDaySpendMinor > 0L
        }
        if (lastSpendIdx >= 0) lastSpendIdx else dailyPace.lastIndex
    }
    val scrubIndexState = remember(dailyPace.size, dailyPace.firstOrNull()?.date) {
        mutableIntStateOf(defaultIndex)
    }
    val clampedIndex = scrubIndexState.intValue.coerceIn(0, dailyPace.lastIndex)
    val activeRow = dailyPace[clampedIndex]
    val paceDeltaMinor = activeRow.cumulativeIdealSpendMinor - activeRow.cumulativeOperatingSpendMinor
    val isDayOverPace = paceDeltaMinor < 0L
    val isMonthOverCap = budgetCapMinor > 0L &&
        (dailyPace.lastOrNull()?.cumulativeOperatingSpendMinor ?: 0L) > budgetCapMinor

    val activeDateLabel = formatShortMonthDay(activeRow.date)
    val activeSpendText = "$activeDateLabel · ${formatCadGrouped(activeRow.cumulativeOperatingSpendMinor, currency = currency)} spent"
    val activeDeltaText = if (isDayOverPace) {
        "${formatCadGrouped(abs(paceDeltaMinor), currency = currency)} over pace"
    } else {
        "${formatCadGrouped(paceDeltaMinor, currency = currency)} under pace"
    }
    val deltaColor = if (isDayOverPace) colors.alertAccent else colors.sagePositive
    val curveColor = if (isMonthOverCap) colors.alertAccent else colors.sagePositive

    val startLabel = formatShortMonthDay(dailyPace.first().date)
    val endLabel = formatShortMonthDay(dailyPace.last().date)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Fixed top anti-occlusion scrub readout strip (finger never covers values)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AppTheme.shapes.subCard)
                .background(colors.bgSurfaceLow, AppTheme.shapes.subCard)
                .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = activeSpendText,
                style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = activeDeltaText,
                style = AppTheme.typography.labelMd.tabular().copy(color = deltaColor),
                maxLines = 1,
            )
        }

        // Interactive Canvas with drawWithCache and deferred scrub index draw-phase reads
        val dayCount = dailyPace.size
        val tactileHaptics = LocalTactileHaptics.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .semantics {
                    contentDescription = "Cumulative daily spend pace chart"
                    stateDescription = "$activeSpendText, $activeDeltaText"
                    customActions = listOf(
                        CustomAccessibilityAction("Previous day") {
                            if (scrubIndexState.intValue > 0) {
                                scrubIndexState.intValue -= 1
                                tactileHaptics.perform(HapticToken.SCRUB_MICRO)
                                true
                            } else {
                                false
                            }
                        },
                        CustomAccessibilityAction("Next day") {
                            if (scrubIndexState.intValue < dayCount - 1) {
                                scrubIndexState.intValue += 1
                                tactileHaptics.perform(HapticToken.SCRUB_MICRO)
                                true
                            } else {
                                false
                            }
                        },
                    )
                }
                .pointerInput(dayCount, scrubIndexState, tactileHaptics) {
                    detectTapGestures { offset ->
                        if (dayCount <= 1 || size.width <= 0) return@detectTapGestures
                        val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val nextIdx = (fraction * (dayCount - 1)).roundToInt().coerceIn(0, dayCount - 1)
                        if (nextIdx != scrubIndexState.intValue) {
                            scrubIndexState.intValue = nextIdx
                            tactileHaptics.perform(HapticToken.SCRUB_MICRO)
                        }
                    }
                }
                .pointerInput(dayCount, scrubIndexState, tactileHaptics) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (dayCount <= 1 || size.width <= 0) return@detectHorizontalDragGestures
                            val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val nextIdx = (fraction * (dayCount - 1)).roundToInt().coerceIn(0, dayCount - 1)
                            if (nextIdx != scrubIndexState.intValue) {
                                scrubIndexState.intValue = nextIdx
                                tactileHaptics.perform(HapticToken.SCRUB_MICRO)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (dayCount <= 1 || size.width <= 0) return@detectHorizontalDragGestures
                            change.consume()
                            val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val nextIdx = (fraction * (dayCount - 1)).roundToInt().coerceIn(0, dayCount - 1)
                            if (nextIdx != scrubIndexState.intValue) {
                                scrubIndexState.intValue = nextIdx
                                tactileHaptics.perform(HapticToken.SCRUB_MICRO)
                            }
                        },
                    )
                }
                .drawWithCache {
                    val padTop = 10.dp.toPx()
                    val padBottom = 8.dp.toPx()
                    val padHorizontal = 6.dp.toPx()
                    val plotWidth = (size.width - padHorizontal * 2f).coerceAtLeast(1f)
                    val plotHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
                    val bottomY = size.height - padBottom

                    val maxActual = dailyPace.maxOfOrNull { it.cumulativeOperatingSpendMinor } ?: 0L
                    val maxIdeal = dailyPace.maxOfOrNull { it.cumulativeIdealSpendMinor } ?: 0L
                    val maxGhost = if (showLastMonthCurve) {
                        lastMonthCumulativeMinor.maxOrNull() ?: 0L
                    } else {
                        0L
                    }
                    val rawMax = maxOf(budgetCapMinor, maxActual, maxIdeal, maxGhost, 100L)
                    val yMax = ((rawMax * 110L) / 100L).coerceAtLeast(100L)

                    fun xFor(index: Int, totalCount: Int): Float {
                        if (totalCount <= 1) return padHorizontal + plotWidth / 2f
                        return padHorizontal + (index.toFloat() / (totalCount - 1).toFloat()) * plotWidth
                    }

                    fun yFor(minor: Long): Float {
                        val ratio = (minor.coerceAtLeast(0L).toFloat() / yMax.toFloat()).coerceIn(0f, 1f)
                        return bottomY - ratio * plotHeight
                    }

                    val actualPath = Path()
                    val idealPath = Path()
                    val ghostPath = Path()

                    dailyPace.forEachIndexed { idx, row ->
                        val x = xFor(idx, dailyPace.size)
                        val yActual = yFor(row.cumulativeOperatingSpendMinor)
                        val yIdeal = yFor(row.cumulativeIdealSpendMinor)
                        if (idx == 0) {
                            actualPath.moveTo(x, yActual)
                            idealPath.moveTo(x, yIdeal)
                        } else {
                            actualPath.lineTo(x, yActual)
                            idealPath.lineTo(x, yIdeal)
                        }
                    }

                    if (showLastMonthCurve && lastMonthCumulativeMinor.isNotEmpty()) {
                        lastMonthCumulativeMinor.forEachIndexed { idx, minor ->
                            val x = xFor(idx, lastMonthCumulativeMinor.size)
                            val y = yFor(minor)
                            if (idx == 0) ghostPath.moveTo(x, y) else ghostPath.lineTo(x, y)
                        }
                    }

                    val gridStrokePx = 1.dp.toPx()
                    val idealDash = PathEffect.dashPathEffect(
                        floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                        0f,
                    )
                    val scrubDash = PathEffect.dashPathEffect(
                        floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                        0f,
                    )
                    val idealStroke = Stroke(
                        width = 1.25.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = idealDash,
                    )
                    val ghostStroke = Stroke(
                        width = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val actualStroke = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val dotRingStroke = Stroke(width = 1.5.dp.toPx())
                    val dotRadiusPx = 4.dp.toPx()
                    val haloRadiusPx = 7.5.dp.toPx()
                    val gridY1 = padTop + plotHeight * 0.25f
                    val gridY2 = padTop + plotHeight * 0.55f
                    val gridY3 = padTop + plotHeight * 0.85f
                    val idealLineColor = if (colors.isDark) colors.borderHairline else colors.borderOutline
                    val ghostLineColor = colors.textMuted.copy(alpha = 0.42f)
                    val scrubLineColor = colors.borderOutline.copy(alpha = 0.65f)

                    onDrawBehind {
                        // 3 subtle hairline horizontal gridlines
                        drawLine(
                            color = colors.borderHairline,
                            start = Offset(padHorizontal, gridY1),
                            end = Offset(size.width - padHorizontal, gridY1),
                            strokeWidth = gridStrokePx,
                        )
                        drawLine(
                            color = colors.borderHairline,
                            start = Offset(padHorizontal, gridY2),
                            end = Offset(size.width - padHorizontal, gridY2),
                            strokeWidth = gridStrokePx,
                        )
                        drawLine(
                            color = colors.borderHairline,
                            start = Offset(padHorizontal, gridY3),
                            end = Offset(size.width - padHorizontal, gridY3),
                            strokeWidth = gridStrokePx,
                        )

                        // Dashed ideal pace curve
                        drawPath(path = idealPath, color = idealLineColor, style = idealStroke)

                        // Optional Last Month ghost curve
                        if (showLastMonthCurve && lastMonthCumulativeMinor.isNotEmpty()) {
                            drawPath(path = ghostPath, color = ghostLineColor, style = ghostStroke)
                        }

                        // Current MTD cumulative CAD polyline
                        drawPath(path = actualPath, color = curveColor, style = actualStroke)

                        // Deferred draw-phase read of scrubIndexState
                        val activeIdx = scrubIndexState.intValue.coerceIn(0, dailyPace.lastIndex)
                        val scrubbedRow = dailyPace[activeIdx]
                        val activeX = xFor(activeIdx, dailyPace.size)
                        val activeY = yFor(scrubbedRow.cumulativeOperatingSpendMinor)

                        // Vertical scrub hairline
                        drawLine(
                            color = scrubLineColor,
                            start = Offset(activeX, padTop),
                            end = Offset(activeX, bottomY),
                            strokeWidth = gridStrokePx,
                            pathEffect = scrubDash,
                        )

                        // Active point halo + dot
                        drawCircle(
                            color = curveColor.copy(alpha = 0.22f),
                            radius = haloRadiusPx,
                            center = Offset(activeX, activeY),
                        )
                        drawCircle(
                            color = curveColor,
                            radius = dotRadiusPx,
                            center = Offset(activeX, activeY),
                        )
                        drawCircle(
                            color = colors.bgSurface1,
                            radius = dotRadiusPx,
                            center = Offset(activeX, activeY),
                            style = dotRingStroke,
                        )
                    }
                },
        )

        // Footer axis dates & compact legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = startLabel,
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaceLegendItem(
                    label = "Actual",
                    color = curveColor,
                    dashed = false,
                )
                PaceLegendItem(
                    label = "Ideal",
                    color = colors.textMuted,
                    dashed = true,
                )
                if (showLastMonthCurve) {
                    PaceLegendItem(
                        label = "Last Mo",
                        color = colors.textMuted.copy(alpha = 0.45f),
                        dashed = false,
                    )
                }
            }
            BasicText(
                text = endLabel,
                style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
            )
        }
    }
}

@Composable
private fun PaceLegendItem(
    label: String,
    color: Color,
    dashed: Boolean,
) {
    val textColor = AppTheme.colors.textSecondary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Spacer(
            modifier = Modifier
                .width(12.dp)
                .height(6.dp)
                .drawWithCache {
                    val strokePx = 1.75.dp.toPx()
                    val dashEffect = if (dashed) {
                        PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()), 0f)
                    } else {
                        null
                    }
                    onDrawBehind {
                        val cy = size.height / 2f
                        drawLine(
                            color = color,
                            start = Offset(0f, cy),
                            end = Offset(size.width, cy),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                            pathEffect = dashEffect,
                        )
                    }
                },
        )
        BasicText(
            text = label,
            style = AppTheme.typography.labelSm.tabular().copy(color = textColor),
        )
    }
}

/**
 * Chart 3: Slim 10dp 100% horizontal segmented pill strip with 2dp gaps between
 * category segments using the calm, desaturated CVD-safe 6-swatch palette.
 */
@Composable
fun CategorySegmentedStrip(
    items: List<CategoryBreakdownItem>,
    palette: List<Color> = spendCategoryPalette(),
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val totalMinor = remember(items) { items.sumOf { it.totalMinor.coerceAtLeast(0L) } }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .semantics {
                contentDescription = if (items.isEmpty() || totalMinor <= 0L) {
                    "Category breakdown strip, no spend recorded"
                } else {
                    "Category breakdown strip across ${items.size} categories"
                }
            }
            .drawWithCache {
                val radius = size.height / 2f
                val corner = CornerRadius(radius, radius)
                val gapPx = 2.dp.toPx()
                val clipPillPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            cornerRadius = corner,
                        ),
                    )
                }

                val nonZero = items.filter { it.totalMinor > 0L }
                val usableWidth = (size.width - gapPx * (nonZero.size - 1).coerceAtLeast(0))
                    .coerceAtLeast(0f)

                onDrawBehind {
                    drawRoundRect(
                        color = colors.bgSurface3,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = corner,
                    )

                    if (nonZero.isEmpty() || totalMinor <= 0L || palette.isEmpty()) return@onDrawBehind

                    clipPath(clipPillPath) {
                        var cursorX = 0f
                        nonZero.forEachIndexed { idx, item ->
                            val rawW = if (idx == nonZero.lastIndex) {
                                (size.width - cursorX).coerceAtLeast(0f)
                            } else {
                                (item.totalMinor.toFloat() / totalMinor.toFloat()) * usableWidth
                            }
                            if (rawW > 0f) {
                                drawRect(
                                    color = palette[idx % palette.size],
                                    topLeft = Offset(cursorX, 0f),
                                    size = Size(rawW, size.height),
                                )
                                cursorX += rawW + gapPx
                            }
                        }
                    }
                }
            },
    )
}

/**
 * Chart 4: Clean 6dp rounded horizontal bar track with proportional animated fill
 * drawn strictly in drawWithCache.
 */
@Composable
fun ProportionalHorizontalBar(
    fraction: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
    trackColor: Color = AppTheme.colors.bgSurface3,
) {
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current
    val animatedFractionState = animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = animationEngine.pages.contentFadeSpring.toComposeSpec(reducedMotion),
        label = "proportionalBarFill",
    )

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .drawWithCache {
                val radius = size.height / 2f
                val corner = CornerRadius(radius, radius)
                val clipPillPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            cornerRadius = corner,
                        ),
                    )
                }

                onDrawBehind {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = corner,
                    )
                    val currentFraction = animatedFractionState.value.coerceIn(0f, 1f)
                    if (currentFraction > 0.001f) {
                        val fillWidth = (currentFraction * size.width).coerceAtLeast(size.height)
                            .coerceAtMost(size.width)
                        clipPath(clipPillPath) {
                            drawRoundRect(
                                color = fillColor,
                                topLeft = Offset.Zero,
                                size = Size(fillWidth, size.height),
                                cornerRadius = corner,
                            )
                        }
                    }
                }
            },
    )
}

/**
 * Chart 5: 6-Month Comparison vertical columns against a dashed Monthly Budget reference
 * line, appending 45-degree diagonal-hatched caps atop operating bars when excluded large
 * purchases are toggled visible, plus tap-to-inspect monthly tabular readouts.
 */
@Composable
fun SixMonthComparisonChart(
    columns: List<SixMonthColumnItem>,
    includeExcluded: Boolean,
    currentMonthKey: String? = null,
    selectedMonthKey: String? = null,
    currency: CurrencyCode = CurrencyCode.CAD,
    onSelectMonth: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val animationEngine = LocalTuduAnimationEngine.current
    val reducedMotion = LocalTactileReducedMotion.current

    if (columns.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(AppTheme.shapes.subCard)
                .background(colors.bgSurfaceLow, AppTheme.shapes.subCard)
                .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "No 6-month history available yet",
                style = AppTheme.typography.bodySm.copy(color = colors.textMuted),
            )
        }
        return
    }

    val internalSelectedMonthState = remember(columns, currentMonthKey) {
        val defaultKey = currentMonthKey?.takeIf { key -> columns.any { it.monthKey == key } }
            ?: columns.last().monthKey
        mutableStateOf(defaultKey)
    }
    val activeMonthKey = selectedMonthKey ?: internalSelectedMonthState.value
    val activeMonthKeyState = rememberUpdatedState(activeMonthKey)
    val activeColumn = columns.firstOrNull { it.monthKey == activeMonthKey } ?: columns.last()

    val selectMonth: (String) -> Unit = { key ->
        internalSelectedMonthState.value = key
        onSelectMonth?.invoke(key)
    }
    val selectMonthState = rememberUpdatedState(selectMonth)

    val excludedCapProgressState = animateFloatAsState(
        targetValue = if (includeExcluded) 1f else 0f,
        animationSpec = animationEngine.lists.placementSpring.toComposeSpec(reducedMotion),
        label = "sixMonthExcludedCap",
    )

    val referenceBudgetMinor = remember(columns) {
        columns.lastOrNull { it.budgetMinor > 0L }?.budgetMinor ?: 0L
    }
    val yMaxMinor = remember(columns, includeExcluded, referenceBudgetMinor) {
        val maxCol = columns.maxOfOrNull { col ->
            if (includeExcluded) col.operatingSpendMinor + col.excludedSpendMinor
            else col.operatingSpendMinor
        } ?: 0L
        val peak = maxOf(referenceBudgetMinor, maxCol, 100L)
        ((peak * 116L) / 100L).coerceAtLeast(100L)
    }

    val budgetRatio = if (referenceBudgetMinor > 0L) {
        (referenceBudgetMinor.toFloat() / yMaxMinor.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Tabular selected-month tooltip readout strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AppTheme.shapes.subCard)
                .background(colors.bgSurfaceLow, AppTheme.shapes.subCard)
                .border(1.dp, colors.borderHairline, AppTheme.shapes.subCard)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val monthHeading = formatMonthYearLabel(activeColumn.monthKey)
            val opText = "$monthHeading · ${formatCadGrouped(activeColumn.operatingSpendMinor, currency = currency)}"
            BasicText(
                text = opText,
                style = AppTheme.typography.labelMd.tabular().copy(color = colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(8.dp))
            val detailText = when {
                activeColumn.excludedSpendMinor > 0L && includeExcluded ->
                    "+${formatCadGrouped(activeColumn.excludedSpendMinor, currency = currency)} excl."
                activeColumn.budgetMinor > 0L ->
                    "Cap ${formatCompactCad(activeColumn.budgetMinor, currency = currency)}"
                else -> "Operating"
            }
            val detailColor = when {
                activeColumn.excludedSpendMinor > 0L && includeExcluded -> colors.alertAccent
                activeColumn.budgetMinor > 0L && activeColumn.operatingSpendMinor > activeColumn.budgetMinor -> colors.alertAccent
                else -> colors.textSecondary
            }
            BasicText(
                text = detailText,
                style = AppTheme.typography.labelSm.tabular().copy(color = detailColor),
                maxLines = 1,
            )
        }

        // 6-Column Canvas + Floating Tabular Budget Reference Label
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp),
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(columns, currentMonthKey) {
                        detectTapGestures { offset ->
                            if (columns.isEmpty() || size.width <= 0) return@detectTapGestures
                            val idx = ((offset.x / size.width.toFloat()) * columns.size)
                                .toInt()
                                .coerceIn(0, columns.lastIndex)
                            selectMonthState.value(columns[idx].monthKey)
                        }
                    }
                    .drawWithCache {
                        val padTop = 18.dp.toPx()
                        val padBottom = 4.dp.toPx()
                        val plotHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
                        val plotBottom = size.height - padBottom
                        val maxBarWidthPx = 24.dp.toPx()
                        val topCornerPx = 6.dp.toPx()
                        val topCorner = CornerRadius(topCornerPx, topCornerPx)
                        val hatchStepPx = 5.dp.toPx()
                        val hatchStrokePx = 1.25.dp.toPx()
                        val dividerPx = 1.dp.toPx()
                        val minExcludedHeightPx = 4.dp.toPx()
                        val dashEffect = PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                            0f,
                        )
                        val budgetLineColor = colors.textMuted.copy(alpha = 0.60f)
                        val capOutlineStroke = Stroke(width = 1.dp.toPx())
                        val reusableClipPath = Path()

                        onDrawBehind {
                            val slotWidth = size.width / columns.size.toFloat()
                            val barWidth = minOf(maxBarWidthPx, slotWidth * 0.56f)
                            val capScale = excludedCapProgressState.value.coerceIn(0f, 1f)
                            val selectedKey = activeMonthKeyState.value

                            // Baseline hairline
                            drawLine(
                                color = colors.borderHairline,
                                start = Offset(0f, plotBottom),
                                end = Offset(size.width, plotBottom),
                                strokeWidth = dividerPx,
                            )

                            // Draw each vertical column
                            columns.forEachIndexed { idx, col ->
                                val centerX = slotWidth * (idx + 0.5f)
                                val barLeft = centerX - barWidth / 2f
                                val barRight = barLeft + barWidth

                                val opRatio = (col.operatingSpendMinor.coerceAtLeast(0L).toFloat() / yMaxMinor.toFloat())
                                    .coerceIn(0f, 1f)
                                val opHeight = if (col.operatingSpendMinor > 0L) {
                                    (opRatio * plotHeight).coerceAtLeast(3.dp.toPx())
                                } else {
                                    0f
                                }

                                val rawExcRatio = (col.excludedSpendMinor.coerceAtLeast(0L).toFloat() / yMaxMinor.toFloat())
                                    .coerceIn(0f, 1f)
                                val excHeight = if (col.excludedSpendMinor > 0L && capScale > 0.01f) {
                                    ((rawExcRatio * plotHeight).coerceAtLeast(minExcludedHeightPx) * capScale)
                                } else {
                                    0f
                                }

                                val totalHeight = (opHeight + excHeight).coerceAtMost(plotHeight)
                                if (totalHeight <= 0.5f) return@forEachIndexed

                                val totalTop = plotBottom - totalHeight
                                val opTop = (plotBottom - opHeight).coerceAtLeast(totalTop)
                                val isOverCap = col.budgetMinor > 0L && col.operatingSpendMinor > col.budgetMinor
                                val isSelected = col.monthKey == selectedKey
                                val baseColor = if (isOverCap) colors.financeOver else colors.financeSafe
                                val barColor = if (isSelected) baseColor else baseColor.copy(alpha = 0.68f)

                                reusableClipPath.reset()
                                reusableClipPath.addRoundRect(
                                    RoundRect(
                                        left = barLeft,
                                        top = totalTop,
                                        right = barRight,
                                        bottom = plotBottom,
                                        topLeftCornerRadius = topCorner,
                                        topRightCornerRadius = topCorner,
                                        bottomRightCornerRadius = CornerRadius.Zero,
                                        bottomLeftCornerRadius = CornerRadius.Zero,
                                    ),
                                )

                                clipPath(reusableClipPath) {
                                    if (opHeight > 0f) {
                                        drawRect(
                                            color = barColor,
                                            topLeft = Offset(barLeft, opTop),
                                            size = Size(barWidth, plotBottom - opTop),
                                        )
                                    }

                                    if (excHeight > 0.5f) {
                                        drawRect(
                                            color = colors.financeOverHatch,
                                            topLeft = Offset(barLeft, totalTop),
                                            size = Size(barWidth, opTop - totalTop),
                                        )
                                        clipRect(
                                            left = barLeft,
                                            top = totalTop,
                                            right = barRight,
                                            bottom = opTop,
                                        ) {
                                            drawDiagonalHatch(
                                                left = barLeft,
                                                top = totalTop,
                                                right = barRight,
                                                bottom = opTop,
                                                color = colors.financeOver,
                                                stepPx = hatchStepPx,
                                                strokeWidthPx = hatchStrokePx,
                                            )
                                        }
                                        drawLine(
                                            color = colors.financeOver,
                                            start = Offset(barLeft, opTop),
                                            end = Offset(barRight, opTop),
                                            strokeWidth = dividerPx,
                                        )
                                    }
                                }

                                if (excHeight > 0.5f) {
                                    drawPath(
                                        path = reusableClipPath,
                                        color = colors.financeOver.copy(alpha = 0.55f),
                                        style = capOutlineStroke,
                                    )
                                }
                            }

                            // Dashed horizontal Monthly Budget reference line
                            if (referenceBudgetMinor > 0L) {
                                val budgetY = plotBottom - budgetRatio * plotHeight
                                drawLine(
                                    color = budgetLineColor,
                                    start = Offset(0f, budgetY),
                                    end = Offset(size.width, budgetY),
                                    strokeWidth = 1.25.dp.toPx(),
                                    pathEffect = dashEffect,
                                )
                            }
                        }
                    },
            )

            if (referenceBudgetMinor > 0L) {
                BasicText(
                    text = formatCompactCad(referenceBudgetMinor, currency = currency),
                    style = AppTheme.typography.labelSm.tabular().copy(color = colors.textMuted),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val padTopPx = 18.dp.roundToPx()
                            val padBottomPx = 4.dp.roundToPx()
                            val totalPx = 136.dp.roundToPx()
                            val plotPx = (totalPx - padTopPx - padBottomPx).coerceAtLeast(1)
                            val budgetYPx = (totalPx - padBottomPx) - (budgetRatio * plotPx).roundToInt()
                            val labelY = (budgetYPx - 16.dp.roundToPx()).coerceIn(0, totalPx - 16.dp.roundToPx())
                            IntOffset(0, labelY)
                        },
                )
            }
        }

        // Tappable month labels row (Jul .. Dec)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            columns.forEach { col ->
                val isSelected = col.monthKey == activeMonthKey
                val label = formatMonthShort(col.monthKey)
                val interactionSource = remember(col.monthKey) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 32.dp)
                        .clip(AppTheme.shapes.pill)
                        .pillMotionFeedback(interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { selectMonth(col.monthKey) },
                        )
                        .semantics {
                            contentDescription = buildString {
                                append("${formatMonthYearLabel(col.monthKey)}, operating spend ${formatCadGrouped(col.operatingSpendMinor)}")
                                if (col.excludedSpendMinor > 0L) {
                                    append(", excluded spend ${formatCadGrouped(col.excludedSpendMinor)}")
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = label,
                        style = AppTheme.typography.labelSm.tabular().copy(
                            color = if (isSelected) colors.textPrimary else colors.textMuted,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Tiny 12x8dp 45-degree diagonal-hatched legend swatch for excluded large purchases.
 */
@Composable
internal fun HatchedLegendSwatch(
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    Spacer(
        modifier = modifier
            .size(width = 12.dp, height = 8.dp)
            .clip(AppTheme.shapes.segment)
            .drawWithCache {
                val hatchStepPx = 3.5.dp.toPx()
                val hatchStrokePx = 1.dp.toPx()
                val borderStroke = Stroke(width = 0.75.dp.toPx())
                onDrawBehind {
                    drawRect(color = colors.financeOverHatch)
                    drawDiagonalHatch(
                        left = 0f,
                        top = 0f,
                        right = size.width,
                        bottom = size.height,
                        color = colors.financeOver,
                        stepPx = hatchStepPx,
                        strokeWidthPx = hatchStrokePx,
                    )
                    drawRect(
                        color = colors.financeOver.copy(alpha = 0.65f),
                        style = borderStroke,
                    )
                }
            },
    )
}
