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
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 按 glyph ID 提供可在通用 Canvas 上绘制、导出的字形；不执行文本 shaping。
 *
 * 返回的 [OpenTypeGlyph] 持有独立绘制数据，源关闭后仍可绘制。
 * 源由所属组合使用，不应并发调用 [glyph] 与 [close]。
 */
interface OpenTypeGlyphSource : AutoCloseable {
    val font: OpenTypeMathFont

    /** 无可导出轮廓或源已关闭时返回 null，调用方保留既有字形回退。 */
    fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph?
}

/**
 * 像素字形；[inkBounds] 以基线原点为零，保留有符号坐标，y 轴向下。
 * [draw] 同样以传入的 (x, y) 为基线原点，不依赖字体源的存活。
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
    val source = remember(font) { createOpenTypeGlyphSource(font) }
    DisposableEffect(source) {
        onDispose { source?.close() }
    }
    return source
}

internal expect fun createOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource?
