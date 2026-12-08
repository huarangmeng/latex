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
): MathGlyphLayout? {
    if (glyphs == null || !fontSizePx.isFinite() || fontSizePx <= 0f ||
        !minimumHeightPx.isFinite() || minimumHeightPx < 0f ||
        codePoint !in 0..0x10ffff || codePoint in 0xd800..0xdfff
    ) return null
    val glyphId = glyphId(codePoint).takeIf { it != 0 } ?: return null
    val construction = variants(glyphId) ?: return null
    val scale = fontSizePx.toDouble() / unitsPerEm
    val axisHeightPx = (constants[OpenTypeMathConstant.AXIS_HEIGHT] * scale).toFloat()
    val variant = construction.variants
        .filter { it.advance * scale >= minimumHeightPx }
        .minByOrNull { it.advance }
    if (variant != null) {
        val glyph = glyphs.glyph(variant.glyphId, fontSizePx) ?: return null
        return verticalGlyphLayout(
            listOf(glyph), doubleArrayOf(0.0), scale, axisHeightPx,
            (italicCorrection(variant.glyphId) * scale).toFloat(),
        )
    }
    val assembly = construction.assembly ?: return null
    val plan = planVerticalGlyphAssembly(assembly, minConnectorOverlap, minimumHeightPx / scale) ?: return null
    val cache = mutableMapOf<Int, OpenTypeGlyph>()
    val resolved = plan.parts.map { part ->
        cache.getOrPut(part.glyphId) { glyphs.glyph(part.glyphId, fontSizePx) ?: return null }
    }
    return verticalGlyphLayout(
        resolved, plan.origins, scale, axisHeightPx, (assembly.italicCorrection * scale).toFloat(),
    )
}

/** parts 保持 MATH 的自底至顶顺序；origins 为同一水平原点下、向上的设计单位基线。 */
internal class OpenTypeVerticalAssemblyPlan(
    val parts: List<OpenTypeMathGlyphPart>,
    val origins: DoubleArray,
)

/** 仅规划设计单位，不解析轮廓、不缩放字形；非法连接或资源预算不足时使用调用方回退。 */
internal fun planVerticalGlyphAssembly(
    assembly: OpenTypeMathGlyphAssembly,
    minConnectorOverlap: Int,
    minimumHeight: Double,
): OpenTypeVerticalAssemblyPlan? {
    val parts = assembly.parts
    if (!minimumHeight.isFinite() || minimumHeight < 0.0 || minConnectorOverlap < 0 ||
        parts.isEmpty() || parts.size > MAX_ASSEMBLY_PARTS || parts.any {
            it.fullAdvance < 0 || it.startConnectorLength < 0 || it.endConnectorLength < 0
        }
    ) return null
    val extenderCount = parts.count { it.isExtender }
    val fixedCount = parts.size - extenderCount
    val growthPerRepeat = parts.filter { it.isExtender }.sumOf { it.fullAdvance.toDouble() - minConnectorOverlap }
    var budget = ASSEMBLY_PART_BUDGET
    for (repeats in 0..MAX_EXTENDER_REPEATS) {
        val count = fixedCount + extenderCount * repeats
        if (count > MAX_ASSEMBLY_PARTS || parts.size + count > budget) return null
        budget -= parts.size + count
        if (count == 0) continue
        val expanded = ArrayList<OpenTypeMathGlyphPart>(count)
        for (part in parts) repeat(if (part.isExtender) repeats else 1) { expanded.add(part) }
        val maxOverlaps = IntArray(count - 1)
        val fullAdvance = expanded.sumOf { it.fullAdvance.toDouble() }
        var minimumAdvance = fullAdvance
        val maximumAdvance = fullAdvance - minConnectorOverlap.toDouble() * (count - 1)
        var valid = true
        for (index in maxOverlaps.indices) {
            val lower = expanded[index]
            val upper = expanded[index + 1]
            // connector 可以超出自身 advance；限制实际重叠，避免相邻 part 倒退或反向覆盖。
            val overlap = minOf(
                lower.endConnectorLength, upper.startConnectorLength,
                minOf(lower.fullAdvance, upper.fullAdvance)
            )
            if (overlap < minConnectorOverlap) {
                valid = false
                break
            }
            maxOverlaps[index] = overlap
            minimumAdvance -= overlap
        }
        if (!valid) {
            // repeat=0 的直接连接可能无效，而插入 extender 后的连接有效。
            if (repeats == 0 && extenderCount > 0) continue
            return null
        }
        if (maximumAdvance < minimumHeight) {
            if (extenderCount == 0 || repeats > 0 && growthPerRepeat <= 0.0) return null
            continue
        }
        val overlapRange = maximumAdvance - minimumAdvance
        val compression = if (overlapRange == 0.0 || minimumHeight <= minimumAdvance) 1.0 else {
            // 留出双精度舍入余量，避免均匀重叠后略低于目标高度。
            ((maximumAdvance - minimumHeight) / overlapRange).coerceIn(0.0, 1.0) * (1.0 - 1e-12)
        }
        val origins = DoubleArray(count)
        for (index in maxOverlaps.indices) {
            val overlap = minConnectorOverlap + (maxOverlaps[index] - minConnectorOverlap) * compression
            origins[index + 1] = origins[index] + expanded[index].fullAdvance - overlap
        }
        return OpenTypeVerticalAssemblyPlan(expanded, origins)
    }
    return null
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

private const val MAX_EXTENDER_REPEATS = 1024
private const val MAX_ASSEMBLY_PARTS = 4096
private const val ASSEMBLY_PART_BUDGET = 1_048_576
