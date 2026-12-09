package io.github.patschgoo.castapp.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.sp

/*
 * Text that never splits a word in the middle (4.14.0). Android breaks a word that is wider than
 * its space anywhere, e.g. "Einstellunge|n" in a narrow tab with German or a large font. These
 * sizes are found by laying the text out for real (the same font, size and weight it is drawn
 * with), not by guessing from the number of letters or measuring with another font.
 */

/** True when [r] breaks a line between two letters, i.e. in the middle of a word. */
fun TextLayoutResult.splitsAWord(): Boolean {
    val text = layoutInput.text.text
    for (line in 0 until lineCount - 1) {
        val end = getLineEnd(line)
        if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return true
    }
    return false
}

private fun TextLayoutResult.fits(): Boolean = !didOverflowWidth && !didOverflowHeight && !splitsAWord()

private fun TextAutoSizeLayoutScope.largestFit(constraints: Constraints, text: AnnotatedString, min: TextUnit, max: TextUnit, step: TextUnit): TextUnit {
    var size = max.value
    while (size > min.value) {
        if (performLayout(constraints, text, size.sp).fits()) return size.sp
        size -= step.value
    }
    return min
}

/**
 * Auto size that keeps words whole: the largest size from [max] down to [min] at which the text
 * fits in its lines without splitting a word. Lines still break between words.
 */
class WholeWordsAutoSize(private val min: TextUnit = 9.sp, private val max: TextUnit, private val step: TextUnit = 0.5.sp) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit =
        largestFit(constraints, text, min, max, step)

    override fun equals(other: Any?) = other is WholeWordsAutoSize && other.min == min && other.max == max && other.step == step
    override fun hashCode() = (min.hashCode() * 31 + max.hashCode()) * 31 + step.hashCode()
}

/**
 * Text that breaks only between words and gets smaller (down to [min]) when a word is still too
 * wide. It lays itself out with [rememberTextMeasurer] in exactly the style it draws (the same
 * font, size and weight), for every width it is offered, also when a row asks for its intrinsic
 * height first (Material's segmented buttons do), so the size it picks is the size it draws.
 */
@Composable
fun WholeWordsFitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 2,
    min: TextUnit = 9.sp,
    textAlign: TextAlign? = null,
) {
    val merged = LocalTextStyle.current.merge(style).let { if (textAlign != null) it.copy(textAlign = textAlign) else it }
    val max = merged.fontSize.let { if (it.isUnspecified) 14.sp else it }
    val ink = color.takeOrElse { merged.color.takeOrElse { LocalContentColor.current } }
    // [min] is the smallest size as it looks at the normal font size: with a larger font a label may
    // go down to the same size on screen, so one long word still fits ("Anmeldung" at 200 %).
    val floor = (min.value / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).sp
    val measurer = rememberTextMeasurer()
    val drawn = remember { mutableStateOf<TextLayoutResult?>(null) }
    fun fit(width: Int): TextLayoutResult {
        var size = max.value
        var last: TextLayoutResult? = null
        while (true) {
            val r = measurer.measure(
                text, merged.copy(fontSize = size.sp), maxLines = maxLines, softWrap = true,
                constraints = Constraints(maxWidth = width.coerceAtLeast(0)),
            )
            last = r
            if (!r.didOverflowWidth && !r.multiParagraph.didExceedMaxLines && !r.splitsAWord()) return r
            if (size - 0.5f < floor.value) return last
            size -= 0.5f
        }
    }
    val policy = remember(text, merged, maxLines, floor) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val width = if (constraints.hasBoundedWidth) constraints.maxWidth
                else measurer.measure(text, merged, maxLines = 1, softWrap = false).size.width
                val r = fit(width)
                drawn.value = r
                val w = if (textAlign != null && constraints.hasBoundedWidth) constraints.maxWidth else r.size.width
                return layout(constraints.constrainWidth(w), constraints.constrainHeight(r.size.height)) {}
            }
            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = fit(width).size.height
            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = fit(width).size.height
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                measurer.measure(text, merged, maxLines = 1, softWrap = false).size.width
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                text.split(Regex("\\s+")).maxOfOrNull { measurer.measure(it, merged.copy(fontSize = floor), maxLines = 1, softWrap = false).size.width } ?: 0
        }
    }
    Layout(
        modifier
            .semantics { this.text = AnnotatedString(text) }
            .drawBehind {
                val r = drawn.value ?: return@drawBehind
                drawText(r, color = ink, topLeft = androidx.compose.ui.geometry.Offset(0f, (size.height - r.size.height) / 2f))
            },
        policy,
    )
}
