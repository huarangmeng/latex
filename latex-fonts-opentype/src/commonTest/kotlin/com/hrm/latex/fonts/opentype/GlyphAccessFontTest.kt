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

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class GlyphAccessFontTest {
    @Test
    fun replacesAFormat4OnlyCmapWithoutMutatingTheFontOrInputCopy() {
        val original = accessFixture()
        val snapshot = original.copyOf()
        val font = OpenTypeMathFont(original)
        val input = font.withFontBytes { it.copyOf() }
        val access: ByteArray = createGlyphAccessFont(input)
        assertNotSame(input, access)
        assertContentEquals(snapshot, input)
        assertContentEquals(snapshot, original)
        font.withFontBytes { assertContentEquals(snapshot, it) }
        assertEquals(1, font.glyphId('A'.code))
        assertEquals(0, font.glyphId(0xf0000))

        input.fill(0)
        val derived = OpenTypeMathFont(access)
        assertEquals(font.glyphCount, derived.glyphCount)
        for (gid in 1 until font.glyphCount) {
            assertEquals(0xf0000 + gid - 1, glyphAccessCodePoint(gid))
            assertEquals(gid, derived.glyphId(glyphAccessCodePoint(gid)))
        }
        assertEquals(0, derived.glyphId('A'.code))
        assertEquals(0, derived.glyphId(0xeffff))
        assertEquals(0, derived.glyphId(glyphAccessCodePoint(font.glyphCount)))
        access.fill(0)
        assertContentEquals(snapshot, original)
        font.withFontBytes { assertContentEquals(snapshot, it) }
        assertEquals(1, font.glyphId('A'.code))
    }

    @Test
    fun preservesTrueTypeAndCffPayloadsButRemovesShapingAndSignatureTables() {
        val removed = listOf("GSUB", "GPOS", "GDEF", "morx", "mort", "kerx", "kern", "trak", "DSIG")
        // 保留无独立 HarfBuzz 应用路径的 AAT 表及原有元数据/度量表，不作跨引擎裁剪。
        val retained = listOf("ankr", "feat", "ltag", "bsln", "just", "prop", "opbd", "STAT", "vhea", "vmtx", "VORG")
        for (signature in listOf(0x00010000L, 0x4f54544fL)) {
            val input = accessFixture(signature = signature, extra = (removed + retained).mapIndexed { index, tag ->
                tag to ByteArray(index + 1) { (index + 10).toByte() }
            })
            val output = createGlyphAccessFont(input)
            assertEquals(signature, SfntReader(output).u32(0))
            val before = accessRecords(input)
            val after = accessRecords(output)
            assertEquals(before.keys - removed.toSet(), after.keys)
            for (tag in after.keys - setOf("cmap", "head")) {
                assertContentEquals(accessTable(input, tag), accessTable(output, tag), tag)
            }
            val originalHead = accessTable(input, "head").also { it.write32(8, 0L) }
            val derivedHead = accessTable(output, "head").also { it.write32(8, 0L) }
            assertContentEquals(originalHead, derivedHead)
            assertContentEquals(accessTable(input, "MATH"), accessTable(output, "MATH"))
            assertTrue(if (signature == 0x00010000L) "glyf" in after && "loca" in after else "CFF " in after)
        }
    }

    @Test
    fun removesAatTablesEvenWithoutOtLayoutAndStillValidatesTheirRanges() {
        val base = accessFixture()
        val expected = createGlyphAccessFont(base)
        for (tag in listOf("morx", "mort", "kerx", "trak")) {
            // 单独出现也删除：不依赖 GSUB/GPOS、其他 AAT 表或表内容是否可被平台接受。
            val input = accessFixture(extra = listOf(tag to byteArrayOf(1, 2, 3, 4)))
            val snapshot = input.copyOf()
            assertContentEquals(expected, createGlyphAccessFont(input), tag)
            assertContentEquals(snapshot, input, tag)
            val records = accessRecords(input)
            for (badOffset in listOf(0xfffffffcL, records.getValue("head").offset.toLong())) {
                val malformed = input.copyOf().also {
                    it.write32(records.getValue(tag).record + 8, badOffset)
                }
                assertFailsWith<IllegalArgumentException>(tag) { createGlyphAccessFont(malformed) }
            }
        }
    }

    @Test
    fun writesSortedAlignedDirectoryZeroPaddingAndSfntChecksums() {
        val input = accessFixture(extra = listOf("TEST" to byteArrayOf(0xff.toByte(), 0x80.toByte(), 7)))
        val output = createGlyphAccessFont(input)
        val file = SfntReader(output)
        val records = accessRecords(output)
        assertEquals(12, records.size)
        assertEquals(records.size, file.u16(4))
        assertEquals(128, file.u16(6))
        assertEquals(3, file.u16(8))
        assertEquals(64, file.u16(10))
        assertEquals(records.keys.sorted(), records.keys.toList())
        assertEquals(0, output.size % 4)
        var end = 12 + records.size * 16
        for ((tag, record) in records) {
            assertEquals(end, record.offset, tag)
            assertEquals(0, record.offset % 4, tag)
            val data = accessTable(output, tag)
            if (tag == "head") data.write32(8, 0L)
            assertEquals(accessChecksum(data), record.checksum, tag)
            end = record.offset + (record.length + 3) / 4 * 4
            for (padding in record.offset + record.length until end) {
                assertEquals(0, output[padding].toInt(), "$tag padding")
            }
        }
        assertEquals(output.size, end)
        assertEquals(0xb1b0afbaL, accessChecksum(output))
        val headOffset = records.getValue("head").offset
        val adjustment = file.u32(headOffset + 8)
        val zeroed = output.copyOf().also { it.write32(headOffset + 8, 0L) }
        assertEquals((0xb1b0afbaL - accessChecksum(zeroed)) and 0xffffffffL, adjustment)
    }

    @Test
    fun format12MapsEveryNonzeroGlyphAtTheMaximumCountWithoutNoncharacters() {
        val access = createGlyphAccessFont(accessFixture(glyphCount = 65535))
        val table = SfntReader(accessTable(access, "cmap"))
        assertEquals(40, table.size)
        assertEquals(0, table.u16(0))
        assertEquals(1, table.u16(2))
        assertEquals(3, table.u16(4))
        assertEquals(10, table.u16(6))
        assertEquals(12L, table.u32(8))
        assertEquals(12, table.u16(12))
        assertEquals(0, table.u16(14))
        assertEquals(28L, table.u32(16))
        assertEquals(0L, table.u32(20))
        assertEquals(1L, table.u32(24))
        assertEquals(0xf0000L, table.u32(28))
        assertEquals(0xffffdL, table.u32(32))
        assertEquals(1L, table.u32(36))
        assertEquals(65534, 0xffffd - 0xf0000 + 1)
        assertEquals(65535, SfntReader(accessTable(access, "maxp")).u16(4))
        val cmap = readCmap(table, 65535, FontReadBudget())
        for (gid in 1..65534) {
            val codePoint = glyphAccessCodePoint(gid)
            assertEquals(0xf0000 + gid - 1, codePoint)
            assertEquals(gid, cmap.glyphId(codePoint))
        }
        assertEquals(0xffffd, glyphAccessCodePoint(65534))
        for (codePoint in listOf(0, 'A'.code, 0xeffff, 0xffffe, 0xfffff, 0x100000)) {
            assertEquals(0, cmap.glyphId(codePoint))
        }
        for (gid in listOf(Int.MIN_VALUE, -1, 0, 65535, 65536, Int.MAX_VALUE)) {
            assertFailsWith<IllegalArgumentException> { glyphAccessCodePoint(gid) }
        }
    }

    @Test
    fun supportsNotdefOnlyAndOneDrawableGlyphWithoutAnInvalidCmapGroup() {
        val notdef = createGlyphAccessFont(accessFixture(glyphCount = 1, mapA = false))
        val empty = SfntReader(accessTable(notdef, "cmap"))
        assertEquals(1, SfntReader(accessTable(notdef, "maxp")).u16(4))
        assertEquals(28, empty.size)
        assertEquals(16L, empty.u32(16))
        assertEquals(0L, empty.u32(24))
        assertEquals(0, readCmap(empty, 1, FontReadBudget()).glyphId(glyphAccessCodePoint(1)))
        val one = createGlyphAccessFont(accessFixture(glyphCount = 2))
        val cmap = readCmap(SfntReader(accessTable(one, "cmap")), 2, FontReadBudget())
        assertEquals(2, SfntReader(accessTable(one, "maxp")).u16(4))
        assertEquals(0xf0000, glyphAccessCodePoint(1))
        assertEquals(1, cmap.glyphId(glyphAccessCodePoint(1)))
        assertEquals(0, cmap.glyphId(glyphAccessCodePoint(2)))
    }

    @Test
    fun rejectsMalformedOffsetsOverlapsCountsAndRequiredHeadersBeforeCopying() {
        val mutations: List<Pair<String, (ByteArray) -> Unit>> = listOf(
            "collection signature" to { it.write32(0, 0x74746366L) },
            "empty directory" to { it.write16(4, 0) },
            "excessive table count" to { it.write16(4, 4097) },
            "truncated directory" to { it.write16(4, 4095) },
            "duplicate tag" to { it.write32(28, SfntReader(it).u32(12)) },
            "unsigned offset" to { it.write32(accessRecords(it).getValue("head").record + 8, 0x80000000L) },
            "offset wraparound" to { it.write32(accessRecords(it).getValue("head").record + 8, 0xfffffffcL) },
            "unsigned length" to { it.write32(accessRecords(it).getValue("head").record + 12, 0xffffffffL) },
            "table outside file" to { it.write32(accessRecords(it).getValue("head").record + 12, it.size.toLong()) },
            "table inside directory" to { it.write32(accessRecords(it).getValue("head").record + 8, 12L) },
            "unaligned offset" to {
                val head = accessRecords(it).getValue("head")
                it.write32(head.record + 8, head.offset.toLong() + 1L)
            },
            "overlapping tables" to {
                val records = accessRecords(it)
                it.write32(records.getValue("hhea").record + 8, records.getValue("head").offset.toLong())
            },
            "deleted table still needs a valid offset" to {
                it.write32(accessRecords(it).getValue("GSUB").record + 8, 0xfffffffcL)
            },
            "deleted table still cannot overlap" to {
                val records = accessRecords(it)
                it.write32(records.getValue("GSUB").record + 8, records.getValue("head").offset.toLong())
            },
            "zero glyph count" to { it.write16(accessRecords(it).getValue("maxp").offset + 4, 0) },
            "unsupported maxp" to { it.write32(accessRecords(it).getValue("maxp").offset, 0L) },
            "truncated maxp" to { it.write32(accessRecords(it).getValue("maxp").record + 12, 31L) },
            "truncated head" to { it.write32(accessRecords(it).getValue("head").record + 12, 53L) },
            "invalid head magic" to { it.write32(accessRecords(it).getValue("head").offset + 12, 0L) },
            "missing head" to { it.write32(accessRecords(it).getValue("head").record, accessTag("NONE")) },
            "missing maxp" to { it.write32(accessRecords(it).getValue("maxp").record, accessTag("NONE")) },
            "missing cmap" to { it.write32(accessRecords(it).getValue("cmap").record, accessTag("NONE")) },
        )
        for ((label, mutate) in mutations) {
            val bytes = accessFixture(extra = listOf("GSUB" to ByteArray(4)))
            mutate(bytes)
            val snapshot = bytes.copyOf()
            assertFailsWith<IllegalArgumentException>(label) { createGlyphAccessFont(bytes) }
            assertContentEquals(snapshot, bytes, label)
        }
        assertFailsWith<IllegalArgumentException> { createGlyphAccessFont(ByteArray(11)) }
        val truncated = accessFixture().let { it.copyOf(it.size - 4) }
        assertFailsWith<IllegalArgumentException> { createGlyphAccessFont(truncated) }
    }

    @Test
    fun boundsDirectorySearchFieldsInsteadOfTruncatingUint16Values() {
        val extra = List(4095 - 11) { index -> index.toString(16).padStart(4, '0') to ByteArray(0) }
        val output = createGlyphAccessFont(accessFixture(extra = extra))
        val file = SfntReader(output)
        assertEquals(4095, file.u16(4))
        assertEquals(32768, file.u16(6))
        assertEquals(11, file.u16(8))
        assertEquals(32752, file.u16(10))
        assertFailsWith<IllegalArgumentException> {
            createGlyphAccessFont(accessFixture(extra = extra + ("TEST" to ByteArray(0))))
        }
        val stripped = createGlyphAccessFont(accessFixture(extra = extra + ("GSUB" to ByteArray(0))))
        assertEquals(4095, SfntReader(stripped).u16(4))
    }

    @Test
    fun allowsThe32MiBInputLimitPlusOnlyTheSmallReplacementCmapGrowth() {
        val limit = 32 * 1024 * 1024
        val bytes = accessFixture(mapA = false, extra = listOf("PAD " to ByteArray(0))).copyOf(limit)
        val padding = accessRecords(bytes).getValue("PAD ")
        bytes.write32(padding.record + 12, limit.toLong() - padding.offset.toLong())
        val access = createGlyphAccessFont(bytes)
        // 原 cmap 仅含 format 4 的终止段（36 字节），替换为单组 format 12（40 字节）。
        assertEquals(limit + 4, access.size)
        assertTrue(access.size.toLong() <= limit.toLong() + 40L)
        assertEquals(1, readCmap(SfntReader(accessTable(access, "cmap")), 5, FontReadBudget()).glyphId(0xf0000))
        assertFailsWith<IllegalArgumentException> { createGlyphAccessFont(ByteArray(limit + 1)) }
    }
}

/** 手写 SFNT 元数据和轮廓占位字节，仅测试有界改写，不宣称平台能加载或认证任意轮廓安全。 */
private fun accessFixture(
    signature: Long = 0x00010000L,
    glyphCount: Int = 5,
    mapA: Boolean = true,
    extra: List<Pair<String, ByteArray>> = emptyList(),
): ByteArray {
    val head = ByteArray(54).also {
        it.write32(0, 0x00010000L)
        it.write32(8, 0x11223344L) // 故意不是有效补偿，输出必须独立重算。
        it.write32(12, 0x5f0f3cf5L)
        it.write16(18, 1000)
    }
    val trueType = signature == 0x00010000L
    val maxp = ByteArray(if (trueType) 32 else 6).also {
        it.write32(0, if (trueType) 0x00010000L else 0x00005000L)
        it.write16(4, glyphCount)
    }
    val hhea = ByteArray(36).also {
        it.write32(0, 0x00010000L)
        it.write16(4, 800)
        it.write16(6, -200)
        it.write16(34, 1)
    }
    val hmtx = ByteArray(4 + (glyphCount - 1) * 2).also {
        it.write16(0, 600)
        it.write16(2, -10)
        for (gid in 1 until glyphCount) it.write16(4 + (gid - 1) * 2, gid % 31 - 15)
    }
    val glyphInfoOffset = 20 + OpenTypeMathConstant.entries.size * 4
    val variantsOffset = glyphInfoOffset + 8
    val math = ByteArray(variantsOffset + 10).also {
        it.write16(0, 1)
        it.write16(4, 10)
        it.write16(6, glyphInfoOffset)
        it.write16(8, variantsOffset)
        it.write16(10, 80)
        it.write16(12, 60)
        it.write16(variantsOffset, 20)
    }
    val os2 = ByteArray(88).also { it.write16(0, 2); it.write16(86, 430) }
    val name = ByteArray(6).also { it.write16(4, 6) }
    val post = ByteArray(32).also { it.write32(0, 0x00030000L) }
    val outlines = if (trueType) listOf(
        "glyf" to ByteArray(12),
        "loca" to ByteArray((glyphCount + 1) * 2).also {
            for (index in 1..glyphCount) it.write16(index * 2, 6)
        },
    ) else listOf("CFF " to byteArrayOf(1, 0, 4, 1, 0, 0, 0, 0, 0, 0, 0, 0))
    val tables = listOf(
        "post" to post, "head" to head, "cmap" to accessCmap4(mapA), "maxp" to maxp,
        "hhea" to hhea, "hmtx" to hmtx, "name" to name, "OS/2" to os2, "MATH" to math,
    ) + outlines + extra
    val size = 12L + tables.size.toLong() * 16L + tables.sumOf { (_, data) -> (data.size.toLong() + 3L) / 4L * 4L }
    return ByteArray(size.toInt()).also { bytes ->
        bytes.write32(0, signature)
        bytes.write16(4, tables.size)
        var offset = 12 + tables.size * 16
        tables.forEachIndexed { index, (tag, data) ->
            val record = 12 + index * 16
            bytes.write32(record, accessTag(tag))
            bytes.write32(record + 8, offset.toLong())
            bytes.write32(record + 12, data.size.toLong())
            data.copyInto(bytes, offset)
            offset += (data.size + 3) / 4 * 4
        }
    }
}

private fun accessCmap4(mapA: Boolean): ByteArray {
    val count = if (mapA) 2 else 1
    val subtable = ByteArray(16 + count * 8).also {
        it.write16(0, 4)
        it.write16(2, it.size)
        it.write16(6, count * 2)
        it.write16(8, count * 2)
        it.write16(10, if (mapA) 1 else 0)
        if (mapA) {
            it.write16(14, 'A'.code)
            it.write16(16 + count * 2, 'A'.code)
            it.write16(16 + count * 4, 1 - 'A'.code)
        }
        it.write16(14 + (count - 1) * 2, 0xffff)
        it.write16(16 + count * 2 + (count - 1) * 2, 0xffff)
        it.write16(16 + count * 4 + (count - 1) * 2, 1)
    }
    return ByteArray(12 + subtable.size).also {
        it.write16(2, 1)
        it.write16(4, 3)
        it.write16(6, 1)
        it.write32(8, 12L)
        subtable.copyInto(it, 12)
    }
}

private data class AccessRecord(val record: Int, val checksum: Long, val offset: Int, val length: Int)

private fun accessRecords(bytes: ByteArray): Map<String, AccessRecord> {
    val file = SfntReader(bytes)
    return (0 until file.u16(4)).associate { index ->
        val record = 12 + index * 16
        val tag = (0..3).map { (bytes[record + it].toInt() and 0xff).toChar() }.joinToString("")
        tag to AccessRecord(record, file.u32(record + 4), file.u32(record + 8).toInt(), file.u32(record + 12).toInt())
    }
}

private fun accessTable(bytes: ByteArray, tag: String): ByteArray {
    val record = accessRecords(bytes).getValue(tag)
    return bytes.copyOfRange(record.offset, record.offset + record.length)
}

/** 逐字节按其在 uint32 中的位权相加，独立检查生产端的逐 word checksum。 */
private fun accessChecksum(bytes: ByteArray): Long = bytes.indices.fold(0L) { sum, index ->
    (sum + ((bytes[index].toInt() and 0xff).toLong() shl (8 * (3 - index % 4)))) and 0xffffffffL
}

private fun accessTag(tag: String): Long = tag.fold(0L) { value, char -> (value shl 8) or char.code.toLong() }

private fun ByteArray.write16(offset: Int, value: Int) {
    this[offset] = (value ushr 8).toByte()
    this[offset + 1] = value.toByte()
}

private fun ByteArray.write32(offset: Int, value: Long) {
    write16(offset, (value ushr 16).toInt())
    write16(offset + 2, value.toInt())
}
