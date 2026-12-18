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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.MathRunProvider
import com.hrm.latex.renderer.font.PreparedMathRun
import com.hrm.latex.renderer.font.TtfFontSetProvider
import com.hrm.latex.renderer.layout.NodeLayout
import com.hrm.latex.renderer.model.FontVariant
import com.hrm.latex.renderer.model.MathStyle
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.textStyle
import com.hrm.latex.renderer.utils.FontCategory
import com.hrm.latex.renderer.utils.FontResolver
import com.hrm.latex.renderer.utils.InkBoundsEstimator
import com.hrm.latex.renderer.utils.MathConstants
import com.hrm.latex.renderer.utils.MathFontUtils
import com.hrm.latex.renderer.utils.prepareBundledGlyphOutline
import com.hrm.latex.renderer.utils.parseDimension
import com.hrm.latex.renderer.utils.spaceWidthPx
import kotlin.math.max
import kotlin.reflect.KClass

/**
 * 文本内容测量器
 */
internal class TextContentMeasurer : NodeMeasurer {

    override val handledNodeTypes: Set<KClass<out LatexNode>> = setOf(
        LatexNode.Text::class,
        LatexNode.TextMode::class,
        LatexNode.Symbol::class,
        LatexNode.Operator::class,
        LatexNode.OperatorName::class,
        LatexNode.ModOperator::class,
        LatexNode.Command::class,
        LatexNode.Space::class,
        LatexNode.HSpace::class
    )

    override fun measure(
        node: LatexNode,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        measureNode: (LatexNode, RenderContext) -> NodeLayout,
        measureGroup: (List<LatexNode>, RenderContext) -> NodeLayout
    ): NodeLayout {
        return when (node) {
            is LatexNode.Text -> if (context.smallCaps) measureTextMode(node.content, context, measurer, density)
                else measureText(node.content, context, measurer, density)
            is LatexNode.TextMode -> if (node.content.isEmpty()) measureTextMode(node.text, context, measurer, density)
                else measureGroup(node.content, context.copy(
                    fontStyle = context.fontStyle ?: FontStyle.Normal,
                    fontFamily = context.fontFamily ?: context.fontFamilies?.main,
                    inTextMode = true
                ))
            is LatexNode.Symbol -> measureSymbol(node, context, measurer, density)
            is LatexNode.Operator -> {
                val layout = measureText(
                    node.op,
                    context.copy(
                        fontStyle = FontStyle.Normal,
                        fontFamily = context.fontFamilies?.main ?: context.fontFamily,
                        inTextMode = true
                    ),
                    measurer,
                    density
                )
                layout
            }

            is LatexNode.Command -> {
                // 用 errorColor 标记未识别的命令，展示为 \commandName
                val errorContext = context.copy(color = context.errorColor)
                measureText("\\${node.name}", errorContext, measurer, density)
            }
            is LatexNode.OperatorName -> {
                val layout = measureText(
                    node.name,
                    context.copy(
                        fontStyle = FontStyle.Normal,
                        fontFamily = context.fontFamilies?.main ?: context.fontFamily,
                        inTextMode = true
                    ),
                    measurer,
                    density
                )
                layout
            }
            is LatexNode.ModOperator -> measureModOperator(node, context, measurer, density, measureNode)
            is LatexNode.Space -> measureSpace(node.type, context, density)
            is LatexNode.HSpace -> measureHSpace(node, context, density)
            is LatexNode.NewLine -> NodeLayout(0f, 0f, 0f) { _, _ -> }
            else -> throw IllegalArgumentException("Unsupported node type: ${node::class.simpleName}")
        }
    }

    private fun measureText(
        text: String, context: RenderContext, measurer: TextMeasurer, density: Density
    ): NodeLayout {
        // 字体变体处理逻辑：
        // - 如果设置了变体字体家族(如 blackboardBold, calligraphic 等)，优先使用字体文件自身的字形
        // - 否则，使用 Unicode 数学字母作为降级方案
        val transformedText = if (context.isVariantFontFamily) {
            // 直接使用原始字符，让字体文件提供正确的字形
            text
        } else {
            // 使用 Unicode 数学字母映射作为降级方案
            applyFontVariant(text, context.fontVariant)
        }

        val provider = context.mathFontProvider
        if (provider is MathRunProvider && !provider.usesKaTeXSizeFonts && !context.inTextMode &&
            context.fontVariant == FontVariant.NORMAL &&
            (context.fontFamily == provider.fontFamilyFor(MathFontRole.ROMAN) ||
                context.fontFamily == provider.fontFamilyFor(MathFontRole.MATH_ITALIC))
        ) {
            val role = if (context.fontStyle != FontStyle.Normal || context.fontWeight == FontWeight.Bold) {
                MathFontRole.MATH_ITALIC
            } else MathFontRole.ROMAN
            return measureOwnedMathRun(transformedText, context, measurer, density, role)
        }

        val resolvedStyle =
            if (context.fontStyle == null && context.fontVariant == FontVariant.NORMAL) {
                // KaTeX: mathnormal 字母走 Math-Italic，数字和标点走 Main-Regular。
                return measureKaTeXMathText(transformedText, context, measurer, density)
            } else {
                context
            }

        if (provider != null && !provider.usesKaTeXSizeFonts && !context.inTextMode &&
            context.fontVariant == FontVariant.NORMAL &&
            (context.fontFamily == context.fontFamilies?.main || context.fontFamily == context.fontFamilies?.math)
        ) {
            val role = if (context.fontStyle == FontStyle.Italic || context.fontWeight == FontWeight.Bold) {
                MathFontRole.MATH_ITALIC
            } else MathFontRole.ROMAN
            return measureMathRun(
                transformedText, resolvedStyle.copy(fontFamily = provider.fontFamilyFor(role)),
                measurer, density, role, provider.fontBytes(role)
            )
        }
        return measureAnnotatedText(transformedText, resolvedStyle, measurer, density)
    }

    private fun measureSymbol(
        node: LatexNode.Symbol, context: RenderContext, measurer: TextMeasurer, density: Density
    ): NodeLayout {
        // 1. 通过 FontResolver 获取符号的字体路由信息
        //    优先用命令名查找，失败时用 unicode 字符反向查找
        val symbolInfo = FontResolver.resolveSymbol(node.symbol, context.fontFamilies)
            ?: FontResolver.resolveSymbol(node.unicode, context.fontFamilies)

        if (symbolInfo != null) {
            // 使用 KaTeX 字体渲染（标准 Unicode 编码）
            val fontFamily = FontResolver.getFontForSymbol(symbolInfo, context.fontFamilies)
            val resolvedStyle = context.copy(
                fontStyle = if (context.mathFontProvider?.usesKaTeXSizeFonts == false) {
                    context.fontStyle ?: symbolInfo.fontStyle
                } else symbolInfo.fontStyle,
                fontFamily = fontFamily ?: context.fontFamily
            )

            val isMathItalic = symbolInfo.fontCategory == FontCategory.MATH_ITALIC
            val role = if (isMathItalic) MathFontRole.MATH_ITALIC else MathFontRole.ROMAN
            val provider = context.mathFontProvider
            val bytes = when (symbolInfo.fontCategory) {
                FontCategory.MATH_ITALIC -> provider?.fontBytes(role) ?: context.fontFamilies?.mathBytes
                FontCategory.BLACKBOARD_BOLD -> context.fontFamilies?.amsBytes
                FontCategory.EXTENSION -> context.fontFamilies?.size1Bytes
                else -> context.fontFamilies?.mainBytes
            }
            if (isMathItalic) {
                return measureMathRun(symbolInfo.texGlyph, resolvedStyle, measurer, density, role, bytes)
            }
            return measureAnnotatedText(
                symbolInfo.texGlyph, resolvedStyle, measurer, density, bytes,
                fontRole = role.takeIf {
                    symbolInfo.fontCategory == FontCategory.ROMAN || symbolInfo.fontCategory == FontCategory.SYMBOL
                }
            )
        }

        // 2. 回退：FontResolver 未覆盖的符号，使用 Unicode 字符直接渲染
        val text = node.unicode.ifEmpty { node.symbol }

        var resolvedStyle = if (context.fontStyle == null) {
            when {
                isLowercaseGreek(node.symbol) -> context.copy(fontStyle = FontStyle.Italic)
                isVarUppercaseGreek(node.symbol) -> context.copy(fontStyle = FontStyle.Italic)
                isUppercaseGreek(node.symbol) -> context.copy(fontStyle = FontStyle.Normal)
                else -> context
            }
        } else {
            context
        }

        return measureAnnotatedText(text, resolvedStyle, measurer, density)
    }

    private fun measureKaTeXMathText(
        text: String,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density
    ): NodeLayout {
        if (text.isEmpty()) return NodeLayout.EMPTY

        val families = context.fontFamilies ?: return measureAnnotatedText(
            text, context.copy(fontStyle = FontStyle.Italic), measurer, density
        )
        val layouts = mutableListOf<NodeLayout>()
        var start = 0
        while (start < text.length) {
            val mathRun = text[start].isLetter()
            var end = codePointEnd(text, start)
            while (end < text.length && text[end].isLetter() == mathRun) end = codePointEnd(text, end)
            val run = text.substring(start, end)
            if (mathRun) {
                val provider = context.mathFontProvider
                layouts += measureMathRun(
                    run,
                    context.copy(
                        fontFamily = provider?.fontFamilyFor(MathFontRole.MATH_ITALIC) ?: families.math,
                        fontStyle = FontStyle.Italic
                    ),
                    measurer,
                    density,
                    MathFontRole.MATH_ITALIC,
                    provider?.fontBytes(MathFontRole.MATH_ITALIC) ?: families.mathBytes,
                    prepareSingleGlyph = codePointEnd(text, 0) == text.length
                )
            } else {
                layouts += measureAnnotatedText(
                    run,
                    context.copy(fontFamily = families.main, fontStyle = FontStyle.Normal),
                    measurer,
                    density,
                    families.mainBytes,
                    fontRole = MathFontRole.ROMAN,
                    prepareSingleGlyph = codePointEnd(text, 0) == text.length
                )
            }
            start = end
        }
        return combineRuns(layouts)
    }

    private fun measureMathRun(
        text: String,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        role: MathFontRole,
        fontBytes: ByteArray?,
        prepareSingleGlyph: Boolean = true,
    ): NodeLayout {
        if (text.isEmpty()) return NodeLayout.EMPTY
        val provider = context.mathFontProvider
        if (provider is MathRunProvider && !provider.usesKaTeXSizeFonts && !context.inTextMode &&
            context.fontFamily == provider.fontFamilyFor(role)
        ) return measureOwnedMathRun(text, context, measurer, density, role)
        val fontSizePx = with(density) { context.fontSize.toPx() }
        fun measureRun(displayText: String, converted: Boolean): NodeLayout = measureAnnotatedText(
            displayText,
            if (converted) context.copy(
                fontFamily = provider?.fontFamilyFor(role) ?: context.fontFamily,
                fontStyle = FontStyle.Normal,
                fontWeight = FontWeight.Normal
            ) else context,
            measurer, density, fontBytes,
            if (role == MathFontRole.MATH_ITALIC) provider?.italicCorrection(displayText, fontSizePx) ?: 0f else 0f,
            fontRole = role,
            prepareSingleGlyph = prepareSingleGlyph && codePointEnd(text, 0) == text.length
        )
        if (provider == null || provider.usesKaTeXSizeFonts) {
            val displayText = provider?.transformText(text, role, context.fontWeight, context.fontStyle) ?: text
            return measureRun(displayText, displayText != text)
        }

        // 只有实际转换的码点取消合成样式，未覆盖的字符仍继承请求的粗斜体。
        val layouts = mutableListOf<NodeLayout>()
        val run = StringBuilder()
        var runConverted = false
        var index = 0
        while (index < text.length) {
            val end = codePointEnd(text, index)
            val original = text.substring(index, end)
            val displayText = provider.transformText(original, role, context.fontWeight, context.fontStyle)
            val converted = displayText != original
            if (run.isNotEmpty() && converted != runConverted) {
                layouts += measureRun(run.toString(), runConverted)
                run.clear()
            }
            run.append(displayText)
            runConverted = converted
            index = end
        }
        if (run.isNotEmpty()) layouts += measureRun(run.toString(), runConverted)
        return if (layouts.isEmpty()) NodeLayout.EMPTY else combineRuns(layouts)
    }

    private fun measureOwnedMathRun(
        text: String,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        role: MathFontRole,
    ): NodeLayout {
        if (text.isEmpty()) return NodeLayout.EMPTY
        val provider = requireNotNull(context.mathFontProvider)
        var normalStyles = true
        val annotated = buildAnnotatedString {
            var index = 0
            while (index < text.length) {
                val end = codePointEnd(text, index)
                val original = text.substring(index, end)
                val displayed = provider.transformText(original, role, context.fontWeight, context.fontStyle)
                val converted = displayed != original
                val style = if (converted) FontStyle.Normal else context.fontStyle ?:
                    if (role == MathFontRole.MATH_ITALIC && original.first().isLetter()) FontStyle.Italic else FontStyle.Normal
                val weight = if (converted) FontWeight.Normal else context.fontWeight ?: FontWeight.Normal
                normalStyles = normalStyles && style == FontStyle.Normal && weight == FontWeight.Normal
                val start = length
                append(displayed)
                if (style != FontStyle.Normal || weight != FontWeight.Normal) {
                    addStyle(SpanStyle(fontStyle = style, fontWeight = weight), start, length)
                }
                index = end
            }
        }
        val normal = context.copy(
            fontFamily = provider.fontFamilyFor(role), fontStyle = FontStyle.Normal, fontWeight = FontWeight.Normal
        )
        val italicCorrection = if (role == MathFontRole.MATH_ITALIC) {
            provider.italicCorrection(annotated.text, with(density) { context.fontSize.toPx() })
        } else 0f
        if (normalStyles) return measureAnnotatedText(
            annotated.text, normal, measurer, density, italicCorrection = italicCorrection, fontRole = role
        )
        // 混合合成样式仍由 Compose 一次排版，不能把组合字符或 fallback 拆成独立字形。
        val result = measurer.measure(annotated, normal.textStyle())
        return NodeLayout(result.size.width + italicCorrection, result.size.height.toFloat(),
            result.firstBaseline, italicCorrection) { x, y ->
            drawText(result, topLeft = Offset(x, y))
        }
    }

    private fun codePointEnd(text: String, index: Int): Int =
        index + if (text[index].isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) 2 else 1

    private fun combineRuns(layouts: List<NodeLayout>): NodeLayout {
        if (layouts.size == 1) return layouts.first()
        val baseline = layouts.maxOf { it.baseline }
        val descent = layouts.maxOf { it.height - it.baseline }
        val width = layouts.sumOf { it.width.toDouble() }.toFloat()
        return NodeLayout(width, baseline + descent, baseline, layouts.last().italicCorrection) { x, y ->
            var currentX = x
            for (layout in layouts) {
                layout.draw(this, currentX, y + baseline - layout.baseline)
                currentX += layout.width
            }
        }
    }

    private fun measureAnnotatedText(
        text: String,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        fontBytes: ByteArray? = null,
        italicCorrection: Float = 0f,
        fontRole: MathFontRole? = null,
        prepareSingleGlyph: Boolean = true,
    ): NodeLayout {
        val fontSizePx = with(density) { context.fontSize.toPx() }
        val provider = context.mathFontProvider
        if (!context.inTextMode && fontRole != null && provider != null &&
            context.fontFamily == provider.fontFamilyFor(fontRole)
        ) {
            if (provider is MathRunProvider) {
                provider.prepareMathRun(text, fontRole, fontSizePx, context.fontWeight, context.fontStyle)?.let { run ->
                    return preparedRunLayout(run, context)
                }
            } else if (prepareSingleGlyph && text.isNotEmpty() && codePointEnd(text, 0) == text.length) {
                provider.prepareSingleGlyph(text, fontRole, fontSizePx, context.fontWeight, context.fontStyle)?.let { glyph ->
                    return preparedRunLayout(PreparedMathRun(
                        glyph.advancePx, glyph.inkBoundsPx, glyph.italicCorrectionPx, glyph,
                    ) { color, x, y -> glyph.draw(this, color, x, y) }, context)
                }
            }
        }
        // 外部字体的 Compose 回退保留实际行框，不把 raw-font 墨迹与公开 baseline 混用。
        // 同值字体集可复用 provider，数学字节来自 provider，正文字节来自当前上下文。
        val metrics = if (fontRole == MathFontRole.MATH_ITALIC && provider is TtfFontSetProvider) {
            provider.fontFamilies
        } else context.fontFamilies
        val rawFont = fontBytes?.takeIf {
            provider?.usesKaTeXSizeFonts != false && metrics?.matchesTextMetrics(context.fontFamily, it) == true
        }
        val keepLineBox = context.layoutHints.keepTextLineBox
        if (keepLineBox && rawFont != null && text.length == 1 && !context.inTextMode &&
            (context.fontWeight == null || context.fontWeight == FontWeight.Normal) &&
            (fontRole == MathFontRole.MATH_ITALIC || fontRole == MathFontRole.ROMAN)
        ) {
            // Do not measure one outline and then ask Compose to select and synthesize another face.
            prepareBundledGlyphOutline(text, fontSizePx, rawFont)?.let { glyph ->
                val run = PreparedMathRun(glyph.advance, glyph.bounds, italicCorrection) { color, x, y ->
                    translate(left = x, top = y) { drawPath(glyph.path, color) }
                }
                return preparedRunLayout(run, context)
            }
        }
        val result = measurer.measure(AnnotatedString(text), context.textStyle())
        val baseWidth = result.size.width.toFloat()
        val width = baseWidth + if (keepLineBox) maxOf(0f, italicCorrection) else italicCorrection
        val precise = rawFont?.takeUnless { keepLineBox }?.let {
            InkBoundsEstimator.measurePrecise(
                text = text,
                fontSizePx = fontSizePx,
                fontBytes = it,
                baseline = result.firstBaseline,
                fontWeightValue = context.fontWeight?.weight ?: 400
            )
        }
        val topOffset = precise?.inkTopOffset ?: 0f
        val height = precise?.inkHeight ?: result.size.height.toFloat()
        val baseline = precise?.inkBaseline ?: result.firstBaseline
        val topAccentAttachment = if (provider != null && !provider.usesKaTeXSizeFonts && fontRole != null &&
            (fontRole == MathFontRole.ROMAN || fontRole == MathFontRole.MATH_ITALIC) &&
            context.fontFamily == provider.fontFamilyFor(fontRole) &&
            text.isNotEmpty() && codePointEnd(text, 0) == text.length
        ) {
            provider.topAccentAttachment(text, fontSizePx, baseWidth).takeIf { it.isFinite() }
        } else null

        return NodeLayout(
            width = width,
            height = height,
            baseline = baseline,
            italicCorrection = italicCorrection,
            topAccentAttachment = topAccentAttachment
        ) { x, y ->
            drawText(result, topLeft = Offset(x, y - topOffset))
        }
    }

    private fun preparedRunLayout(run: PreparedMathRun, context: RenderContext): NodeLayout {
        val bounds = run.inkBoundsPx
        val originX = -minOf(0f, bounds.left)
        val baseline = -minOf(0f, bounds.top)
        return NodeLayout(
            width = originX + maxOf(run.advancePx + run.italicCorrectionPx, bounds.right),
            height = baseline + maxOf(0f, bounds.bottom),
            baseline = baseline,
            italicCorrection = run.italicCorrectionPx,
            topAccentAttachment = run.singleGlyph?.let { originX + it.topAccentAttachmentPx },
            singleGlyph = run.singleGlyph,
        ) { x, y -> run.draw(this, context.color, x + originX, y + baseline) }
    }

    /**
     * 应用字体变体的降级方案（Unicode 映射）
     *
     * 注意：这是降级方案，仅在无法加载字体时使用。
     * 正常情况下应该直接使用对应的字体系列（blackboardBold, calligraphic等）。
     */
    private fun applyFontVariant(text: String, variant: FontVariant): String {
        return when (variant) {
            FontVariant.BLACKBOARD_BOLD -> MathFontUtils.toBlackboardBold(text)
            FontVariant.CALLIGRAPHIC -> MathFontUtils.toCalligraphic(text)
            else -> text
        }
    }

    private fun isLowercaseGreek(symbol: String): Boolean {
        return symbol in LOWERCASE_GREEK_SYMBOLS
    }

    private fun isUppercaseGreek(symbol: String): Boolean {
        return symbol in UPPERCASE_GREEK_SYMBOLS
    }

    private fun isVarUppercaseGreek(symbol: String): Boolean {
        return symbol in VAR_UPPERCASE_GREEK_SYMBOLS
    }

    companion object {
        /** 小写希腊字母命令名集合（编译时常量，避免每次调用重新创建） */
        private val LOWERCASE_GREEK_SYMBOLS = setOf(
            "alpha", "beta", "gamma", "delta", "epsilon", "zeta", "eta", "theta", "iota", "kappa",
            "lambda", "mu", "nu", "xi", "omicron", "pi", "rho", "sigma", "tau", "upsilon", "phi",
            "chi", "psi", "omega",
            "varpi", "varrho", "varsigma", "vartheta", "varphi", "varepsilon"
        )

        /** 大写希腊字母命令名集合 */
        private val UPPERCASE_GREEK_SYMBOLS = setOf(
            "Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta", "Iota", "Kappa",
            "Lambda", "Mu", "Nu", "Xi", "Omicron", "Pi", "Rho", "Sigma", "Tau", "Upsilon", "Phi",
            "Chi", "Psi", "Omega"
        )

        /** 大写希腊字母斜体变量变体命令名集合 */
        private val VAR_UPPERCASE_GREEK_SYMBOLS = setOf(
            "varGamma", "varDelta", "varTheta", "varLambda", "varXi",
            "varPi", "varSigma", "varUpsilon", "varPhi", "varPsi", "varOmega"
        )

    }

    private fun measureTextMode(
        text: String, context: RenderContext, measurer: TextMeasurer, density: Density
    ): NodeLayout {
        // KaTeX lacks stroked-L glyphs; compose them to avoid missing glyphs in the Web renderer.
        if (text.any { it == 'ł' || it == 'Ł' }) {
            return measureStrokedLText(text, context, measurer, density)
        }
        val textStyle = context.copy(
            fontStyle = context.fontStyle ?: FontStyle.Normal,
            fontFamily = context.fontFamily ?: context.fontFamilies?.main,
            fontWeight = context.fontWeight ?: FontWeight.Normal
        ).textStyle()
        val annotatedText = if (context.smallCaps) smallCapsText(text, context) else AnnotatedString(text)
        val result = measurer.measure(annotatedText, textStyle)

        return NodeLayout(
            result.size.width.toFloat(),
            result.size.height.toFloat(),
            result.firstBaseline
        ) { x, y ->
            drawText(result, topLeft = Offset(x, y))
        }
    }

    private fun measureStrokedLText(
        text: String, context: RenderContext, measurer: TextMeasurer, density: Density
    ): NodeLayout {
        val em = with(density) { context.fontSize.toPx() }
        val parts = mutableListOf<NodeLayout>()
        var runStart = 0
        for ((index, character) in text.withIndex()) {
            if (character != 'ł' && character != 'Ł') continue
            if (runStart < index) parts += measureTextMode(text.substring(runStart, index), context, measurer, density)
            val base = measureTextMode(if (character == 'ł') "l" else "L", context, measurer, density)
            val stroke = max(0.6f, em * 0.04f)
            val slashWidth = em * 0.32f
            parts += NodeLayout(max(base.width, slashWidth + stroke), base.height, base.baseline) { x, y ->
                base.draw(this, x, y)
                drawLine(context.color,
                    Offset(x + stroke / 2f, y + base.baseline - em * 0.28f),
                    Offset(x + slashWidth, y + base.baseline - em * 0.45f),
                    strokeWidth = stroke, cap = StrokeCap.Round)
            }
            runStart = index + 1
        }
        if (runStart < text.length) parts += measureTextMode(text.substring(runStart), context, measurer, density)
        val baseline = parts.maxOf { it.baseline }
        val descent = parts.maxOf { it.height - it.baseline }
        return NodeLayout(parts.sumOf { it.width.toDouble() }.toFloat(), baseline + descent, baseline) { x, y ->
            var currentX = x
            for (part in parts) {
                part.draw(this, currentX, y + baseline - part.baseline)
                currentX += part.width
            }
        }
    }

    // The bundled KaTeX fonts lack small-cap glyphs. Scale lowercase runs on the same baseline.
    private fun smallCapsText(text: String, context: RenderContext): AnnotatedString = buildAnnotatedString {
        val style = SpanStyle(fontSize = context.fontSize * 0.8f)
        var runStart = -1
        var index = 0
        while (index < text.length) {
            val start = index
            val first = text[index++]
            val uppercase = if (first.isHighSurrogate() && index < text.length && text[index].isLowSurrogate()) {
                val codePoint = text.substring(start, ++index)
                codePoint.uppercase().takeIf { it != codePoint && codePoint == codePoint.lowercase() }
            } else if (first.isLowerCase()) {
                first.uppercase().takeIf { it.length != 1 || it[0] != first }
            } else {
                null
            }
            if (uppercase != null) {
                if (runStart < 0) runStart = length
                append(uppercase)
            } else {
                val combiningMark = when (first.category) {
                    CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> true
                    else -> false
                }
                if (runStart >= 0 && !combiningMark) {
                    addStyle(style, runStart, length)
                    runStart = -1
                }
                append(text, start, index)
            }
        }
        if (runStart >= 0) addStyle(style, runStart, length)
    }

    private fun measureModOperator(
        node: LatexNode.ModOperator,
        context: RenderContext,
        measurer: TextMeasurer,
        density: Density,
        measureNode: (LatexNode, RenderContext) -> NodeLayout
    ): NodeLayout {
        val romanContext = context.copy(
            fontStyle = FontStyle.Normal,
            fontFamily = context.fontFamilies?.main ?: context.fontFamily
        )
        val fontSizePx = with(density) { context.fontSize.toPx() }

        return when (node.modStyle) {
            LatexNode.ModOperator.ModStyle.BMOD -> {
                // \bmod → " mod " (二元运算符间距)
                val modLayout = measureAnnotatedText("mod", romanContext, measurer, density)
                val gap = fontSizePx * MathConstants.THICK_SPACE
                val totalWidth = gap + modLayout.width + gap
                NodeLayout(totalWidth, modLayout.height, modLayout.baseline) { x, y ->
                    modLayout.draw(this, x + gap, y)
                }
            }
            LatexNode.ModOperator.ModStyle.PMOD, LatexNode.ModOperator.ModStyle.POD -> {
                val withMod = node.modStyle == LatexNode.ModOperator.ModStyle.PMOD
                // \pmod{n} → " (mod n)"
                val thinGap = if (withMod) fontSizePx * MathConstants.THIN_SPACE else 0f
                val leftParenLayout = measureAnnotatedText("(", romanContext, measurer, density)
                val modLayout = if (withMod) measureAnnotatedText("mod", romanContext, measurer, density) else NodeLayout.EMPTY
                val rightParenLayout = measureAnnotatedText(")", romanContext, measurer, density)

                val contentLayout = node.content?.let { measureNode(it, context) }

                val spaceBeforeMod = if (withMod || context.mathStyle == MathStyle.DISPLAY) {
                    fontSizePx * MathConstants.QUAD_SPACE
                } else fontSizePx * (8f / 18f)
                var totalWidth = spaceBeforeMod + leftParenLayout.width + modLayout.width
                if (contentLayout != null) {
                    totalWidth += thinGap + contentLayout.width
                }
                totalWidth += rightParenLayout.width

                val maxAscent = maxOf(
                    leftParenLayout.baseline, modLayout.baseline,
                    rightParenLayout.baseline,
                    contentLayout?.baseline ?: 0f
                )
                val maxDescent = maxOf(
                    leftParenLayout.height - leftParenLayout.baseline,
                    modLayout.height - modLayout.baseline,
                    rightParenLayout.height - rightParenLayout.baseline,
                    (contentLayout?.height ?: 0f) - (contentLayout?.baseline ?: 0f)
                )
                val height = maxAscent + maxDescent

                NodeLayout(totalWidth, height, maxAscent) { x, y ->
                    var cx = x + spaceBeforeMod
                    leftParenLayout.draw(this, cx, y + maxAscent - leftParenLayout.baseline)
                    cx += leftParenLayout.width
                    modLayout.draw(this, cx, y + maxAscent - modLayout.baseline)
                    cx += modLayout.width
                    if (contentLayout != null) {
                        cx += thinGap
                        contentLayout.draw(this, cx, y + maxAscent - contentLayout.baseline)
                        cx += contentLayout.width
                    }
                    rightParenLayout.draw(this, cx, y + maxAscent - rightParenLayout.baseline)
                }
            }
            LatexNode.ModOperator.ModStyle.MOD -> {
                // \mod → "  mod " (大间距)
                val modLayout = measureAnnotatedText("mod", romanContext, measurer, density)
                val gap = fontSizePx * MathConstants.QUAD_SPACE
                val totalWidth = gap + modLayout.width + gap
                NodeLayout(totalWidth, modLayout.height, modLayout.baseline) { x, y ->
                    modLayout.draw(this, x + gap, y)
                }
            }
        }
    }

    private fun measureSpace(
        type: LatexNode.Space.SpaceType, context: RenderContext, density: Density
    ): NodeLayout {
        val width = spaceWidthPx(context, type, density)
        return NodeLayout(width, 0f, 0f) { _, _ -> }
    }

    private fun measureHSpace(
        node: LatexNode.HSpace, context: RenderContext, density: Density
    ): NodeLayout {
        val width = parseDimension(node.dimension, context, density)
        return NodeLayout(width, 0f, 0f) { _, _ -> }
    }
}
