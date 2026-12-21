package com.hyder.tudu.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class TuduIconGlyph {
    TASKS,
    FOCUS,
    SPEND,
    SETTINGS,
    PLUS,
    MINUS,
    PAUSE,
    PLAY,
    PIN,
    CHEVRON_DOWN,
    CHEVRON_UP,
    CLOSE,
    CHECK,
    SYNC,
    FILTER,
    REPEAT,
    DRAG_HANDLE,
    EDIT,
    TRASH,
    CALENDAR,
    BELL,
    ARCHIVE,
    ARROW_RIGHT,
    SHIELD,
    CLOCK,
    INBOX,
    WALLET,
    SPLIT,
    MERGE,
    UNMERGE,
    EXCLUDE,
    UPLOAD,
    WARNING,
    TREND_UP,
    TREND_DOWN,
    INFO,
    RECEIPT,
    BANK,
    SAVINGS,
    ADD_GEOMETRIC,
    MODE_SWAP,
    HELP_QUESTION,
    MENU,
    ADD_CARD,
    SUBDIRECTORY_ARROW,
    TAG,
    DOWNLOAD,
    USER,
    SLIDERS,
    PALETTE,
    CHEVRON_RIGHT,
    CHEVRON_LEFT,
    ARROW_LEFT,
    TUNE,
    CHEVRONS_UP_DOWN,
}

/**
 * Minimal institutional vector glyphs rendered directly with Compose Canvas.
 * Zero dependency on material-icons-extended.
 */
@Composable
fun TuduIcon(
    glyph: TuduIconGlyph,
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val semanticsMod = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        modifier
    }

    Canvas(modifier = semanticsMod.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            TuduIconGlyph.TASKS -> {
                drawCircle(color = tint, radius = w * 0.38f, style = stroke)
                val check = Path().apply {
                    moveTo(w * 0.33f, h * 0.51f)
                    lineTo(w * 0.46f, h * 0.64f)
                    lineTo(w * 0.69f, h * 0.39f)
                }
                drawPath(check, color = tint, style = stroke)
            }
            TuduIconGlyph.FOCUS -> {
                drawCircle(color = tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.55f), style = stroke)
                drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.5f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.65f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.SPEND -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.24f),
                    size = Size(w * 0.72f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), strokeWidth = stroke.width)
                drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.68f, h * 0.59f))
            }
            TuduIconGlyph.SETTINGS -> {
                // Minimal 2-bar sliders/tune icon with opposing circular knobs
                val knobR = w * 0.10f
                // Top bar (knob right)
                drawLine(tint, Offset(w * 0.16f, h * 0.34f), Offset(w * 0.56f, h * 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.76f, h * 0.34f), Offset(w * 0.84f, h * 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = knobR, center = Offset(w * 0.66f, h * 0.34f), style = stroke)
                // Bottom bar (knob left)
                drawLine(tint, Offset(w * 0.16f, h * 0.66f), Offset(w * 0.24f, h * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.44f, h * 0.66f), Offset(w * 0.84f, h * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = knobR, center = Offset(w * 0.34f, h * 0.66f), style = stroke)
            }
            TuduIconGlyph.PLUS -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.5f, h * 0.8f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.MINUS -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.5f), Offset(w * 0.78f, h * 0.5f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.PAUSE -> {
                drawLine(tint, Offset(w * 0.36f, h * 0.24f), Offset(w * 0.36f, h * 0.76f), strokeWidth = w * 0.13f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.64f, h * 0.24f), Offset(w * 0.64f, h * 0.76f), strokeWidth = w * 0.13f, cap = StrokeCap.Round)
            }
            TuduIconGlyph.PLAY -> {
                val tri = Path().apply {
                    moveTo(w * 0.32f, h * 0.22f)
                    lineTo(w * 0.78f, h * 0.5f)
                    lineTo(w * 0.32f, h * 0.78f)
                    close()
                }
                drawPath(tri, color = tint)
            }
            TuduIconGlyph.PIN -> {
                val p = Path().apply {
                    moveTo(w * 0.34f, h * 0.22f)
                    lineTo(w * 0.66f, h * 0.22f)
                    lineTo(w * 0.58f, h * 0.54f)
                    lineTo(w * 0.72f, h * 0.62f)
                    lineTo(w * 0.28f, h * 0.62f)
                    lineTo(w * 0.42f, h * 0.54f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.62f), Offset(w * 0.5f, h * 0.86f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.CHEVRON_DOWN -> {
                val chev = Path().apply {
                    moveTo(w * 0.24f, h * 0.38f)
                    lineTo(w * 0.5f, h * 0.64f)
                    lineTo(w * 0.76f, h * 0.38f)
                }
                drawPath(chev, color = tint, style = stroke)
            }
            TuduIconGlyph.CHEVRON_UP -> {
                val chev = Path().apply {
                    moveTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.5f, h * 0.36f)
                    lineTo(w * 0.76f, h * 0.62f)
                }
                drawPath(chev, color = tint, style = stroke)
            }
            TuduIconGlyph.CLOSE -> {
                drawLine(tint, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.CHECK -> {
                val check = Path().apply {
                    moveTo(w * 0.22f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.72f)
                    lineTo(w * 0.78f, h * 0.30f)
                }
                drawPath(check, color = tint, style = stroke)
            }
            TuduIconGlyph.SYNC -> {
                // Balanced dual-arc refresh/sync icon: two opposing 135° arcs with symmetric arrowheads
                val arcTopLeft = Offset(w * 0.18f, h * 0.18f)
                val arcSize = Size(w * 0.64f, h * 0.64f)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val radius = w * 0.32f
                val wingLen = w * 0.155f

                // Top arc: -160° -> -25° (135° sweep, ends top-right)
                drawArc(
                    color = tint,
                    startAngle = -160f,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = stroke,
                )
                // Bottom arc: +20° -> +155° (135° sweep, ends bottom-left)
                drawArc(
                    color = tint,
                    startAngle = 20f,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = stroke,
                )

                fun drawSymmetricArrowhead(endAngleDeg: Double) {
                    val endRad = endAngleDeg * PI / 180.0
                    val tipX = cx + (radius * cos(endRad)).toFloat()
                    val tipY = cy + (radius * sin(endRad)).toFloat()
                    // Backward from clockwise tangent is endAngle - 90°
                    val backDeg = endAngleDeg - 90.0
                    val w1Rad = (backDeg - 40.0) * PI / 180.0
                    val w2Rad = (backDeg + 40.0) * PI / 180.0
                    val head = Path().apply {
                        moveTo(tipX + (wingLen * cos(w1Rad)).toFloat(), tipY + (wingLen * sin(w1Rad)).toFloat())
                        lineTo(tipX, tipY)
                        lineTo(tipX + (wingLen * cos(w2Rad)).toFloat(), tipY + (wingLen * sin(w2Rad)).toFloat())
                    }
                    drawPath(head, color = tint, style = stroke)
                }

                drawSymmetricArrowhead(-25.0)
                drawSymmetricArrowhead(155.0)
            }
            TuduIconGlyph.FILTER -> {
                drawLine(tint, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.34f, h * 0.30f))
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.66f, h * 0.50f))
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.42f, h * 0.70f))
            }
            TuduIconGlyph.REPEAT -> {
                val top = Path().apply {
                    moveTo(w * 0.22f, h * 0.44f)
                    lineTo(w * 0.22f, h * 0.30f)
                    lineTo(w * 0.76f, h * 0.30f)
                }
                drawPath(top, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.66f, h * 0.20f), Offset(w * 0.78f, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.66f, h * 0.40f), Offset(w * 0.78f, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val bot = Path().apply {
                    moveTo(w * 0.78f, h * 0.56f)
                    lineTo(w * 0.78f, h * 0.70f)
                    lineTo(w * 0.24f, h * 0.70f)
                }
                drawPath(bot, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.60f), Offset(w * 0.22f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.80f), Offset(w * 0.22f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.DRAG_HANDLE -> {
                val r = w * 0.065f
                val xs = listOf(w * 0.36f, w * 0.64f)
                val ys = listOf(h * 0.26f, h * 0.50f, h * 0.74f)
                for (x in xs) {
                    for (y in ys) {
                        drawCircle(color = tint, radius = r, center = Offset(x, y))
                    }
                }
            }
            TuduIconGlyph.EDIT -> {
                val p = Path().apply {
                    moveTo(w * 0.22f, h * 0.78f)
                    lineTo(w * 0.28f, h * 0.58f)
                    lineTo(w * 0.66f, h * 0.20f)
                    lineTo(w * 0.80f, h * 0.34f)
                    lineTo(w * 0.42f, h * 0.72f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            TuduIconGlyph.TRASH -> {
                drawLine(tint, Offset(w * 0.20f, h * 0.26f), Offset(w * 0.80f, h * 0.26f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.26f, h * 0.26f),
                    size = Size(w * 0.48f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.42f, h * 0.40f), Offset(w * 0.42f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.58f, h * 0.40f), Offset(w * 0.58f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.CALENDAR -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.24f),
                    size = Size(w * 0.68f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.16f, h * 0.42f), Offset(w * 0.84f, h * 0.42f), strokeWidth = stroke.width)
                drawLine(tint, Offset(w * 0.34f, h * 0.14f), Offset(w * 0.34f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.66f, h * 0.14f), Offset(w * 0.66f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.BELL -> {
                val bell = Path().apply {
                    moveTo(w * 0.24f, h * 0.68f)
                    lineTo(w * 0.76f, h * 0.68f)
                    lineTo(w * 0.70f, h * 0.46f)
                    cubicTo(w * 0.70f, h * 0.24f, w * 0.30f, h * 0.24f, w * 0.30f, h * 0.46f)
                    close()
                }
                drawPath(bell, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.42f, h * 0.80f), Offset(w * 0.58f, h * 0.80f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.ARCHIVE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.20f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.38f),
                    size = Size(w * 0.60f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.38f, h * 0.54f), Offset(w * 0.62f, h * 0.54f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.ARROW_RIGHT -> {
                drawLine(tint, Offset(w * 0.20f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.56f, h * 0.28f), Offset(w * 0.78f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.56f, h * 0.72f), Offset(w * 0.78f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.SHIELD -> {
                val shield = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.80f, h * 0.26f)
                    lineTo(w * 0.76f, h * 0.58f)
                    lineTo(w * 0.50f, h * 0.86f)
                    lineTo(w * 0.24f, h * 0.58f)
                    lineTo(w * 0.20f, h * 0.26f)
                    close()
                }
                drawPath(shield, color = tint, style = stroke)
            }
            TuduIconGlyph.CLOCK -> {
                drawCircle(color = tint, radius = w * 0.36f, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.66f, h * 0.58f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.INBOX -> {
                val tray = Path().apply {
                    moveTo(w * 0.16f, h * 0.56f)
                    lineTo(w * 0.16f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.56f)
                }
                drawPath(tray, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.60f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.34f, h * 0.44f)
                    lineTo(w * 0.50f, h * 0.60f)
                    lineTo(w * 0.66f, h * 0.44f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }
            TuduIconGlyph.WALLET -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.24f),
                    size = Size(w * 0.72f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.58f, h * 0.43f),
                    size = Size(w * 0.28f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    style = stroke,
                )
                drawCircle(color = tint, radius = w * 0.045f, center = Offset(w * 0.68f, h * 0.52f))
            }
            TuduIconGlyph.SPLIT -> {
                val leftBranch = Path().apply {
                    moveTo(w * 0.50f, h * 0.84f)
                    lineTo(w * 0.50f, h * 0.52f)
                    lineTo(w * 0.24f, h * 0.24f)
                }
                drawPath(leftBranch, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.76f, h * 0.24f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val leftHead = Path().apply {
                    moveTo(w * 0.24f, h * 0.40f)
                    lineTo(w * 0.24f, h * 0.24f)
                    lineTo(w * 0.40f, h * 0.24f)
                }
                drawPath(leftHead, color = tint, style = stroke)
                val rightHead = Path().apply {
                    moveTo(w * 0.60f, h * 0.24f)
                    lineTo(w * 0.76f, h * 0.24f)
                    lineTo(w * 0.76f, h * 0.40f)
                }
                drawPath(rightHead, color = tint, style = stroke)
            }
            TuduIconGlyph.MERGE -> {
                val leftIn = Path().apply {
                    moveTo(w * 0.24f, h * 0.20f)
                    lineTo(w * 0.50f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.82f)
                }
                drawPath(leftIn, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.76f, h * 0.20f), Offset(w * 0.50f, h * 0.48f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(w * 0.36f, h * 0.68f)
                    lineTo(w * 0.50f, h * 0.82f)
                    lineTo(w * 0.64f, h * 0.68f)
                }
                drawPath(head, color = tint, style = stroke)
            }
            TuduIconGlyph.UNMERGE -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.84f), Offset(w * 0.50f, h * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.40f, h * 0.50f), Offset(w * 0.20f, h * 0.24f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.60f, h * 0.50f), Offset(w * 0.80f, h * 0.24f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val leftHead = Path().apply {
                    moveTo(w * 0.20f, h * 0.40f)
                    lineTo(w * 0.20f, h * 0.24f)
                    lineTo(w * 0.36f, h * 0.24f)
                }
                drawPath(leftHead, color = tint, style = stroke)
                val rightHead = Path().apply {
                    moveTo(w * 0.64f, h * 0.24f)
                    lineTo(w * 0.80f, h * 0.24f)
                    lineTo(w * 0.80f, h * 0.40f)
                }
                drawPath(rightHead, color = tint, style = stroke)
            }
            TuduIconGlyph.EXCLUDE -> {
                drawCircle(color = tint, radius = w * 0.36f, style = stroke)
                drawLine(tint, Offset(w * 0.25f, h * 0.25f), Offset(w * 0.75f, h * 0.75f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.UPLOAD -> {
                val tray = Path().apply {
                    moveTo(w * 0.16f, h * 0.56f)
                    lineTo(w * 0.16f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.56f)
                }
                drawPath(tray, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.62f), Offset(w * 0.50f, h * 0.18f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.34f, h * 0.34f)
                    lineTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.66f, h * 0.34f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }
            TuduIconGlyph.WARNING -> {
                val tri = Path().apply {
                    moveTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.80f)
                    lineTo(w * 0.14f, h * 0.80f)
                    close()
                }
                drawPath(tri, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.38f), Offset(w * 0.50f, h * 0.56f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.68f))
            }
            TuduIconGlyph.TREND_UP -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.78f), Offset(w * 0.50f, h * 0.22f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.44f), Offset(w * 0.50f, h * 0.22f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.44f), Offset(w * 0.50f, h * 0.22f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.TREND_DOWN -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.56f), Offset(w * 0.50f, h * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.56f), Offset(w * 0.50f, h * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.INFO -> {
                drawCircle(color = tint, radius = w * 0.36f, style = stroke)
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.34f))
                drawLine(tint, Offset(w * 0.50f, h * 0.48f), Offset(w * 0.50f, h * 0.68f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.RECEIPT -> {
                val receipt = Path().apply {
                    moveTo(w * 0.22f, h * 0.16f)
                    lineTo(w * 0.78f, h * 0.16f)
                    lineTo(w * 0.78f, h * 0.84f)
                    lineTo(w * 0.64f, h * 0.74f)
                    lineTo(w * 0.50f, h * 0.84f)
                    lineTo(w * 0.36f, h * 0.74f)
                    lineTo(w * 0.22f, h * 0.84f)
                    close()
                }
                drawPath(receipt, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.36f, h * 0.38f), Offset(w * 0.64f, h * 0.38f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.36f, h * 0.54f), Offset(w * 0.56f, h * 0.54f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.BANK -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.34f)
                    lineTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.34f)
                    close()
                }
                drawPath(roof, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.26f, h * 0.44f), Offset(w * 0.26f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.44f), Offset(w * 0.50f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.44f), Offset(w * 0.74f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.14f, h * 0.82f), Offset(w * 0.86f, h * 0.82f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.SAVINGS -> {
                drawOval(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.18f),
                    size = Size(w * 0.60f, h * 0.22f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.20f, h * 0.36f),
                    size = Size(w * 0.60f, h * 0.22f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.20f, h * 0.54f),
                    size = Size(w * 0.60f, h * 0.22f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.20f, h * 0.29f), Offset(w * 0.20f, h * 0.65f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, h * 0.29f), Offset(w * 0.80f, h * 0.65f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.ADD_GEOMETRIC -> {
                // Two interlocking rounded squares sharing an inner corner overlap
                val corner = CornerRadius(w * 0.11f, w * 0.11f)
                val sqSize = Size(w * 0.48f, h * 0.48f)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.36f),
                    size = sqSize,
                    cornerRadius = corner,
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.36f, h * 0.16f),
                    size = sqSize,
                    cornerRadius = corner,
                    style = stroke,
                )
            }
            TuduIconGlyph.MODE_SWAP -> {
                // Top right-pointing arrow
                drawLine(tint, Offset(w * 0.20f, h * 0.34f), Offset(w * 0.80f, h * 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val rightHead = Path().apply {
                    moveTo(w * 0.64f, h * 0.20f)
                    lineTo(w * 0.80f, h * 0.34f)
                    lineTo(w * 0.64f, h * 0.48f)
                }
                drawPath(rightHead, color = tint, style = stroke)
                // Bottom left-pointing arrow
                drawLine(tint, Offset(w * 0.80f, h * 0.66f), Offset(w * 0.20f, h * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val leftHead = Path().apply {
                    moveTo(w * 0.36f, h * 0.52f)
                    lineTo(w * 0.20f, h * 0.66f)
                    lineTo(w * 0.36f, h * 0.80f)
                }
                drawPath(leftHead, color = tint, style = stroke)
            }
            TuduIconGlyph.HELP_QUESTION -> {
                drawArc(
                    color = tint,
                    startAngle = -165f,
                    sweepAngle = 255f,
                    useCenter = false,
                    topLeft = Offset(w * 0.31f, h * 0.18f),
                    size = Size(w * 0.38f, h * 0.36f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.50f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.78f))
            }
            TuduIconGlyph.MENU -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.ADD_CARD -> {
                // Card outline with open bottom-right corner for inline + glyph
                val card = Path().apply {
                    moveTo(w * 0.52f, h * 0.72f)
                    lineTo(w * 0.20f, h * 0.72f)
                    quadraticTo(w * 0.12f, h * 0.72f, w * 0.12f, h * 0.64f)
                    lineTo(w * 0.12f, h * 0.30f)
                    quadraticTo(w * 0.12f, h * 0.22f, w * 0.20f, h * 0.22f)
                    lineTo(w * 0.76f, h * 0.22f)
                    quadraticTo(w * 0.84f, h * 0.22f, w * 0.84f, h * 0.30f)
                    lineTo(w * 0.84f, h * 0.52f)
                }
                drawPath(card, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.12f, h * 0.39f), Offset(w * 0.84f, h * 0.39f), strokeWidth = stroke.width)
                // Plus badge at bottom-right
                drawLine(tint, Offset(w * 0.74f, h * 0.60f), Offset(w * 0.74f, h * 0.86f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.61f, h * 0.73f), Offset(w * 0.87f, h * 0.73f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.SUBDIRECTORY_ARROW -> {
                val elbow = Path().apply {
                    moveTo(w * 0.24f, h * 0.20f)
                    lineTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.78f, h * 0.62f)
                }
                drawPath(elbow, color = tint, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.60f, h * 0.44f)
                    lineTo(w * 0.78f, h * 0.62f)
                    lineTo(w * 0.60f, h * 0.80f)
                }
                drawPath(head, color = tint, style = stroke)
            }
            TuduIconGlyph.TAG -> {
                val tag = Path().apply {
                    moveTo(w * 0.20f, h * 0.20f)
                    lineTo(w * 0.48f, h * 0.20f)
                    lineTo(w * 0.82f, h * 0.54f)
                    lineTo(w * 0.54f, h * 0.82f)
                    lineTo(w * 0.20f, h * 0.48f)
                    close()
                }
                drawPath(tag, color = tint, style = stroke)
                drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.35f, h * 0.35f))
            }
            TuduIconGlyph.DOWNLOAD -> {
                val tray = Path().apply {
                    moveTo(w * 0.16f, h * 0.58f)
                    lineTo(w * 0.16f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.80f)
                    lineTo(w * 0.84f, h * 0.58f)
                }
                drawPath(tray, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.18f), Offset(w * 0.50f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(w * 0.34f, h * 0.46f)
                    lineTo(w * 0.50f, h * 0.62f)
                    lineTo(w * 0.66f, h * 0.46f)
                }
                drawPath(head, color = tint, style = stroke)
            }
            TuduIconGlyph.USER -> {
                drawCircle(color = tint, radius = w * 0.16f, center = Offset(w * 0.50f, h * 0.34f), style = stroke)
                val shoulders = Path().apply {
                    moveTo(w * 0.20f, h * 0.82f)
                    cubicTo(w * 0.22f, h * 0.60f, w * 0.78f, h * 0.60f, w * 0.80f, h * 0.82f)
                }
                drawPath(shoulders, color = tint, style = stroke)
            }
            TuduIconGlyph.SLIDERS -> {
                val knobR = w * 0.08f
                // Top track (knob left)
                drawLine(tint, Offset(w * 0.16f, h * 0.26f), Offset(w * 0.26f, h * 0.26f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.26f), Offset(w * 0.84f, h * 0.26f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = knobR, center = Offset(w * 0.34f, h * 0.26f), style = stroke)
                // Middle track (knob right)
                drawLine(tint, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.58f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = knobR, center = Offset(w * 0.66f, h * 0.50f), style = stroke)
                // Bottom track (knob center)
                drawLine(tint, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.38f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.54f, h * 0.74f), Offset(w * 0.84f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = knobR, center = Offset(w * 0.46f, h * 0.74f), style = stroke)
            }
            TuduIconGlyph.PALETTE -> {
                drawArc(
                    color = tint,
                    startAngle = 95f,
                    sweepAngle = 295f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = stroke,
                )
                val notch = Path().apply {
                    moveTo(w * 0.84f, h * 0.58f)
                    quadraticTo(w * 0.64f, h * 0.58f, w * 0.62f, h * 0.72f)
                    quadraticTo(w * 0.60f, h * 0.84f, w * 0.46f, h * 0.86f)
                }
                drawPath(notch, color = tint, style = stroke)
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.36f, h * 0.42f))
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.32f))
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.66f, h * 0.40f))
            }
            TuduIconGlyph.CHEVRON_RIGHT -> {
                val chev = Path().apply {
                    moveTo(w * 0.38f, h * 0.24f)
                    lineTo(w * 0.64f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.76f)
                }
                drawPath(chev, color = tint, style = stroke)
            }
            TuduIconGlyph.CHEVRON_LEFT -> {
                val chev = Path().apply {
                    moveTo(w * 0.62f, h * 0.24f)
                    lineTo(w * 0.36f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.76f)
                }
                drawPath(chev, color = tint, style = stroke)
            }
            TuduIconGlyph.ARROW_LEFT -> {
                drawLine(tint, Offset(w * 0.80f, h * 0.50f), Offset(w * 0.22f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.44f, h * 0.28f), Offset(w * 0.22f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.44f, h * 0.72f), Offset(w * 0.22f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.TUNE -> {
                // 3 horizontal bars with crisp vertical tick sliders
                drawLine(tint, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.84f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.64f, h * 0.18f), Offset(w * 0.64f, h * 0.38f), strokeWidth = stroke.width, cap = StrokeCap.Round)

                drawLine(tint, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.34f, h * 0.60f), strokeWidth = stroke.width, cap = StrokeCap.Round)

                drawLine(tint, Offset(w * 0.16f, h * 0.72f), Offset(w * 0.84f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.58f, h * 0.62f), Offset(w * 0.58f, h * 0.82f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            TuduIconGlyph.CHEVRONS_UP_DOWN -> {
                val up = Path().apply {
                    moveTo(w * 0.30f, h * 0.40f)
                    lineTo(w * 0.50f, h * 0.20f)
                    lineTo(w * 0.70f, h * 0.40f)
                }
                drawPath(up, color = tint, style = stroke)
                val down = Path().apply {
                    moveTo(w * 0.30f, h * 0.60f)
                    lineTo(w * 0.50f, h * 0.80f)
                    lineTo(w * 0.70f, h * 0.60f)
                }
                drawPath(down, color = tint, style = stroke)
            }
        }
    }
}
