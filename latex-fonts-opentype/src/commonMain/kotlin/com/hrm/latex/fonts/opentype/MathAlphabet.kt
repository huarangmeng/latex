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

/**
 * Unicode Mathematical Alphanumeric Symbols 的纯映射：拉丁字母、常见希腊字母及数学变体。
 *
 * 默认生成数学斜体；支持 upright bold / bold italic。数字、标点、其他字符及已映射字符不变。
 * 不进行 Unicode normalization；保留未配对代理项，合法非 BMP 字符按单个码点处理。
 * provider 仅在 MATH_ITALIC 角色调用此函数，ROMAN / \mathrm 不参与转换。
 */
fun mathAlphabet(text: String, bold: Boolean = false, italic: Boolean = true): String =
    mapMathAlphabet(text, bold, italic) { true }

internal inline fun mapMathAlphabet(text: String, bold: Boolean, italic: Boolean, hasGlyph: (Int) -> Boolean): String {
    if (!bold && !italic) return text
    val result = StringBuilder(text.length)
    var index = 0
    while (index < text.length) {
        val first = text[index].code
        val paired = first in 0xd800..0xdbff && index + 1 < text.length && text[index + 1].code in 0xdc00..0xdfff
        val codePoint = if (paired) 0x10000 + ((first - 0xd800) shl 10) + text[index + 1].code - 0xdc00 else first
        val candidate = mathCodePoint(codePoint, bold, italic)
        val mapped = if (candidate != codePoint && hasGlyph(candidate)) candidate else codePoint
        if (mapped <= 0xffff) result.append(mapped.toChar()) else {
            val supplementary = mapped - 0x10000
            result.append((0xd800 + (supplementary ushr 10)).toChar())
            result.append((0xdc00 + (supplementary and 0x3ff)).toChar())
        }
        index += if (paired) 2 else 1
    }
    return result.toString()
}

private fun mathCodePoint(codePoint: Int, bold: Boolean, italic: Boolean): Int {
    val latinBase = when {
        bold && italic -> 0x1d468
        bold -> 0x1d400
        else -> 0x1d434
    }
    if (codePoint in 'A'.code..'Z'.code) return latinBase + codePoint - 'A'.code
    if (codePoint in 'a'.code..'z'.code) {
        if (!bold && codePoint == 'h'.code) return 0x210e // U+1D455 is reserved; italic h is PLANCK CONSTANT.
        return latinBase + 26 + codePoint - 'a'.code
    }
    if (!bold && italic) {
        if (codePoint == 0x0131) return 0x1d6a4
        if (codePoint == 0x0237) return 0x1d6a5
    }
    val greekBase = when {
        bold && italic -> 0x1d71c
        bold -> 0x1d6a8
        else -> 0x1d6e2
    }
    return when (codePoint) {
        in 0x0391..0x03a1, in 0x03a3..0x03a9 -> greekBase + codePoint - 0x0391
        0x03f4 -> greekBase + 17
        0x2207 -> greekBase + 25
        in 0x03b1..0x03c9 -> greekBase + 26 + codePoint - 0x03b1
        0x2202 -> greekBase + 51
        0x03f5 -> greekBase + 52
        0x03d1 -> greekBase + 53
        0x03f0 -> greekBase + 54
        0x03d5 -> greekBase + 55
        0x03f1 -> greekBase + 56
        0x03d6 -> greekBase + 57
        else -> codePoint
    }
}

internal fun lastCodePointOrNull(text: String): Int? {
    if (text.isEmpty()) return null
    val last = text.last().code
    if (last in 0xdc00..0xdfff && text.length > 1) {
        val high = text[text.length - 2].code
        if (high in 0xd800..0xdbff) return 0x10000 + ((high - 0xd800) shl 10) + last - 0xdc00
    }
    return last.takeIf { it !in 0xd800..0xdfff }
}
