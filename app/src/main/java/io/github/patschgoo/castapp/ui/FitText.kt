package io.github.patschgoo.castapp.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** Text that breaks only between words and shrinks (down to [min]) when one word is still too wide. */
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
    val max = LocalTextStyle.current.merge(style).fontSize.let { if (it.isUnspecified) 14.sp else it }
    Text(
        text, modifier, color = color, style = style, maxLines = maxLines, textAlign = textAlign,
        autoSize = WholeWordsAutoSize(min = min, max = max),
    )
}
