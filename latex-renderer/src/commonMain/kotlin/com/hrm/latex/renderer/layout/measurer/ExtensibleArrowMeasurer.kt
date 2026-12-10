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


package com.hrm.latex.renderer.layout.measurer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.ExtensibleArrow.Direction
import com.hrm.latex.renderer.layout.NodeLayout
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.toScriptStyle
import com.hrm.latex.renderer.utils.LayoutUtils
import com.hrm.latex.renderer.utils.MathConstants
import kotlin.math.max
import kotlin.reflect.KClass

/**
 * 可扩展箭头测量器
 *
 * 支持 \xrightarrow{文字}、\xleftarrow{文字} 等命令
 */
internal class ExtensibleArrowMeasurer : NodeMeasurer {

    override val handledNodeTypes: Set<KClass<out LatexNode>> = setOf(
        LatexNode.ExtensibleArrow::class
    )

    override fun measure(
        node: LatexNode,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        measureNode: (LatexNode, RenderContext) -> NodeLayout,
        measureGroup: (List<LatexNode>, RenderContext) -> NodeLayout
    ): NodeLayout {
        node as LatexNode.ExtensibleArrow
        val aboveLayout = measureGroup(listOf(node.content), context.toScriptStyle())
        val belowLayout = node.below?.let {
            measureGroup(listOf(it), context.toScriptStyle(isSubscript = true))
        }

        val minArrowLength = with(density) { MathConstants.EXTENSIBLE_ARROW_MIN_LENGTH_DP.dp.toPx() }
        val contentWidth = max(
            max(aboveLayout.width, belowLayout?.width ?: 0f),
            minArrowLength
        )
        val padding = with(density) { MathConstants.EXTENSIBLE_ARROW_PADDING_DP.dp.toPx() }
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val prepared = prepareHorizontalArrow(node.direction, context, fontSizePx, contentWidth)
        if (prepared != null) {
            // 标签以真实 advance 居中，左右悬伸另计；原始字体基线与箭头墨迹共用一次准备。
            val labelWidth = max(aboveLayout.width, belowLayout?.width ?: 0f)
            val left = minOf(-prepared.origin.x, (prepared.advancePx - labelWidth) / 2f)
            val right = maxOf(prepared.widthPx - prepared.origin.x, (prepared.advancePx + labelWidth) / 2f)
            val labelGap = fontSizePx * MathConstants.EXTENSIBLE_ARROW_TEXT_GAP
            val arrowY = aboveLayout.height + labelGap
            val top = minOf(0f, arrowY + prepared.origin.y)
            val belowY = arrowY + prepared.heightPx + labelGap
            val bottom = if (belowLayout != null) belowY + belowLayout.height else arrowY + prepared.heightPx
            return NodeLayout(right - left + padding * 2f, bottom - top, arrowY + prepared.origin.y - top) { x, y ->
                aboveLayout.draw(this, x + padding - left + (prepared.advancePx - aboveLayout.width) / 2f, y - top)
                prepared.draw(this, context.color, x + padding - left - prepared.origin.x, y + arrowY - top)
                belowLayout?.let {
                    it.draw(this, x + padding - left + (prepared.advancePx - it.width) / 2f, y + belowY - top)
                }
            }
        }
        val isHarpoonPair = node.direction == Direction.RIGHT_LEFT_HARPOONS ||
            node.direction == Direction.LEFT_RIGHT_HARPOONS
        val isArrowPair = node.direction == Direction.RIGHT_LEFT_ARROWS || node.direction == Direction.TO_FROM
        val hasTwoHeads = node.direction == Direction.TWO_HEAD_RIGHT || node.direction == Direction.TWO_HEAD_LEFT
        // KaTeX uses 0.04em shafts and separates paired harpoons by 0.194em.
        val harpoonShaftOffset = when {
            node.direction == Direction.RIGHT_LEFT_ARROWS -> fontSizePx * 0.17f
            isHarpoonPair || isArrowPair -> fontSizePx * 0.097f
            else -> 0f
        }
        val strokeWidth = if (isHarpoonPair || isArrowPair || hasTwoHeads) {
            fontSizePx * 0.04f
        } else {
            with(density) { MathConstants.EXTENSIBLE_ARROW_STROKE_DP.dp.toPx() }
        }
        val strokeHalf = strokeWidth / 2f
        val arrowHeadSize = with(density) { MathConstants.EXTENSIBLE_ARROW_HEAD_SIZE_DP.dp.toPx() }

        val totalWidth = contentWidth + padding * 2
        val labelGap = fontSizePx * MathConstants.EXTENSIBLE_ARROW_TEXT_GAP
        val axisHeight = LayoutUtils.getAxisHeight(density, context, measurer)

        // Path 的实际墨水高度由箭头头部决定，而不是中间横线的 strokeWidth。
        // 钩形箭头在数学轴下方多伸出 0.1 * headSize。
        val arrowTopExtent = if (isHarpoonPair || isArrowPair) harpoonShaftOffset + arrowHeadSize / 3f + strokeHalf
            else arrowHeadSize / 2f
        val arrowBottomExtent = when (node.direction) {
            Direction.HOOK_RIGHT, Direction.HOOK_LEFT -> arrowHeadSize * 0.6f
            else -> arrowTopExtent
        }

        val vertical = calculateKaTeXExtensibleArrowVerticalPlacement(
            aboveHeight = aboveLayout.height,
            belowHeight = belowLayout?.height,
            arrowTopExtent = arrowTopExtent,
            arrowBottomExtent = arrowBottomExtent,
            labelGap = labelGap,
            axisHeight = axisHeight,
            outerPadding = strokeHalf
        )
        val aboveRelY = vertical.aboveY
        val arrowCenterRelY = vertical.arrowCenterY
        val belowRelY = vertical.belowY

        // 相对 X 坐标
        val aboveRelX = (totalWidth - aboveLayout.width) / 2
        val belowRelX = if (belowLayout != null) (totalWidth - belowLayout.width) / 2 else 0f

        // 箭头的相对坐标 (以 (0,0) 为原点构建)
        val drawArrow = prepareVectorArrow(
            node.direction, padding, totalWidth - padding, arrowCenterRelY, arrowHeadSize,
            strokeWidth, context.color, harpoonShaftOffset,
            drawShaft = node.direction != Direction.RIGHT_DOUBLE &&
                node.direction != Direction.LEFT_DOUBLE && node.direction != Direction.BOTH_DOUBLE &&
                node.direction != Direction.EQUAL && !isHarpoonPair && !isArrowPair
        )

        return NodeLayout(totalWidth, vertical.totalHeight, vertical.baseline) { x, y ->
            aboveLayout.draw(this, x + aboveRelX, y + aboveRelY)
            drawArrow(this, x, y)
            belowLayout?.let { it.draw(this, x + belowRelX, y + belowRelY) }
        }
    }

    private fun prepareHorizontalArrow(
        direction: Direction,
        context: RenderContext,
        fontSizePx: Float,
        minimumWidth: Float
    ) = when (direction) {
        Direction.RIGHT -> 0x2192
        Direction.LEFT -> 0x2190
        else -> null
    }?.let { context.mathFontProvider?.stretchHorizontal(it, fontSizePx, minimumWidth) }

    internal fun measureDiagramShaft(
        direction: Direction,
        minimumWidth: Float,
        axisHeight: Float,
        context: RenderContext,
        density: Density
    ): NodeLayout {
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val prepared = prepareHorizontalArrow(direction, context, fontSizePx, minimumWidth)
            ?.takeIf { it.advancePx >= minimumWidth }
        if (prepared != null) {
            // Center on advance, but reserve both bearings and the signed font baseline.
            val center = prepared.origin.x + prepared.advancePx / 2f
            val halfWidth = maxOf(center, prepared.widthPx - center)
            val topInset = (-prepared.origin.y).coerceAtLeast(0f)
            return NodeLayout(2f * halfWidth, prepared.heightPx + topInset, prepared.origin.y + topInset) { x, y ->
                prepared.draw(this, context.color, x + halfWidth - center, y + topInset)
            }
        }

        val head = with(density) { MathConstants.EXTENSIBLE_ARROW_HEAD_SIZE_DP.dp.toPx() }
        val stroke = with(density) { MathConstants.EXTENSIBLE_ARROW_STROKE_DP.dp.toPx() }
        val isEqual = direction == Direction.EQUAL
        val halfHeight = if (isEqual) head / 4f + stroke / 2f else maxOf(head, stroke) / 2f
        val width = maxOf(minimumWidth, head)
        return NodeLayout(
            width, 2f * halfHeight, halfHeight + axisHeight,
            draw = prepareVectorArrow(direction, 0f, width, halfHeight, head, stroke, context.color, drawShaft = !isEqual)
        )
    }

    private fun prepareVectorArrow(
        direction: Direction,
        startX: Float,
        endX: Float,
        centerY: Float,
        headSize: Float,
        strokeWidth: Float,
        color: Color,
        harpoonShaftOffset: Float = 0f,
        drawShaft: Boolean
    ): DrawScope.(Float, Float) -> Unit {
        val paths = buildArrowPaths(direction, startX, endX, centerY, headSize, harpoonShaftOffset)
        return { x, y ->
            if (drawShaft) {
                drawLine(color, Offset(x + startX, y + centerY), Offset(x + endX, y + centerY), strokeWidth)
            }
            if (paths.filledPaths.isNotEmpty() || paths.strokePaths.isNotEmpty()) {
                withTransform({ translate(left = x, top = y) }) {
                    paths.filledPaths.forEach { drawPath(path = it, color = color) }
                    paths.strokePaths.forEach { drawPath(path = it, color = color, style = Stroke(width = strokeWidth)) }
                }
            }
        }
    }

    /**
     * 箭头路径构建结果
     */
    private data class ArrowPaths(
        val filledPaths: List<Path>,  // 实心三角箭头
        val strokePaths: List<Path>   // 描边路径（钩子）
    )

    /**
     * 在 Measure 阶段预构建箭头头部 Path (以 (0,0) 为原点)
     */
    private fun buildArrowPaths(
        direction: LatexNode.ExtensibleArrow.Direction,
        startX: Float,
        endX: Float,
        centerY: Float,
        headSize: Float,
        harpoonShaftOffset: Float
    ): ArrowPaths {
        val filledPaths = mutableListOf<Path>()
        val strokePaths = mutableListOf<Path>()

        fun harpoon(right: Boolean, up: Boolean, y: Float) {
            val tip = if (right) endX else startX
            val back = if (right) tip - headSize else tip + headSize
            strokePaths.add(Path().apply {
                moveTo(back, y + if (up) -headSize / 3f else headSize / 3f)
                lineTo(tip, y)
            })
        }

        when (direction) {
            Direction.RIGHT_HARPOON_UP -> harpoon(right = true, up = true, y = centerY)
            Direction.RIGHT_HARPOON_DOWN -> harpoon(right = true, up = false, y = centerY)
            Direction.LEFT_HARPOON_UP -> harpoon(right = false, up = true, y = centerY)
            Direction.LEFT_HARPOON_DOWN -> harpoon(right = false, up = false, y = centerY)
            Direction.RIGHT_LEFT_HARPOONS, Direction.LEFT_RIGHT_HARPOONS -> {
                val upperRight = direction == Direction.RIGHT_LEFT_HARPOONS
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY - harpoonShaftOffset)
                    lineTo(endX, centerY - harpoonShaftOffset)
                    moveTo(startX, centerY + harpoonShaftOffset)
                    lineTo(endX, centerY + harpoonShaftOffset)
                })
                harpoon(right = upperRight, up = true, y = centerY - harpoonShaftOffset)
                harpoon(right = !upperRight, up = false, y = centerY + harpoonShaftOffset)
            }
            Direction.RIGHT_LEFT_ARROWS, Direction.TO_FROM -> {
                val upperY = centerY - harpoonShaftOffset
                val lowerY = centerY + harpoonShaftOffset
                strokePaths.add(Path().apply {
                    moveTo(startX, upperY)
                    lineTo(endX, upperY)
                    moveTo(endX, lowerY)
                    lineTo(startX, lowerY)
                })
                for (up in listOf(true, false)) {
                    harpoon(right = true, up = up, y = upperY)
                    harpoon(right = false, up = up, y = lowerY)
                }
            }
            Direction.TWO_HEAD_RIGHT, Direction.TWO_HEAD_LEFT -> {
                val right = direction == Direction.TWO_HEAD_RIGHT
                val tip = if (right) endX else startX
                val offset = if (right) -headSize else headSize
                strokePaths.add(Path().apply {
                    for (head in listOf(tip, tip + offset / 2f)) {
                        moveTo(head + offset, centerY - headSize / 2f)
                        lineTo(head, centerY)
                        lineTo(head + offset, centerY + headSize / 2f)
                    }
                })
            }
            LatexNode.ExtensibleArrow.Direction.RIGHT -> {
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
            }
            LatexNode.ExtensibleArrow.Direction.LEFT -> {
                filledPaths.add(Path().apply {
                    moveTo(startX, centerY)
                    lineTo(startX + headSize, centerY - headSize / 2)
                    lineTo(startX + headSize, centerY + headSize / 2)
                    close()
                })
            }
            LatexNode.ExtensibleArrow.Direction.BOTH -> {
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
                filledPaths.add(Path().apply {
                    moveTo(startX, centerY)
                    lineTo(startX + headSize, centerY - headSize / 2)
                    lineTo(startX + headSize, centerY + headSize / 2)
                    close()
                })
            }
            LatexNode.ExtensibleArrow.Direction.HOOK_RIGHT -> {
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
                val hookRadius = headSize * 0.6f
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY)
                    cubicTo(
                        startX, centerY + hookRadius,
                        startX + hookRadius * 0.5f, centerY + hookRadius,
                        startX + hookRadius, centerY
                    )
                })
            }
            LatexNode.ExtensibleArrow.Direction.HOOK_LEFT -> {
                filledPaths.add(Path().apply {
                    moveTo(startX, centerY)
                    lineTo(startX + headSize, centerY - headSize / 2)
                    lineTo(startX + headSize, centerY + headSize / 2)
                    close()
                })
                val hookRadius = headSize * 0.6f
                strokePaths.add(Path().apply {
                    moveTo(endX, centerY)
                    cubicTo(
                        endX, centerY + hookRadius,
                        endX - hookRadius * 0.5f, centerY + hookRadius,
                        endX - hookRadius, centerY
                    )
                })
            }

            LatexNode.ExtensibleArrow.Direction.RIGHT_DOUBLE -> {
                // 双线右箭头 ⇒
                val gap = headSize * 0.25f
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
                // 双线通过两条平行线表示（在 draw 阶段绘制）
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY - gap)
                    lineTo(endX - headSize * 0.5f, centerY - gap)
                })
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY + gap)
                    lineTo(endX - headSize * 0.5f, centerY + gap)
                })
            }

            LatexNode.ExtensibleArrow.Direction.LEFT_DOUBLE -> {
                // 双线左箭头 ⇐
                val gap = headSize * 0.25f
                filledPaths.add(Path().apply {
                    moveTo(startX, centerY)
                    lineTo(startX + headSize, centerY - headSize / 2)
                    lineTo(startX + headSize, centerY + headSize / 2)
                    close()
                })
                strokePaths.add(Path().apply {
                    moveTo(startX + headSize * 0.5f, centerY - gap)
                    lineTo(endX, centerY - gap)
                })
                strokePaths.add(Path().apply {
                    moveTo(startX + headSize * 0.5f, centerY + gap)
                    lineTo(endX, centerY + gap)
                })
            }

            LatexNode.ExtensibleArrow.Direction.BOTH_DOUBLE -> {
                // 双线双向箭头 ⇔
                val gap = headSize * 0.25f
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
                filledPaths.add(Path().apply {
                    moveTo(startX, centerY)
                    lineTo(startX + headSize, centerY - headSize / 2)
                    lineTo(startX + headSize, centerY + headSize / 2)
                    close()
                })
                strokePaths.add(Path().apply {
                    moveTo(startX + headSize * 0.5f, centerY - gap)
                    lineTo(endX - headSize * 0.5f, centerY - gap)
                })
                strokePaths.add(Path().apply {
                    moveTo(startX + headSize * 0.5f, centerY + gap)
                    lineTo(endX - headSize * 0.5f, centerY + gap)
                })
            }

            LatexNode.ExtensibleArrow.Direction.MAPSTO -> {
                // mapsto: 左端竖线 + 右端箭头 ↦
                filledPaths.add(Path().apply {
                    moveTo(endX, centerY)
                    lineTo(endX - headSize, centerY - headSize / 2)
                    lineTo(endX - headSize, centerY + headSize / 2)
                    close()
                })
                // 左端竖线
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY - headSize / 2)
                    lineTo(startX, centerY + headSize / 2)
                })
            }

            LatexNode.ExtensibleArrow.Direction.EQUAL -> {
                val gap = headSize * 0.25f
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY - gap)
                    lineTo(endX, centerY - gap)
                })
                strokePaths.add(Path().apply {
                    moveTo(startX, centerY + gap)
                    lineTo(endX, centerY + gap)
                })
            }
        }

        return ArrowPaths(filledPaths, strokePaths)
    }
}

internal data class ExtensibleArrowVerticalPlacement(
    val totalHeight: Float,
    val baseline: Float,
    val aboveY: Float,
    val arrowCenterY: Float,
    val belowY: Float
)

/** KaTeX xArrow placement: the arrow center sits on the mathematical axis. */
internal fun calculateKaTeXExtensibleArrowVerticalPlacement(
    aboveHeight: Float,
    belowHeight: Float?,
    arrowTopExtent: Float,
    arrowBottomExtent: Float,
    labelGap: Float,
    axisHeight: Float,
    outerPadding: Float
): ExtensibleArrowVerticalPlacement {
    val aboveY = outerPadding
    val arrowCenterY = aboveY + aboveHeight + labelGap + arrowTopExtent
    val arrowBottomY = arrowCenterY + arrowBottomExtent
    val belowY = arrowBottomY + labelGap
    val totalHeight = if (belowHeight != null) {
        belowY + belowHeight + outerPadding
    } else {
        arrowBottomY + outerPadding
    }

    // KaTeX arrowShift = -axisHeight + 0.5 * arrowBody.height.
    // In top-down coordinates this means baseline = arrowCenter + axisHeight.
    return ExtensibleArrowVerticalPlacement(
        totalHeight = totalHeight,
        baseline = arrowCenterY + axisHeight,
        aboveY = aboveY,
        arrowCenterY = arrowCenterY,
        belowY = belowY
    )
}
