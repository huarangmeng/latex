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

/** Coverage 仅保存原始有界视图，不展开 format 2 的字形区间。 */
internal class GlyphCoverage(
    private val table: SfntReader,
    numGlyphs: Int,
    budget: FontReadBudget,
) {
    private val format = table.u16(0)
    private val count = table.u16(2)
    val glyphCount: Int

    init {
        fontRequire(format == 1 || format == 2, "unknown Coverage format")
        table.array(4, count.toLong(), if (format == 1) 2 else 6)
        budget.consume(count)
        var previous = -1
        var covered = 0
        repeat(count) { index ->
            val record = 4 + index * if (format == 1) 2 else 6
            val start = table.u16(record)
            val end = if (format == 1) start else table.u16(record + 2)
            fontRequire(start > previous && end >= start && end < numGlyphs,
                "unsorted, overlapping or invalid Coverage glyphs")
            if (format == 2) {
                fontRequire(table.u16(record + 4) == covered, "non-contiguous Coverage indices")
            }
            covered += end - start + 1
            previous = end
        }
        glyphCount = covered
    }

    fun indexOf(glyphId: Int): Int {
        var low = 0
        var high = count - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val record = 4 + middle * if (format == 1) 2 else 6
            val start = table.u16(record)
            val end = if (format == 1) start else table.u16(record + 2)
            when {
                glyphId < start -> high = middle - 1
                glyphId > end -> low = middle + 1
                else -> return if (format == 1) middle else table.u16(record + 4) + glyphId - start
            }
        }
        return -1
    }
}

internal interface UnicodeCmap {
    fun glyphId(codePoint: Int): Int
}

/** OpenType 要求选择一个 Unicode 子表；format 12 优先于 format 4，不混合映射。 */
internal fun readCmap(table: SfntReader, numGlyphs: Int, budget: FontReadBudget): UnicodeCmap {
    fontRequire(table.u16(0) == 0, "unsupported cmap version")
    val count = table.array(4, table.u16(2).toLong(), 8)
    fontRequire(count <= 4096, "too many cmap encodings")
    budget.consume(count)
    val recordsEnd = 4 + count * 8
    var selected: SfntReader? = null
    var selectedFormat = 0
    var bestRank = -1
    repeat(count) { index ->
        val record = 4 + index * 8
        val platform = table.u16(record)
        val encoding = table.u16(record + 2)
        val offset = table.u32(record + 4)
        fontRequire(offset >= recordsEnd && offset <= table.size - 2L, "invalid cmap subtable offset")
        val subtable = table.slice(offset, table.size - offset)
        val format = subtable.u16(0)
        val unicode = (platform == 0 && encoding in 0..4) ||
            (platform == 3 && (encoding == 1 || encoding == 10))
        if (unicode && (format == 4 || format == 12)) {
            val rank = (if (format == 12) 10 else 0) + (if (platform == 0) 1 else 0)
            if (rank > bestRank) {
                selected = subtable
                selectedFormat = format
                bestRank = rank
            }
        }
    }
    val chosen = requireNotNull(selected) { "Invalid or unsupported OpenType font: no Unicode cmap 4/12" }
    return if (selectedFormat == 12) Cmap12(chosen, numGlyphs, budget) else Cmap4(chosen, budget)
}

private class Cmap4(source: SfntReader, budget: FontReadBudget) : UnicodeCmap {
    private val table = source.slice(0, source.u16(2).toLong())
    private val count: Int
    private val starts: Int
    private val deltas: Int
    private val ranges: Int

    init {
        table.check(0, 16)
        fontRequire(table.size % 2 == 0 && table.u16(4) == 0, "invalid cmap 4 length/language")
        val twiceCount = table.u16(6)
        fontRequire(twiceCount > 0 && twiceCount % 2 == 0, "invalid cmap 4 segment count")
        count = twiceCount / 2
        table.array(16, count.toLong(), 8)
        budget.consume(count)
        starts = 16 + count * 2
        deltas = 16 + count * 4
        ranges = 16 + count * 6
        fontRequire(table.u16(14 + count * 2) == 0, "invalid cmap 4 reserved pad")
        var previousEnd = -1
        repeat(count) { index ->
            val start = table.u16(starts + index * 2)
            val end = table.u16(14 + index * 2)
            fontRequire(start > previousEnd && end >= start, "overlapping or unsorted cmap 4 segments")
            val rangeField = ranges + index * 2
            val offset = table.u16(rangeField)
            if (offset != 0) {
                fontRequire(offset % 2 == 0 && rangeField + offset >= 16 + count * 8,
                    "cmap 4 range offset points outside glyph array")
                table.array(rangeField + offset, (end - start + 1).toLong(), 2)
            }
            previousEnd = end
        }
        fontRequire(previousEnd == 0xffff && table.u16(starts + (count - 1) * 2) == 0xffff,
            "cmap 4 missing sentinel segment")
    }

    override fun glyphId(codePoint: Int): Int {
        if (codePoint > 0xffff) return 0
        var low = 0
        var high = count - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val start = table.u16(starts + middle * 2)
            val end = table.u16(14 + middle * 2)
            when {
                codePoint < start -> high = middle - 1
                codePoint > end -> low = middle + 1
                else -> {
                    val delta = table.i16(deltas + middle * 2)
                    val field = ranges + middle * 2
                    val offset = table.u16(field)
                    if (offset == 0) return (codePoint + delta) and 0xffff
                    val glyph = table.u16(field + offset + (codePoint - start) * 2)
                    return if (glyph == 0) 0 else (glyph + delta) and 0xffff
                }
            }
        }
        return 0
    }
}

private class Cmap12(source: SfntReader, numGlyphs: Int, budget: FontReadBudget) : UnicodeCmap {
    private val table = source.slice(0, source.u32(4))
    private val count: Int

    init {
        table.check(0, 16)
        fontRequire(table.u16(2) == 0 && table.u32(8) == 0L, "invalid cmap 12 reserved/language field")
        count = table.array(16, table.u32(12), 12)
        fontRequire(count <= 65_536, "too many cmap 12 groups")
        budget.consume(count)
        var previousEnd = -1L
        repeat(count) { index ->
            val record = 16 + index * 12
            val start = table.u32(record)
            val end = table.u32(record + 4)
            val glyph = table.u32(record + 8)
            fontRequire(start > previousEnd && end >= start && end <= 0x10ffffL,
                "invalid cmap 12 Unicode range")
            fontRequire(glyph + end - start < numGlyphs, "cmap 12 glyph exceeds maxp glyph count")
            previousEnd = end
        }
    }

    override fun glyphId(codePoint: Int): Int {
        var low = 0
        var high = count - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val record = 16 + middle * 12
            val start = table.u32(record).toInt()
            val end = table.u32(record + 4).toInt()
            when {
                codePoint < start -> high = middle - 1
                codePoint > end -> low = middle + 1
                else -> return table.u32(record + 8).toInt() + codePoint - start
            }
        }
        return 0
    }
}
