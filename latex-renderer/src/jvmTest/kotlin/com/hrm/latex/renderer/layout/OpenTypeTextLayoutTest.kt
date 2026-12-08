package com.hrm.latex.renderer.layout

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.layout.measurer.TextContentMeasurer
import com.hrm.latex.renderer.model.LatexFontFamilies
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import com.hrm.latex.renderer.utils.MathConstants
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenTypeTextLayoutTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val families = systemLatexFontFamilies().copy(
        main = FontFamily.Serif, math = FontFamily.Serif, ams = FontFamily.Monospace
    )
    private val provider = SyntheticProvider(families)
    private val context = RenderContext(
        fontSize = 40.sp, color = Color.Black,
        fontFamily = families.main, fontFamilies = families, mathFontProvider = provider
    )

    @Test
    fun mixedRunsOnlyClearStylesOnConvertedCodePoints() {
        val supplementary = "\uD801\uDC00"
        for ((weight, style) in listOf(
            FontWeight.Normal to FontStyle.Italic,
            FontWeight.Bold to FontStyle.Normal,
            FontWeight.Bold to FontStyle.Italic
        )) {
            val styled = context.copy(fontWeight = weight, fontStyle = style)
            provider.transformInputs.clear()
            provider.correctionRuns.clear()
            val actual = measureNode(LatexNode.Text("xx11x$supplementary"), styled, measurer, density)
            assertEquals(listOf("x", "x", "1", "1", "x", supplementary), provider.transformInputs)
            assertEquals(listOf("$MATH_X$MATH_X", "11", MATH_X, supplementary), provider.correctionRuns)
            assertNull(actual.topAccentAttachment)

            val expectedRuns = listOf("xx", "11", "x", supplementary).map {
                measureNode(LatexNode.Text(it), styled, measurer, density)
            }
            assertSameRendering(actual, expectedRuns)
        }
    }

    @Test
    fun singleLeafAttachmentUsesDisplayedGlyphAndScaledSizeThroughStylesAndGroups() {
        for ((source, glyph, size) in listOf(
            Triple("x", MATH_X, 40f),
            Triple("\\alpha", MATH_ALPHA, 40f),
            Triple("\\Gamma", "Γ", 40f),
            Triple("\\mathrm{x}", "x", 40f),
            Triple("\\scriptstyle\\color{red}{\\mathit{{x}}}", MATH_X, 28f),
            Triple("\\large{\\mathit{x}}", MATH_X, 48f)
        )) {
            provider.attachments.clear()
            val layout = measure(source)
            val query = provider.attachments.single()
            assertEquals(glyph, query.glyph, source)
            assertEquals(size, query.size, 0.001f, source)
            assertTrue(query.advance > 0f, source)
            assertEquals(-size / 4f, layout.topAccentAttachment!!, 0.001f, source)
        }
    }

    @Test
    fun onlyFiniteAttachmentsFromMatchingSingleGlyphMainFontsArePropagated() {
        for (source in listOf("xx", "x1", "{x}{x}", "x\\\\x", "\\mathbb{x}", "\\mathcal{x}", "\\mathtt{x}", "\\checkmark")) {
            assertNull(measure(source).topAccentAttachment, source)
        }
        val mismatched = context.copy(fontFamilies = families.copy(main = FontFamily.Monospace))
        provider.attachments.clear()
        assertNull(measureNode(LatexNode.Symbol("Gamma", "Γ"), mismatched, measurer, density).topAccentAttachment)
        assertTrue(provider.attachments.isEmpty())

        for (scale in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            provider.attachmentScale = scale
            assertNull(measure("x").topAccentAttachment)
        }
        provider.attachmentScale = -0.025f
        assertEquals(-1f, measure("x").topAccentAttachment)
    }

    @Test
    fun textCommandsStayUnconvertedAndKatexLeavesKeepTheirExistingAccentPath() {
        for (source in listOf("\\text{x1}", "\\textit{x1}", "\\operatorname{x1}")) {
            provider.transformInputs.clear()
            provider.attachments.clear()
            assertNull(measure(source).topAccentAttachment, source)
            assertTrue(provider.transformInputs.isEmpty(), source)
            assertTrue(provider.attachments.isEmpty(), source)
        }
        val katexProvider = SyntheticProvider(families, usesKaTeXSizeFonts = true)
        val katexContext = context.copy(mathFontProvider = katexProvider)
        assertNull(measureNode(LatexNode.Text("x"), katexContext, measurer, density).topAccentAttachment)
        assertTrue(katexProvider.attachments.isEmpty())
    }

    @Test
    fun parenthesizedModArgumentsUseTheNodeCallbackWithoutChangingRomanModText() {
        val argument = LatexNode.Fraction(
            LatexNode.Style(listOf(LatexNode.Text("x")), LatexNode.Style.StyleType.BOLD),
            LatexNode.Symbol("alpha", "α")
        )
        for (style in listOf(LatexNode.ModOperator.ModStyle.PMOD, LatexNode.ModOperator.ModStyle.POD)) {
            val argumentLayout = NodeLayout(73f, 120f, 90f) { _, _ -> }
            var calls = 0
            val actual = TextContentMeasurer().measure(
                LatexNode.ModOperator(argument, style), context, measurer, density,
                measureNode = { node, inherited ->
                    calls++
                    assertSame(argument, node)
                    assertSame(context, inherited)
                    argumentLayout
                },
                measureGroup = { _, _ -> error("The argument must use measureNode") }
            )
            assertEquals(1, calls)
            val frame = measureNode(LatexNode.ModOperator(null, style), context, measurer, density)
            val gap = if (style == LatexNode.ModOperator.ModStyle.PMOD) 40f * MathConstants.THIN_SPACE else 0f
            assertEquals(frame.width + gap + argumentLayout.width, actual.width, 0.001f)
            assertTrue(actual.baseline >= argumentLayout.baseline)
            assertTrue(actual.height >= argumentLayout.height)
            assertTrue(provider.transformInputs.isEmpty(), "Parentheses and mod must stay upright and unconverted")
        }
    }

    @Test
    fun smallIntegralUsesLargeOperatorBytesAndScriptsReceiveBothFontSizes() {
        val roles = mutableListOf<MathFontRole>()
        val drops = mutableListOf<Pair<Float, Float>>()
        val spy = object : MathFontProvider by provider {
            override fun fontBytes(role: MathFontRole): ByteArray? {
                roles += role
                return null
            }

            override fun superscriptDrop(baseFontSizePx: Float, scriptFontSizePx: Float): Float {
                drops += baseFontSizePx to scriptFontSizePx
                return 0f
            }
        }
        val configured = context.copy(mathFontProvider = spy)
        measureGroup(LatexParser().parse("\\smallint").children, configured, measurer, density)
        assertEquals(listOf(MathFontRole.LARGE_OPERATOR), roles)
        measureGroup(LatexParser().parse("\\frac{a}{b}^{2}").children, configured, measurer, density)
        assertEquals(listOf(40f to 28f), drops)
    }

    @Test
    fun publishedNodeLayoutConstructorsKeepTheirJvmDescriptors() {
        val floats = arrayOf(Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!,
            Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!)
        val drawType = Function3::class.java
        NodeLayout::class.java.getConstructor(*floats, drawType)
        NodeLayout::class.java.getConstructor(
            *floats, drawType, Int::class.javaPrimitiveType,
            Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
        )
    }

    private fun measure(source: String): NodeLayout =
        measureGroup(LatexParser().parse(source).children, context, measurer, density)

    private fun assertSameRendering(actual: NodeLayout, expectedRuns: List<NodeLayout>) {
        val baseline = expectedRuns.maxOf { it.baseline }
        val height = baseline + expectedRuns.maxOf { it.height - it.baseline }
        val width = expectedRuns.sumOf { it.width.toDouble() }.toFloat()
        assertEquals(width, actual.width, 0.001f)
        assertEquals(height, actual.height, 0.001f)
        assertEquals(baseline, actual.baseline, 0.001f)
        val imageWidth = ceil(width).toInt() + 40
        val imageHeight = ceil(height).toInt() + 40
        assertContentEquals(pixels(expectedRuns, imageWidth, imageHeight), pixels(listOf(actual), imageWidth, imageHeight))
    }

    private fun pixels(layouts: List<NodeLayout>, width: Int, height: Int): IntArray {
        val image = ImageBitmap(width, height)
        val baseline = layouts.maxOf { it.baseline }
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            var x = 20f
            for (layout in layouts) {
                layout.draw(this, x, 20f + baseline - layout.baseline)
                x += layout.width
            }
        }
        return IntArray(width * height).also { image.readPixels(it) }
    }

    // Simulate partial math-alphabet coverage; no external font or binary fixture is needed.
    private class SyntheticProvider(
        families: LatexFontFamilies,
        override val usesKaTeXSizeFonts: Boolean = false
    ) : MathFontProvider by katexMathFontProvider(families) {
        val transformInputs = mutableListOf<String>()
        val correctionRuns = mutableListOf<String>()
        val attachments = mutableListOf<Attachment>()
        var attachmentScale = -0.25f

        override fun transformText(text: String, role: MathFontRole, fontWeight: FontWeight?, fontStyle: FontStyle?): String {
            transformInputs += text
            return if (!usesKaTeXSizeFonts && role == MathFontRole.MATH_ITALIC) {
                text.replace("x", MATH_X).replace("α", MATH_ALPHA)
            } else text
        }

        override fun italicCorrection(glyphChar: String, fontSizePx: Float): Float {
            correctionRuns += glyphChar
            return 0f
        }

        override fun topAccentAttachment(glyphChar: String, fontSizePx: Float, glyphAdvancePx: Float): Float {
            attachments += Attachment(glyphChar, fontSizePx, glyphAdvancePx)
            return fontSizePx * attachmentScale
        }
    }

    private data class Attachment(val glyph: String, val size: Float, val advance: Float)

    private companion object {
        const val MATH_X = "\uD835\uDC65"
        const val MATH_ALPHA = "\uD835\uDEFC"
    }
}
