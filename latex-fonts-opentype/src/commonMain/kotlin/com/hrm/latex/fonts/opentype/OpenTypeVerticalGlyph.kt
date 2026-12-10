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

package com.hrm.latex.fonts.opentype

import com.hrm.latex.renderer.font.MathGlyphLayout

internal fun OpenTypeMathFont.stretchVerticalGlyph(
    glyphs: OpenTypeGlyphSource?,
    codePoint: Int,
    fontSizePx: Float,
    minimumHeightPx: Float,
    preferLargestVariant: Boolean = false,
): MathGlyphLayout? {
    if (glyphs == null || !fontSizePx.isFinite() || fontSizePx <= 0f ||
        !minimumHeightPx.isFinite() || minimumHeightPx < 0f ||
        codePoint !in 0..0x10ffff || codePoint in 0xd800..0xdfff
    ) return null
    val glyphId = glyphId(codePoint).takeIf { it != 0 } ?: return null
    val construction = variants(glyphId) ?: return null
    val scale = fontSizePx.toDouble() / unitsPerEm
    val axisHeightPx = (constants[OpenTypeMathConstant.AXIS_HEIGHT] * scale).toFloat()
    fun prepareAssembly(): MathGlyphLayout? {
        val assembly = construction.assembly ?: return null
        val plan = planGlyphAssembly(assembly, minConnectorOverlap, minimumHeightPx / scale) ?: return null
        val cache = mutableMapOf<Int, OpenTypeGlyph>()
        val resolved = plan.parts.map { part ->
            cache.getOrPut(part.glyphId) { glyphs.glyph(part.glyphId, fontSizePx) ?: return null }
        }
        return verticalGlyphLayout(
            resolved, plan.origins, scale, axisHeightPx, (assembly.italicCorrection * scale).toFloat(),
        )
    }

    val variant = construction.variants
        .filter { it.advance * scale >= minimumHeightPx }
        .minByOrNull { it.advance } ?: run {
        prepareAssembly()?.let { return it }
        if (!preferLargestVariant) return null
        construction.variants.filter { it.glyphId != glyphId }.maxByOrNull { it.advance } ?: return null
    }
    val glyph = glyphs.glyph(variant.glyphId, fontSizePx) ?: return null
    return verticalGlyphLayout(
        listOf(glyph), doubleArrayOf(0.0), scale, axisHeightPx,
        (italicCorrection(variant.glyphId) * scale).toFloat(),
    )
}

private fun verticalGlyphLayout(
    glyphs: List<OpenTypeGlyph>,
    origins: DoubleArray,
    scale: Double,
    axisHeightPx: Float,
    italicCorrectionPx: Float,
): MathGlyphLayout? {
    if (!axisHeightPx.isFinite() || !italicCorrectionPx.isFinite()) return null
    var left = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    val offsets = FloatArray(glyphs.size)
    for ((index, glyph) in glyphs.withIndex()) {
        val bounds = glyph.inkBounds
        if (!glyph.advancePx.isFinite() || glyph.advancePx < 0f ||
            !bounds.left.isFinite() || !bounds.top.isFinite() ||
            !bounds.right.isFinite() || !bounds.bottom.isFinite() || bounds.isEmpty
        ) return null
        val offset = (origins[index] * scale).toFloat()
        if (!offset.isFinite()) return null
        offsets[index] = offset
        left = minOf(left, bounds.left)
        right = maxOf(right, bounds.right, glyph.advancePx)
        top = minOf(top, bounds.top - offset)
        bottom = maxOf(bottom, bounds.bottom - offset)
    }
    val width = right - left
    val height = bottom - top
    val baseline = maxOf(0f, height / 2f + axisHeightPx)
    if (!width.isFinite() || width <= 0f || !height.isFinite() || height <= 0f || !baseline.isFinite()) return null
    return MathGlyphLayout(width, height, baseline, italicCorrectionPx) { color, x, y ->
        for ((index, glyph) in glyphs.withIndex()) {
            glyph.draw(this, color, x - left, y - top - offsets[index])
        }
    }
}
