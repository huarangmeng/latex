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

/** 已按字体字形准备的像素布局；绘制从布局框左上角起，与测量复用同一份结果。 */
class MathGlyphLayout(
    val widthPx: Float,
    val heightPx: Float,
    val baselineFromTopPx: Float,
    val italicCorrectionPx: Float = 0f,
    private val draw: DrawScope.(color: Color, x: Float, y: Float) -> Unit
) {
    init {
        require(widthPx.isFinite() && widthPx >= 0f)
        require(heightPx.isFinite() && heightPx >= 0f)
        require(baselineFromTopPx >= 0f && baselineFromTopPx.isFinite() && italicCorrectionPx.isFinite())
    }

    fun draw(scope: DrawScope, color: Color, x: Float, y: Float) {
        draw.invoke(scope, color, x, y)
    }
}

/** OpenType MathKern 的四角顺序；高度在各自字形基线以上为正。 */
enum class MathKernCorner { TOP_RIGHT, TOP_LEFT, BOTTOM_RIGHT, BOTTOM_LEFT }

/**
 * 已确认字体身份的单个数学字形；度量、kern 和绘制必须属于同一份准备结果。
 * [inkBoundsPx] 及 [draw] 均以基线原点为零（y 向下）；kern 的高度与返回值均为像素。
 * 不用文本或 cmap 推测 Compose 的实际 glyph；无法准备时 provider 必须返回 null。
 */
class MathSingleGlyph(
    val advancePx: Float,
    val inkBoundsPx: Rect,
    val italicCorrectionPx: Float,
    val topAccentAttachmentPx: Float,
    private val kern: (MathKernCorner, Float) -> Float,
    private val draw: DrawScope.(color: Color, x: Float, y: Float) -> Unit,
) {
    init {
        require(advancePx.isFinite() && advancePx >= 0f)
        require(inkBoundsPx.left.isFinite() && inkBoundsPx.top.isFinite() &&
            inkBoundsPx.right.isFinite() && inkBoundsPx.bottom.isFinite() &&
            inkBoundsPx.width >= 0f && inkBoundsPx.height >= 0f)
        require(italicCorrectionPx.isFinite() && topAccentAttachmentPx.isFinite())
    }

    fun mathKern(corner: MathKernCorner, heightPx: Float): Float =
        if (heightPx.isFinite()) kern(corner, heightPx).takeIf { it.isFinite() } ?: 0f else 0f

    fun draw(scope: DrawScope, color: Color, x: Float, y: Float) {
        draw.invoke(scope, color, x, y)
    }
}
