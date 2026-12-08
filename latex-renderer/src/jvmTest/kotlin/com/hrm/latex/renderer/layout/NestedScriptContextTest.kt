package com.hrm.latex.renderer.layout

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.font.loadKatexFonts
import com.hrm.latex.renderer.layout.measurer.ExtensibleArrowMeasurer
import com.hrm.latex.renderer.layout.measurer.NodeMeasurer
import com.hrm.latex.renderer.layout.measurer.ScriptMeasurer
import com.hrm.latex.renderer.layout.measurer.SideSetTensorMeasurer
import com.hrm.latex.renderer.layout.measurer.StackMeasurer
import com.hrm.latex.renderer.layout.measurer.SubstackMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.MathStyle
import com.hrm.latex.renderer.model.RenderContext
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class NestedScriptContextTest {
    private val density = Density(1f)
    private val text = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val base = LatexNode.Text("B")
    private val upper = LatexNode.Text("u")
    private val lower = LatexNode.Text("l")

    @Test
    fun arrowLabelsFollowSupAndSubStyles() = forEachContext { parent, em ->
        // KaTeX 0.16.22 functions/arrow.js uses style.sup() and style.sub().
        val seen = capture(ExtensibleArrowMeasurer(),
            LatexNode.ExtensibleArrow(upper, lower, LatexNode.ExtensibleArrow.Direction.RIGHT), parent)
        assertRelativeScripts(seen, parent, em)
    }

    @Test
    fun stackAnnotationsFollowOperatorLimitStyles() = forEachContext { parent, em ->
        // KaTeX functions/mclass.js represents overset/underset/stackrel as op limits.
        val seen = capture(StackMeasurer(), LatexNode.Stack(base, upper, lower), parent)
        assertEquals(parent, seen[base])
        assertRelativeScripts(seen, parent, em)
    }

    @Test
    fun substackRowsSelectScriptStyleRatherThanShrinkingTheIncomingLimit() = forEachContext { parent, em ->
        // AMS subarray explicitly starts each row in non-cramped scriptstyle.
        val seen = capture(SubstackMeasurer(), LatexNode.Substack(listOf(listOf(upper), listOf(lower))), parent)
        for (child in listOf(upper, lower)) {
            assertContext(assertNotNull(seen[child]), MathStyle.SCRIPT, em * .7f, false)
        }
    }

    @Test
    fun sidesetUsesAStandaloneDisplayOperatorWithScriptCorners() = forEachContext { parent, em ->
        // amsmath.dtx: all three @mathmeasure calls in sideset use displaystyle.
        val rightUpper = LatexNode.Text("r")
        val rightLower = LatexNode.Text("s")
        val seen = capture(SideSetTensorMeasurer(),
            LatexNode.SideSet(lower, upper, rightLower, rightUpper, base), parent)
        assertContext(assertNotNull(seen[base]), MathStyle.DISPLAY, em, false)
        for (child in listOf(upper, rightUpper)) {
            assertContext(assertNotNull(seen[child]), MathStyle.SCRIPT, em * .7f, false)
        }
        for (child in listOf(lower, rightLower)) {
            assertContext(assertNotNull(seen[child]), MathStyle.SCRIPT, em * .7f, true)
        }
    }

    @Test
    fun tensorIndicesFollowOrdinaryScriptsAndSaturateAtScriptScript() = forEachContext { parent, em ->
        // tensor.dtx ends the index strings with ordinary ^{...}_{...}.
        val seen = capture(SideSetTensorMeasurer(),
            LatexNode.Tensor(base, listOf(true to upper, false to lower)), parent)
        assertEquals(parent, seen[base])
        assertRelativeScripts(seen, parent, em)
    }

    @Test
    fun prescriptBoxesResetCrampedButStillSelectTheNextScriptSize() = forEachContext { parent, em ->
        // mathtools.dtx MT_prescript_inner: measures BOTH boxes in the explicit
        // script/scriptscript style selected by mathchoice, not in substyle.
        val seen = capture(SideSetTensorMeasurer(), LatexNode.Prescript(upper, lower, base), parent)
        assertEquals(parent, seen[base])
        val style = if (parent.mathStyle.isScript) MathStyle.SCRIPT_SCRIPT else MathStyle.SCRIPT
        val size = em * if (parent.mathStyle.isScript) .5f else .7f
        for (child in listOf(upper, lower)) {
            assertContext(assertNotNull(seen[child]), style, size, false)
        }
    }

    @Test
    fun realRenderingSelectsTheRightMathchoiceAndKeepsFixedStyleCommandsAtTheirSize() {
        val exporter = LatexExporterState(density, text, fonts)
        val config = LatexConfig(fontSize = 40.sp)
        fun svg(source: String) = assertNotNull(exporter.exportSvg(source, config)).svg
        val choice = "\\mathchoice{DDDD}{TTT}{s}{q}"
        val relative = listOf(
            "\\xrightarrow[$choice]{$choice}",
            "\\overset{$choice}{\\underset{$choice}{X}}",
            "\\stackrel{$choice}{=}",
            "\\tensor{T}{^{$choice}_{$choice}}",
            "T\\indices{^{$choice}_{$choice}}",
            "\\prescript{$choice}{$choice}{X}"
        )
        val fixed = listOf(
            "\\substack{$choice\\\\x^2}",
            "\\sum_{\\substack{$choice\\\\x^2}}",
            "\\sideset{_{$choice}^{$choice}}{_{$choice}^{$choice}}{\\sum}"
        )
        for ((prefix, branch) in listOf("" to "s", "\\textstyle " to "s",
            "\\scriptstyle " to "q", "\\scriptscriptstyle " to "q", "\\crampedscriptstyle " to "q")) {
            for (source in relative) {
                assertEquals(svg(prefix + source.replace(choice, branch)), svg(prefix + source), source)
            }
            for (source in fixed) {
                assertEquals(svg(prefix + source.replace(choice, "s")), svg(prefix + source), source)
            }
            // Fixed style means equal ink and geometry, not merely the right branch.
            for (source in listOf("\\substack{x^2\\\\i=1}", "\\sideset{_i^j}{_k^l}{\\sum}")) {
                assertEquals(svg(source), svg(prefix + source), prefix + source)
            }
        }
    }

    private fun forEachContext(check: (RenderContext, Float) -> Unit) {
        for (em in listOf(20f, 40f)) for ((style, scale) in listOf(
            MathStyle.DISPLAY to 1f, MathStyle.TEXT to 1f,
            MathStyle.SCRIPT to .7f, MathStyle.SCRIPT_SCRIPT to .5f
        )) for (cramped in listOf(false, true)) {
            check(RenderContext(fontSize = (em * scale).sp, baseFontSize = em.sp,
                color = Color.Black, mathStyle = style, isCramped = cramped), em)
        }
    }

    private fun capture(measurer: NodeMeasurer, node: LatexNode, parent: RenderContext): Map<LatexNode, RenderContext> {
        val seen = mutableMapOf<LatexNode, RenderContext>()
        fun record(child: LatexNode, context: RenderContext): NodeLayout {
            seen[child] = context
            return NodeLayout(10f, 10f, 8f) { _, _ -> }
        }
        measurer.measure(node, parent, text, density, ::record,
            { children, context -> record(children.single(), context) })
        return seen
    }

    private fun assertRelativeScripts(seen: Map<LatexNode, RenderContext>, parent: RenderContext, em: Float) {
        val style = if (parent.mathStyle.isScript) MathStyle.SCRIPT_SCRIPT else MathStyle.SCRIPT
        val size = em * if (parent.mathStyle.isScript) .5f else .7f
        assertContext(assertNotNull(seen[upper]), style, size, parent.isCramped)
        assertContext(assertNotNull(seen[lower]), style, size, true)
        // A real nested ScriptMeasurer must reach .5em and stay there, never .49/.35em.
        for (child in listOf(upper, lower)) {
            val nested = capture(ScriptMeasurer(), LatexNode.Superscript(base, upper), assertNotNull(seen[child]))
            assertContext(assertNotNull(nested[upper]), MathStyle.SCRIPT_SCRIPT, em * .5f,
                child == lower || parent.isCramped)
        }
    }

    private fun assertContext(actual: RenderContext, style: MathStyle, size: Float, cramped: Boolean) {
        assertEquals(style, actual.mathStyle)
        assertEquals(size, actual.fontSize.value, .001f)
        assertEquals(cramped, actual.isCramped)
    }

    companion object {
        private val fonts by lazy { runBlocking { loadKatexFonts() } }
    }
}
