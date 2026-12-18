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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 同一次准备得到的真实横向字形；尺寸单位均为像素，y 轴向下，不缩放普通字形来满足宽度。
 *
 * [advancePx] 是字形 advance 或 assembly 的完整拼装长度，不是墨迹宽度。
 * [inkBounds] 和 [topAccentAttachmentPx] 相对原始基线原点，允许负坐标。
 * 无字体 attachment 时由准备方使用 advance / 2；assembly 使用拼装长度 / 2。
 * [origin] 是基线原点在归一化布局框内的位置；[draw] 接收该布局框的左上角。
 * [drawAtBaseline] 接收原始基线原点，必须复用测量时已解析的轮廓。
 */
class MathHorizontalGlyphLayout(
    val advancePx: Float,
    val inkBounds: Rect,
    val topAccentAttachmentPx: Float,
    private val drawAtBaseline: DrawScope.(color: Color, x: Float, y: Float) -> Unit,
) {
    val origin: Offset = Offset(-minOf(0f, inkBounds.left), -inkBounds.top)
    val widthPx: Float = maxOf(advancePx, inkBounds.right) + origin.x
    val heightPx: Float = inkBounds.height

    init {
        require(advancePx.isFinite() && advancePx >= 0f)
        require(inkBounds.left.isFinite() && inkBounds.top.isFinite() &&
            inkBounds.right.isFinite() && inkBounds.bottom.isFinite() && !inkBounds.isEmpty)
        require(widthPx.isFinite() && heightPx.isFinite() && topAccentAttachmentPx.isFinite())
    }

    fun draw(scope: DrawScope, color: Color, x: Float, y: Float) {
        drawAtBaseline.invoke(scope, color, x + origin.x, y + origin.y)
    }
}
