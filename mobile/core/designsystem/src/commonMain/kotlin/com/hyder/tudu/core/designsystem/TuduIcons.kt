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
                drawCircle(color = tint, radius = w * 0.18f, style = stroke)
                drawCircle(color = tint, radius = w * 0.35f, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.08f), Offset(w * 0.5f, h * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.84f), Offset(w * 0.5f, h * 0.92f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.16f, h * 0.5f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.84f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), strokeWidth = stroke.width, cap = StrokeCap.Round)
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
                drawArc(
                    color = tint,
                    startAngle = -140f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.68f, h * 0.16f), Offset(w * 0.82f, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.82f, h * 0.30f), Offset(w * 0.64f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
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
        }
    }
}
