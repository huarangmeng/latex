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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.parser.model.LatexNode.Accent.AccentType
import com.hrm.latex.renderer.font.KaTeXFontMetrics
import com.hrm.latex.renderer.layout.NodeLayout
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.textStyle
import com.hrm.latex.renderer.utils.LayoutUtils
import com.hrm.latex.renderer.utils.MathConstants
import com.hrm.latex.renderer.utils.measureGlyphBounds
import kotlin.math.max
import kotlin.math.min
import kotlin.reflect.KClass

/**
 * 装饰符号测量器
 *
 * 负责测量重音符号（如 \hat, \vec）和可伸缩的宽装饰（如 \widehat, \overline, \underbrace）。
 */
internal class AccentMeasurer : NodeMeasurer {

    override val handledNodeTypes: Set<KClass<out LatexNode>> = setOf(
        LatexNode.Accent::class
    )

    override fun measure(
        node: LatexNode,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        measureNode: (LatexNode, RenderContext) -> NodeLayout,
        measureGroup: (List<LatexNode>, RenderContext) -> NodeLayout
    ): NodeLayout {
        node as LatexNode.Accent
        if (node.accentType == AccentType.CENTER_NOT || node.accentType == AccentType.SLASHED) {
            val body = measureNode(node.content, context)
            val fontSize = with(density) { context.fontSize.toPx() }
            if (node.accentType == AccentType.CENTER_NOT) {
                val axis = body.baseline - LayoutUtils.getAxisHeight(density, context, measurer)
                val halfHeight = 0.32f * fontSize
                val halfWidth = 0.14f * fontSize
                val top = min(0f, axis - halfHeight)
                val bottom = max(body.height, axis + halfHeight)
                // 否定斜线以数学轴为中心，保留原关系式的排版宽度。
                return NodeLayout(body.width, bottom - top, body.baseline - top, body.italicCorrection) { x, y ->
                    body.draw(this, x, y - top)
                    val middle = x + body.width / 2f
                    val center = y + axis - top
                    drawLine(context.color, Offset(middle - halfWidth, center + halfHeight),
                        Offset(middle + halfWidth, center - halfHeight), fontSize * 0.04f)
                }
            }
            // Feynman 斜线和底字符的排版盒居中叠加，突出部分计入高度和深度。
            val upright = context.copy(
                fontFamily = context.fontFamilies?.main ?: context.fontFamily,
                fontStyle = FontStyle.Normal,
                fontWeight = FontWeight.Normal,
            )
            val slash = measureNode(LatexNode.Symbol("/", "/"), upright)
            val width = max(body.width, slash.width)
            val height = max(body.height, slash.height)
            val bodyY = (height - body.height) / 2f
            return NodeLayout(width, height, bodyY + body.baseline) { x, y ->
                body.draw(this, x + (width - body.width) / 2f, y + bodyY)
                slash.draw(this, x + (width - slash.width) / 2f, y + (height - slash.height) / 2f)
            }
        }
        val contentLayout = measureGroup(listOf(node.content), context.copy(isCramped = true))
        measurePreparedHorizontalAccent(node, contentLayout, context, density)?.let { return it }

        if (node.accentType in stretchedDecorations) {
            return measureStretchedDecoration(node, contentLayout, context, density)
        }

        // 判断是否是宽装饰（需要横向拉伸）
        val isWideAccent = when (node.accentType) {
            AccentType.WIDEHAT, AccentType.OVERRIGHTARROW, AccentType.OVERLEFTARROW,
            AccentType.OVERLINE, AccentType.UNDERLINE,
            AccentType.OVERBRACE, AccentType.UNDERBRACE,
            AccentType.OVERBRACKET, AccentType.UNDERBRACKET,
            AccentType.WIDECHECK, AccentType.OVERLEFTRIGHTARROW,
            AccentType.UNDERLEFTARROW, AccentType.UNDERRIGHTARROW,
            AccentType.OVERPAREN, AccentType.UNDERPAREN,
            AccentType.CANCEL, AccentType.BCANCEL, AccentType.XCANCEL -> true

            else -> false
        }

        if (isWideAccent) {
            return measureWideAccent(node, contentLayout, context, density)
        }

        // KaTeX renders \vec with a dedicated SVG. A standalone text arrow has
        // a normal text baseline, so clipping its line box makes it sink into
        // the accented glyph. Draw the compact arrow independently instead.
        if (node.accentType == AccentType.VEC) {
            return measureVectorAccent(node.content, contentLayout, context, density, node.skewMu)
        }

        // 普通字符装饰
        val accentChar = when (node.accentType) {
            AccentType.HAT -> "^"
            AccentType.TILDE -> "~"
            AccentType.BAR -> "ˉ"
            AccentType.DOT -> "˙"
            AccentType.DDOT -> "¨"
            AccentType.DDDOT -> "⃛"
            AccentType.DDDDOT -> "⃜"
            AccentType.GRAVE -> "ˋ"
            AccentType.ACUTE -> "ˊ"
            AccentType.CHECK -> "ˇ"
            AccentType.BREVE -> "˘"
            AccentType.RING -> "˚"
            else -> ""
        }

        val customProvider = context.mathFontProvider?.takeUnless { it.usesKaTeXSizeFonts }
        val accentContext = context.copy(
            fontFamily = customProvider?.fontFamilyFor(MathFontRole.ROMAN)
                ?: context.fontFamilies?.main ?: context.fontFamily,
            fontStyle = FontStyle.Normal,
            fontWeight = FontWeight.Normal
        )
        val result = measurer.measure(AnnotatedString(accentChar), accentContext.textStyle())
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val accentMetrics = KaTeXFontMetrics.mainAccentVerticalMetrics(accentChar.first().code)
        val accentHeight = fontSizePx * accentMetrics.height
        val accentDepth = fontSizePx * accentMetrics.depth
        val ink = customProvider?.fontBytes(MathFontRole.ROMAN)?.let {
            measureGlyphBounds(accentChar, fontSizePx, it)
        }
        // 非 KaTeX 的 spacing accent 不具有 KaTeX 的基线，必须用同字体的有符号墨迹边界。
        val inkTop = ink?.inkTopPx ?: -result.firstBaseline
        val inkBottom = ink?.inkBottomPx ?: (result.size.height - result.firstBaseline)
        val accentLayout = if (customProvider == null) {
            NodeLayout(result.size.width.toFloat(), accentHeight + accentDepth, accentHeight) { x, y ->
                drawText(result, topLeft = Offset(x, y + accentHeight - result.firstBaseline))
            }
        } else {
            NodeLayout(result.size.width.toFloat(), inkBottom - inkTop, max(0f, -inkTop)) { x, y ->
                drawText(result, topLeft = Offset(x, y - inkTop - result.firstBaseline))
            }
        }

        val attachment = baseAttachment(node.content, contentLayout, context, fontSizePx, contentLayout.width / 2f)
        val accentAttachment = customProvider?.topAccentAttachment(accentChar, fontSizePx, accentLayout.width)
            ?.takeIf { it.isFinite() } ?: accentLayout.width / 2f
        val rawAccentLeft = attachment - accentAttachment + fontSizePx * node.skewMu / 18f
        val left = min(0f, rawAccentLeft)
        val right = max(contentLayout.width, rawAccentLeft + accentLayout.width)
        val width = right - left
        val contentX = -left
        val accentX = rawAccentLeft - left
        val vertical = if (customProvider == null) {
            calculateKaTeXAccentVerticalPlacement(
                baseHeight = contentLayout.baseline,
                baseDepth = contentLayout.height - contentLayout.baseline,
                accentHeight = accentHeight,
                accentDepth = accentDepth,
                xHeight = context.mathFontProvider?.xHeight(fontSizePx) ?: fontSizePx * 0.431f
            )
        } else {
            calculateInkAccentVerticalPlacement(
                contentLayout.height, contentLayout.baseline, accentLayout.height,
                max(0f, customProvider.fractionRuleThickness(fontSizePx))
            )
        }

        return NodeLayout(
            width,
            vertical.totalHeight,
            vertical.baseline
        ) { x, y ->
            accentLayout.draw(this, x + accentX, y + vertical.accentY)
            contentLayout.draw(this, x + contentX, y + vertical.contentY)
        }
    }

    private fun measureVectorAccent(
        contentNode: LatexNode,
        contentLayout: NodeLayout,
        context: RenderContext,
        density: Density,
        skewMu: Float
    ): NodeLayout {
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val strokeWidth = max(with(density) { 1f.dp.toPx() }, fontSizePx * 0.04f)
        val strokeHalf = strokeWidth / 2f
        val arrowWidth = fontSizePx * 0.471f
        val arrowInkHeight = fontSizePx * 0.16f
        val arrowHeadLength = fontSizePx * 0.12f
        val gap = fontSizePx * 0.04f

        val attachment = baseAttachment(
            contentNode, contentLayout, context, fontSizePx,
            (contentLayout.width - contentLayout.italicCorrection).coerceAtLeast(0f) / 2f
        )

        val rawArrowLeft = attachment - arrowWidth / 2f + fontSizePx * skewMu / 18f
        val left = min(0f, rawArrowLeft - strokeHalf)
        val right = max(contentLayout.width, rawArrowLeft + arrowWidth + strokeHalf)
        val width = right - left
        val contentX = -left
        val arrowLeft = rawArrowLeft - left
        val contentY = arrowInkHeight + gap + strokeWidth
        val height = contentY + contentLayout.height
        val baseline = contentY + contentLayout.baseline

        return NodeLayout(width, height, baseline) { x, y ->
            val centerY = y + strokeHalf + arrowInkHeight / 2f
            val startX = x + arrowLeft + strokeHalf
            val endX = x + arrowLeft + arrowWidth - strokeHalf
            drawLine(
                color = context.color,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
            drawLine(
                color = context.color,
                start = Offset(endX - arrowHeadLength, centerY - arrowInkHeight / 2f),
                end = Offset(endX, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
            drawLine(
                color = context.color,
                start = Offset(endX - arrowHeadLength, centerY + arrowInkHeight / 2f),
                end = Offset(endX, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
            contentLayout.draw(this, x + contentX, y + contentY)
        }
    }

    private fun baseAttachment(
        node: LatexNode,
        layout: NodeLayout,
        context: RenderContext,
        fontSizePx: Float,
        fallback: Float
    ): Float {
        val advance = (layout.width - layout.italicCorrection).coerceAtLeast(0f)
        if (context.mathFontProvider?.usesKaTeXSizeFonts == false) {
            return layout.topAccentAttachment ?: fallback
        }
        val character = singleBaseCharacter(node) ?: return fallback
        return context.mathFontProvider?.topAccentAttachment(character, fontSizePx, advance)
            ?.takeIf { it >= 0f } ?: advance / 2f
    }

    private fun singleBaseCharacter(node: LatexNode): String? = when (node) {
        is LatexNode.Text -> node.content.takeIf { it.length == 1 }
        is LatexNode.Symbol -> node.unicode.ifEmpty { node.symbol }.takeIf { it.length == 1 }
        is LatexNode.Group -> node.children.singleOrNull()?.let(::singleBaseCharacter)
        else -> null
    }

    /** 先尝试真实横向字形；缺失能力仍由原来的宽重音／装饰分支完整回退。 */
    private fun measurePreparedHorizontalAccent(
        node: LatexNode.Accent, body: NodeLayout, context: RenderContext, density: Density,
    ): NodeLayout? {
        val type = node.accentType
        val codePoint = when (type) {
            AccentType.WIDEHAT -> 0x0302
            AccentType.WIDETILDE -> 0x0303
            AccentType.OVERBRACE -> 0x23de
            AccentType.UNDERBRACE -> 0x23df
            else -> return null
        }
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val prepared = context.mathFontProvider?.stretchHorizontal(codePoint, fontSizePx, body.width) ?: return null
        val attachment = if (type == AccentType.WIDEHAT || type == AccentType.WIDETILDE) {
            baseAttachment(node.content, body, context, fontSizePx, body.width / 2f)
        } else body.width / 2f
        val rawLeft = attachment - prepared.topAccentAttachmentPx - prepared.origin.x + fontSizePx * node.skewMu / 18f
        val left = min(0f, rawLeft)
        val right = max(body.width, rawLeft + prepared.widthPx)
        val gap = fontSizePx * if (type == AccentType.WIDETILDE) 0.07f else MathConstants.WIDE_ACCENT_DEFAULT_GAP
        val isUnder = type == AccentType.UNDERBRACE
        val contentY = if (isUnder) 0f else prepared.heightPx + gap
        val accentY = if (isUnder) body.height + gap else 0f
        return NodeLayout(right - left, body.height + prepared.heightPx + gap, body.baseline + contentY) { x, y ->
            prepared.draw(this, context.color, x + rawLeft - left, y + accentY)
            body.draw(this, x - left, y + contentY)
        }
    }

    private fun measureStretchedDecoration(
        node: LatexNode.Accent, body: NodeLayout, context: RenderContext, density: Density,
    ): NodeLayout {
        val type = node.accentType
        val below = type in underDecorations
        val em = with(density) { context.fontSize.toPx() }
        val ink = em * 0.21f
        val gap = em * 0.07f
        val stroke = em * 0.04f
        val width = max(body.width, em * 0.5f)
        val head = min(em * 0.19f, width / 3f)
        val path = Path().apply {
            fun line(y: Float) {
                moveTo(0f, y)
                lineTo(width, y)
            }
            fun arrowHead(right: Boolean, bothSides: Boolean) {
                val tip = if (right) width else 0f
                val base = if (right) width - head else head
                moveTo(base, 0f)
                lineTo(tip, ink / 2f)
                if (bothSides) lineTo(base, ink)
            }
            when (type) {
                AccentType.OVER_RIGHT_DOUBLE -> {
                    line(ink * .30f)
                    line(ink * .70f)
                    arrowHead(right = true, bothSides = true)
                }
                AccentType.OVER_LEFT_HARPOON, AccentType.OVER_RIGHT_HARPOON, AccentType.UNDER_BOTH_ARROWS -> {
                    line(ink / 2f)
                    if (type != AccentType.OVER_RIGHT_HARPOON) arrowHead(false, below)
                    if (type != AccentType.OVER_LEFT_HARPOON) arrowHead(true, below)
                }
                AccentType.OVER_SEGMENT, AccentType.UNDER_SEGMENT, AccentType.OVER_GROUP, AccentType.UNDER_GROUP -> {
                    val edge = if (below) ink else 0f
                    val tip = ink - edge
                    moveTo(0f, tip)
                    if (type == AccentType.OVER_GROUP || type == AccentType.UNDER_GROUP) {
                        quadraticTo(0f, edge, head, edge)
                        lineTo(width - head, edge)
                        quadraticTo(width, edge, width, tip)
                    } else {
                        lineTo(0f, edge)
                        lineTo(width, edge)
                        lineTo(width, tip)
                    }
                }
                // Font-independent wide waves; do not stretch an ordinary tilde glyph.
                AccentType.WIDETILDE, AccentType.UNDER_TILDE -> {
                    moveTo(0f, ink / 2f)
                    cubicTo(width / 6f, 0f, width / 3f, 0f, width / 2f, ink / 2f)
                    cubicTo(width * 2f / 3f, ink, width * 5f / 6f, ink, width, ink / 2f)
                }
                else -> Unit
            }
        }
        // 将装饰与内容分别居中，装饰区全部计入高度，避免下装饰被下一行遮盖。
        val extra = ink + gap + stroke
        val bodyTop = if (below) 0f else extra
        val accentTop = if (below) body.height + gap else 0f
        val skew = if (type == AccentType.WIDETILDE) em * node.skewMu / 18f else 0f
        val bodyX = max(0f, -skew) + (width + stroke - body.width) / 2f
        val accentX = max(0f, skew) + stroke / 2f
        return NodeLayout(width + stroke + kotlin.math.abs(skew), body.height + extra, bodyTop + body.baseline) { x, y ->
            body.draw(this, x + bodyX, y + bodyTop)
            withTransform({ translate(left = x + accentX, top = y + accentTop + stroke / 2f) }) {
                drawPath(path, context.color, style = Stroke(stroke))
            }
        }
    }

    private companion object {
        val underDecorations = setOf(AccentType.UNDER_BOTH_ARROWS, AccentType.UNDER_GROUP,
            AccentType.UNDER_SEGMENT, AccentType.UNDER_TILDE)
        val stretchedDecorations = underDecorations + setOf(AccentType.OVER_RIGHT_DOUBLE,
            AccentType.OVER_LEFT_HARPOON, AccentType.OVER_RIGHT_HARPOON, AccentType.OVER_GROUP, AccentType.OVER_SEGMENT,
            AccentType.WIDETILDE)
    }

    /**
     * 测量宽装饰（自绘图形）
     *
     * 根据内容宽度，动态绘制横线、大括号、箭头或宽帽子。
     * Path 以 (0,0) 为原点构建，draw 时通过 translate 偏移。
     * NodeLayout 尺寸包含 Stroke 半宽。
     */
    private fun measureWideAccent(
        node: LatexNode.Accent,
        contentLayout: NodeLayout,
        context: RenderContext,
        density: Density
    ): NodeLayout {
        val isUnder = node.accentType == AccentType.UNDERLINE ||
                node.accentType == AccentType.UNDERBRACE ||
                node.accentType == AccentType.UNDERBRACKET ||
                node.accentType == AccentType.UNDERLEFTARROW ||
                node.accentType == AccentType.UNDERRIGHTARROW ||
                node.accentType == AccentType.UNDERPAREN

        val isArrowAccent = node.accentType == AccentType.OVERRIGHTARROW ||
                node.accentType == AccentType.OVERLEFTARROW ||
                node.accentType == AccentType.OVERLEFTRIGHTARROW ||
                node.accentType == AccentType.UNDERLEFTARROW ||
                node.accentType == AccentType.UNDERRIGHTARROW

        val strokeWidth = when (node.accentType) {
            AccentType.OVERBRACE, AccentType.UNDERBRACE -> with(density) { 1.2f.dp.toPx() }
            AccentType.OVERBRACKET, AccentType.UNDERBRACKET -> with(density) { 1.2f.dp.toPx() }
            AccentType.WIDEHAT, AccentType.WIDECHECK,
            AccentType.OVERPAREN, AccentType.UNDERPAREN -> with(density) { 1.5f.dp.toPx() }
            AccentType.OVERLINE, AccentType.UNDERLINE,
            AccentType.OVERRIGHTARROW, AccentType.OVERLEFTARROW,
            AccentType.OVERLEFTRIGHTARROW, AccentType.UNDERLEFTARROW,
            AccentType.UNDERRIGHTARROW -> with(density) { 1.5f.dp.toPx() }

            AccentType.CANCEL, AccentType.BCANCEL, AccentType.XCANCEL -> with(density) { 1.5f.dp.toPx() }
            else -> with(density) { 1.5f.dp.toPx() }
        }
        val strokeHalf = strokeWidth / 2f

        val accentHeight = when (node.accentType) {
            AccentType.OVERLINE, AccentType.UNDERLINE -> with(density) { 2f.dp.toPx() }
            AccentType.OVERRIGHTARROW, AccentType.OVERLEFTARROW,
            AccentType.OVERLEFTRIGHTARROW, AccentType.UNDERLEFTARROW,
            AccentType.UNDERRIGHTARROW ->
                with(density) { (context.fontSize * MathConstants.WIDE_ACCENT_ARROW_HEIGHT).toPx() }

            else -> with(density) { (context.fontSize * MathConstants.WIDE_ACCENT_DEFAULT_HEIGHT).toPx() }
        }
        val gap = when {
            isArrowAccent -> with(density) { (context.fontSize * MathConstants.WIDE_ACCENT_ARROW_GAP).toPx() }
            else -> with(density) { (context.fontSize * MathConstants.WIDE_ACCENT_DEFAULT_GAP).toPx() }
        }

        val width = contentLayout.width
        // 总高度包含 Stroke 半宽
        val totalHeight = contentLayout.height + accentHeight + gap + strokeHalf

        // Measure 阶段：以 (0,0) 为原点预构建 Path
        val accentPath: Path? = when (node.accentType) {
            AccentType.OVERBRACE -> {
                val leftX = 0f
                val rightX = width
                val centerX = width / 2
                val topY = 0f
                val bottomY = accentHeight
                val tipHeight = accentHeight * 0.25f
                val shoulderY = topY + tipHeight
                val curveWidth = min(width / 2, accentHeight)

                Path().apply {
                    moveTo(leftX, bottomY)
                    cubicTo(
                        leftX,
                        bottomY - (bottomY - shoulderY) * 0.6f,
                        leftX + curveWidth * 0.4f,
                        shoulderY,
                        leftX + curveWidth,
                        shoulderY
                    )
                    lineTo(centerX - curveWidth, shoulderY)
                    cubicTo(
                        centerX - curveWidth * 0.4f,
                        shoulderY,
                        centerX,
                        shoulderY - tipHeight * 0.6f,
                        centerX,
                        topY
                    )
                    cubicTo(
                        centerX,
                        shoulderY - tipHeight * 0.6f,
                        centerX + curveWidth * 0.4f,
                        shoulderY,
                        centerX + curveWidth,
                        shoulderY
                    )
                    lineTo(rightX - curveWidth, shoulderY)
                    cubicTo(
                        rightX - curveWidth * 0.4f,
                        shoulderY,
                        rightX,
                        bottomY - (bottomY - shoulderY) * 0.6f,
                        rightX,
                        bottomY
                    )
                }
            }

            AccentType.UNDERBRACE -> {
                val leftX = 0f
                val rightX = width
                val centerX = width / 2
                val topY = 0f
                val bottomY = accentHeight
                val tipHeight = accentHeight * 0.25f
                val shoulderY = bottomY - tipHeight
                val curveWidth = min(width / 2, accentHeight)

                Path().apply {
                    moveTo(leftX, topY)
                    cubicTo(
                        leftX,
                        topY + (shoulderY - topY) * 0.6f,
                        leftX + curveWidth * 0.4f,
                        shoulderY,
                        leftX + curveWidth,
                        shoulderY
                    )
                    lineTo(centerX - curveWidth, shoulderY)
                    cubicTo(
                        centerX - curveWidth * 0.4f,
                        shoulderY,
                        centerX,
                        shoulderY + tipHeight * 0.6f,
                        centerX,
                        bottomY
                    )
                    cubicTo(
                        centerX,
                        shoulderY + tipHeight * 0.6f,
                        centerX + curveWidth * 0.4f,
                        shoulderY,
                        centerX + curveWidth,
                        shoulderY
                    )
                    lineTo(rightX - curveWidth, shoulderY)
                    cubicTo(
                        rightX - curveWidth * 0.4f,
                        shoulderY,
                        rightX,
                        topY + (shoulderY - topY) * 0.6f,
                        rightX,
                        topY
                    )
                }
            }

            AccentType.OVERBRACKET -> {
                // 方括号形状：┌──────┐
                Path().apply {
                    moveTo(0f, accentHeight)
                    lineTo(0f, 0f)
                    lineTo(width, 0f)
                    lineTo(width, accentHeight)
                }
            }

            AccentType.UNDERBRACKET -> {
                // 方括号形状：└──────┘
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(0f, accentHeight)
                    lineTo(width, accentHeight)
                    lineTo(width, 0f)
                }
            }

            AccentType.WIDEHAT -> {
                val bottomY = accentHeight
                Path().apply {
                    moveTo(0f, bottomY)
                    lineTo(width / 2, 0f)
                    lineTo(width, bottomY)
                }
            }

            AccentType.WIDECHECK -> Path().apply {
                moveTo(0f, 0f)
                lineTo(width / 2, accentHeight)
                lineTo(width, 0f)
            }

            AccentType.OVERPAREN -> Path().apply {
                moveTo(0f, accentHeight)
                cubicTo(width * 0.2f, 0f, width * 0.8f, 0f, width, accentHeight)
            }

            AccentType.UNDERPAREN -> Path().apply {
                moveTo(0f, 0f)
                cubicTo(width * 0.2f, accentHeight, width * 0.8f, accentHeight, width, 0f)
            }

            AccentType.OVERRIGHTARROW, AccentType.UNDERRIGHTARROW -> {
                val arrowHeadSize = with(density) { 4f.dp.toPx() }
                Path().apply {
                    moveTo(width, accentHeight / 2)
                    lineTo(width - arrowHeadSize, accentHeight / 2 - arrowHeadSize / 2)
                    lineTo(width - arrowHeadSize, accentHeight / 2 + arrowHeadSize / 2)
                    close()
                }
            }

            AccentType.OVERLEFTARROW, AccentType.UNDERLEFTARROW -> {
                val arrowHeadSize = with(density) { 4f.dp.toPx() }
                Path().apply {
                    moveTo(0f, accentHeight / 2)
                    lineTo(arrowHeadSize, accentHeight / 2 - arrowHeadSize / 2)
                    lineTo(arrowHeadSize, accentHeight / 2 + arrowHeadSize / 2)
                    close()
                }
            }

            AccentType.OVERLEFTRIGHTARROW -> {
                val arrowHeadSize = with(density) { 4f.dp.toPx() }
                Path().apply {
                    moveTo(0f, accentHeight / 2)
                    lineTo(arrowHeadSize, accentHeight / 2 - arrowHeadSize / 2)
                    lineTo(arrowHeadSize, accentHeight / 2 + arrowHeadSize / 2)
                    close()
                    moveTo(width, accentHeight / 2)
                    lineTo(width - arrowHeadSize, accentHeight / 2 - arrowHeadSize / 2)
                    lineTo(width - arrowHeadSize, accentHeight / 2 + arrowHeadSize / 2)
                    close()
                }
            }

            else -> null
        }

        val skew = with(density) { context.fontSize.toPx() } * node.skewMu / 18f
        return NodeLayout(
            width + kotlin.math.abs(skew),
            totalHeight,
            contentLayout.baseline + (if (isUnder) 0f else accentHeight + gap)
        ) { originX, y ->
            val x = originX + max(0f, skew)
            val contentX = originX + max(0f, -skew)
            val accentY = if (isUnder) y + contentLayout.height + gap else y
            val contentY = if (isUnder) y else y + accentHeight + gap

            when (node.accentType) {
                AccentType.OVERLINE, AccentType.UNDERLINE -> {
                    drawLine(
                        color = context.color,
                        start = Offset(x, accentY + strokeHalf),
                        end = Offset(x + width, accentY + strokeHalf),
                        strokeWidth = strokeWidth
                    )
                }

                AccentType.OVERBRACE, AccentType.UNDERBRACE,
                AccentType.OVERBRACKET, AccentType.UNDERBRACKET,
                AccentType.WIDEHAT, AccentType.WIDECHECK,
                AccentType.OVERPAREN, AccentType.UNDERPAREN -> {
                    accentPath?.let { path ->
                        withTransform({ translate(left = x, top = accentY) }) {
                            drawPath(
                                path = path,
                                color = context.color,
                                style = Stroke(width = strokeWidth)
                            )
                        }
                    }
                }

                AccentType.OVERRIGHTARROW, AccentType.OVERLEFTARROW,
                AccentType.OVERLEFTRIGHTARROW, AccentType.UNDERLEFTARROW,
                AccentType.UNDERRIGHTARROW -> {
                    drawLine(
                        color = context.color,
                        start = Offset(x, accentY + accentHeight / 2),
                        end = Offset(x + width, accentY + accentHeight / 2),
                        strokeWidth = strokeWidth
                    )
                    accentPath?.let { path ->
                        withTransform({ translate(left = x, top = accentY) }) {
                            drawPath(path = path, color = context.color)
                        }
                    }
                }

                AccentType.CANCEL -> {
                    drawLine(
                        color = context.color,
                        start = Offset(x, contentY + contentLayout.height),
                        end = Offset(x + width, contentY),
                        strokeWidth = strokeWidth
                    )
                }

                AccentType.BCANCEL -> {
                    // 反向取消线：从左上到右下
                    drawLine(
                        color = context.color,
                        start = Offset(x, contentY),
                        end = Offset(x + width, contentY + contentLayout.height),
                        strokeWidth = strokeWidth
                    )
                }

                AccentType.XCANCEL -> {
                    // 交叉取消线：两条对角线
                    drawLine(
                        color = context.color,
                        start = Offset(x, contentY + contentLayout.height),
                        end = Offset(x + width, contentY),
                        strokeWidth = strokeWidth
                    )
                    drawLine(
                        color = context.color,
                        start = Offset(x, contentY),
                        end = Offset(x + width, contentY + contentLayout.height),
                        strokeWidth = strokeWidth
                    )
                }

                else -> {}
            }

            contentLayout.draw(this, contentX, contentY)
        }
    }
}

/** 非 KaTeX 重音使用已归一化的墨迹盒，不能沿用 KaTeX 字符的负 clearance。 */
internal fun calculateInkAccentVerticalPlacement(
    baseHeight: Float,
    baseBaseline: Float,
    accentInkHeight: Float,
    gap: Float
): AccentVerticalPlacement {
    val contentY = accentInkHeight + gap
    return AccentVerticalPlacement(
        totalHeight = contentY + baseHeight,
        baseline = contentY + baseBaseline,
        contentY = contentY,
        accentY = 0f
    )
}

/** KaTeX `firstBaseline` vlist placement for a non-stretchy accent. */
internal data class AccentVerticalPlacement(
    val totalHeight: Float,
    val baseline: Float,
    val contentY: Float,
    val accentY: Float
)

internal fun calculateKaTeXAccentVerticalPlacement(
    baseHeight: Float,
    baseDepth: Float,
    accentHeight: Float,
    accentDepth: Float,
    xHeight: Float
): AccentVerticalPlacement {
    val clearance = min(baseHeight, xHeight)
    val accentExtentAboveBaseline = baseHeight - clearance + accentHeight + accentDepth
    val heightAboveBaseline = max(baseHeight, accentExtentAboveBaseline)
    return AccentVerticalPlacement(
        totalHeight = heightAboveBaseline + baseDepth,
        baseline = heightAboveBaseline,
        contentY = heightAboveBaseline - baseHeight,
        accentY = heightAboveBaseline - accentExtentAboveBaseline
    )
}
