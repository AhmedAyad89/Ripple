package app.ripple.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.ui.LevelColors
import app.ripple.ui.LocalLevelColors
import kotlin.math.PI

/** The mark of a [level] that is the user's to choose. */
@Composable
fun LevelMark(level: Level, modifier: Modifier = Modifier) = LevelMark(DayLevel(level, isTapped = true), modifier)

/** A level's mark, or that of a day whose level is not known. */
@Composable
fun LevelMark(level: DayLevel?, modifier: Modifier = Modifier, size: Dp = 9.dp) {
    val colors = LocalLevelColors.current
    val unknown = MaterialTheme.colorScheme.outline
    Canvas(modifier.size(size)) { levelMark(level, center, size, colors, unknown) }
}

/**
 * Full, half or empty, so that a level can be told apart without its colour. What the user tapped has a solid edge and
 * a guess a dashed one. A day whose level is not known has a small dotted ring and never a blank, so that a gap can't
 * pass for a good day.
 */
fun DrawScope.levelMark(level: DayLevel?, at: Offset, size: Dp, colors: LevelColors, unknown: Color) {
    if (level == null) return ring(at, size * 0.7f, line = size * 0.09f, unknown, dashes = 6)
    val color = when (level.level) {
        Level.Fine -> colors.fine
        Level.Meh -> colors.meh
        Level.Bad -> colors.bad
    }
    val line = size * 0.16f
    ring(at, size, line, color, dashes = if (level.isTapped) null else 7)
    // Inside a dashed edge there is a gap, or the dashes would not show.
    val inside = if (level.isTapped) size.toPx() - line.toPx() else size.toPx() - line.toPx() * 3.4f
    val corner = at - Offset(inside / 2, inside / 2)
    when (level.level) {
        Level.Fine -> drawCircle(color, inside / 2, at)
        Level.Meh -> drawArc(color, startAngle = 90f, sweepAngle = 180f, useCenter = true, corner, Size(inside, inside))
        Level.Bad -> Unit
    }
}

private fun DrawScope.ring(at: Offset, size: Dp, line: Dp, color: Color, dashes: Int?) {
    val radius = (size.toPx() - line.toPx()) / 2
    val effect = dashes?.let {
        val step = (2 * PI * radius / it).toFloat()
        PathEffect.dashPathEffect(floatArrayOf(step * 0.6f, step * 0.4f))
    }
    drawCircle(color, radius, at, style = Stroke(line.toPx(), pathEffect = effect))
}
