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
        assertEquals(3, diagram.rows.size)
        assertIs<LatexNode.Error>(diagram.rows[0][1])
        assertEquals(listOf(Kind.DOWN, Kind.UP, Kind.RIGHT), connectors(diagram).map { it.kind })
        assertContains(AccessibilityVisitor().visit(broken.document), "z")

        val chunks = listOf("""\begin{CD}A@>{x""", """^2}>>B\\@VVV @.""", """\\C@=D\end{CD}""")
        val incremental = IncrementalLatexParser()
        chunks.forEach { incremental.append(it) }
        assertEquals(LatexParser().parse(chunks.joinToString("")), incremental.getCurrentDocument())
    }

    private fun connectors(node: LatexNode): List<DiagramConnector> =
        node.fold(mutableListOf<DiagramConnector>()) { edges, child ->
            if (child is DiagramConnector) edges.add(child)
            edges
        }
}
