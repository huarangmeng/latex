/*
 * Copyright (c) 2026 huarangmeng
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.hrm.latex.renderer.layout

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.model.HighlightRange
import com.hrm.latex.renderer.model.RenderContext
import kotlin.math.ceil

/** What a formula too large for a Compose layout shows, as a formula nested too deep does. */
private const val TOO_LARGE_MESSAGE = "Formula too large to lay out"

/** Characters of the source an error shows at most; fewer if even those do not fit. */
private const val MAX_SHOWN_SOURCE_LENGTH = 1_000

/**
 * Measures [children] for a Compose canvas, as [LatexRenderer.measure] does. A canvas too large
 * for Compose to lay out shows [source] as an error instead, in the error color, as a formula
 * nested too deep does, shortened until it fits: a long source on one line is too wide in turn.
 */
internal fun measureForLayout(
    source: String,
    children: List<LatexNode>,
    context: RenderContext,
    textMeasurer: TextMeasurer,
    density: Density,
    highlightRanges: List<HighlightRange> = emptyList(),
    layoutMap: LayoutMap? = null,
    cache: LayoutCache? = null
): LatexRenderResult {
    val result = LatexRenderer.measure(children, context, textMeasurer, density, highlightRanges, layoutMap, cache)
    if (result.fitsComposeLayout()) return result
    var shown = minOf(source.length, MAX_SHOWN_SOURCE_LENGTH)
    while (shown > 0) {
        layoutMap?.clear()
        val error = LatexRenderer.measure(listOf(sourceError(source, shown)), context, textMeasurer, density, emptyList(), layoutMap, cache)
        if (error.fitsComposeLayout()) return error
        shown /= 2
    }
    layoutMap?.clear()
    return LatexRenderer.measure(emptyList(), context, textMeasurer, density, emptyList(), layoutMap, cache)
}

private fun LatexRenderResult.fitsComposeLayout(): Boolean = fitsComposeLayout(canvasWidth, canvasHeight)

/**
 * Whether Compose can lay out a box of this size. [Constraints] pack all four bounds into one
 * Long, so one side can be at most 262,142 px, and less when the other side is large too; a
 * larger `Modifier.size` or inline-content placeholder throws while measuring.
 */
internal fun fitsComposeLayout(widthPx: Float, heightPx: Float): Boolean {
    if (widthPx.isNaN() || heightPx.isNaN()) return false
    val width = ceil(widthPx).toInt()
    val height = ceil(heightPx).toInt()
    if (width < 0 || height < 0 || width == Constraints.Infinity || height == Constraints.Infinity) return false
    // Returns the bounds unchanged exactly when Constraints can hold them.
    val fitted = Constraints.fitPrioritizingWidth(width, width, height, height)
    return fitted.maxWidth == width && fitted.maxHeight == height
}

/** The first [length] characters of [source] as an error, never splitting a surrogate pair. */
private fun sourceError(source: String, length: Int): LatexNode.Error {
    val end = if (length < source.length && source[length - 1].isHighSurrogate()) length - 1 else length
    val shown = if (end < source.length) source.substring(0, end) + "…" else source
    return LatexNode.Error(TOO_LARGE_MESSAGE, listOf(LatexNode.TextMode(shown)))
}
