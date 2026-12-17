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

package com.hrm.latex.parser.visitor

import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.component.handler.isImageSource
import com.hrm.latex.parser.util.codePointWidthAt
import kotlin.math.round

private val bboxMathMlDimensionPattern =
    Regex("""(-?\d+(?:\.\d+)?)(px|pt|em|ex|mm|cm|in)""", RegexOption.IGNORE_CASE)

private const val defaultTextFont = " style=\"font-family: serif; font-weight: normal; font-style: normal\""
private val htmlAttribute = Regex("(?:id|class|data-[A-Za-z0-9_-]+)")
private val htmlColor = Regex("[A-Za-z]+|#[0-9a-fA-F]{3}|#[0-9a-fA-F]{6}")

/**
 * LaTeX AST → MathML 转换访问者
 *
 * 将 LaTeX 语法树转换为 Presentation MathML 标记语言，
 * 用于提升 Web 可访问性和跨平台数学公式交换。
 *
 * 用法示例：
 * ```kotlin
 * val mathml = MathMLVisitor.convert(document)
 * // 生成完整的 <math> 元素
 * ```
 *
 * 支持的 MathML 元素：
 * - `<mi>` 标识符（变量）
 * - `<mn>` 数字
 * - `<mo>` 运算符
 * - `<mfrac>` 分数
 * - `<msqrt>` / `<mroot>` 根号
 * - `<msup>` / `<msub>` / `<msubsup>` 上下标
 * - `<mover>` / `<munder>` / `<munderover>` 上下装饰
 * - `<mtable>` / `<mtr>` / `<mtd>` 矩阵
 * - `<mrow>` 行分组
 * - `<mtext>` 文本
 * - `<mstyle>` 样式
 * - `<menclose>` 围框/取消线
 * - `<mphantom>` 幻影
 */
class MathMLVisitor : BaseLatexVisitor<String>() {
    private var currentFontScale: Float = 1.0f
    private var textStyleActive = false
    private var smallCaps = false
    private var slopedShape = false

    companion object {
        /**
         * 将 LaTeX AST 转换为完整的 MathML 字符串
         * @param node AST 根节点
         * @param displayMode 是否为 display 模式（block 或 inline）
         * @return 完整的 <math> 元素字符串
         */
        fun convert(node: LatexNode, displayMode: Boolean = true): String {
            val visitor = MathMLVisitor()
            visitor.currentMathStyle = if (displayMode) 0 else 1
            val body = visitor.visit(node)
            val display = if (displayMode) "block" else "inline"
            return "<math xmlns=\"http://www.w3.org/1998/Math/MathML\" display=\"$display\">$body</math>"
        }

        /**
         * 将 LaTeX Document 转换为 MathML
         */
        fun convert(document: LatexNode.Document, displayMode: Boolean = true): String {
            return convert(document as LatexNode, displayMode)
        }
    }

    override fun defaultVisit(node: LatexNode): String = ""

    override fun visitDocument(node: LatexNode.Document): String {
        return mrow(node.children.joinToString("") { visit(it) })
    }

    override fun visitText(node: LatexNode.Text): String {
        if (textStyleActive) return textElement(node.content)
        return buildString {
            var offset = 0
            while (offset < node.content.length) {
                val char = node.content[offset]
                val end = offset + node.content.codePointWidthAt(offset)
                if (char != ' ') {
                    val element = when {
                        char.isDigit() -> "mn"
                        char.isLetter() -> "mi"
                        else -> "mo"
                    }
                    append('<').append(element).append('>')
                    append(escapeXml(node.content.substring(offset, end)))
                    append("</").append(element).append('>')
                }
                offset = end
            }
        }
    }

    override fun visitInlineMath(node: LatexNode.InlineMath): String =
        withTextStyle(active = false, caps = false, sloped = false) { mrow(node.children.joinToString("") { visit(it) }) }

    override fun visitDisplayMath(node: LatexNode.DisplayMath): String =
        withTextStyle(active = false, caps = false, sloped = slopedShape) { mrow(node.children.joinToString("") { visit(it) }) }

    private inline fun withTextStyle(active: Boolean, caps: Boolean, sloped: Boolean, content: () -> String): String {
        val previousActive = textStyleActive
        val previousCaps = smallCaps
        val previousSlope = slopedShape
        textStyleActive = active
        smallCaps = caps
        slopedShape = sloped
        return try {
            content()
        } finally {
            textStyleActive = previousActive
            smallCaps = previousCaps
            slopedShape = previousSlope
        }
    }

    override fun visitGroup(node: LatexNode.Group): String {
        return mrow(node.children.joinToString("") { visit(it) })
    }

    override fun visitSuperscript(node: LatexNode.Superscript): String {
        return "<msup>${visit(node.base)}${visit(node.exponent)}</msup>"
    }

    override fun visitSubscript(node: LatexNode.Subscript): String {
        return "<msub>${visit(node.base)}${visit(node.index)}</msub>"
    }

    override fun visitFraction(node: LatexNode.Fraction): String {
        val lineThickness = if (node.style == LatexNode.Fraction.FractionStyle.RULELESS) {
            " linethickness=\"0\""
        } else {
            ""
        }
        val frac = "<mfrac$lineThickness>${visit(node.numerator)}${visit(node.denominator)}</mfrac>"
        return when (node.style) {
            LatexNode.Fraction.FractionStyle.DISPLAY,
            LatexNode.Fraction.FractionStyle.CONTINUED ->
                "<mstyle displaystyle=\"true\">$frac</mstyle>"

            LatexNode.Fraction.FractionStyle.TEXT ->
                "<mstyle displaystyle=\"false\">$frac</mstyle>"

            LatexNode.Fraction.FractionStyle.RULELESS,
            LatexNode.Fraction.FractionStyle.NORMAL ->
                frac
        }
    }

    override fun visitRoot(node: LatexNode.Root): String {
        return if (node.index != null) {
            "<mroot>${visit(node.content)}${visit(node.index)}</mroot>"
        } else {
            "<msqrt>${visit(node.content)}</msqrt>"
        }
    }

    override fun visitMatrix(node: LatexNode.Matrix): String {
        val (open, close) = when (node.type) {
            LatexNode.Matrix.MatrixType.PAREN -> "(" to ")"
            LatexNode.Matrix.MatrixType.BRACKET -> "[" to "]"
            LatexNode.Matrix.MatrixType.BRACE -> "{" to "}"
            LatexNode.Matrix.MatrixType.VBAR -> "|" to "|"
            LatexNode.Matrix.MatrixType.DOUBLE_VBAR -> "‖" to "‖"
            LatexNode.Matrix.MatrixType.PLAIN -> "" to ""
        }
        val table = buildTable(node.rows, node.rowStretch, node.columnSep)
        return if (open.isNotEmpty()) {
            mrow("<mo>$open</mo>$table<mo>$close</mo>")
        } else {
            table
        }
    }

    override fun visitCommutativeDiagram(node: LatexNode.CommutativeDiagram): String =
        "<mstyle displaystyle=\"true\" scriptlevel=\"0\">${buildTable(node.rows)}</mstyle>"

    override fun visitDiagramConnector(node: LatexNode.DiagramConnector): String {
        val first = node.firstLabel?.let { visit(it) }
        val second = node.secondLabel?.let { visit(it) }
        return when (node.kind) {
            LatexNode.DiagramConnector.Kind.NONE -> mrow("")
            LatexNode.DiagramConnector.Kind.UP, LatexNode.DiagramConnector.Kind.DOWN, LatexNode.DiagramConnector.Kind.VERTICAL_EQUAL -> {
                val symbol = when (node.kind) {
                    LatexNode.DiagramConnector.Kind.UP -> "↑"
                    LatexNode.DiagramConnector.Kind.DOWN -> "↓"
                    else -> "‖"
                }
                fun side(label: String?) = label?.let { "<mstyle displaystyle=\"false\" scriptlevel=\"1\">$it</mstyle>" }.orEmpty()
                mrow("${side(first)}<mo stretchy=\"true\" minsize=\"1.8em\" maxsize=\"1.8em\">$symbol</mo>${side(second)}")
            }
            else -> {
                val symbol = when (node.kind) {
                    LatexNode.DiagramConnector.Kind.RIGHT -> "→"
                    LatexNode.DiagramConnector.Kind.LEFT -> "←"
                    else -> "="
                }
                val arrow = "<mo stretchy=\"true\" minsize=\"${escapeXml(node.minWidth)}\">$symbol</mo>"
                when {
                    first != null && second != null -> "<munderover>$arrow$second$first</munderover>"
                    first != null -> "<mover>$arrow$first</mover>"
                    second != null -> "<munder>$arrow$second</munder>"
                    else -> arrow
                }
            }
        }
    }

    override fun visitArray(node: LatexNode.Array): String {
        return buildTable(node.rows, node.rowStretch, node.columnSep, node.tightColumnBoundaries, columnSpec = node.alignment)
    }

    override fun visitSymbol(node: LatexNode.Symbol): String {
        val unicode = node.unicode
        return if (unicode.length == 1 && unicode[0].isLetter()) {
            "<mi>${escapeXml(unicode)}</mi>"
        } else {
            "<mo>${escapeXml(unicode)}</mo>"
        }
    }

    override fun visitHtml(node: LatexNode.Html): String {
        val attributes = buildString {
            for ((key, value) in node.attributes) {
                if (htmlAttribute.matches(key)) append(" $key=\"${escapeXml(value)}\"")
            }
            node.color?.takeIf(htmlColor::matches)?.let { append(" style=\"color: $it;\"") }
        }
        return "<mrow$attributes>${node.content.joinToString("") { visit(it) }}</mrow>"
    }

    override fun visitInlineImage(node: LatexNode.InlineImage): String {
        if (!isImageSource(node.source)) return "<mtext>${escapeXml(node.alt)}</mtext>"
        val width = node.width?.let { " width=\"${escapeXml(it)}\"" }.orEmpty()
        val height = escapeXml(node.totalHeight ?: node.height)
        return "<mi><mglyph src=\"${escapeXml(node.source)}\" alt=\"${escapeXml(node.alt)}\" height=\"$height\"$width/></mi>"
    }

    override fun visitProofTree(node: LatexNode.ProofTree): String {
        val conclusion = visit(node.conclusion)
        if (node.premises.isEmpty()) return conclusion
        val premises = node.premises.joinToString("<mspace width=\"1em\"/>") { visit(it) }
        val upper = if (node.rootAtTop) conclusion else premises
        val lower = if (node.rootAtTop) premises else conclusion
        val rule = node.rule.name.lowercase()
        val thickness = if (node.rule == LatexNode.ProofTree.Rule.NONE) " linethickness=\"0\"" else ""
        val left = node.leftLabel?.let { "<mspace width=\"0.3em\"/>${visit(it)}<mspace width=\"0.3em\"/>" }.orEmpty()
        val right = node.rightLabel?.let { "<mspace width=\"0.3em\"/>${visit(it)}" }.orEmpty()
        return "<mrow>$left<mfrac$thickness data-inference-rule=\"$rule\"><mrow>$upper</mrow><mrow>$lower</mrow></mfrac>$right</mrow>"
    }

    override fun visitOperator(node: LatexNode.Operator): String {
        return "<mo>${escapeXml(node.op)}</mo>"
    }

    override fun visitSpace(node: LatexNode.Space): String {
        if (node.type == LatexNode.Space.SpaceType.SOURCE) return if (textStyleActive) "<mtext> </mtext>" else ""
        if (node.type == LatexNode.Space.SpaceType.NON_BREAKING) return "<mspace width=\"0.25em\" linebreak=\"nobreak\"/>"
        val width = when (node.type) {
            LatexNode.Space.SpaceType.THIN -> "thinmathspace"
            LatexNode.Space.SpaceType.MEDIUM -> "mediummathspace"
            LatexNode.Space.SpaceType.THICK -> "thickmathspace"
            LatexNode.Space.SpaceType.QUAD -> "1em"
            LatexNode.Space.SpaceType.QQUAD -> "2em"
            LatexNode.Space.SpaceType.NEGATIVE_THIN -> "negativethinmathspace"
            LatexNode.Space.SpaceType.NORMAL, LatexNode.Space.SpaceType.NON_BREAKING -> "0.25em"
            LatexNode.Space.SpaceType.SOURCE -> "0em"
        }
        return "<mspace width=\"$width\"/>"
    }

    override fun visitHSpace(node: LatexNode.HSpace): String {
        when (node.breakHint) {
            LatexNode.HSpace.BreakHint.ALLOW -> return "<mspace width=\"0em\" linebreak=\"goodbreak\"/>"
            LatexNode.HSpace.BreakHint.FORBID -> return "<mspace width=\"0em\" linebreak=\"nobreak\"/>"
            null -> Unit
        }
        val width = node.dimension.removeSuffix("mu").toFloatOrNull()
            ?.takeIf { node.dimension.endsWith("mu") }
            ?.let { "${it / 18f}em" } ?: node.dimension
        return "<mspace width=\"${escapeXml(width)}\"/>"
    }

    override fun visitNewLine(node: LatexNode.NewLine): String = "<mspace linebreak=\"newline\"/>"

    override fun visitDelimited(node: LatexNode.Delimited): String {
        val content = node.content.joinToString("") { visit(it) }
        val left = if (node.left.isNotEmpty() && node.left != ".")
            "<mo stretchy=\"true\">${escapeXml(node.left)}</mo>" else ""
        val right = if (node.right.isNotEmpty() && node.right != ".")
            "<mo stretchy=\"true\">${escapeXml(node.right)}</mo>" else ""
        return mrow("$left$content$right")
    }

    override fun visitManualSizedDelimiter(node: LatexNode.ManualSizedDelimiter): String {
        return "<mo stretchy=\"true\">${escapeXml(node.delimiter)}</mo>"
    }

    override fun visitAccent(node: LatexNode.Accent): String {
        val content = visit(node.content)
        fun over(mark: String, stretchy: Boolean = false): String {
            val operator = if (stretchy) "<mo stretchy=\"true\">$mark</mo>" else "<mo>$mark</mo>"
            val shifted = if (node.skewMu == 0f) operator else
                "<mpadded lspace=\"${node.skewMu / 18f}em\" width=\"+0em\">$operator</mpadded>"
            val accent = if (stretchy) " accent=\"true\"" else ""
            return "<mover$accent>$content$shifted</mover>"
        }
        return when (node.accentType) {
            LatexNode.Accent.AccentType.HAT -> over("^")
            LatexNode.Accent.AccentType.TILDE -> over("~")
            LatexNode.Accent.AccentType.WIDETILDE -> over("~", stretchy = true)
            LatexNode.Accent.AccentType.BAR -> over("¯")
            LatexNode.Accent.AccentType.DOT -> over("˙")
            LatexNode.Accent.AccentType.DDOT -> over("¨")
            LatexNode.Accent.AccentType.VEC -> over("→")
            LatexNode.Accent.AccentType.OVERLINE -> over("¯")
            LatexNode.Accent.AccentType.UNDERLINE -> "<munder>$content<mo>_</mo></munder>"
            LatexNode.Accent.AccentType.OVERBRACE -> over("⏞")
            LatexNode.Accent.AccentType.UNDERBRACE -> "<munder>$content<mo>⏟</mo></munder>"
            LatexNode.Accent.AccentType.WIDEHAT -> over("^")
            LatexNode.Accent.AccentType.OVERRIGHTARROW -> over("→")
            LatexNode.Accent.AccentType.OVERLEFTARROW -> over("←")
            LatexNode.Accent.AccentType.CANCEL -> renderMenclose(content, listOf(LatexNode.Enclose.Notation.UPDIAGONALSTRIKE))
            LatexNode.Accent.AccentType.BCANCEL -> renderMenclose(content, listOf(LatexNode.Enclose.Notation.DOWNDIAGONALSTRIKE))
            LatexNode.Accent.AccentType.XCANCEL -> renderMenclose(
                content,
                listOf(
                    LatexNode.Enclose.Notation.UPDIAGONALSTRIKE,
                    LatexNode.Enclose.Notation.DOWNDIAGONALSTRIKE
                )
            )
            LatexNode.Accent.AccentType.DDDOT -> over("\u20DB")
            LatexNode.Accent.AccentType.DDDDOT -> over("\u20DC")
            LatexNode.Accent.AccentType.CENTER_NOT, LatexNode.Accent.AccentType.SLASHED ->
                renderMenclose(content, listOf(LatexNode.Enclose.Notation.UPDIAGONALSTRIKE))
            LatexNode.Accent.AccentType.GRAVE -> over("`")
            LatexNode.Accent.AccentType.ACUTE -> over("´")
            LatexNode.Accent.AccentType.CHECK -> over("ˇ")
            LatexNode.Accent.AccentType.BREVE -> over("˘")
            LatexNode.Accent.AccentType.RING -> over("˚")
            LatexNode.Accent.AccentType.OVERBRACKET -> over("⎴")
            LatexNode.Accent.AccentType.UNDERBRACKET -> "<munder>$content<mo>⎵</mo></munder>"
            LatexNode.Accent.AccentType.WIDECHECK -> over("ˇ")
            LatexNode.Accent.AccentType.OVERLEFTRIGHTARROW ->
                over("↔")
            LatexNode.Accent.AccentType.UNDERLEFTARROW ->
                "<munder>$content<mo>←</mo></munder>"
            LatexNode.Accent.AccentType.UNDERRIGHTARROW ->
                "<munder>$content<mo>→</mo></munder>"
            LatexNode.Accent.AccentType.OVERPAREN -> over("⏜")
            LatexNode.Accent.AccentType.UNDERPAREN -> "<munder>$content<mo>⏝</mo></munder>"
            LatexNode.Accent.AccentType.OVER_RIGHT_DOUBLE -> over("⇒")
            LatexNode.Accent.AccentType.OVER_LEFT_HARPOON -> over("↼")
            LatexNode.Accent.AccentType.OVER_RIGHT_HARPOON -> over("⇀")
            LatexNode.Accent.AccentType.UNDER_BOTH_ARROWS -> "<munder>$content<mo stretchy=\"true\">↔</mo></munder>"
            LatexNode.Accent.AccentType.OVER_GROUP -> over("⏠")
            LatexNode.Accent.AccentType.UNDER_GROUP -> "<munder>$content<mo stretchy=\"true\">⏡</mo></munder>"
            LatexNode.Accent.AccentType.OVER_SEGMENT -> over("⎴")
            LatexNode.Accent.AccentType.UNDER_SEGMENT -> "<munder>$content<mo stretchy=\"true\">⎵</mo></munder>"
            LatexNode.Accent.AccentType.UNDER_TILDE -> "<munder>$content<mo stretchy=\"true\">~</mo></munder>"
        }
    }

    override fun visitExtensibleArrow(node: LatexNode.ExtensibleArrow): String {
        val arrowChar = when (node.direction) {
            LatexNode.ExtensibleArrow.Direction.RIGHT -> "→"
            LatexNode.ExtensibleArrow.Direction.LEFT -> "←"
            LatexNode.ExtensibleArrow.Direction.BOTH -> "↔"
            LatexNode.ExtensibleArrow.Direction.HOOK_RIGHT -> "↪"
            LatexNode.ExtensibleArrow.Direction.HOOK_LEFT -> "↩"
            LatexNode.ExtensibleArrow.Direction.RIGHT_DOUBLE -> "⇒"
            LatexNode.ExtensibleArrow.Direction.LEFT_DOUBLE -> "⇐"
            LatexNode.ExtensibleArrow.Direction.BOTH_DOUBLE -> "⇔"
            LatexNode.ExtensibleArrow.Direction.MAPSTO -> "↦"
            LatexNode.ExtensibleArrow.Direction.EQUAL -> "="
            LatexNode.ExtensibleArrow.Direction.RIGHT_HARPOON_UP -> "⇀"
            LatexNode.ExtensibleArrow.Direction.RIGHT_HARPOON_DOWN -> "⇁"
            LatexNode.ExtensibleArrow.Direction.LEFT_HARPOON_UP -> "↼"
            LatexNode.ExtensibleArrow.Direction.LEFT_HARPOON_DOWN -> "↽"
            LatexNode.ExtensibleArrow.Direction.RIGHT_LEFT_HARPOONS -> "⇌"
            LatexNode.ExtensibleArrow.Direction.LEFT_RIGHT_HARPOONS -> "⇋"
            LatexNode.ExtensibleArrow.Direction.RIGHT_LEFT_ARROWS,
            LatexNode.ExtensibleArrow.Direction.TO_FROM -> "⇄"
            LatexNode.ExtensibleArrow.Direction.TWO_HEAD_RIGHT -> "↠"
            LatexNode.ExtensibleArrow.Direction.TWO_HEAD_LEFT -> "↞"
        }
        val arrow = "<mo stretchy=\"true\">$arrowChar</mo>"
        val above = visit(node.content)
        val below = node.below?.let { visit(it) }
        return if (below != null) {
            "<munderover>$arrow${mrow(below)}${mrow(above)}</munderover>"
        } else {
            "<mover>$arrow${mrow(above)}</mover>"
        }
    }

    override fun visitStack(node: LatexNode.Stack): String {
        val base = visit(node.base)
        val above = node.above?.let { visit(it) }
        val below = node.below?.let { visit(it) }
        return when {
            above != null && below != null -> "<munderover>$base${mrow(below)}${mrow(above)}</munderover>"
            above != null -> "<mover>$base${mrow(above)}</mover>"
            below != null -> "<munder>$base${mrow(below)}</munder>"
            else -> base
        }
    }

    override fun visitStyle(node: LatexNode.Style): String {
        val legacyTextStyle = node.styleType.legacyTextStyle?.takeIf { textStyleActive }
        val styleType = legacyTextStyle ?: node.styleType
        val nextSlope = when (styleType) {
            LatexNode.Style.StyleType.TEXT_EMPHASIS -> !slopedShape
            else -> styleType.slopedShape ?: (legacyTextStyle == null && slopedShape)
        }
        val caps = when (styleType) {
            LatexNode.Style.StyleType.SMALL_CAPS, LatexNode.Style.StyleType.LEGACY_SMALL_CAPS -> true
            LatexNode.Style.StyleType.TEXT_UPRIGHT -> smallCaps && slopedShape
            LatexNode.Style.StyleType.TEXT_UPPER_LOWER_CASE,
            LatexNode.Style.StyleType.TEXT_NORMAL_SHAPE,
            LatexNode.Style.StyleType.TEXT_NORMAL,
            LatexNode.Style.StyleType.LEGACY_SLANTED -> false
            else -> legacyTextStyle == null && smallCaps
        }
        val content = withTextStyle(
            active = textStyleActive || styleType.isTextStyle,
            caps = caps,
            sloped = nextSlope
        ) {
            node.content.joinToString("") { visit(it) }
        }
        val attr = when (styleType) {
            LatexNode.Style.StyleType.BOLD, LatexNode.Style.StyleType.BOLD_SYMBOL,
            LatexNode.Style.StyleType.LEGACY_BOLD ->
                " mathvariant=\"bold\""
            LatexNode.Style.StyleType.ITALIC, LatexNode.Style.StyleType.LEGACY_ITALIC -> " mathvariant=\"italic\""
            LatexNode.Style.StyleType.MATH_NORMAL -> return mrow(content)
            LatexNode.Style.StyleType.ROMAN, LatexNode.Style.StyleType.LEGACY_ROMAN -> " mathvariant=\"normal\""
            LatexNode.Style.StyleType.SANS_SERIF, LatexNode.Style.StyleType.LEGACY_SANS_SERIF -> " mathvariant=\"sans-serif\""
            LatexNode.Style.StyleType.MONOSPACE, LatexNode.Style.StyleType.LEGACY_MONOSPACE -> " mathvariant=\"monospace\""
            LatexNode.Style.StyleType.BLACKBOARD_BOLD -> " mathvariant=\"double-struck\""
            LatexNode.Style.StyleType.FRAKTUR -> " mathvariant=\"fraktur\""
            LatexNode.Style.StyleType.SCRIPT -> " mathvariant=\"script\""
            LatexNode.Style.StyleType.CALLIGRAPHIC -> " mathvariant=\"script\""
            LatexNode.Style.StyleType.TEXT_ROMAN -> " style=\"font-family: serif\""
            LatexNode.Style.StyleType.TEXT_SANS_SERIF -> " style=\"font-family: sans-serif\""
            LatexNode.Style.StyleType.TEXT_MONOSPACE -> " style=\"font-family: monospace\""
            LatexNode.Style.StyleType.TEXT_BOLD -> " style=\"font-weight: bold\""
            LatexNode.Style.StyleType.TEXT_MEDIUM -> " style=\"font-weight: normal\""
            LatexNode.Style.StyleType.TEXT_ITALIC -> " style=\"font-style: italic\""
            LatexNode.Style.StyleType.TEXT_SLANTED -> " style=\"font-style: oblique\""
            LatexNode.Style.StyleType.TEXT_EMPHASIS -> {
                val slope = if (nextSlope) "italic" else "normal"
                " style=\"font-style: $slope\""
            }
            LatexNode.Style.StyleType.TEXT_UPRIGHT,
            LatexNode.Style.StyleType.TEXT_STRAIGHTEN,
            LatexNode.Style.StyleType.TEXT_NORMAL_SHAPE -> " style=\"font-style: normal\""
            LatexNode.Style.StyleType.TEXT_NORMAL,
            LatexNode.Style.StyleType.LEGACY_SMALL_CAPS -> defaultTextFont
            LatexNode.Style.StyleType.LEGACY_SLANTED ->
                " style=\"font-family: serif; font-weight: normal; font-style: oblique\""
            LatexNode.Style.StyleType.SMALL_CAPS,
            LatexNode.Style.StyleType.TEXT_INHERIT_SLOPE,
            LatexNode.Style.StyleType.TEXT_UPPER_LOWER_CASE -> return mrow(content)
        }
        val styled = "<mstyle$attr>$content</mstyle>"
        return if (legacyTextStyle != null) "<mstyle$defaultTextFont>$styled</mstyle>" else styled
    }

    override fun visitMathClass(node: LatexNode.MathClass): String {
        val content = node.content.joinToString("") { visit(it) }
        // TeX 类改变命令主要影响原子间距。MathML 中通过 <mrow> 分组保持结构，
        // 类语义交由使用间距表的渲染器处理（见 MathSpacing）。
        return mrow(content)
    }

    override fun visitColor(node: LatexNode.Color): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mstyle mathcolor=\"${escapeXml(node.color)}\">$content</mstyle>"
    }

    override fun visitMathChoice(node: LatexNode.MathChoice): String = visit(node.branch(currentMathStyle))

    override fun visitMathStyle(node: LatexNode.MathStyle): String {
        val content = node.content.joinToString("") { visit(it) }
        val size = when (node.mathStyleType) {
            LatexNode.MathStyle.MathStyleType.DISPLAY,
            LatexNode.MathStyle.MathStyleType.TEXT,
            LatexNode.MathStyle.MathStyleType.CRAMPED,
            LatexNode.MathStyle.MathStyleType.CRAMPED_DISPLAY,
            LatexNode.MathStyle.MathStyleType.CRAMPED_TEXT -> ""
            LatexNode.MathStyle.MathStyleType.SCRIPT,
            LatexNode.MathStyle.MathStyleType.CRAMPED_SCRIPT -> " scriptlevel=\"1\""
            LatexNode.MathStyle.MathStyleType.SCRIPT_SCRIPT,
            LatexNode.MathStyle.MathStyleType.CRAMPED_SCRIPT_SCRIPT -> " scriptlevel=\"2\""
        }
        val display = when (node.mathStyleType) {
            LatexNode.MathStyle.MathStyleType.DISPLAY,
            LatexNode.MathStyle.MathStyleType.CRAMPED_DISPLAY -> " displaystyle=\"true\""
            LatexNode.MathStyle.MathStyleType.TEXT,
            LatexNode.MathStyle.MathStyleType.CRAMPED_TEXT -> " displaystyle=\"false\""
            else -> ""
        }
        return "<mstyle$display$size>$content</mstyle>"
    }

    override fun visitFontSize(node: LatexNode.FontSize): String {
        val inheritedScale = currentFontScale
        val targetScale = node.sizeType.scaleFactor()
        currentFontScale = targetScale
        val content = try {
            node.content.joinToString("") { visit(it) }
        } finally {
            currentFontScale = inheritedScale
        }
        val size = formatPercent(targetScale / inheritedScale)
        return "<mstyle mathsize=\"$size\">$content</mstyle>"
    }

    private fun LatexNode.FontSize.SizeType.scaleFactor(): Float = when (this) {
        LatexNode.FontSize.SizeType.TINY -> 0.5f
        LatexNode.FontSize.SizeType.SIX_POINT -> 0.6f
        LatexNode.FontSize.SizeType.SCRIPT_SIZE -> 0.7f
        LatexNode.FontSize.SizeType.FOOTNOTE_SIZE -> 0.8f
        LatexNode.FontSize.SizeType.SMALL -> 0.9f
        LatexNode.FontSize.SizeType.NORMAL_SIZE -> 1.0f
        LatexNode.FontSize.SizeType.LARGE -> 1.2f
        LatexNode.FontSize.SizeType.LARGE_2 -> 1.44f
        LatexNode.FontSize.SizeType.LARGE_3 -> 1.728f
        LatexNode.FontSize.SizeType.HUGE -> 2.074f
        LatexNode.FontSize.SizeType.HUGE_2 -> 2.488f
    }

    private fun formatPercent(scale: Float): String {
        val percent = round(scale * 100_000f) / 1_000f
        return if (percent % 1f == 0f) {
            "${percent.toInt()}%"
        } else {
            "${percent.toString().trimEnd('0').trimEnd('.')}%"
        }
    }

    override fun visitTextAccent(node: LatexNode.TextAccent): String {
        val under = node.accent in setOf(LatexNode.TextAccent.Kind.CEDILLA,
            LatexNode.TextAccent.Kind.DOT_BELOW, LatexNode.TextAccent.Kind.BAR_BELOW)
        val tag = if (under) "munder" else "mover"
        val attribute = if (under) "accentunder" else "accent"
        return "<$tag $attribute=\"true\">${visit(node.content)}<mo>${node.accent.combining}</mo></$tag>"
    }

    override fun visitBigOperator(node: LatexNode.BigOperator): String {
        val symbol = when (node.operator) {
            "smallint", "intop" -> "∫"
            "ointop" -> "∮"
            else -> node.operator
        }
        val attrs = if (node.operator == "smallint") " largeop=\"false\"" else ""
        val op = "<mo$attrs>${escapeXml(symbol)}</mo>"
        val sub = node.subscript?.let { visit(it) }
        val sup = node.superscript?.let { visit(it) }
        if (node.operator in setOf("smallint", "intop", "ointop") &&
            node.limitsMode == LatexNode.BigOperator.LimitsMode.NOLIMITS) {
            return when {
                sub != null && sup != null -> "<msubsup>$op${mrow(sub)}${mrow(sup)}</msubsup>"
                sub != null -> "<msub>$op${mrow(sub)}</msub>"
                sup != null -> "<msup>$op${mrow(sup)}</msup>"
                else -> op
            }
        }
        return when {
            sub != null && sup != null -> "<munderover>$op${mrow(sub)}${mrow(sup)}</munderover>"
            sub != null -> "<munder>$op${mrow(sub)}</munder>"
            sup != null -> "<mover>$op${mrow(sup)}</mover>"
            else -> op
        }
    }

    override fun visitAligned(node: LatexNode.Aligned): String {
        return buildTable(node.rows)
    }

    override fun visitCases(node: LatexNode.Cases): String {
        val rows = node.cases.map { (expr, cond) -> listOf(expr, cond) }
        return mrow("<mo>{</mo>${buildTable(rows)}")
    }

    override fun visitSplit(node: LatexNode.Split): String {
        return buildTable(node.rows)
    }

    override fun visitMultline(node: LatexNode.Multline): String {
        val rows = node.lines.map { listOf(it) }
        val alignment = when (node.position) {
            LatexNode.Multline.Position.TOP -> "baseline 1"
            LatexNode.Multline.Position.CENTER -> "axis"
            LatexNode.Multline.Position.BOTTOM -> "baseline -1"
            null -> null
        }
        return buildTable(rows, alignment = alignment, width = node.width)
    }

    override fun visitEqnarray(node: LatexNode.Eqnarray): String {
        return buildTable(node.rows)
    }

    override fun visitSubequations(node: LatexNode.Subequations): String {
        return node.content.joinToString("") { visit(it) }
    }

    override fun visitBinomial(node: LatexNode.Binomial): String {
        return mrow("<mo>(</mo><mfrac linethickness=\"0\">${visit(node.top)}${visit(node.bottom)}</mfrac><mo>)</mo>")
    }

    override fun visitTextMode(node: LatexNode.TextMode): String {
        return if (node.content.isEmpty()) textElement(node.text)
            else withTextStyle(active = true, caps = smallCaps, sloped = slopedShape) {
                mrow(node.content.joinToString("") { visit(it) })
            }
    }

    private fun textElement(text: String): String {
        val style = if (smallCaps) " style=\"font-variant-caps: small-caps\"" else ""
        return "<mtext$style>${escapeXml(text)}</mtext>"
    }

    override fun visitNegation(node: LatexNode.Negation): String {
        return renderMenclose(visit(node.content), listOf(LatexNode.Enclose.Notation.UPDIAGONALSTRIKE))
    }

    override fun visitTag(node: LatexNode.Tag): String {
        val label = visit(node.label)
        return if (node.starred) label else mrow("<mo>(</mo>$label<mo>)</mo>")
    }

    override fun visitSubstack(node: LatexNode.Substack): String {
        return buildTable(node.rows)
    }

    override fun visitSmash(node: LatexNode.Smash): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mpadded height=\"0\" depth=\"0\">$content</mpadded>"
    }

    override fun visitVPhantom(node: LatexNode.VPhantom): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mphantom>$content</mphantom>"
    }

    override fun visitHPhantom(node: LatexNode.HPhantom): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mphantom>$content</mphantom>"
    }

    override fun visitLabel(node: LatexNode.Label): String = ""

    override fun visitRef(node: LatexNode.Ref): String {
        return "<mtext>${escapeXml(node.key)}</mtext>"
    }

    override fun visitEqRef(node: LatexNode.EqRef): String {
        return mrow("<mo>(</mo><mtext>${escapeXml(node.key)}</mtext><mo>)</mo>")
    }

    override fun visitSideSet(node: LatexNode.SideSet): String {
        val base = visit(node.base)
        // 用 mmultiscripts 表示四角标注
        val leftSub = node.leftSub?.let { visit(it) } ?: "<none/>"
        val leftSup = node.leftSup?.let { visit(it) } ?: "<none/>"
        val rightSub = node.rightSub?.let { visit(it) } ?: "<none/>"
        val rightSup = node.rightSup?.let { visit(it) } ?: "<none/>"
        return "<mmultiscripts>$base$rightSub$rightSup<mprescripts/>$leftSub$leftSup</mmultiscripts>"
    }

    override fun visitTensor(node: LatexNode.Tensor): String {
        val base = visit(node.base)
        if (node.indices.isEmpty()) return base
        // 简化处理：配对为 sub/sup
        var result = base
        var i = 0
        while (i < node.indices.size) {
            val (isUpper, indexNode) = node.indices[i]
            val idx = visit(indexNode)
            if (isUpper) {
                // 检查下一个是否为下标
                if (i + 1 < node.indices.size && !node.indices[i + 1].first) {
                    val subIdx = visit(node.indices[i + 1].second)
                    result = "<msubsup>$result${mrow(subIdx)}${mrow(idx)}</msubsup>"
                    i += 2
                } else {
                    result = "<msup>$result${mrow(idx)}</msup>"
                    i++
                }
            } else {
                if (i + 1 < node.indices.size && node.indices[i + 1].first) {
                    val supIdx = visit(node.indices[i + 1].second)
                    result = "<msubsup>$result${mrow(idx)}${mrow(supIdx)}</msubsup>"
                    i += 2
                } else {
                    result = "<msub>$result${mrow(idx)}</msub>"
                    i++
                }
            }
        }
        return result
    }

    override fun visitTabular(node: LatexNode.Tabular): String {
        return buildTable(node.rows, node.rowStretch, node.columnSep, node.tightColumnBoundaries, columnSpec = node.alignment)
    }

    override fun visitHLine(node: LatexNode.HLine): String = ""

    override fun visitCLine(node: LatexNode.CLine): String = ""

    override fun visitMulticolumn(node: LatexNode.Multicolumn): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mtd columnspan=\"${node.columnCount}\">$content</mtd>"
    }

    override fun visitBoxed(node: LatexNode.Boxed): String {
        val content = node.content.joinToString("") { visit(it) }
        return renderMenclose(content, listOf(LatexNode.Enclose.Notation.BOX))
    }

    override fun visitEnclose(node: LatexNode.Enclose): String {
        val content = node.content.joinToString("") { visit(it) }
        if (node.attributes[LatexNode.Enclose.BBOX_ATTRIBUTE] == "true") {
            return renderBBox(content, node.attributes)
        }
        return renderMenclose(content, node.notations, node.attributes)
    }

    override fun visitPhantom(node: LatexNode.Phantom): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mphantom>$content</mphantom>"
    }

    override fun visitNewCommand(node: LatexNode.NewCommand): String = ""

    override fun visitError(node: LatexNode.Error): String {
        val content = node.recovered.joinToString("") { visit(it) }
        return if (content.isNotEmpty()) {
            "<merror><mtext>${escapeXml(node.message)}</mtext>$content</merror>"
        } else {
            "<merror><mtext>${escapeXml(node.message)}</mtext></merror>"
        }
    }

    override fun visitHyperlink(node: LatexNode.Hyperlink): String {
        val content = if (node.content.isNotEmpty()) {
            node.content.joinToString("") { visit(it) }
        } else {
            "<mtext>${escapeXml(node.url)}</mtext>"
        }
        return "<mrow href=\"${escapeXml(node.url)}\">$content</mrow>"
    }

    override fun visitColorBox(node: LatexNode.ColorBox): String {
        val content = node.content.joinToString("") { visit(it) }
        val bgStyle = "background-color:${escapeXml(node.backgroundColor)}"
        val borderStyle = node.borderColor?.let { ";border:1px solid ${escapeXml(it)}" } ?: ""
        return "<mstyle mathbackground=\"${escapeXml(node.backgroundColor)}\">$content</mstyle>"
    }

    override fun visitPrescript(node: LatexNode.Prescript): String {
        val base = visit(node.base)
        val preSub = node.preSubscript?.let { visit(it) } ?: "<none/>"
        val preSup = node.preSuperscript?.let { visit(it) } ?: "<none/>"
        return "<mmultiscripts>$base<none/><none/><mprescripts/>$preSub$preSup</mmultiscripts>"
    }

    override fun visitMathLap(node: LatexNode.MathLap): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mpadded width=\"0\">$content</mpadded>"
    }

    override fun visitLayout(node: LatexNode.Layout): String = when (node.layoutType) {
        LatexNode.Layout.LayoutType.POOR_MANS_BOLD ->
            "<mstyle mathvariant=\"bold\">${node.content.joinToString("") { visit(it) }}</mstyle>"
        LatexNode.Layout.LayoutType.RAISE_BOX -> {
            val content = node.content.joinToString("") { visit(it) }
            "<mpadded voffset=\"${escapeXml(node.shift.orEmpty())}\">$content</mpadded>"
        }
        LatexNode.Layout.LayoutType.RULE ->
            "<mspace width=\"${escapeXml(node.width.orEmpty())}\" height=\"${escapeXml(node.height.orEmpty())}\" mathbackground=\"currentColor\"/>"
        LatexNode.Layout.LayoutType.V_CENTER -> {
            val content = node.content.joinToString("") { visit(it) }
            "<mtable align=\"center\"><mtr><mtd><mrow>$content</mrow></mtd></mtr></mtable>"
        }
    }

    override fun visitNewEnvironment(node: LatexNode.NewEnvironment): String = ""

    override fun visitSectionHeading(node: LatexNode.SectionHeading): String {
        val content = node.content.joinToString("") { visit(it) }
        return "<mtext>${escapeXml(content)}</mtext>"
    }

    override fun visitTextDirection(node: LatexNode.TextDirection): String {
        val content = node.content.joinToString("") { visit(it) }
        val dir = when (node.direction) {
            LatexNode.TextDirection.Direction.RTL -> "rtl"
            LatexNode.TextDirection.Direction.LTR -> "ltr"
        }
        return "<mrow dir=\"$dir\">$content</mrow>"
    }

    override fun visitOperatorName(node: LatexNode.OperatorName): String {
        return "<mo>${escapeXml(node.name)}</mo>"
    }

    override fun visitModOperator(node: LatexNode.ModOperator): String {
        val arg = node.content?.let { visit(it) } ?: ""
        return when (node.modStyle) {
            LatexNode.ModOperator.ModStyle.BMOD -> "<mo>mod</mo>"
            LatexNode.ModOperator.ModStyle.PMOD -> mrow("<mo>(</mo><mo>mod</mo><mspace width=\"mediummathspace\"/>${arg}<mo>)</mo>")
            LatexNode.ModOperator.ModStyle.POD -> mrow("<mo>(</mo>$arg<mo>)</mo>")
            LatexNode.ModOperator.ModStyle.MOD -> mrow("<mo>mod</mo><mspace width=\"mediummathspace\"/>${arg}")
        }
    }

    // ========== 辅助方法 ==========

    private fun mrow(content: String): String = "<mrow>$content</mrow>"

    private fun renderMenclose(
        content: String,
        notations: List<LatexNode.Enclose.Notation>,
        attributes: Map<String, String> = emptyMap()
    ): String {
        val notationAttr = if (notations.isEmpty()) {
            LatexNode.Enclose.Notation.LONGDIV.mathMlName
        } else {
            notations.joinToString(" ") { it.mathMlName }
        }
        val extraAttrs = attributes.entries.joinToString("") { (key, value) ->
            " ${escapeXml(key)}=\"${escapeXml(value)}\""
        }
        return "<menclose notation=\"$notationAttr\"$extraAttrs>$content</menclose>"
    }

    private fun renderBBox(content: String, attributes: Map<String, String>): String {
        val padding = attributes["padding"]
        val paddingAttributes = padding?.let {
            val doubled = bboxMathMlDimensionPattern.matchEntire(it)?.let { match ->
                val value = match.groupValues[1].toDouble() * 2
                "${value.toString().removeSuffix(".0")}${match.groupValues[2]}"
            } ?: it
            """ lspace="${escapeXml(it)}" width="+${escapeXml(doubled)}"""" +
                """ height="+${escapeXml(it)}" depth="+${escapeXml(it)}""""
        } ?: ""
        val styles = buildList {
            attributes["mathbackground"]?.let { add("background-color: $it") }
            attributes["border"]?.let { add("border: $it") }
        }.joinToString("; ")
        val styleAttribute = if (styles.isEmpty()) "" else """ style="${escapeXml(styles)}""""
        return "<mpadded$paddingAttributes$styleAttribute>$content</mpadded>"
    }

    private fun buildTable(
        rows: List<List<LatexNode>>,
        stretch: Float = 1f,
        columnSep: String? = null,
        tightBoundaries: Set<Int> = emptySet(),
        columnSpec: String? = null,
        alignment: String? = null,
        width: String? = null
    ): String {
        val data = mutableListOf<List<LatexNode>>()
        val rules = mutableMapOf<Int, String>()
        for (row in rows) {
            val rule = row.singleOrNull() as? LatexNode.HLine
            if (rule != null) rules[data.size] = if (rule.dashed) "dashed" else "solid"
            else data.add(row)
        }
        val attributes = buildString {
            if (stretch != 1f) append(" rowspacing=\"${0.5f * stretch}em\"")
            val separator = columnSep?.let { Regex("([+-]?[0-9.]+)([a-zA-Z]+)").matchEntire(it) }
                ?.let { match -> match.groupValues[1].toDoubleOrNull()?.let { 2 * it to match.groupValues[2] } }
                ?.let { (size, unit) -> size.toString() + escapeXml(unit) }
            if (tightBoundaries.isNotEmpty()) {
                val columnCount = data.maxOfOrNull { row -> row.sumOf { (it as? LatexNode.Multicolumn)?.columnCount ?: 1 } } ?: 0
                if (columnCount > 1) {
                    val gaps = (1 until columnCount).joinToString(" ") { if (it in tightBoundaries) "0em" else separator ?: "0.8em" }
                    append(" columnspacing=\"$gaps\"")
                }
            } else if (separator != null) {
                append(" columnspacing=\"$separator\"")
            }
            val columnAlignment = columnSpec?.mapNotNull {
                when (it) {
                    'l' -> "left"
                    'c' -> "center"
                    'r' -> "right"
                    else -> null
                }
            }
            if (columnAlignment != null && columnAlignment.any { it != "center" }) {
                append(" columnalign=\"").append(columnAlignment.joinToString(" ")).append('"')
            }
            if (alignment != null) append(" align=\"$alignment\"")
            if (width != null) append(" width=\"").append(escapeXml(width)).append('"')
            if (rules.isNotEmpty()) {
                val lines = (1 until data.size).joinToString(" ") { rules[it] ?: "none" }
                if (lines.isNotEmpty()) append(" rowlines=\"$lines\"")
                (rules[0] ?: rules[data.size])?.let { append(" frame=\"$it\"") }
            }
        }
        return buildString {
            append("<mtable$attributes>")
            for (row in data) {
                append("<mtr>")
                for (cell in row) {
                    if (cell is LatexNode.Multicolumn) append(visit(cell))
                    else { append("<mtd>"); append(visit(cell)); append("</mtd>") }
                }
                append("</mtr>")
            }
            append("</mtable>")
        }
    }

    private fun escapeXml(text: String): String {
        // 按码点扫描，保留完整代理对；在首次遇到需要转义的字符后再分配缓冲区。
        var escaped: StringBuilder? = null
        var offset = 0
        while (offset < text.length) {
            val char = text[offset]
            val width = text.codePointWidthAt(offset)
            val replacement = when (char) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                else -> if (width == 1 && !isXmlCharacter(char)) "\uFFFD" else null
            }
            if (replacement != null) {
                val output = escaped ?: StringBuilder(text.length + 8).append(text, 0, offset).also { escaped = it }
                output.append(replacement)
            } else {
                escaped?.append(text, offset, offset + width)
            }
            offset += width
        }
        return escaped?.toString() ?: text
    }

    private fun isXmlCharacter(char: Char): Boolean =
        char == '\t' || char == '\n' || char == '\r' ||
            char in '\u0020'..'\uD7FF' || char in '\uE000'..'\uFFFD'
}
