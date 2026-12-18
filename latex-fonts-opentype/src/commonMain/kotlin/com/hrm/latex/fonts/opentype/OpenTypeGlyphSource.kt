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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun

/**
 * 按 glyph ID 提供可在通用 Canvas 上绘制、导出的字形；单 scalar 准备可委托平台 shaping。
 *
 * 返回的 [OpenTypeGlyph] 自身持有绘制数据，关闭源后仍可绘制，但不能准备新字形。
 * 内置 Android 和 Skia 实现将字形准备与 [close] 串行化。自定义源的并发约束由其实现声明。
 */
interface OpenTypeGlyphSource : AutoCloseable {
    val font: OpenTypeMathFont

    /** 无可导出轮廓或源已关闭时返回 null，调用方保留既有字形回退。 */
    fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph?

    /** 可选平台 shaping：只接受单 scalar、同字体单 glyph，且与返回的路径及 kern 同源。 */
    fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph? = null
}

/** 可选整段数学 shaping；结果的路径、advance、墨迹必须同源，关闭后不再准备新结果。 */
interface OpenTypeMathRunSource {
    fun prepareMathRun(text: String, fontSizePx: Float): PreparedMathRun?
}

internal const val MAX_MATH_RUN_GLYPHS = 128

/** shortcut: 只支持有界 LTR 数学标量；复杂脚本、组合符和控制字符留给 Compose。 */
internal fun isSupportedMathRun(text: String): Boolean {
    if (text.isEmpty() || text.length > MAX_MATH_RUN_GLYPHS * 2) return false
    var index = 0
    var count = 0
    while (index < text.length) {
        val first = text[index++].code
        val codePoint = if (first in 0xd800..0xdbff) {
            if (index == text.length || text[index].code !in 0xdc00..0xdfff) return false
            0x10000 + ((first - 0xd800) shl 10) + text[index++].code - 0xdc00
        } else first
        if (++count > MAX_MATH_RUN_GLYPHS) return false
        val supported = when (codePoint) {
            in 0x21..0x7e, 0x00ac, 0x00b1, 0x00d7, 0x00f7, 0x0131, 0x0237,
            in 0x0391..0x03a1, in 0x03a3..0x03a9, in 0x03b1..0x03c9,
            0x03d1, 0x03d5, 0x03d6, 0x03f0, 0x03f1, 0x03f4, 0x03f5,
            0x2102, 0x2107, in 0x210a..0x2113, 0x2115, in 0x2118..0x211d,
            0x2124, 0x2126, 0x2128, in 0x212c..0x2134, in 0x2140..0x2149,
            in 0x2190..0x22ff, in 0x2308..0x230b, in 0x2320..0x2321, in 0x2329..0x232a,
            in 0x27c0..0x27ff, in 0x2900..0x2aff, in 0x1d400..0x1d7ff -> true
            else -> false
        }
        if (!supported) return false
    }
    return true
}

/**
 * 像素字形；[inkBounds] 以基线原点为零，保留有符号坐标，y 轴向下。
 * [draw] 同样以传入的 (x, y) 为基线原点；结果强持绘制数据，可在源关闭后复用。
 */
class OpenTypeGlyph(
    val advancePx: Float,
    val inkBounds: Rect,
    private val draw: DrawScope.(Color, Float, Float) -> Unit,
) {
    fun draw(scope: DrawScope, color: Color, x: Float, y: Float) {
        draw.invoke(scope, color, x, y)
    }
}

/** 随字体身份复用字形源，离开组合时关闭；平台不支持矢量字形时返回 null。 */
@Composable
fun rememberOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? {
    val source = rememberPlatformOpenTypeGlyphSource(font)
    DisposableEffect(source) {
        onDispose { source?.close() }
    }
    return source
}

@Composable
internal expect fun rememberPlatformOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource?

internal expect fun createOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource?
