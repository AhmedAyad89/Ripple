package app.ripple.ui.overview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.BristolForm
import app.ripple.core.GlucoseDay
import app.ripple.core.Severity
import java.util.Locale

// What the week, the month and the day are drawn with.

/** The names of the lanes stand left of the drawing. */
val LaneNames = 68.dp

/** Text in the drawings grows only a little with the phone's font size, since the columns can't grow with it. */
@Composable
private fun chartDensity() = LocalDensity.current.let { Density(it.density, minOf(it.fontScale, 1.1f)) }

@Composable
fun rememberChartMeasurer(cacheSize: Int = 8): TextMeasurer {
    val fonts = LocalFontFamilyResolver.current
    val locales = LocalLocaleList.current
    val density = chartDensity()
    val direction = LocalLayoutDirection.current
    return remember(fonts, locales, density, direction, cacheSize) {
        TextMeasurer(fonts, locales, density, direction, cacheSize)
    }
}

/** A part of a card, with a [note] on how to read it, which goes to its own line when it doesn't fit. */
@Composable
fun SectionTitle(title: String, note: String? = null, isFirst: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (!isFirst) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant)
    // Read out as one, since the note alone lies under the columns that take the taps.
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics(mergeDescendants = true) { heading() },
        Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.Bottom
    ) {
        Text(title, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelLarge)
        if (note != null) Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** One row of a drawing. */
@Composable
fun Lane(name: String, height: Dp, draw: DrawScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalDensity provides chartDensity()) {
            Text(
                name,
                Modifier.width(LaneNames),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Canvas(Modifier.weight(1f).height(height), draw)
    }
}

/** Standing on the bottom, with its data end rounded. */
fun DrawScope.bar(x: Float, top: Float, bottom: Float, width: Dp, color: Color) = drawRoundRect(
    color,
    Offset(x - width.toPx() / 2, top),
    Size(width.toPx(), bottom - top),
    CornerRadius(minOf(3.dp, width / 2).toPx())
)

/** A symptom: the stronger, the taller. Stands on the lane's bottom. */
fun DrawScope.tick(x: Float, severity: Severity, color: Color) {
    val height = size.height * severity.strength / 3
    bar(x, size.height - height, size.height, 4.dp, color)
}

/** A bowel movement: a dot, or a ring when it was off form. */
fun DrawScope.movement(at: Offset, form: BristolForm, radius: Dp, color: Color) = if (form.isOff) {
    val line = 1.4.dp.toPx()
    drawCircle(color, radius.toPx() - line / 2, at, style = Stroke(line))
} else {
    drawCircle(color, radius.toPx(), at)
}

/**
 * Where each of [count] dots stands around the middle of its day, in steps: in the order they came, in rows of at most
 * [perRow].
 */
fun placesAround(count: Int, perRow: Int): List<Offset> = (0 until count).chunked(perRow).let { rows ->
    rows.flatMapIndexed { y, row ->
        row.indices.map { x -> Offset(x - (row.size - 1) / 2f, y - (rows.size - 1) / 2f) }
    }
}

/** Text with its middle at [x]. */
fun DrawScope.words(text: TextLayoutResult, x: Float, top: Float, color: Color) =
    drawText(text, color, Offset(x - text.size.width / 2f, top))

/** Names a [height] in the lane, to the left of it. */
fun DrawScope.nameBeside(text: TextLayoutResult, height: Float, color: Color) =
    drawText(text, color, Offset(-text.size.width - 6.dp.toPx(), height - text.size.height / 2f))

/** What the glucose drawing reaches from and to, in mmol/L: far enough for all [values], and never less than 3 to 10. */
fun glucoseScale(values: List<Float>): ClosedFloatingPointRange<Float> =
    minOf(3f, values.minOrNull() ?: 3f)..maxOf(10f, values.maxOrNull() ?: 10f)

fun DrawScope.heightOf(mmol: Float, scale: ClosedFloatingPointRange<Float>): Float =
    size.height * (1 - (mmol.coerceIn(scale) - scale.start) / (scale.endInclusive - scale.start))

/** For a screen reader. */
@Composable
fun GlucoseDay.inWords(): String = stringResource(R.string.glucose_mean, "%.1f".format(Locale.ROOT, mean))

/** From 3.9 to 7.8 mmol/L, named at both ends. */
fun DrawScope.glucoseTarget(
    scale: ClosedFloatingPointRange<Float>,
    measurer: TextMeasurer,
    style: TextStyle,
    band: Color,
    ink: Color
) {
    val top = heightOf(7.8f, scale)
    val bottom = heightOf(3.9f, scale)
    drawRect(band, Offset(0f, top), Size(size.width, bottom - top))
    nameBeside(measurer.measure("7.8", style), top, ink)
    nameBeside(measurer.measure("3.9", style), bottom, ink)
}
