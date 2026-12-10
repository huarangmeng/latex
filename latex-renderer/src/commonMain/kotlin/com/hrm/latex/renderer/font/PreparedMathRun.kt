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

package com.hrm.latex.renderer.font

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/** 可选的整段数学字形能力，不改变 [MathFontProvider] 及旧布局的公开签名。 */
interface MathRunProvider {
    /** 输入已完成数学 Unicode 映射；不支持的字体、样式、复杂文本或 fallback 返回 null。 */
    fun prepareMathRun(
        text: String,
        role: MathFontRole,
        fontSizePx: Float,
        fontWeight: FontWeight?,
        fontStyle: FontStyle?,
    ): PreparedMathRun?
}

/**
 * 同一次准备得到的 advance、有符号墨迹及绘制；[inkBoundsPx] 和 [draw] 均以基线原点为零，y 向下。
 * 绘制数据由结果强持有，不依赖源缓存或源的存活；只有实际单 glyph 才能提供 [singleGlyph]。
 */
class PreparedMathRun(
    val advancePx: Float,
    val inkBoundsPx: Rect,
    val italicCorrectionPx: Float = 0f,
    val singleGlyph: MathSingleGlyph? = null,
    private val draw: DrawScope.(Color, Float, Float) -> Unit,
) {
    init {
        require(advancePx.isFinite() && advancePx >= 0f)
        require(inkBoundsPx.left.isFinite() && inkBoundsPx.top.isFinite() &&
            inkBoundsPx.right.isFinite() && inkBoundsPx.bottom.isFinite() &&
            inkBoundsPx.width.isFinite() && inkBoundsPx.width >= 0f &&
            inkBoundsPx.height.isFinite() && inkBoundsPx.height >= 0f)
        require(italicCorrectionPx.isFinite())
    }

    fun draw(scope: DrawScope, color: Color, x: Float, y: Float) {
        draw.invoke(scope, color, x, y)
    }
}
