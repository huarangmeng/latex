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


package com.hrm.latex.parser

import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.SourceRange
import com.hrm.latex.parser.util.LatexPrinter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 简单公式测试
 * - 分数（各种类型）
 * - 根号（普通和带次数）
 * - 上下标
 * - 括号（各种分隔符）
 * - 装饰符号（帽子、波浪线等）
 */
class SimpleFormulaTest {
    
    private val parser = LatexParser()
    
    // ========== 分数测试 ==========
    
    @Test
    fun testFraction() {
        val doc = parser.parse("\\frac{a}{b}")
        assertEquals(1, doc.children.size)
        assertTrue(doc.children[0] is LatexNode.Fraction)
    }
    
    @Test
    fun testNestedFraction() {
        val doc = parser.parse("\\frac{\\frac{a}{b}}{c}")
        val frac = doc.children[0] as LatexNode.Fraction
        assertTrue(frac.numerator is LatexNode.Group)
    }
    
    @Test
    fun testDfrac() {
        val doc = parser.parse("\\dfrac{1}{2}")
        assertTrue(doc.children[0] is LatexNode.Fraction)
        val frac = doc.children[0] as LatexNode.Fraction
        assertEquals(LatexNode.Fraction.FractionStyle.DISPLAY, frac.style)
    }
    
    @Test
    fun testTfrac() {
        val doc = parser.parse("\\tfrac{1}{2}")
        assertTrue(doc.children[0] is LatexNode.Fraction)
        val frac = doc.children[0] as LatexNode.Fraction
        assertEquals(LatexNode.Fraction.FractionStyle.TEXT, frac.style)
    }
    
    @Test
    fun testCfrac() {
        val doc = parser.parse("\\cfrac{1}{2}")
        assertTrue(doc.children[0] is LatexNode.Fraction)
        val frac = doc.children[0] as LatexNode.Fraction
        assertEquals(LatexNode.Fraction.FractionStyle.CONTINUED, frac.style)
    }
    
    @Test
    fun testMultipleFractions() {
        val doc = parser.parse("\\frac{1}{2} + \\frac{3}{4}")
        assertTrue(doc.children.size >= 2)
    }
    
    // ========== 二项式系数测试 ==========
    
    @Test
    fun testBinom() {
        val doc = parser.parse("\\binom{n}{k}")
        assertEquals(1, doc.children.size)
        assertTrue(doc.children[0] is LatexNode.Binomial)
        val binom = doc.children[0] as LatexNode.Binomial
        assertEquals(LatexNode.Binomial.BinomialStyle.NORMAL, binom.style)
    }
    
    @Test
    fun testTbinom() {
        val doc = parser.parse("\\tbinom{n}{k}")
        assertTrue(doc.children[0] is LatexNode.Binomial)
        val binom = doc.children[0] as LatexNode.Binomial
        assertEquals(LatexNode.Binomial.BinomialStyle.TEXT, binom.style)
    }
    
    @Test
    fun testDbinom() {
        val doc = parser.parse("\\dbinom{n}{k}")
        assertTrue(doc.children[0] is LatexNode.Binomial)
        val binom = doc.children[0] as LatexNode.Binomial
        assertEquals(LatexNode.Binomial.BinomialStyle.DISPLAY, binom.style)
    }
    
    @Test
    fun testBinomialWithComplexContent() {
        val doc = parser.parse("\\binom{n+1}{k-1}")
        val binom = doc.children[0] as LatexNode.Binomial
        assertTrue(binom.top is LatexNode.Group)
        assertTrue(binom.bottom is LatexNode.Group)
    }
    
    @Test
    fun testNestedBinomial() {
        val doc = parser.parse("\\binom{\\binom{n}{k}}{m}")
        val binom = doc.children[0] as LatexNode.Binomial
        assertTrue(binom.top is LatexNode.Group)
    }
    
    // ========== 根号测试 ==========
    
    @Test
    fun testSqrt() {
        val doc = parser.parse("\\sqrt{x}")
        assertEquals(1, doc.children.size)
        assertTrue(doc.children[0] is LatexNode.Root)
    }
    
    @Test
    fun testSqrtWithIndex() {
        val doc = parser.parse("\\sqrt[3]{x}")
        val root = doc.children[0] as LatexNode.Root
        assertNotNull(root.index)
    }
    
    @Test
    fun testNestedSqrt() {
        val doc = parser.parse("\\sqrt{\\sqrt{x}}")
        val root = doc.children[0] as LatexNode.Root
        assertTrue(root.content is LatexNode.Group)
    }
    
    @Test
    fun testSqrtWithFraction() {
        val doc = parser.parse("\\sqrt{\\frac{a}{b}}")
        assertTrue(doc.children[0] is LatexNode.Root)
    }
    
    // ========== 上下标测试 ==========
    
    @Test
    fun testSuperscript() {
        val doc = parser.parse("x^2")
        assertTrue(doc.children.isNotEmpty())
    }
    
    @Test
    fun testSubscript() {
        val doc = parser.parse("x_i")
        assertTrue(doc.children.isNotEmpty())
    }
    
    @Test
    fun testSuperAndSubscript() {
        // a_k^2 should parse as Superscript(base=Subscript(base=a, index=k), exponent=2)
        // NOT as Subscript(base=a, index=Superscript(base=k, exponent=2))
        val doc = parser.parse("a_k^2")
        assertEquals(1, doc.children.size, "a_k^2 should produce a single top-level node")
        val top = doc.children[0]
        assertTrue(top is LatexNode.Superscript, "Top node should be Superscript, got ${top::class.simpleName}")
        val sup = top as LatexNode.Superscript
        // exponent should be "2"
        assertTrue(sup.exponent is LatexNode.Text)
        assertEquals("2", (sup.exponent as LatexNode.Text).content)
        // base should be Subscript
        assertTrue(sup.base is LatexNode.Subscript, "Base of Superscript should be Subscript, got ${sup.base::class.simpleName}")
        val sub = sup.base as LatexNode.Subscript
        // subscript base should be "a"
        assertTrue(sub.base is LatexNode.Text)
        assertEquals("a", (sub.base as LatexNode.Text).content)
        // subscript index should be "k"
        assertTrue(sub.index is LatexNode.Text)
        assertEquals("k", (sub.index as LatexNode.Text).content)
    }

    @Test
    fun unbracedScriptsConsumeOnlyOneCharacter() {
        val doc = parser.parse("a_ib_jx^{i+j}")

        assertEquals(3, doc.children.size)

        val a = assertIs<LatexNode.Subscript>(doc.children[0])
        assertEquals(SourceRange(0, 3), a.sourceRange)
        assertEquals("a", assertIs<LatexNode.Text>(a.base).content)
        assertEquals("i", assertIs<LatexNode.Text>(a.index).content)

        val b = assertIs<LatexNode.Subscript>(doc.children[1])
        assertEquals(SourceRange(3, 6), b.sourceRange)
        assertEquals("b", assertIs<LatexNode.Text>(b.base).content)
        assertEquals("j", assertIs<LatexNode.Text>(b.index).content)

        val x = assertIs<LatexNode.Superscript>(doc.children[2])
        assertEquals(SourceRange(6, 13), x.sourceRange)
        assertEquals("x", assertIs<LatexNode.Text>(x.base).content)
        val exponent = assertIs<LatexNode.Group>(x.exponent)
        assertEquals(listOf("i", "+", "j"), exponent.children.map { assertIs<LatexNode.Text>(it).content })

        val unicodeDoc = parser.parse("x_😀y")
        val unicodeSubscript = assertIs<LatexNode.Subscript>(unicodeDoc.children[0])
        assertEquals("😀", assertIs<LatexNode.Text>(unicodeSubscript.index).content)
        assertEquals("y", assertIs<LatexNode.Text>(unicodeDoc.children[1]).content)
    }
    
    @Test
    fun testComplexSuperscript() {
        val doc = parser.parse("x^{n+1}")
        assertTrue(doc.children.isNotEmpty())
    }
    
    @Test
    fun testComplexSubscript() {
        val doc = parser.parse("a_{i,j}")
        assertTrue(doc.children.isNotEmpty())
    }
    
    @Test
    fun testMixedScripts() {
        val doc = parser.parse("x_1^2 + x_2^2")
        assertTrue(doc.children.isNotEmpty())
    }
    
    @Test
    fun testSuperscriptShouldNotSwallowFollowingMinusTerm() {
        val doc = parser.parse("-x^2-2ax")
        // Expect tree: minus, Superscript(x,2), minus, "2ax"
        assertTrue(doc.children[0] is LatexNode.Symbol)
        assertEquals("−", (doc.children[0] as LatexNode.Symbol).unicode)
        assertTrue(doc.children[1] is LatexNode.Superscript)
        val sup = doc.children[1] as LatexNode.Superscript
        assertTrue(sup.base is LatexNode.Text)
        assertEquals("x", (sup.base as LatexNode.Text).content)
        assertTrue(sup.exponent is LatexNode.Text)
        assertEquals("2", (sup.exponent as LatexNode.Text).content)
        assertTrue(doc.children[2] is LatexNode.Symbol)
        assertEquals("−", (doc.children[2] as LatexNode.Symbol).unicode)
        assertTrue(doc.children[3] is LatexNode.Text)
        assertEquals("2ax", (doc.children[3] as LatexNode.Text).content)
    }
    
    // ========== 括号测试 ==========
    
    @Test
    fun testDelimiters() {
        val doc = parser.parse("\\left( x + y \\right)")
        val delim = doc.children[0] as LatexNode.Delimited
        assertEquals("(", delim.left)
        assertEquals(")", delim.right)
    }
    
    @Test
    fun testSquareBrackets() {
        val doc = parser.parse("\\left[ x \\right]")
        assertTrue(doc.children[0] is LatexNode.Delimited)
    }
    
    @Test
    fun testCurlyBraces() {
        val doc = parser.parse("\\left\\{ x \\right\\}")
        assertTrue(doc.children[0] is LatexNode.Delimited)
    }
    
    @Test
    fun testAngleBrackets() {
        val doc = parser.parse("\\left\\langle x \\right\\rangle")
        val delim = doc.children[0] as LatexNode.Delimited
        assertEquals("⟨", delim.left)
        assertEquals("⟩", delim.right)
    }
    
    @Test
    fun testFloorBrackets() {
        val doc = parser.parse("\\left\\lfloor x \\right\\rfloor")
        assertTrue(doc.children[0] is LatexNode.Delimited)
    }
    
    @Test
    fun testCeilBrackets() {
        val doc = parser.parse("\\left\\lceil x \\right\\rceil")
        assertTrue(doc.children[0] is LatexNode.Delimited)
    }
    
    // ========== 装饰符号测试 ==========
    
    @Test
    fun testHat() {
        val doc = parser.parse("\\hat{x}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.HAT, accent.accentType)
    }
    
    @Test
    fun testTilde() {
        val doc = parser.parse("\\tilde{x}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.TILDE, accent.accentType)
    }
    
    @Test
    fun testWideTildeKeepsItsOwnSemanticThroughComposition() {
        val source = """\widetilde{\tilde{x}+\widetilde{AB}}_i^2"""
        val doc = parser.parse(source)
        fun accents(node: LatexNode): List<LatexNode.Accent.AccentType> =
            listOfNotNull((node as? LatexNode.Accent)?.accentType) + node.children().flatMap(::accents)
        assertEquals(
            listOf(LatexNode.Accent.AccentType.WIDETILDE, LatexNode.Accent.AccentType.TILDE,
                LatexNode.Accent.AccentType.WIDETILDE),
            accents(doc)
        )
        assertTrue(LatexPrinter().print(doc).contains("Accent(WIDETILDE,"))
        val shifted = assertIs<LatexNode.Accent>(parser.parse("""\skew{-4}\widetilde{AB}""").children.single())
        assertEquals(LatexNode.Accent.AccentType.WIDETILDE, shifted.accentType)
        assertEquals(-2f, shifted.skewMu)
        val oldOrder = ("HAT TILDE BAR DOT DDOT DDDOT VEC OVERLINE UNDERLINE OVERBRACE UNDERBRACE " +
            "WIDEHAT OVERRIGHTARROW OVERLEFTARROW CANCEL BCANCEL XCANCEL GRAVE ACUTE CHECK BREVE RING " +
            "OVERBRACKET UNDERBRACKET WIDECHECK OVERLEFTRIGHTARROW UNDERLEFTARROW UNDERRIGHTARROW " +
            "OVERPAREN UNDERPAREN DDDDOT CENTER_NOT SLASHED OVER_RIGHT_DOUBLE OVER_LEFT_HARPOON " +
            "OVER_RIGHT_HARPOON UNDER_BOTH_ARROWS OVER_GROUP UNDER_GROUP OVER_SEGMENT UNDER_SEGMENT UNDER_TILDE").split(' ')
        assertEquals(oldOrder, LatexNode.Accent.AccentType.entries.take(oldOrder.size).map { it.name })
        assertEquals(oldOrder.size, LatexNode.Accent.AccentType.WIDETILDE.ordinal)
    }

    @Test
    fun testOverline() {
        val doc = parser.parse("\\overline{AB}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.OVERLINE, accent.accentType)
    }
    
    @Test
    fun testUnderline() {
        val doc = parser.parse("\\underline{text}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.UNDERLINE, accent.accentType)
    }
    
    @Test
    fun testVec() {
        val doc = parser.parse("\\vec{v}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.VEC, accent.accentType)
    }
    
    @Test
    fun testDot() {
        val doc = parser.parse("\\dot{x}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.DOT, accent.accentType)
    }
    
    @Test
    fun testDdot() {
        val doc = parser.parse("\\ddot{x}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.DDOT, accent.accentType)
    }
    
    @Test
    fun testWidehat() {
        val doc = parser.parse("\\widehat{ABC}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.WIDEHAT, accent.accentType)
    }
    
    @Test
    fun testOverrightarrow() {
        val doc = parser.parse("\\overrightarrow{AB}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.OVERRIGHTARROW, accent.accentType)
    }
    
    @Test
    fun testOverleftarrow() {
        val doc = parser.parse("\\overleftarrow{BA}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.OVERLEFTARROW, accent.accentType)
    }

    @Test
    fun testCancel() {
        val doc = parser.parse("\\cancel{x}")
        val accent = doc.children[0] as LatexNode.Accent
        assertEquals(LatexNode.Accent.AccentType.CANCEL, accent.accentType)
        // parseArgument() 返回 Group 节点
        assertTrue(accent.content is LatexNode.Group)
        val group = accent.content as LatexNode.Group
        assertTrue(group.children.isNotEmpty())
        assertTrue(group.children[0] is LatexNode.Text)
        assertEquals("x", (group.children[0] as LatexNode.Text).content)
    }

    @Test
    fun testXrightarrow() {
        val doc = parser.parse("\\xrightarrow{f}")
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.RIGHT, arrow.direction)
        // parseArgument() 返回 Group 节点
        assertTrue(arrow.content is LatexNode.Group)
        val group = arrow.content as LatexNode.Group
        assertTrue(group.children.isNotEmpty())
        assertTrue(group.children[0] is LatexNode.Text)
        assertEquals("f", (group.children[0] as LatexNode.Text).content)
        assertEquals(null, arrow.below)
    }

    @Test
    fun testXleftarrow() {
        val doc = parser.parse("\\xleftarrow{g}")
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.LEFT, arrow.direction)
        // parseArgument() 返回 Group 节点
        assertTrue(arrow.content is LatexNode.Group)
        val group = arrow.content as LatexNode.Group
        assertTrue(group.children.isNotEmpty())
        assertTrue(group.children[0] is LatexNode.Text)
        assertEquals("g", (group.children[0] as LatexNode.Text).content)
    }

    @Test
    fun testXrightarrowWithBelowText() {
        val doc = parser.parse("\\xrightarrow[n\\to\\infty]{\\text{极限}}")
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.RIGHT, arrow.direction)
        assertTrue(arrow.below != null, "Below text should not be null")
    }

    @Test
    fun testColor() {
        val doc = parser.parse("\\color{red}{文本}")
        val color = doc.children[0] as LatexNode.Color
        assertEquals("red", color.color)
        assertTrue(color.content.isNotEmpty())
    }

    @Test
    fun testTextColor() {
        val doc = parser.parse("\\textcolor{blue}{蓝色}")
        val color = doc.children[0] as LatexNode.Color
        assertEquals("blue", color.color)
        assertTrue(color.content.isNotEmpty())
    }

    @Test
    fun testColorInFormula() {
        val doc = parser.parse("x + \\color{red}{y} = z")
        assertTrue(doc.children.size >= 3)
        // 检查是否包含颜色节点
        val hasColorNode = doc.children.any { it is LatexNode.Color }
        assertTrue(hasColorNode, "Should contain a Color node")
    }

    // ===== 堆叠测试 =====

    @Test
    fun testOverset() {
        val doc = parser.parse("\\overset{?}{=}")
        val stack = doc.children[0] as LatexNode.Stack
        assertNotNull(stack.above, "Above content should not be null")
        assertNull(stack.below, "Below content should be null")
        // base 可能是 Group 包裹的内容
        assertTrue(stack.base is LatexNode.Symbol || 
                   stack.base is LatexNode.Text || 
                   stack.base is LatexNode.Group)
    }

    @Test
    fun testUnderset() {
        val doc = parser.parse("\\underset{n \\to \\infty}{\\lim}")
        val stack = doc.children[0] as LatexNode.Stack
        assertNull(stack.above, "Above content should be null")
        assertNotNull(stack.below, "Below content should not be null")
    }

    @Test
    fun testStackrel() {
        val doc = parser.parse("\\stackrel{def}{=}")
        val relation = doc.children[0] as LatexNode.MathClass
        assertEquals(LatexNode.MathClass.AtomClass.REL, relation.atomClass)
        val stack = relation.content.single() as LatexNode.Stack
        assertNotNull(stack.above, "Above content should not be null for stackrel")
        assertNull(stack.below, "Below content should be null for stackrel")
    }

    @Test
    fun testStackWithComplexContent() {
        val doc = parser.parse("A \\overset{f}{\\longrightarrow} B")
        assertTrue(doc.children.size >= 2)
        val stack = doc.children.find { it is LatexNode.Stack } as? LatexNode.Stack
        assertNotNull(stack, "Should contain a Stack node")
    }

    @Test
    fun testNestedStack() {
        val doc = parser.parse("\\overset{a}{\\underset{b}{c}}")
        val outerStack = doc.children[0] as LatexNode.Stack
        assertNotNull(outerStack.above)
        // 基础内容是一个 Group，包含 \underset 节点
        val base = outerStack.base
        assertTrue(base is LatexNode.Group)
        val innerStack = (base as LatexNode.Group).children.firstOrNull { it is LatexNode.Stack }
        assertNotNull(innerStack, "Should contain a nested Stack node")
    }

    // ========== 可扩展钩箭头 ==========

    @Test
    fun testXhookrightarrow() {
        val doc = parser.parse("\\xhookrightarrow{f}")
        assertEquals(1, doc.children.size)
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.HOOK_RIGHT, arrow.direction)
        assertNull(arrow.below)
    }

    @Test
    fun testXhookleftarrow() {
        val doc = parser.parse("\\xhookleftarrow{g}")
        assertEquals(1, doc.children.size)
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.HOOK_LEFT, arrow.direction)
    }

    @Test
    fun testXhookrightarrowWithBelow() {
        val doc = parser.parse("\\xhookrightarrow[below]{above}")
        assertEquals(1, doc.children.size)
        val arrow = doc.children[0] as LatexNode.ExtensibleArrow
        assertEquals(LatexNode.ExtensibleArrow.Direction.HOOK_RIGHT, arrow.direction)
        assertNotNull(arrow.below, "Below text should be present")
    }
}
