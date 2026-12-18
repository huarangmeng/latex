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

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.CommutativeDiagram
import com.hrm.latex.parser.model.LatexNode.DiagramConnector
import com.hrm.latex.parser.model.LatexNode.DiagramConnector.Kind
import com.hrm.latex.parser.model.LatexNode.ExtensibleArrow.Direction
import com.hrm.latex.renderer.layout.NodeLayout
import com.hrm.latex.renderer.layout.PositionedNodeLayout
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.TextDirection
import com.hrm.latex.renderer.model.applyMathStyle
import com.hrm.latex.renderer.model.toScriptStyle
import com.hrm.latex.renderer.utils.LayoutUtils
import com.hrm.latex.renderer.utils.MathConstants
import com.hrm.latex.renderer.utils.parseDimension
import kotlin.reflect.KClass

internal class CommutativeDiagramMeasurer : NodeMeasurer {
    override val handledNodeTypes: Set<KClass<out LatexNode>> = setOf(CommutativeDiagram::class, DiagramConnector::class)

    private val arrows = ExtensibleArrowMeasurer()
    private val delimiters = DelimiterMeasurer()

    private data class Cell(val layout: NodeLayout, val anchorX: Float = layout.width / 2f)

    private data class Label(val node: LatexNode, val layout: NodeLayout) {
        fun at(x: Float, y: Float) = PositionedNodeLayout(node, layout, x, y)
    }

    override fun measure(
        node: LatexNode,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        measureNode: (LatexNode, RenderContext) -> NodeLayout,
        measureGroup: (List<LatexNode>, RenderContext) -> NodeLayout
    ): NodeLayout {
        val style = if (node is CommutativeDiagram) context.applyMathStyle(LatexNode.MathStyle.MathStyleType.DISPLAY) else context
        val em = with(density) { style.fontSize.toPx() }
        val axisHeight = LayoutUtils.getAxisHeight(density, style, measurer)
        val labelGap = em * MathConstants.EXTENSIBLE_ARROW_TEXT_GAP
        val cellContext = style.copy(layoutHints = style.layoutHints.copy(keepTextLineBox = true))
        val labelContext = cellContext.toScriptStyle()
        val belowContext = cellContext.toScriptStyle(isSubscript = true)

        fun measureConnector(connector: DiagramConnector): Cell {
            val kind = connector.kind
            if (kind == Kind.NONE) return Cell(NodeLayout.EMPTY)
            val horizontal = kind == Kind.RIGHT || kind == Kind.LEFT || kind == Kind.HORIZONTAL_EQUAL
            val first = connector.firstLabel?.let { Label(it, measureNode(it, labelContext)) }
            val second = connector.secondLabel?.let { Label(it, measureNode(it, if (horizontal) belowContext else labelContext)) }
            if (horizontal) {
                val direction = when (kind) {
                    Kind.RIGHT -> Direction.RIGHT
                    Kind.LEFT -> Direction.LEFT
                    else -> Direction.EQUAL
                }
                val minWidth = parseDimension(connector.minWidth, style, density).takeIf { it.isFinite() } ?: 0f
                val labelWidth = maxOf(first?.layout?.width ?: 0f, second?.layout?.width ?: 0f)
                val neededWidth = if (first != null || second != null) labelWidth + 2f * labelGap else 0f
                val shaft = arrows.measureDiagramShaft(direction, maxOf(minWidth, neededWidth), axisHeight, style, density)
                return placeHorizontal(shaft, first, second, labelGap)
            }
            val delimiter = when (kind) {
                Kind.UP -> "↑"
                Kind.DOWN -> "↓"
                else -> "‖"
            }
            // AMS uses a fixed \Big glyph, not an arrow assembled to meet an ink-height threshold.
            val shaft = delimiters.measureManualSizedDelimiter(delimiter, 1.8f, style, measurer, density,
                fixedGlyph = kind != Kind.VERTICAL_EQUAL)
            return placeVertical(shaft, first, second, labelGap)
        }

        return when (node) {
            is DiagramConnector -> measureConnector(node).layout
            is CommutativeDiagram -> {
                val rowGaps = node.rowGaps.map { gap ->
                    gap?.let { parseDimension("${it.number}${it.unit}", style, density).takeIf(Float::isFinite) } ?: 0f
                }
                measureGrid(node.rows, rowGaps, em * 0.25f, axisHeight) { cell ->
                    val edge = (cell as? LatexNode.Group)?.children?.lastOrNull() as? DiagramConnector
                    when {
                        cell is DiagramConnector -> measureConnector(cell)
                        cell is LatexNode.Group && edge != null && edge.kind in verticalKinds -> {
                            val content = measureGroup(cell.children.dropLast(1), cellContext)
                            placeBesideConnector(content, edge, measureConnector(edge), style.textDirection)
                        }
                        else -> Cell(measureNode(cell, cellContext))
                    }
                }
            }
            else -> error("Unsupported node type: ${node::class.simpleName}")
        }
    }

    private val verticalKinds = setOf(Kind.UP, Kind.DOWN, Kind.VERTICAL_EQUAL)

    // A recovered object and its vertical edge share a cell. Align the shaft with the column.
    private fun placeBesideConnector(
        content: NodeLayout, edge: DiagramConnector, connector: Cell, direction: TextDirection,
    ): Cell {
        val arrow = connector.layout
        val baseline = maxOf(content.baseline, arrow.baseline)
        val height = baseline + maxOf(content.height - content.baseline, arrow.height - arrow.baseline)
        val arrowX = if (direction == TextDirection.RTL) 0f else content.width
        val contentX = if (direction == TextDirection.RTL) arrow.width else 0f
        val contentY = baseline - content.baseline
        val arrowY = baseline - arrow.baseline
        val layout = NodeLayout(content.width + arrow.width, height, baseline) { x, y ->
            content.draw(this, x + contentX, y + contentY)
            arrow.draw(this, x + arrowX, y + arrowY)
        }
        layout.childPlacements = content.childPlacements.map { it.copy(x = it.x + contentX, y = it.y + contentY) } +
            PositionedNodeLayout(edge, arrow, arrowX, arrowY)
        return Cell(layout, arrowX + connector.anchorX)
    }

    private fun measureGrid(
        rows: List<List<LatexNode>>,
        rowGaps: List<Float>,
        gap: Float,
        axisHeight: Float,
        measureCell: (LatexNode) -> Cell,
    ): NodeLayout {
        val columns = rows.maxOfOrNull { it.size } ?: 0
        if (columns == 0) return NodeLayout.EMPTY
        val columnLeft = FloatArray(columns)
        val columnRight = FloatArray(columns)
        val rowAscent = FloatArray(rows.size)
        val rowDescent = FloatArray(rows.size)
        val measuredRows = rows.mapIndexed { r, row ->
            row.mapIndexed { c, child ->
                val cell = measureCell(child)
                val layout = cell.layout
                // Vertical shafts, not the centers of their asymmetric label boxes, align with objects.
                columnLeft[c] = maxOf(columnLeft[c], cell.anchorX)
                columnRight[c] = maxOf(columnRight[c], layout.width - cell.anchorX)
                rowAscent[r] = maxOf(rowAscent[r], layout.baseline)
                rowDescent[r] = maxOf(rowDescent[r], layout.height - layout.baseline)
                cell
            }
        }

        var width = 0f
        val columnAnchors = FloatArray(columns) { c ->
            if (c > 0) width += gap
            val anchor = width + columnLeft[c]
            width = anchor + columnRight[c]
            anchor
        }
        var rowEnd = 0f
        var height = 0f
        val placements = buildList {
            measuredRows.forEachIndexed { r, row ->
                val rowTop = if (r == 0) 0f else (rowEnd + gap + rowGaps.getOrElse(r - 1) { 0f }).coerceAtLeast(0f)
                val baseline = rowTop + rowAscent[r]
                row.forEachIndexed { c, cell ->
                    add(PositionedNodeLayout(rows[r][c], cell.layout, columnAnchors[c] - cell.anchorX, baseline - cell.layout.baseline))
                }
                rowEnd = baseline + rowDescent[r]
                height = maxOf(height, rowEnd)
            }
        }
        return NodeLayout(width, height, (height / 2f + axisHeight).coerceAtMost(height)) { x, y ->
            placements.forEach { it.layout.draw(this, x + it.x, y + it.y) }
        }.also { it.childPlacements = placements }
    }

    private fun placeHorizontal(shaft: NodeLayout, above: Label?, below: Label?, gap: Float): Cell {
        val width = maxOf(shaft.width, above?.layout?.width ?: 0f, below?.layout?.width ?: 0f)
        val shaftY = above?.let { it.layout.height + gap } ?: 0f
        val baseline = shaftY + shaft.baseline
        val belowY = shaftY + shaft.height + gap
        val height = maxOf(baseline, below?.let { belowY + it.layout.height } ?: (shaftY + shaft.height))
        val labels = listOfNotNull(
            above?.let { it.at((width - it.layout.width) / 2f, 0f) },
            below?.let { it.at((width - it.layout.width) / 2f, belowY) },
        )
        return Cell(connectorLayout(width, height, baseline, shaft, (width - shaft.width) / 2f, shaftY, labels))
    }

    private fun placeVertical(shaft: NodeLayout, left: Label?, right: Label?, gap: Float): Cell {
        val shaftX = left?.let { it.layout.width + gap } ?: 0f
        val rightX = shaftX + shaft.width + gap
        val width = right?.let { rightX + it.layout.width } ?: (shaftX + shaft.width)
        val inkHeight = maxOf(shaft.height, left?.layout?.height ?: 0f, right?.layout?.height ?: 0f)
        val shaftY = (inkHeight - shaft.height) / 2f
        val baseline = shaftY + shaft.baseline
        val labels = listOfNotNull(
            left?.let { it.at(0f, (inkHeight - it.layout.height) / 2f) },
            right?.let { it.at(rightX, (inkHeight - it.layout.height) / 2f) },
        )
        val layout = connectorLayout(width, maxOf(inkHeight, baseline), baseline, shaft, shaftX, shaftY, labels)
        return Cell(layout, shaftX + shaft.width / 2f)
    }

    private fun connectorLayout(
        width: Float,
        height: Float,
        baseline: Float,
        shaft: NodeLayout,
        shaftX: Float,
        shaftY: Float,
        labels: List<PositionedNodeLayout>,
    ) = NodeLayout(width, height, baseline) { x, y ->
        shaft.draw(this, x + shaftX, y + shaftY)
        labels.forEach { it.layout.draw(this, x + it.x, y + it.y) }
    }.also { it.childPlacements = labels }
}
