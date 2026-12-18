package com.hrm.latex.renderer.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.CommutativeDiagram
import com.hrm.latex.parser.model.LatexNode.DiagramConnector
import com.hrm.latex.parser.model.LatexNode.DiagramConnector.Kind
import com.hrm.latex.renderer.editor.CursorCalculator
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.MathGlyphLayout
import com.hrm.latex.renderer.font.MathHorizontalGlyphLayout
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.font.loadKatexFonts
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.applyMathStyle
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CommutativeDiagramLayoutTest {
    private val density = Density(1f)
    private val resolver = createFontFamilyResolver()
    private val context = RenderContext(
        fontSize = 40.sp, color = Color.Black, fontFamily = fonts.main, fontFamilies = fonts,
        mathFontProvider = katexMathFontProvider(fonts),
    )

    @Test
    fun objectBeforeVerticalConnectorDoesNotShiftItsShaft() {
        val source = """\begin{CD}A @>>> B \\ LongObject @VaVbV @AAA \\ C @>>> D\end{CD}"""
        val diagram = LatexParser().parse(source).children.single() as CommutativeDiagram
        val layout = measure(diagram)
        val top = layout.childPlacements.first()
        val mixed = layout.childPlacements.single { it.node === diagram.rows[1][0] }
        val arrow = mixed.layout.childPlacements.single { it.node is DiagramConnector }
        val (left, right) = arrow.layout.childPlacements
        val shaft = mixed.x + arrow.x + (left.x + left.layout.width + right.x) / 2f
        assertEquals(top.x + top.layout.width / 2f, shaft, 0.01f)
        assertContained(layout)
    }

    @Test
    fun bundledFontInkStaysInsideSharedGridAndVerticalShaftStaysCentered() {
        val a = LatexNode.Text("A")
        val b = LatexNode.Text("B")
        val blank = LatexNode.Group(emptyList())
        val complex = formula("""\frac{LongSource^2+\sqrt{x+y}}{\frac{p}{q}}""")
        val short = formula("r")
        val right = DiagramConnector(Kind.RIGHT, short, complex)
        val left = DiagramConnector(Kind.LEFT, short, short)
        val down = DiagramConnector(Kind.DOWN, complex, short)
        val up = DiagramConnector(Kind.UP, short, short)
        val none = DiagramConnector(Kind.NONE, null, null)
        val hEqual = DiagramConnector(Kind.HORIZONTAL_EQUAL, null, null, "4em")
        val vEqual = DiagramConnector(Kind.VERTICAL_EQUAL, null, null)
        val node = CommutativeDiagram(listOf(
            listOf(a, right, b, none, blank),
            listOf(down, blank, up, blank, vEqual),
            listOf(LatexNode.Text("C"), left, LatexNode.Text("D"), hEqual, LatexNode.Text("E")),
        ))
        val layout = measure(node)
        assertTrue(layout.width.isFinite() && layout.width > 0f && layout.height.isFinite() && layout.height > 0f)
        assertEquals(node.rows.flatten(), layout.childPlacements.map { it.node })
        assertContained(layout)
        fun position(node: LatexNode) = layout.childPlacements.single { it.node === node }

        for (edge in listOf(right, left)) {
            val box = position(edge).layout
            val (above, below) = box.childPlacements
            assertEquals(edge.children(), box.childPlacements.map { it.node })
            assertTrue(above.y + above.layout.height < below.y)
            assertTrue(box.width > maxOf(above.layout.width, below.layout.width))
        }
        for ((edge, obj) in listOf(down to a, up to b)) {
            val placement = position(edge)
            val (leftLabel, rightLabel) = placement.layout.childPlacements
            val leftEnd = leftLabel.x + leftLabel.layout.width
            assertEquals(edge.children(), placement.layout.childPlacements.map { it.node })
            assertTrue(leftEnd < rightLabel.x)
            val objectBox = position(obj)
            assertEquals(objectBox.x + objectBox.layout.width / 2f, placement.x + (leftEnd + rightLabel.x) / 2f, 0.01f)
            assertTrue(objectBox.y + objectBox.layout.height < placement.y)
            val shaftInk = ink(placement.layout).filter { it.x > leftEnd && it.x < rightLabel.x }
            val unlabelledInk = ink(measure(edge.copy(firstLabel = null, secondLabel = null)))
            assertTrue(shaftInk.isNotEmpty() && unlabelledInk.isNotEmpty())
            fun height(ink: List<Offset>) = ink.maxOf { it.y } - ink.minOf { it.y } + 1f
            assertTrue(height(unlabelledInk) > 48f, "KaTeX fallback must still draw a Big arrow at 40sp")
            assertEquals(height(unlabelledInk), height(shaftInk), 2f)
        }
        assertTrue(position(down).x + position(down).layout.width < position(up).x)
        assertTrue(position(b).x + position(b).layout.width < position(none).x)
        assertTrue(position(none).x < layout.childPlacements[4].x)
        assertTrue(ink(position(none).layout).isEmpty())
        assertEquals(160f, position(hEqual).layout.width, 0.01f)
        assertTrue(ink(position(hEqual).layout).isNotEmpty() && ink(position(vEqual).layout).isNotEmpty())
        val ink = ink(layout)
        assertTrue(ink.isNotEmpty())
        val outside = ink.filterNot { it.x >= -1f && it.y >= -1f && it.x <= layout.width && it.y <= layout.height }
        assertTrue(outside.isEmpty(), if (outside.isEmpty()) null else buildString {
            append("Grid ${layout.width} × ${layout.height}: ${outside.take(12)}")
            for (child in layout.childPlacements.filter { box -> outside.any {
                it.x in (box.x - 5f)..(box.x + box.layout.width + 5f) && it.y in (box.y - 5f)..(box.y + box.layout.height + 5f)
            } }) {
                val bounds = ink(child.layout)
                append("; ${child.node} at (${child.x}, ${child.y}), kept ${child.layout.width} × ${child.layout.height}")
                append(", ink right ${bounds.maxOfOrNull { it.x }}, top ${bounds.minOfOrNull { it.y }}")
            }
        })
    }

    @Test
    fun editorUsesLabelPlacementAndWholeDiagramSelectionAfterALineBreak() {
        val source = """x\\\begin{CD}A@>f>g>B\\@VVV @AAA\\C@=D\end{CD}"""
        val document = LatexParser().parse(source)
        val diagram = document.children.filterIsInstance<CommutativeDiagram>().single()
        val edge = diagram.rows[0][1] as DiagramConnector
        val label = assertNotNull(edge.firstLabel)
        val range = assertNotNull(label.sourceRange)
        val positions = LayoutMap()
        val textMeasurer = TextMeasurer(resolver, density, LayoutDirection.Ltr)
        measureGroup(document.children, context, textMeasurer, density, layoutMap = positions)
        val entry = positions.entries().single { it.node === label }
        assertTrue(entry.relY > 0f)
        assertEquals(range.start, CursorCalculator.hitTestToOffset(
            entry.relX + entry.width / 4f, entry.relY + entry.height / 2f, positions, 0f, 0f, source.length,
        ))
        assertEquals(entry.relY, assertNotNull(CursorCalculator.calculate(range.start, positions, 0f, 0f)).y)
        assertEquals(listOf(label), positions.selectionEntries(range).map { it.node })
        assertEquals(listOf(diagram), positions.selectionEntries(assertNotNull(diagram.sourceRange)).map { it.node })
    }

    @Test
    fun mathProviderGetsStrictHorizontalWidthAndFixedBigVerticalTargetInActiveStyle() {
        val horizontal = mutableListOf<Triple<Int, Float, Float>>()
        val vertical = mutableListOf<Pair<String, Float>>()
        val glyphDraws = mutableListOf<Offset>()
        val provider = object : MathFontProvider by katexMathFontProvider(fonts) {
            override fun stretchHorizontal(codePoint: Int, fontSizePx: Float, minimumWidthPx: Float): MathHorizontalGlyphLayout {
                horizontal += Triple(codePoint, fontSizePx, minimumWidthPx)
                val advance = minimumWidthPx + if (codePoint == 0x2190) 4f else -1f
                return MathHorizontalGlyphLayout(advance, Rect(-8f, -16f, advance + 2f, -11f), 0f) { _, x, y ->
                    glyphDraws += Offset(x, y)
                }
            }

            override fun stretchVertical(codePoint: Int, fontSizePx: Float, minimumHeightPx: Float): MathGlyphLayout =
                error("CD vertical arrows must not request an assembly")

            override fun prepareSingleGlyph(
                text: String, role: MathFontRole, fontSizePx: Float, fontWeight: FontWeight?, fontStyle: FontStyle?,
            ): MathSingleGlyph? {
                if (role == MathFontRole.DELIMITER) {
                    assertEquals(FontWeight.Normal, fontWeight)
                    assertEquals(FontStyle.Normal, fontStyle)
                    vertical += text to fontSizePx
                }
                return null
            }
        }
        val density = Density(1f, fontScale = 1.6f)
        val script = context.copy(mathFontProvider = provider).applyMathStyle(LatexNode.MathStyle.MathStyleType.SCRIPT)
        val em = with(density) { script.fontSize.toPx() }
        val label = formula("x")
        val left = measure(DiagramConnector(Kind.LEFT, label, label, "4em"), script, density)
        val short = measure(DiagramConnector(Kind.RIGHT, null, null), script, density)
        for (side in listOf(null, formula("""\frac{\frac{p}{q}}{\frac{r}{s}}"""))) {
            measure(DiagramConnector(Kind.UP, side, label), script, density)
        }
        assertEquals(listOf(Triple(0x2190, em, 4f * em), Triple(0x2192, em, 30f)), horizontal)
        assertEquals(List(2) { "↑" to 1.8f * em }, vertical)
        assertEquals(30f, short.width, 0.01f)
        assertTrue(ink(short).isNotEmpty(), "An undersized variant must use the vector fallback")
        assertTrue(glyphDraws.isEmpty())
        ink(left)
        val origin = glyphDraws.single()
        assertEquals(left.baseline + 5f, origin.y, 0.01f)
        assertTrue(origin.x - 8f >= 5f && origin.x + 4f * em + 6f <= 5f + left.width + 0.01f)
        val (above, below) = left.childPlacements
        assertEquals(above.x + above.layout.width / 2f + 5f, origin.x + (4f * em + 4f) / 2f, 0.01f)
        assertTrue(above.y + above.layout.height + 5f < origin.y - 16f)
        assertTrue(below.y + 5f > origin.y - 11f)
        assertEquals(2, horizontal.size, "Drawing reuses the already prepared variant")
    }

    @Test
    fun fractionInsideDiagramLabelHasSeparateCursorAndHitRegions() {
        val source = """\begin{CD}A @>{\frac{a}{b}}>>B\end{CD}"""
        val document = LatexParser().parse(source)
        val map = LayoutMap()
        measureGroup(document.children, context, TextMeasurer(resolver, density, LayoutDirection.Ltr), density, layoutMap = map)
        val numerator = source.indexOf("{a}") + 1
        val denominator = source.indexOf("{b}") + 1
        val top = assertNotNull(CursorCalculator.calculate(numerator, map, 0f, 0f))
        val bottom = assertNotNull(CursorCalculator.calculate(denominator, map, 0f, 0f))
        assertTrue(top.y < bottom.y, "numerator y=${top.y}, denominator y=${bottom.y}")
        assertEquals(numerator, CursorCalculator.hitTestToOffset(top.x + 1f, top.y + top.height / 2f, map, 0f, 0f, source.length))
        assertEquals(denominator, CursorCalculator.hitTestToOffset(bottom.x + 1f, bottom.y + bottom.height / 2f, map, 0f, 0f, source.length))
    }

    @Test
    fun diagramRestoresDisplayStyleInsideTextAndScripts() {
        val source = """\begin{CD}\frac{a}{b} @>f>> B\end{CD}"""
        val diagram = LatexParser().parse(source).children.single()
        val display = measure(diagram)
        for (mode in listOf(LatexNode.MathStyle.MathStyleType.TEXT, LatexNode.MathStyle.MathStyleType.CRAMPED_SCRIPT)) {
            val nested = measure(diagram, context.applyMathStyle(mode))
            assertEquals(display.height, nested.height, 0.01f, mode.name)
            assertEquals(display.width, nested.width, 0.01f, mode.name)
        }
    }

    @Test
    fun numberedDiagramKeepsLabelAndArrowHitTargets() {
        val source = """\begin{equation}\begin{CD}A @>f>g> B\end{CD}\end{equation}"""
        val document = LatexParser().parse(source)
        val equation = document.children.single() as LatexNode.Environment
        val diagram = equation.content.single() as CommutativeDiagram
        val edge = diagram.rows[0][1] as DiagramConnector
        val map = LayoutMap()
        LatexRenderer.measure(document.children, context, TextMeasurer(resolver, density, LayoutDirection.Ltr), density, layoutMap = map)
        fun entry(node: LatexNode) = assertNotNull(map.entries().singleOrNull { it.node === node }, "Missing placement for $node")
        fun hit(x: Float, y: Float) = CursorCalculator.hitTestToOffset(x, y, map, 0f, 0f, source.length)

        val above = entry(assertNotNull(edge.firstLabel))
        val below = entry(assertNotNull(edge.secondLabel))
        assertEquals(source.indexOf('f'), hit(above.relX + above.width / 4f, above.relY + above.height / 2f))
        val arrow = entry(edge)
        val shaftY = (above.relY + above.height + below.relY) / 2f
        assertEquals(source.indexOf('@'), hit(arrow.relX + arrow.width / 2f, shaftY))
    }

    @Test
    fun optionalRowGapMovesTheFollowingRowWithoutAddingCellText() {
        fun grid(spacing: String): NodeLayout {
            val source = """\begin{CD}A @>>> B \\$spacing @VVV @VVV \\ C @>>> D\end{CD}"""
            return measure(LatexParser().parse(source).children.single())
        }
        val compact = grid("")
        val spaced = grid("[1em]")
        assertEquals(40f, spaced.height - compact.height, 0.01f)
        assertEquals(compact.width, spaced.width, 0.01f)
        assertEquals(compact.childPlacements.size, spaced.childPlacements.size)
    }

    private fun measure(node: LatexNode, context: RenderContext = this.context, density: Density = this.density): NodeLayout =
        measureNode(node, context, TextMeasurer(resolver, density, LayoutDirection.Ltr), density)

    private fun formula(source: String) = LatexNode.Group(LatexParser().parse(source).children)

    private fun assertContained(layout: NodeLayout) {
        for (child in layout.childPlacements) {
            assertTrue(child.x >= -0.01f && child.x + child.layout.width <= layout.width + 0.01f)
            assertTrue(child.y >= -0.01f && child.y + child.layout.height <= layout.height + 0.01f)
            assertContained(child.layout)
        }
    }

    private fun ink(layout: NodeLayout): List<Offset> {
        val inset = 5
        val bitmap = ImageBitmap(ceil(layout.width).toInt() + 2 * inset, ceil(layout.height).toInt() + 2 * inset)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            layout.draw(this, inset.toFloat(), inset.toFloat())
        }
        val pixels = bitmap.toPixelMap()
        return buildList {
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                if (pixels[x, y].alpha > 0.15f) add(Offset((x - inset).toFloat(), (y - inset).toFloat()))
            }
        }
    }

    companion object {
        private val fonts by lazy { runBlocking { loadKatexFonts() } }
    }
}
