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

/** gid 1..65534 对应 Plane 15 的 U+F0000..U+FFFFD；调用方另须校验 gid < font.glyphCount，且不绘制 gid 0。 */
internal fun glyphAccessCodePoint(gid: Int): Int {
    require(gid in 1..65534) { "Expected a glyph ID in 1..65534; glyph 0 must not be drawn" }
    return (0xf0000L + gid.toLong() - 1L).toInt()
}

/**
 * Android/HarfBuzz 单 glyph Path 访问副本，不供普通 Unicode 排版；返回字节须视为只读。
 * 输入应来自已校验的 [OpenTypeMathFont.copyFontBytes]；不修改输入或重新编号 glyph。
 *
 * 独立按 SFNT 目录及校验和规则改写，复核有界目录、表范围及字形计数，不解析轮廓。
 * 全量替换 cmap，移除 OT 的 GSUB/GPOS/GDEF、AAT 的 morx/mort/kerx/trak、kern 和失效的 DSIG。
 * 其余表仅 head 校验字段改变；这不是跨引擎的通用去 shaping 或轮廓安全认证。
 * 是否能加载、能提取 Path 仍由平台决定。
 */
internal fun createGlyphAccessFont(bytes: ByteArray): ByteArray {
    fontRequire(bytes.size.toLong() in 12L..MAX_GLYPH_ACCESS_INPUT_BYTES, "file must be between 12 bytes and 32 MiB")
    // SfntTables 校验签名、目录计数、重复 tag、对齐、所有表的范围和相互重叠，包括将删除的表。
    val validated = SfntTables(bytes)
    val head = validated.required("head")
    head.check(0, 54)
    fontRequire(head.u32(0) == 0x00010000L && head.u32(12) == 0x5f0f3cf5L, "invalid head header")
    val maxp = validated.required("maxp")
    val maxpVersion = maxp.u32(0)
    fontRequire(maxpVersion == 0x00005000L || maxpVersion == 0x00010000L, "unsupported maxp version")
    maxp.check(0, if (maxpVersion == 0x00010000L) 32 else 6)
    val glyphCount = maxp.u16(4)
    fontRequire(glyphCount > 0, "empty glyph set")
    validated.required("cmap")
    val cmap = glyphAccessCmap(glyphCount)
    val file = SfntReader(bytes)
    val entries = (0 until file.u16(4)).map { index ->
        val record = (12L + index.toLong() * 16L).toInt()
        val tag = file.u32(record)
        GlyphAccessTable(
            tag = tag,
            offset = file.u32(record + 8).toInt(),
            length = if (tag == CMAP_TAG) cmap.size else file.u32(record + 12).toInt(),
        )
    }.filter { it.tag !in GLYPH_ACCESS_REMOVED_TAGS }.sortedBy { it.tag }
    // searchRange 为 uint16；4096 张保留表需要 65536，无法表示。
    fontRequire(entries.size in 1..4095, "too many retained SFNT tables")
    val directoryEnd = 12L + entries.size.toLong() * 16L
    var size = directoryEnd
    for (entry in entries) {
        val paddedLength = (entry.length.toLong() + 3L) and -4L
        fontRequire(paddedLength <= MAX_GLYPH_ACCESS_OUTPUT_BYTES - size, "glyph access font exceeds size limit")
        size += paddedLength
    }
    val result = ByteArray(size.toInt())
    result.putU32(0, file.u32(0))
    result.putU16(4, entries.size)
    var searchPower = 1
    var entrySelector = 0
    while (searchPower * 2 <= entries.size) {
        searchPower *= 2
        entrySelector++
    }
    result.putU16(6, searchPower * 16)
    result.putU16(8, entrySelector)
    result.putU16(10, (entries.size - searchPower) * 16)
    var offset = directoryEnd
    var headOffset = 0
    entries.forEachIndexed { index, entry ->
        val destination = offset.toInt()
        if (entry.tag == CMAP_TAG) {
            cmap.copyInto(result, destination)
        } else {
            bytes.copyInto(result, destination, entry.offset, (entry.offset.toLong() + entry.length.toLong()).toInt())
        }
        if (entry.tag == HEAD_TAG) {
            headOffset = destination
            result.putU32(headOffset + 8, 0L)
        }
        val record = (12L + index.toLong() * 16L).toInt()
        result.putU32(record, entry.tag)
        result.putU32(record + 4, sfntChecksum(result, destination, entry.length))
        result.putU32(record + 8, offset)
        result.putU32(record + 12, entry.length.toLong())
        offset += (entry.length.toLong() + 3L) and -4L
    }
    // head 的目录 checksum 按 checkSumAdjustment = 0 计算，不在写入整文件补偿后重算。
    result.putU32(headOffset + 8, (0xb1b0afbaL - sfntChecksum(result, 0, result.size)) and 0xffffffffL)
    return result
}

private const val MAX_GLYPH_ACCESS_INPUT_BYTES = 32L * 1024L * 1024L
private const val MAX_GLYPH_ACCESS_OUTPUT_BYTES = MAX_GLYPH_ACCESS_INPUT_BYTES + 40L
private const val CMAP_TAG = 0x636d6170L
private const val HEAD_TAG = 0x68656164L
/**
 * HarfBuzz hb-ot-shape.cc/hb-aat-layout.cc：GSUB/GPOS 缺失不会关闭 AAT，morx 还会回退到 mort。
 * kerx/kern 负责定位，trak 独立调整 advance；ankr、feat、ltag 无独立应用路径，保持原样。
 * 依据 Apple TrueType RM06 的 morx/mort/kerx/trak 定义，而非仅关闭 OpenType feature。
 */
private val GLYPH_ACCESS_REMOVED_TAGS = setOf(
    0x47535542L, // GSUB
    0x47504f53L, // GPOS
    0x47444546L, // GDEF
    0x6d6f7278L, // morx
    0x6d6f7274L, // mort
    0x6b657278L, // kerx
    0x6b65726eL, // kern
    0x7472616bL, // trak
    0x44534947L, // DSIG
)

/** offset、length 已经 SfntTables 校验且受 32 MiB 输入上限约束，才收窄为 Int。 */
private data class GlyphAccessTable(val tag: Long, val offset: Int, val length: Int)

private fun glyphAccessCmap(glyphCount: Int): ByteArray {
    val hasGlyphs = glyphCount > 1
    return ByteArray(if (hasGlyphs) 40 else 28).also {
        it.putU16(2, 1)
        it.putU16(4, 3) // Windows Unicode full repertoire，仅一个 format 12 子表。
        it.putU16(6, 10)
        it.putU32(8, 12L)
        it.putU16(12, 12)
        it.putU32(16, it.size.toLong() - 12L)
        it.putU32(24, if (hasGlyphs) 1L else 0L)
        if (hasGlyphs) {
            it.putU32(28, glyphAccessCodePoint(1).toLong())
            it.putU32(32, glyphAccessCodePoint(glyphCount - 1).toLong())
            it.putU32(36, 1L)
        }
    }
}

private fun sfntChecksum(bytes: ByteArray, start: Int, length: Int): Long {
    SfntReader(bytes).check(start, length)
    val end = start + length
    var position = start
    // SFNT 校验和按 32 位回绕累加，避免 JS 对每个字节执行模拟 Long 运算。
    var sum = 0
    while (position <= end - 4) {
        val word = ((bytes[position].toInt() and 0xff) shl 24) or
            ((bytes[position + 1].toInt() and 0xff) shl 16) or
            ((bytes[position + 2].toInt() and 0xff) shl 8) or
            (bytes[position + 3].toInt() and 0xff)
        sum += word
        position += 4
    }
    var remainder = 0
    var shift = 24
    while (position < end) {
        remainder = remainder or ((bytes[position++].toInt() and 0xff) shl shift)
        shift -= 8
    }
    return (sum + remainder).toLong() and 0xffffffffL
}

private fun ByteArray.putU16(offset: Int, value: Int) {
    fontRequire(value in 0..0xffff, "SFNT uint16 overflow")
    this[offset] = (value ushr 8).toByte()
    this[offset + 1] = value.toByte()
}

private fun ByteArray.putU32(offset: Int, value: Long) {
    fontRequire(value in 0L..0xffffffffL, "SFNT uint32 overflow")
    putU16(offset, (value ushr 16).toInt())
    putU16(offset + 2, (value and 0xffffL).toInt())
}
