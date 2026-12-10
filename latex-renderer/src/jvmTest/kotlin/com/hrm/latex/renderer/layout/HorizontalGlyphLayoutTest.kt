package com.hrm.latex.renderer.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathGlyphLayout
import com.hrm.latex.renderer.font.MathHorizontalGlyphLayout
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.layout.measurer.AccentMeasurer
import com.hrm.latex.renderer.layout.measurer.ExtensibleArrowMeasurer
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HorizontalGlyphLayoutTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val families = systemLatexFontFamilies()
    private val fallback = katexMathFontProvider(families)
    private val requests = mutableListOf<Int>()
    private val glyphDraws = mutableListOf<Offset>()
    private val bodyDraws = mutableListOf<Offset>()
    private val prepared = MathHorizontalGlyphLayout(40f, Rect(-8f, -22f, 48f, -14f), 5f) { _, x, y ->
        glyphDraws += Offset(x, y)
    }
    private val provider = object : MathFontProvider by fallback {
        override val usesKaTeXSizeFonts = false
        override fun stretchHorizontal(codePoint: Int, fontSizePx: Float, minimumWidthPx: Float): MathHorizontalGlyphLayout {
            requests += codePoint
            assertEquals(40f, fontSizePx)
            assertTrue(minimumWidthPx > 0f)
            return prepared
        }
    }
    private val context = RenderContext(
        fontSize = 40.sp, color = Color.Black, fontFamily = families.main,
        fontFamilies = families, mathFontProvider = provider
    )

    @Test
    fun wideAccentsUseCombiningCodePointAndPreparedAttachmentWithNegativeBearing() {
        for ((type, cp) in listOf(LatexNode.Accent.AccentType.WIDEHAT to 0x0302, LatexNode.Accent.AccentType.WIDETILDE to 0x0303)) {
            for (skewMu in listOf(0f, -9f, 9f)) {
                requests.clear()
                glyphDraws.clear()
                bodyDraws.clear()
                val body = NodeLayout(80f, 20f, 15f, topAccentAttachment = 3f) { x, y -> bodyDraws += Offset(x, y) }
                val node = LatexNode.Accent(LatexNode.Text("x"), type, skewMu = skewMu)
                val layout = AccentMeasurer().measure(node, context, measurer, density, { _, _ -> body }, { _, _ -> body })
                assertEquals(listOf(cp), requests)
                if (skewMu == 0f) assertEquals(90f, layout.width)
                draw(layout)
                draw(layout)
                assertEquals(1, requests.size, "Drawing must reuse the prepared result")
                assertEquals(2, glyphDraws.size)
                assertEquals(bodyDraws[0].x + 3f + 40f * skewMu / 18f, glyphDraws[0].x + prepared.topAccentAttachmentPx)
                assertEquals(0f, glyphDraws[0].y + prepared.inkBounds.top)
                assertTrue(bodyDraws[0].y > prepared.heightPx)
                assertEquals(bodyDraws[0].y + body.baseline, layout.baseline)
            }
        }
    }

    @Test
    fun bracesUseActualInkOnBothSidesOfBody() {
        for ((type, codePoint, below) in listOf(
            Triple(LatexNode.Accent.AccentType.OVERBRACE, 0x23de, false),
            Triple(LatexNode.Accent.AccentType.UNDERBRACE, 0x23df, true),
        )) {
            glyphDraws.clear()
            bodyDraws.clear()
            val body = NodeLayout(80f, 20f, 15f) { x, y -> bodyDraws += Offset(x, y) }
            val layout = AccentMeasurer().measure(
                LatexNode.Accent(LatexNode.Text("x"), type), context, measurer, density,
                { _, _ -> body }, { _, _ -> body }
            )
            assertEquals(codePoint, requests.last())
            draw(layout)
            val inkTop = glyphDraws.single().y + prepared.inkBounds.top
            val inkBottom = glyphDraws.single().y + prepared.inkBounds.bottom
            if (below) {
                assertTrue(inkTop > body.height)
                assertEquals(body.baseline, layout.baseline)
                assertEquals(layout.height, inkBottom)
            } else {
                assertEquals(0f, inkTop)
                assertTrue(bodyDraws.single().y > inkBottom)
            }
            assertEquals(bodyDraws.single().x + body.width / 2f, glyphDraws.single().x + prepared.topAccentAttachmentPx)
        }
    }

    @Test
    fun simpleLabelledArrowsUseSignedFontBaselineAndKeepLabelsOutsideInk() {
        val above = NodeLayout(80f, 10f, 8f) { x, y -> bodyDraws += Offset(x, y) }
        val below = NodeLayout(60f, 8f, 6f) { x, y -> bodyDraws += Offset(x, y) }
        for ((direction, cp) in listOf(LatexNode.ExtensibleArrow.Direction.LEFT to 0x2190, LatexNode.ExtensibleArrow.Direction.RIGHT to 0x2192)) {
            glyphDraws.clear()
            bodyDraws.clear()
            var label = 0
            val layout = ExtensibleArrowMeasurer().measure(
                LatexNode.ExtensibleArrow(LatexNode.Text("above"), LatexNode.Text("below"), direction),
                context, measurer, density, { _, _ -> error("Unexpected node measurement") },
                { _, _ -> if (label++ == 0) above else below }
            )
            draw(layout)
            assertEquals(cp, requests.last())
            assertEquals(layout.baseline, glyphDraws.single().y)
            assertTrue(bodyDraws[0].y + above.height < glyphDraws.single().y + prepared.inkBounds.top)
            assertTrue(bodyDraws[1].y > glyphDraws.single().y + prepared.inkBounds.bottom)
            assertEquals(bodyDraws[0].x + above.width / 2f, glyphDraws.single().x + prepared.advancePx / 2f)
        }
    }

    @Test
    fun absentCapabilityKeepsDefaultRenderingAndComplexArrowsDoNotOptIn() {
        assertNull(fallback.stretchHorizontal(0x0302, 40f, 80f))
        val explicitNull = object : MathFontProvider by fallback {
            override fun stretchHorizontal(codePoint: Int, fontSizePx: Float, minimumWidthPx: Float): MathHorizontalGlyphLayout? = null
        }
        for (source in listOf("\\widehat{abc}", "\\widetilde{abc}", "\\widetilde{}", "\\skew{-9}{\\widetilde}{abc}", "\\overbrace{a+b}", "\\underbrace{x+y}", "\\xleftarrow[b]{a}", "\\xrightarrow{long}")) {
            val nodes = LatexParser().parse(source).children
            val default = measureGroup(nodes, context.copy(mathFontProvider = fallback), measurer, density)
            val disabled = measureGroup(nodes, context.copy(mathFontProvider = explicitNull), measurer, density)
            assertEquals(default.width, disabled.width)
            assertEquals(default.height, disabled.height)
            assertEquals(default.baseline, disabled.baseline)
            assertContentEquals(pixels(default), pixels(disabled))
        }
        for (source in listOf("\\xrightleftharpoons{a}", "\\xleftrightarrow{a}", "\\xRightarrow{a}", "\\tilde{x}", "\\undertilde{abc}", "\\overrightarrow{ABC}", "\\underleftarrow{DEF}")) {
            measureGroup(LatexParser().parse(source).children, context, measurer, density)
        }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun oldMathGlyphLayoutConstructorsRemainAvailable() {
        val floats = Array(4) { Float::class.javaPrimitiveType!! }
        MathGlyphLayout::class.java.getConstructor(*floats, Function4::class.java)
        MathGlyphLayout::class.java.getConstructor(
            *floats, Function4::class.java, Int::class.javaPrimitiveType,
            Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
        )
    }

    private fun draw(layout: NodeLayout) { pixels(layout) }
    private fun pixels(layout: NodeLayout): IntArray {
        val image = ImageBitmap(300, 200)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(300f, 200f)) {
            layout.draw(this, 0f, 0f)
        }
        return IntArray(300 * 200).also { image.readPixels(it) }
    }
}
