// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.parser

import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.CommutativeDiagram
import com.hrm.latex.parser.model.LatexNode.DiagramConnector
import com.hrm.latex.parser.model.LatexNode.DiagramConnector.Kind
import com.hrm.latex.parser.visitor.AccessibilityVisitor
import com.hrm.latex.parser.visitor.MathMLVisitor
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CommutativeDiagramTest {
    @Test
    fun reportsMissingObjectAtRowBoundaryAndKeepsTheFollowingRow() {
        for (separator in listOf("@>>>", "&")) {
            for (suffix in listOf("", """\\ @VVV @AAA \\ C @>>> D""")) {
                val source = """\begin{CD}A $separator $suffix\end{CD}"""
                val result = LatexParser().parseWithDiagnostics(source)
                val issue = result.diagnostics.single()
                assertEquals(ParseDiagnostic.Category.INVALID_ARGUMENT, issue.category)
                assertEquals(separator, source.substring(issue.range.start, issue.range.end))
                val diagram = assertIs<CommutativeDiagram>(result.document.children.single())
                assertEquals(if (suffix.isEmpty()) 1 else 3, diagram.rows.size)
                if (suffix.isNotEmpty()) assertContains(AccessibilityVisitor().visit(diagram.rows.last().last()), "D")
            }
        }
        val valid = LatexParser().parseWithDiagnostics("""\begin{CD}A @>>> {} \\ @VVV @. \\ B @. {}\end{CD}""")
        assertTrue(valid.diagnostics.isEmpty(), valid.diagnostics.toString())
    }

    @Test
    fun parsesTheGridAndPreservesConnectorAndLabelRanges() {
        val source = """\begin{CD}
            A @){\frac{p}{q}})g) B @<h<i< C \\
            @V{V}VrV @. @AaAbA \cr
            D @= E @(f(g( F \\
            @\vert @| @VVV \\
            G @<<< H @>>> I
            \end{CD}""".trimIndent()
        val result = LatexParser().parseWithDiagnostics(source)
        assertTrue(result.diagnostics.isEmpty(), result.diagnostics.toString())
        val diagram = assertIs<CommutativeDiagram>(result.document.children.single())
        assertEquals(listOf(5, 5, 5, 5, 5), diagram.rows.map { it.size })
        assertEquals(listOf(Kind.RIGHT, Kind.LEFT, Kind.DOWN, Kind.NONE, Kind.UP, Kind.HORIZONTAL_EQUAL,
            Kind.LEFT, Kind.VERTICAL_EQUAL, Kind.VERTICAL_EQUAL, Kind.DOWN, Kind.LEFT, Kind.RIGHT), connectors(diagram).map { it.kind })
        val edge = assertIs<DiagramConnector>(diagram.rows[0][1])
        val label = assertNotNull(edge.firstLabel)
        val range = assertNotNull(label.sourceRange)
        assertEquals("""{\frac{p}{q}}""", source.substring(range.start, range.end))
        assertTrue(label.fold(false) { found, node -> found || node is LatexNode.Fraction })
        val mathML = MathMLVisitor().visit(diagram)
        assertContains(mathML, "<mtable")
        assertContains(mathML, "<munderover>")
        assertContains(mathML, "↓")
        assertContains(AccessibilityVisitor().visit(diagram), "down arrow, left: V, right: r")
    }

    @Test
    fun resolvesScopedLengthsAndMacrosWithoutLeakingOrDiscardingThePreviousValue() {
        val source = """\def\f{p}
            {\setlength{\minCDarrowwidth}{40pt}\begin{CD}A @>\f>> B\end{CD}}
            \begin{CD}A @>>> B\end{CD}
            \minCDarrowwidth=3pc\minCDarrowwidth{bad}\begin{CD}A @= B\end{CD}"""
        val result = LatexParser().parseWithDiagnostics(source)
        val edges = connectors(result.document)
        assertEquals(listOf("40pt", "2.5pc", "3pc"), edges.map { it.minWidth })
        assertEquals("p", assertIs<LatexNode.Text>(assertNotNull(edges.first().firstLabel).children().single()).content)
        assertEquals(listOf(ParseDiagnostic.Category.INVALID_ARGUMENT), result.diagnostics.map { it.category })
    }

    @Test
    fun recoversAtTheNextRowAndCompletesIncrementalInput() {
        val broken = LatexParser().parseWithDiagnostics("""\begin{CD}A @>f>g \\ @VVV @AAA \\ C @>>> D\end{CD}+z""")
        assertEquals(1, broken.diagnostics.size)
        val diagram = assertIs<CommutativeDiagram>(broken.document.children.first())
        assertEquals(listOf(3, 3, 3), diagram.rows.map { it.size })
        assertIs<LatexNode.Error>(diagram.rows[0][1])
        assertEquals(listOf(Kind.DOWN, Kind.UP, Kind.RIGHT), connectors(diagram).map { it.kind })
        assertContains(AccessibilityVisitor().visit(broken.document), "z")

        val chunks = listOf("""\begin{CD}A@>{x""", """^2}>>B\\@VVV @.""", """\\C@=D\end{CD}""")
        val incremental = IncrementalLatexParser()
        chunks.forEach { incremental.append(it) }
        assertEquals(LatexParser().parse(chunks.joinToString("")), incremental.getCurrentDocument())
    }

    @Test
    fun macroExpansionInsideLabelCannotEndTheLabel() {
        val source = """\def\f{>}\begin{CD}A @>\f>> B\end{CD}"""
        val result = LatexParser().parseWithDiagnostics(source)
        assertTrue(result.diagnostics.isEmpty(), result.diagnostics.toString())
        val diagram = result.document.children.filterIsInstance<CommutativeDiagram>().single()
        val edge = connectors(diagram).single()
        assertEquals("B", AccessibilityVisitor().visit(diagram.rows.single()[2]))
        val label = assertNotNull(edge.firstLabel)
        val range = assertNotNull(label.sourceRange)
        assertEquals("""\f""", source.substring(range.start, range.end))
        assertContains(MathMLVisitor().visit(label), "&gt;")
    }

    @Test
    fun diagramCellsAndLabelsChooseTheirOwnMathStyles() {
        val source = """\textstyle\begin{CD}\mathchoice{D}{T}{S}{Q} @>\mathchoice{a}{b}{c}{d}>> B\end{CD}"""
        val document = LatexParser().parse(source)
        val mathML = MathMLVisitor().visit(document)
        val speech = AccessibilityVisitor().visit(document)
        assertContains(mathML, "<mi>D</mi>", message = speech)
        assertContains(mathML, "<mi>c</mi>", message = speech)
        assertContains(speech, "D")
        assertContains(speech, "right arrow, above: c")
    }

    @Test
    fun diagramInSuperscriptResetsTheMathMLScriptLevel() {
        val document = LatexParser().parse("""x^{\begin{CD}A @>>> B\end{CD}}""")
        val mathML = MathMLVisitor().visit(document)
        assertContains(mathML, "<msup>")
        assertContains(mathML, """<mstyle displaystyle="true" scriptlevel="0"><mtable""")
    }

    @Test
    fun nestedMatrixSeparatorsStayInTheArrowLabel() {
        val matrix = """\begin{smallmatrix}a>b & c \\ d & e\end{smallmatrix}"""
        val source = """\begin{CD}A @>$matrix>> B\end{CD}"""
        val result = LatexParser().parseWithDiagnostics(source)
        assertTrue(result.diagnostics.isEmpty(), result.diagnostics.toString())
        val diagram = assertIs<CommutativeDiagram>(result.document.children.single())
        val label = assertNotNull(connectors(diagram).single().firstLabel)
        val range = assertNotNull(label.sourceRange)
        assertEquals(matrix, source.substring(range.start, range.end))
        assertEquals(listOf(2, 2), assertIs<LatexNode.Matrix>(label.children().single()).rows.map { it.size })
        assertEquals("B", AccessibilityVisitor().visit(diagram.rows.single()[2]))
    }

    private fun connectors(node: LatexNode): List<DiagramConnector> =
        node.fold(mutableListOf<DiagramConnector>()) { edges, child ->
            if (child is DiagramConnector) edges.add(child)
            edges
        }
}
