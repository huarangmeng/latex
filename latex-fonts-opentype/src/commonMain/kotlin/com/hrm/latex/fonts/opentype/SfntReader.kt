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

internal fun fontRequire(condition: Boolean, message: String) {
    require(condition) { "Invalid or unsupported OpenType font: $message" }
}

/** 所有地址先在所属表内校验；无符号 32 位地址在收窄为 Int 之前保留为 Long。 */
internal class SfntReader private constructor(
    private val bytes: ByteArray,
    private val start: Int,
    val size: Int,
    val label: String,
) {
    constructor(bytes: ByteArray) : this(bytes, 0, bytes.size, "SFNT")

    fun check(offset: Int, length: Int) {
        fontRequire(offset >= 0 && length >= 0 && offset <= size && length <= size - offset,
            "$label: out-of-bounds range")
    }

    fun array(offset: Int, count: Long, stride: Int): Int {
        check(offset, 0)
        fontRequire(stride > 0 && count >= 0 && count <= (size - offset).toLong() / stride,
            "$label: truncated array")
        return count.toInt()
    }

    fun u16(offset: Int): Int {
        check(offset, 2)
        return ((bytes[start + offset].toInt() and 0xff) shl 8) or
            (bytes[start + offset + 1].toInt() and 0xff)
    }

    fun i16(offset: Int): Int = u16(offset).toShort().toInt()

    fun u32(offset: Int): Long {
        check(offset, 4)
        return (u16(offset).toLong() shl 16) or u16(offset + 2).toLong()
    }

    fun slice(offset: Long, length: Long, name: String = label): SfntReader {
        fontRequire(offset >= 0 && length >= 0 && offset <= size.toLong() && length <= size - offset,
            "$label: out-of-bounds $name")
        return SfntReader(bytes, start + offset.toInt(), length.toInt(), name)
    }

    fun tail(offset: Int, minimumOffset: Int, minimumSize: Int = 0): SfntReader {
        fontRequire(offset >= minimumOffset, "$label: offset points into header or records")
        check(offset, minimumSize)
        return slice(offset.toLong(), (size - offset).toLong())
    }
}

/** 限制重复引用产生的解析工作量，而不是只限制文件大小。 */
internal class FontReadBudget {
    private var remaining = 1_000_000

    fun consume(count: Int) {
        fontRequire(count >= 0 && count <= remaining, "record budget exceeded")
        remaining -= count
    }
}

internal class SfntTables(bytes: ByteArray) {
    private val tables: Map<Long, SfntReader>

    init {
        val file = SfntReader(bytes)
        file.check(0, 12)
        fontRequire(file.u32(0) == 0x00010000L || file.u32(0) == 0x4f54544fL,
            "expected a standalone TrueType/OpenType SFNT (not TTC/WOFF)")
        val count = file.u16(4)
        fontRequire(count in 1..4096, "table count exceeds limit")
        file.array(12, count.toLong(), 16)
        val directoryEnd = 12 + count * 16
        val entries = mutableMapOf<Long, SfntReader>()
        val ranges = mutableListOf<Pair<Long, Long>>()
        repeat(count) { index ->
            val record = 12 + index * 16
            val tag = file.u32(record)
            val offset = file.u32(record + 8)
            val length = file.u32(record + 12)
            fontRequire(offset % 4L == 0L && (length == 0L || offset >= directoryEnd),
                "table overlaps directory or is unaligned")
            fontRequire(tag !in entries, "duplicate table tag")
            entries[tag] = file.slice(offset, length, "table 0x${tag.toString(16)}")
            if (length > 0) ranges.add(offset to offset + length)
        }
        ranges.sortBy { it.first }
        for (index in 1 until ranges.size) {
            fontRequire(ranges[index - 1].second <= ranges[index].first, "overlapping SFNT tables")
        }
        tables = entries
    }

    fun optional(tag: String): SfntReader? {
        var value = 0L
        for (char in tag) value = (value shl 8) or char.code.toLong()
        return tables[value]
    }

    fun required(tag: String): SfntReader = requireNotNull(optional(tag)) {
        "Invalid or unsupported OpenType font: missing $tag table"
    }
}

/** Device/VariationIndex 的结构需要合法，但本版仅使用设计单位，不应用像素或可变轴修正。 */
internal fun mathValue(table: SfntReader, offset: Int, recordsEnd: Int): Int {
    val value = table.i16(offset)
    val deviceOffset = table.u16(offset + 2)
    if (deviceOffset != 0) {
        val device = table.tail(deviceOffset, recordsEnd, 6)
        val format = device.u16(4)
        if (format != 0x8000) {
            fontRequire(format in 1..3, "unknown Device format")
            val startSize = device.u16(0)
            val endSize = device.u16(2)
            fontRequire(startSize <= endSize, "invalid Device size range")
            val words = ((endSize - startSize + 1).toLong() * (1 shl format) + 15) / 16
            device.array(6, words, 2)
        }
    }
    return value
}
