package com.hrm.latex.renderer.layout

import androidx.compose.ui.geometry.Rect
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
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.MathKernCorner
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.layout.measurer.rightScriptKern
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MathKernLayoutTest {
    private val density = Density(1f)
    private val textMeasurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val families = systemLatexFontFamilies()
    private val delegate = katexMathFontProvider(families)
    private val draws = mutableListOf<Draw>()
    private val queries = mutableListOf<Triple<String, MathKernCorner, Float>>()
    private val prepared = mutableListOf<Pair<String, Float>>()
    private var extreme = false
    private val provider = object : MathFontProvider by delegate {
        override val usesKaTeXSizeFonts = false
        override fun prepareSingleGlyph(text: String, role: MathFontRole, fontSizePx: Float,
            fontWeight: FontWeight?, fontStyle: FontStyle?): MathSingleGlyph? {
            if (text !in listOf("V", "A", "z")) return null
            prepared += text to fontSizePx
            return glyph(text, fontSizePx)
        }
    }
    private val context = RenderContext(40.sp, color = Color.Black,
        fontFamily = families.main, fontFamilies = families, mathFontProvider = provider)

    @Test
    fun evaluatesBothCutsAtFinalBaselinesWithIndependentFontScales() {
        // Deliberately unrelated base/script scales (as with different fonts and unitsPerEm).
        val base = glyph("V", 40f)
        val script = glyph("A", 19f)
        for (isSuper in listOf(true, false)) {
            queries.clear()
            val shift = if (isSuper) 17f else 11f
            val hBase = if (isSuper) 28f else -8f
            val hScript = if (isSuper) -3.8f else 13.3f
            val rise = if (isSuper) shift else -shift
            val b = if (isSuper) MathKernCorner.TOP_RIGHT else MathKernCorner.BOTTOM_RIGHT
            val s = if (isSuper) MathKernCorner.BOTTOM_LEFT else MathKernCorner.TOP_LEFT
            val expected = minOf(value("V", 40f, b, hScript + rise) + value("A", 19f, s, hScript),
                value("V", 40f, b, hBase) + value("A", 19f, s, hBase - rise))
            assertEquals(expected, rightScriptKern(base, script, isSuper, shift), 0.0001f)
            assertEquals(listOf("V" to b, "A" to s, "V" to b, "A" to s), queries.map { it.first to it.second })
            listOf(hScript + rise, hScript, hBase, hBase - rise).zip(queries).forEach { (h, q) ->
                assertEquals(h, q.third, 0.0001f)
            }
        }
    }

    @Test
    fun rightScriptsUseDrawnGlyphOriginsInBothOrdersAndAfterGapAdjustment() {
        for (source in listOf("V^A", "V_A", "V_A^z", "V^z_A", "{V}_{{A}}", "V_{\\large{A}}")) {
            draws.clear(); queries.clear(); prepared.clear()
            val layout = measure(source)
            draw(layout)
            val base = draws.single { it.name == "V" }
            for (script in draws.filter { it.name != "V" }) {
                val isSuper = script.y < base.y
                val rise = base.y - script.y
                val b = if (isSuper) MathKernCorner.TOP_RIGHT else MathKernCorner.BOTTOM_RIGHT
                val s = if (isSuper) MathKernCorner.BOTTOM_LEFT else MathKernCorner.TOP_LEFT
                val baseHeight = if (isSuper) base.size * .7f else -base.size * .2f
                val scriptHeight = if (isSuper) -script.size * .2f else script.size * .7f
                val expectedKern = minOf(
                    value(base.name, base.size, b, scriptHeight + rise) + value(script.name, script.size, s, scriptHeight),
                    value(base.name, base.size, b, baseHeight) + value(script.name, script.size, s, baseHeight - rise))
                val expectedX = base.x + base.size * .6f + (if (isSuper) base.size * .1f else 0f) + expectedKern
                assertEquals(expectedX, script.x, .0001f, source)
            }
            assertTrue(queries.isNotEmpty(), source)
            assertNull(layout.singleGlyph, "Composite scripts must not masquerade as a glyph")
        }
    }

    @Test
    fun nestedScriptsKernLocallyButCompositeOuterBoxUsesZeroKern() {
        val layout = measure("V^{z_A}")
        draw(layout)
        assertEquals(listOf(40f, 28f, 20f), prepared.map { it.second })
        assertTrue(queries.isNotEmpty())
        assertTrue(queries.none { it.first == "V" }, "Outer composite script has no glyph identity")
        assertNull(layout.singleGlyph)
    }

    @Test
    fun negativeKernKeepsLeftOverhangInsideReturnedBounds() {
        extreme = true
        val layout = measure("V_A^z")
        draw(layout)
        assertTrue(draws.single { it.name == "V" }.x > 0f)
        for (d in draws) {
            assertTrue(d.x - 2f >= -.0001f)
            assertTrue(d.x + d.size * .6f <= layout.width + .0001f)
            assertTrue(d.y - d.size * .7f >= -.0001f)
            assertTrue(d.y + d.size * .2f <= layout.height + .0001f)
        }
    }

    @Test
    fun ordinaryTextMultipleScalarsFallbackAndComplexBoxesDoNotClaimGlyphs() {
        for (source in listOf("\\text{V}", "\\textit{A}", "\\operatorname{V}", "VA", "V1A", "\\mathbb{A}")) {
            prepared.clear()
            assertNull(measure(source).singleGlyph, source)
            assertTrue(prepared.isEmpty(), source)
        }
        prepared.clear(); queries.clear()
        assertNull(measure("V^q").singleGlyph)
        assertTrue(queries.isEmpty(), "Unavailable script identity disables kern")
        val old = context.copy(mathFontProvider = delegate)
        assertNull(measureGroup(LatexParser().parse("V_A").children, old, textMeasurer, density).singleGlyph)
    }

    private fun glyph(name: String, size: Float) = MathSingleGlyph(
        advancePx = size * .6f, inkBoundsPx = Rect(-2f, -size * .7f, size * .6f, size * .2f),
        italicCorrectionPx = size * .1f, topAccentAttachmentPx = size * .3f,
        kern = { corner, height ->
            queries += Triple(name, corner, height)
            value(name, size, corner, height)
        },
    ) { _, x, y -> draws += Draw(name, size, x, y) }

    private fun value(name: String, size: Float, corner: MathKernCorner, h: Float): Float = when {
        extreme && name == "V" -> -80f
        name == "V" && corner == MathKernCorner.TOP_RIGHT -> if (h < size * .4f) -size * .2f else size * .1f
        name == "V" && corner == MathKernCorner.BOTTOM_RIGHT -> -size * .1f
        corner == MathKernCorner.BOTTOM_LEFT -> if (h < 0f) size * .05f else -size * .08f
        corner == MathKernCorner.TOP_LEFT -> size * .03f
        else -> 0f
    }

    private fun measure(source: String) = measureGroup(LatexParser().parse(source).children, context, textMeasurer, density)
    private fun draw(layout: NodeLayout) {
        val image = ImageBitmap(ceil(layout.width).toInt() + 2, ceil(layout.height).toInt() + 2)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            layout.draw(this, 0f, 0f)
        }
    }
    private data class Draw(val name: String, val size: Float, val x: Float, val y: Float)
}
