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


package com.hrm.latex.renderer.layout

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathSingleGlyph

/**
 * 节点布局结果
 *
 * 使用 class 而非 data class，因为 draw lambda 不参与 equals/hashCode。
 * 若使用 data class，remember(layout) 等基于 equality 的缓存机制会产生误判。
 * 缓存应基于产生 layout 的输入（AST 节点 + 配置），而非 layout 本身。
 *
 * @property width 墨水边界宽度（包含 Stroke 半宽、斜体悬伸等所有可能产生像素的区域）
 * @property height 墨水边界高度
 * @property baseline 基线距离顶部的距离，始终 >= 0
 * @property italicCorrection 字形右侧斜体修正；上标保留，下标会回退该距离
 * @property topAccentAttachment 单字形顶部重音附着点，相对布局左侧的像素坐标；未知或复合内容为 null
 * @property draw 绘制回调。(x, y) 是元素左上角的绝对画布坐标，由父级传入。
 */
class NodeLayout internal constructor(
    val width: Float,
    val height: Float,
    val baseline: Float,
    val italicCorrection: Float = 0f,
    internal val topAccentAttachment: Float?,
    internal val singleGlyph: MathSingleGlyph? = null,
    val draw: DrawScope.(x: Float, y: Float) -> Unit
) {
    /** 复合图形的真实子项位置；绘制与选择共用，不改变公开构造器。 */
    internal var childPlacements: List<PositionedNodeLayout> = emptyList()

    // 保留已发布构造器及其默认参数桥；内部附着点不改变旧客户端的链接签名。
    constructor(
        width: Float,
        height: Float,
        baseline: Float,
        italicCorrection: Float = 0f,
        draw: DrawScope.(x: Float, y: Float) -> Unit
    ) : this(width, height, baseline, italicCorrection, null, null, draw)

    companion object {
        internal val EMPTY: NodeLayout
            get() = NodeLayout(0f, 0f, 0f) { _, _ -> }
    }
}

internal data class PositionedNodeLayout(
    val node: LatexNode,
    val layout: NodeLayout,
    val x: Float,
    val y: Float,
)
