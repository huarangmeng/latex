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

import com.hrm.latex.renderer.font.MathKernCorner

internal class MathTable(table: SfntReader, private val numGlyphs: Int, budget: FontReadBudget) {
    val minorVersion: Int
    val constants: OpenTypeMathConstants
    private val italics: GlyphValues?
    private val accents: GlyphValues?
    private val extendedShapes: GlyphCoverage?
    private val kerns: MathKerns?
    private val variants: MathVariants

    init {
        table.check(0, 10)
        fontRequire(table.u16(0) == 1, "unsupported MATH major version (expected 1.x)")
        minorVersion = table.u16(2)
        val recordsEnd = 8 + OpenTypeMathConstant.entries.size * 4
        val values = table.tail(table.u16(4), 10, recordsEnd + 2)
        budget.consume(OpenTypeMathConstant.entries.size)
        constants = OpenTypeMathConstants(
            scriptPercentScaleDown = values.i16(0),
            scriptScriptPercentScaleDown = values.i16(2),
            delimitedSubFormulaMinHeight = values.u16(4),
            displayOperatorMinHeight = values.u16(6),
            radicalDegreeBottomRaisePercent = values.i16(recordsEnd),
            values = IntArray(OpenTypeMathConstant.entries.size) {
                mathValue(values, 8 + it * 4, recordsEnd + 2)
            },
        )
        val glyphInfo = table.tail(table.u16(6), 10, 8)
        italics = glyphValues(glyphInfo, glyphInfo.u16(0), budget)
        accents = glyphValues(glyphInfo, glyphInfo.u16(2), budget)
        extendedShapes = glyphInfo.u16(4).takeIf { it != 0 }?.let {
            GlyphCoverage(glyphInfo.tail(it, 8, 4), numGlyphs, budget)
        }
        kerns = glyphInfo.u16(6).takeIf { it != 0 }?.let {
            MathKerns(glyphInfo.tail(it, 8, 4), numGlyphs, budget)
        }
        variants = MathVariants(table.tail(table.u16(8), 10, 10), numGlyphs, budget)
    }

    fun mathKern(glyphId: Int, corner: MathKernCorner, height: Float): Int =
        kerns?.value(glyphId, corner, height) ?: 0
    fun italicCorrection(glyphId: Int): Int = italics?.value(glyphId) ?: 0
    fun topAccentAttachment(glyphId: Int): Int? = accents?.value(glyphId)
    fun isExtendedShape(glyphId: Int): Boolean = (extendedShapes?.indexOf(glyphId) ?: -1) >= 0
    val minConnectorOverlap: Int get() = variants.minConnectorOverlap
    fun construction(glyphId: Int, vertical: Boolean): OpenTypeMathGlyphConstruction? =
        variants.construction(glyphId, vertical)

    private fun glyphValues(parent: SfntReader, offset: Int, budget: FontReadBudget): GlyphValues? {
        if (offset == 0) return null
        val table = parent.tail(offset, 8, 4)
        val count = table.array(4, table.u16(2).toLong(), 4)
        budget.consume(count)
        val recordsEnd = 4 + count * 4
        val coverage = GlyphCoverage(table.tail(table.u16(0), recordsEnd, 4), numGlyphs, budget)
        fontRequire(coverage.glyphCount == count, "MATH coverage/value count mismatch")
        return GlyphValues(coverage, IntArray(count) { mathValue(table, 4 + it * 4, recordsEnd) })
    }

}

private class MathKerns(private val table: SfntReader, numGlyphs: Int, budget: FontReadBudget) {
    private val coverage: GlyphCoverage
    private val recordsEnd: Int

    init {
        val count = table.array(4, table.u16(2).toLong(), 8)
        budget.consume(count)
        recordsEnd = 4 + count * 8
        coverage = GlyphCoverage(table.tail(table.u16(0), recordsEnd, 4), numGlyphs, budget)
        fontRequire(coverage.glyphCount == count, "MathKern coverage/count mismatch")
        val visited = mutableSetOf<Int>()
        repeat(count * 4) { index ->
            val offset = table.u16(4 + index * 2)
            if (offset != 0 && visited.add(offset)) {
                val kern = table.tail(offset, recordsEnd, 2)
                val heightCount = kern.u16(0)
                val valueCount = kern.array(2, heightCount.toLong() * 2 + 1, 4)
                budget.consume(valueCount)
                val end = 2 + valueCount * 4
                var previousHeight = Int.MIN_VALUE
                repeat(valueCount) { valueIndex ->
                    val value = mathValue(kern, 2 + valueIndex * 4, end)
                    if (valueIndex < heightCount) {
                        fontRequire(value > previousHeight, "unsorted MathKern correction heights")
                        previousHeight = value
                    }
                }
            }
        }
    }

    fun value(glyphId: Int, corner: MathKernCorner, height: Float): Int {
        val index = coverage.indexOf(glyphId)
        if (index < 0) return 0
        val offset = table.u16(4 + index * 8 + corner.ordinal * 2)
        if (offset == 0) return 0
        val kern = table.tail(offset, recordsEnd, 2)
        val count = kern.u16(0)
        var low = 0
        var high = count
        // Upper bound: equality selects the range AFTER the correction height.
        while (low < high) {
            val mid = (low + high) ushr 1
            if (height < kern.i16(2 + mid * 4)) high = mid else low = mid + 1
        }
        return kern.i16(2 + (count + low) * 4)
    }
}

private class GlyphValues(private val coverage: GlyphCoverage, private val values: IntArray) {
    fun value(glyphId: Int): Int? = coverage.indexOf(glyphId).takeIf { it >= 0 }?.let { values[it] }
}

private class MathVariants(
    private val table: SfntReader,
    private val numGlyphs: Int,
    budget: FontReadBudget,
) {
    val minConnectorOverlap = table.u16(0)
    private val verticalCount = table.u16(6)
    private val horizontalCount = table.u16(8)
    private val vertical: GlyphCoverage?
    private val horizontal: GlyphCoverage?
    private val recordsEnd: Int

    init {
        val count = table.array(10, verticalCount.toLong() + horizontalCount, 2)
        budget.consume(count)
        recordsEnd = 10 + count * 2
        vertical = coverage(table.u16(2), verticalCount, budget)
        horizontal = coverage(table.u16(4), horizontalCount, budget)
        val visited = mutableSetOf<Int>()
        repeat(count) { index ->
            val offset = table.u16(10 + index * 2)
            val construction = table.tail(offset, recordsEnd, 4)
            if (visited.add(offset)) readConstruction(construction, budget, collect = false)
        }
    }

    private fun coverage(offset: Int, count: Int, budget: FontReadBudget): GlyphCoverage? {
        if (offset == 0) {
            fontRequire(count == 0, "missing MathVariants coverage")
            return null
        }
        val coverage = GlyphCoverage(table.tail(offset, recordsEnd, 4), numGlyphs, budget)
        fontRequire(coverage.glyphCount == count, "MathVariants coverage/count mismatch")
        return coverage
    }

    fun construction(glyphId: Int, isVertical: Boolean): OpenTypeMathGlyphConstruction? {
        val coverage = if (isVertical) vertical else horizontal
        val index = coverage?.indexOf(glyphId) ?: return null
        if (index < 0) return null
        val record = if (isVertical) index else verticalCount + index
        val construction = table.tail(table.u16(10 + record * 2), recordsEnd, 4)
        return readConstruction(construction, FontReadBudget(), collect = true)
    }

    private fun readConstruction(
        construction: SfntReader,
        budget: FontReadBudget,
        collect: Boolean,
    ): OpenTypeMathGlyphConstruction? {
        val count = construction.array(4, construction.u16(2).toLong(), 4)
        fontRequire(count <= 4096, "too many variants for a glyph")
        budget.consume(count)
        val end = 4 + count * 4
        val variants = if (collect) ArrayList<OpenTypeMathVariant>(count) else null
        repeat(count) { index ->
            val record = 4 + index * 4
            val glyph = construction.u16(record)
            fontRequire(glyph < numGlyphs, "invalid variant glyph ID")
            variants?.add(OpenTypeMathVariant(glyph, construction.u16(record + 2)))
        }
        val assemblyOffset = construction.u16(0)
        var assembly: OpenTypeMathGlyphAssembly? = null
        if (assemblyOffset != 0) {
            val source = construction.tail(assemblyOffset, end, 6)
            val partCount = source.array(6, source.u16(4).toLong(), 10)
            fontRequire(partCount in 1..4096, "invalid or excessive assembly part count")
            budget.consume(partCount)
            val italicCorrection = mathValue(source, 0, 6 + partCount * 10)
            val parts = if (collect) ArrayList<OpenTypeMathGlyphPart>(partCount) else null
            repeat(partCount) { index ->
                val record = 6 + index * 10
                val glyph = source.u16(record)
                val start = source.u16(record + 2)
                val finish = source.u16(record + 4)
                val advance = source.u16(record + 6)
                val flags = source.u16(record + 8)
                // 规范只要求 glyph ID 有效、partFlags 保留位为 0；connector 长度可大于 fullAdvance
                // （如 STIX 的 horizontal assembly），是否可用由规划阶段按重叠算法判断并回退。
                fontRequire(glyph < numGlyphs && (flags and 0xfffe) == 0,
                    "invalid assembly glyph or flags")
                parts?.add(OpenTypeMathGlyphPart(glyph, start, finish, advance, flags and 1 != 0))
            }
            if (parts != null) assembly = OpenTypeMathGlyphAssembly(italicCorrection, parts)
        }
        return variants?.let { OpenTypeMathGlyphConstruction(it, assembly) }
    }
}
