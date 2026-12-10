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

import androidx.compose.ui.geometry.Rect
import com.hrm.latex.renderer.font.MathHorizontalGlyphLayout

internal fun OpenTypeMathFont.stretchHorizontalGlyph(
    glyphs: OpenTypeGlyphSource?,
    codePoint: Int,
    fontSizePx: Float,
    minimumWidthPx: Float,
): MathHorizontalGlyphLayout? {
    if (glyphs == null || !fontSizePx.isFinite() || fontSizePx <= 0f ||
        !minimumWidthPx.isFinite() || minimumWidthPx < 0f ||
        codePoint !in 0..0x10ffff || codePoint in 0xd800..0xdfff
    ) return null
    val glyphId = glyphId(codePoint).takeIf { it != 0 } ?: return null
    val construction = variants(glyphId, vertical = false) ?: return null
    val scale = fontSizePx.toDouble() / unitsPerEm
    val variant = construction.variants
        .filter { it.advance * scale >= minimumWidthPx }
        .minByOrNull { it.advance }
    if (variant != null) {
        val glyph = glyphs.glyph(variant.glyphId, fontSizePx) ?: return null
        val attachment = topAccentAttachment(variant.glyphId)?.let { (it * scale).toFloat() }
            ?: (glyph.advancePx / 2f)
        return horizontalGlyphLayout(listOf(glyph), doubleArrayOf(0.0), scale, glyph.advancePx, attachment)
    }
    val assembly = construction.assembly ?: return null
    val plan = planGlyphAssembly(assembly, minConnectorOverlap, minimumWidthPx / scale) ?: return null
    val cache = mutableMapOf<Int, OpenTypeGlyph>()
    val resolved = plan.parts.map { part ->
        cache.getOrPut(part.glyphId) { glyphs.glyph(part.glyphId, fontSizePx) ?: return null }
    }
    val advance = ((plan.origins.last() + plan.parts.last().fullAdvance) * scale).toFloat()
    return horizontalGlyphLayout(resolved, plan.origins, scale, advance, advance / 2f)
}

/** 横向 parts 自左至右共用原始基线；仅平移真实路径，不旋转纵向部件或拉伸普通字形。 */
private fun horizontalGlyphLayout(
    glyphs: List<OpenTypeGlyph>,
    origins: DoubleArray,
    scale: Double,
    advancePx: Float,
    attachmentPx: Float,
): MathHorizontalGlyphLayout? {
    if (!advancePx.isFinite() || advancePx < 0f || !attachmentPx.isFinite()) return null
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
        left = minOf(left, bounds.left + offset)
        right = maxOf(right, bounds.right + offset)
        top = minOf(top, bounds.top)
        bottom = maxOf(bottom, bounds.bottom)
    }
    val bounds = Rect(left, top, right, bottom)
    if (!left.isFinite() || !right.isFinite() ||
        !(maxOf(advancePx, right) - minOf(0f, left)).isFinite() || !bounds.height.isFinite()
    ) return null
    return MathHorizontalGlyphLayout(advancePx, bounds, attachmentPx) { color, x, y ->
        for ((index, glyph) in glyphs.withIndex()) {
            glyph.draw(this, color, x + offsets[index], y)
        }
    }
}
