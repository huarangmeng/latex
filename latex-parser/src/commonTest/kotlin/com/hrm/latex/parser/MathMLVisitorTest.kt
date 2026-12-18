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

import com.hrm.latex.parser.visitor.MathMLVisitor
import kotlin.test.Test
import kotlin.test.assertTrue

class MathMLVisitorTest {

    private val parser = LatexParser()

    @Test
    fun supplementaryCharactersAndIncompleteUtf16ProduceWellFormedMathMl() {
        // 运行时构造单个 UTF-16 单元，避免 JS 编译阶段改写字符串字面量。
        val source = buildString {
            append("😀")
            append(0xD800.toChar())
            append(0.toChar())
            append("\\text{🙂")
            append(0xDC00.toChar())
            append('}')
        }
        val mathMl = MathMLVisitor.convert(parser.parse(source))
        assertTrue("<mo>😀</mo><mo>�</mo><mo>�</mo>" in mathMl, mathMl)
        assertTrue("🙂�" in mathMl, mathMl)
    }

    @Test
    fun htmlAttributesAndImagesSurviveMathMlWithoutUntrustedAttributes() {
        val source = """\htmlId{element}{\htmlClass{label}{\htmlData{entry=a&b}{\htmlStyle{color: red;}{x}}}}""" +
            """\includegraphics[width=1em,height=.8em,totalheight=1em,alt={a, b}]{https://example.test/a%20b.png?x=1&y=2}"""
        val result = parser.parseWithDiagnostics(source)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        val html = MathMLVisitor.convert(result.document)
        assertTrue(html.contains("id=\"element\"") && html.contains("class=\"label\""))
        assertTrue(html.contains("data-entry=\"a&amp;b\"") && html.contains("style=\"color: red;\""))
        assertTrue(html.contains("src=\"https://example.test/a%20b.png?x=1&amp;y=2\""))
        assertTrue(html.contains("alt=\"a, b\" height=\"1em\" width=\"1em\""))
        assertTrue(parser.parseWithDiagnostics("""\includegraphics{javascript:invalid}""").errors.isNotEmpty())
        assertTrue(parser.parseWithDiagnostics("""\htmlStyle{color: red; background: url(remote);}{x}""").errors.isNotEmpty())
    }

    @Test
    fun sourceWhitespaceDoesNotCreateMathMlGlue() {
        assertTrue(MathMLVisitor.convert(parser.parse(" a - b ")).contains("<mo>−</mo>"))
        kotlin.test.assertEquals(
            MathMLVisitor.convert(parser.parse("a-b")), MathMLVisitor.convert(parser.parse(" a \n -\t b "))
        )
        assertTrue(MathMLVisitor.convert(parser.parse("a\\,b")).contains("thinmathspace"))
        assertTrue(MathMLVisitor.convert(parser.parse("\\text{a b}")).contains("<mtext>a b</mtext>"))
    }

    @Test
    fun asciiMinusIsAnOperatorAndTextHyphensArePreserved() {
        val result = MathMLVisitor.convert(parser.parse("""a-b + A^- + \text{well-known}"""))
        assertTrue(result.contains("<mo>−</mo>"), result)
        assertTrue(result.contains("<msup><mi>A</mi><mo>−</mo></msup>"), result)
        assertTrue(result.contains("<mtext>well-known</mtext>"), result)
        assertTrue(!result.contains("<mo>-</mo>"), result)
    }

    @Test
    fun wideTildeExportsAnExplicitStretchyAccentWithoutChangingTilde() {
        val wide = MathMLVisitor.convert(parser.parse("""\widetilde{AB}"""))
        assertTrue(wide.contains("<mover accent=\"true\">"), wide)
        assertTrue(wide.contains("<mo stretchy=\"true\">~</mo>"), wide)
        val shifted = MathMLVisitor.convert(parser.parse("""\skew{-4}\widetilde{AB}"""))
        assertTrue(shifted.contains("lspace=\"${-2f / 18f}em\""), shifted)
        assertTrue(shifted.contains("<mo stretchy=\"true\">~</mo>"), shifted)
        val normal = MathMLVisitor.convert(parser.parse("""\tilde{x}"""))
        assertTrue(normal.contains("<mo>~</mo>"), normal)
        assertTrue(!normal.contains("stretchy=") && !normal.contains("accent="), normal)
    }

    @Test
    fun testMathMLWrapper() {
        val doc = parser.parse("x")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.startsWith("<math xmlns=\"http://www.w3.org/1998/Math/MathML\""))
        assertTrue(result.endsWith("</math>"))
    }

    @Test
    fun smallCapsKeepsSourceCaseAndLeavesInlineMathUnstyled() {
        val result = MathMLVisitor.convert(parser.parse("""\textsc{Abc\text{Def} ${'$'}x${'$'}}y"""))
        assertTrue(result.contains("""<mtext style="font-variant-caps: small-caps">Abc</mtext>"""))
        assertTrue(result.contains("""<mtext style="font-variant-caps: small-caps">Def</mtext>"""))
        assertTrue(result.contains("<mi>x</mi>"))
        assertTrue(result.contains("<mi>y</mi>"))
    }

    @Test
    fun textFontStylesStackAndPreserveCaseThroughLocalResets() {
        val result = MathMLVisitor.convert(
            parser.parse("""{\sffamily\bfseries\scshape Abc \textulc{Def} Ghi \textnormal{Jkl}}""")
        )
        assertTrue(result.contains("""<mstyle style="font-family: sans-serif"><mstyle style="font-weight: bold">"""))
        assertTrue(result.contains("""<mtext style="font-variant-caps: small-caps">Abc</mtext>"""))
        assertTrue(result.contains("<mtext>Def</mtext>"))
        assertTrue(result.contains("""<mtext style="font-variant-caps: small-caps">Ghi</mtext>"""))
        assertTrue(result.contains("style=\"font-family: serif; font-weight: normal; font-style: normal\""))
        assertTrue(result.contains("<mtext>Jkl</mtext>"))
    }

    @Test
    fun uprightCommandsRemoveSmallCapsOnceTheShapeIsUpright() {
        val mathml = MathMLVisitor.convert(parser.parse(
            """\textsc{Abc \textup{Def} Ghi}{\itshape\scshape\upshape Jkl\upshape Mno}"""
        ))
        for (text in listOf("Abc", "Ghi", "Jkl")) {
            assertTrue(mathml.contains("""<mtext style="font-variant-caps: small-caps">$text</mtext>"""), mathml)
        }
        for (text in listOf("Def", "Mno")) {
            assertTrue(mathml.contains("<mtext>$text</mtext>"), mathml)
        }
    }

    @Test
    fun nestedEmphasisKeepsTheFontFamilyAndTogglesSlope() {
        val mathml = MathMLVisitor.convert(parser.parse(
            """\textsf{\emph{Abc \emph{Def} Ghi}}"""
        ))
        assertTrue(mathml.contains("""<mstyle style="font-family: sans-serif"><mrow><mstyle style="font-style: italic">"""), mathml)
        assertTrue(mathml.contains("""<mstyle style="font-style: normal"><mrow><mtext>Def</mtext>"""), mathml)
        assertTrue(mathml.contains("<mtext>Ghi</mtext>"), mathml)
    }

    @Test
    fun legacyFontSwitchesResetTextFontsAndKeepMathAlphabets() {
        val mathml = MathMLVisitor.convert(parser.parse(
            """\textsc{Abc {\bf Def} Ghi ${'$'}{\bf x}${'$'}}"""
        ))
        assertTrue(mathml.contains("""<mtext style="font-variant-caps: small-caps">Abc</mtext>"""), mathml)
        assertTrue(mathml.contains("""<mstyle style="font-weight: bold"><mtext>Def</mtext>"""), mathml)
        assertTrue(mathml.contains("""<mtext style="font-variant-caps: small-caps">Ghi</mtext>"""), mathml)
        assertTrue(mathml.contains("""<mstyle mathvariant="bold"><mi>x</mi>"""), mathml)
    }

    @Test
    fun testDisplayMode() {
        val doc = parser.parse("x")
        val block = MathMLVisitor.convert(doc, displayMode = true)
        assertTrue(block.contains("display=\"block\""))

        val inline = MathMLVisitor.convert(doc, displayMode = false)
        assertTrue(inline.contains("display=\"inline\""))
    }

    @Test
    fun testTextNode() {
        val doc = parser.parse("abc123")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mi>a</mi>"))
        assertTrue(result.contains("<mi>b</mi>"))
        assertTrue(result.contains("<mi>c</mi>"))
        assertTrue(result.contains("<mn>1</mn>"))
        assertTrue(result.contains("<mn>2</mn>"))
        assertTrue(result.contains("<mn>3</mn>"))
    }

    @Test
    fun testFraction() {
        val doc = parser.parse("\\frac{1}{2}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mfrac>"))
        assertTrue(result.contains("</mfrac>"))
    }

    @Test
    fun testSuperscript() {
        val doc = parser.parse("x^2")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<msup>"))
    }

    @Test
    fun testSubscript() {
        val doc = parser.parse("a_i")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<msub>"))
    }

    @Test
    fun testSquareRoot() {
        val doc = parser.parse("\\sqrt{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<msqrt>"))
    }

    @Test
    fun testNthRoot() {
        val doc = parser.parse("\\sqrt[3]{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mroot>"))
    }

    @Test
    fun testSymbol() {
        val doc = parser.parse("\\alpha")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mi>") || result.contains("<mo>"))
    }

    @Test
    fun testOperator() {
        val doc = parser.parse("a + b")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mo>+</mo>"))
    }

    @Test
    fun testMatrix() {
        val doc = parser.parse("\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mtable>"))
        assertTrue(result.contains("<mtr>"))
        assertTrue(result.contains("<mtd>"))
        assertTrue(result.contains("<mo>(</mo>"))
        assertTrue(result.contains("<mo>)</mo>"))
    }

    @Test
    fun testBigOperator() {
        val doc = parser.parse("\\sum_{i=1}^{n} i")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<munderover>"))
    }

    @Test
    fun testDelimited() {
        val doc = parser.parse("\\left( x \\right)")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("stretchy"))
    }

    @Test
    fun testDelimitedWithMid() {
        val doc = parser.parse("A=\\left\\{x\\mid -5<x^3<5\\right\\}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mo stretchy=\"true\">{</mo>"))
        assertTrue(result.contains("∣"))
        assertTrue(result.contains("<mo stretchy=\"true\">}</mo>"))
    }

    @Test
    fun testDfracUsesDisplayStyle() {
        val doc = parser.parse("\\dfrac{1}{2}")
        val result = MathMLVisitor.convert(doc, displayMode = false)
        assertTrue(result.contains("<mstyle displaystyle=\"true\"><mfrac>"))
    }

    @Test
    fun testTfracUsesTextStyle() {
        val doc = parser.parse("\\tfrac{1}{2}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mstyle displaystyle=\"false\"><mfrac>"))
    }

    @Test
    fun testAccent() {
        val doc = parser.parse("\\hat{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mover>"))
    }

    @Test
    fun testCancel() {
        val doc = parser.parse("\\cancel{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<menclose"))
        assertTrue(result.contains("updiagonalstrike"))
    }

    @Test
    fun testStyle() {
        val doc = parser.parse("\\mathbf{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mstyle"))
        assertTrue(result.contains("bold"))
    }

    @Test
    fun testColor() {
        val doc = parser.parse("\\color{red}{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("mathcolor"))
        assertTrue(result.contains("red"))
    }

    @Test
    fun testCases() {
        val doc = parser.parse("\\begin{cases} 1 & x > 0 \\\\ 0 & x = 0 \\end{cases}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mo>{</mo>"))
        assertTrue(result.contains("<mtable>"))
    }

    @Test
    fun testBinomial() {
        val doc = parser.parse("\\binom{n}{k}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mfrac"))
        assertTrue(result.contains("linethickness=\"0\""))
    }

    @Test
    fun testTextMode() {
        val doc = parser.parse("\\text{hello}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mtext>hello</mtext>"))
    }

    @Test
    fun testSpace() {
        val doc = parser.parse("a \\quad b")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mspace"))
    }

    @Test
    fun testBoxed() {
        val doc = parser.parse("\\boxed{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<menclose"))
        assertTrue(result.contains("box"))
    }

    @Test
    fun testEnclose() {
        val doc = parser.parse("\\enclose{circle,box}[mathcolor=\"red\"]{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<menclose"))
        assertTrue(result.contains("notation=\"circle box\""))
        assertTrue(result.contains("mathcolor=\"red\""))
    }

    @Test
    fun testPhantom() {
        val doc = parser.parse("\\phantom{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mphantom>"))
    }

    @Test
    fun testExtensibleArrow() {
        val doc = parser.parse("\\xrightarrow{f}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("→"))
    }

    @Test
    fun testHookArrow() {
        val doc = parser.parse("\\xhookrightarrow{f}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("↪"))
    }

    @Test
    fun testSideSet() {
        val doc = parser.parse("\\sideset{_a^b}{_c^d}{\\sum}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mmultiscripts>"))
        assertTrue(result.contains("<mprescripts/>"))
    }

    @Test
    fun testTensor() {
        val doc = parser.parse("\\tensor{T}{^a_b}")
        val result = MathMLVisitor.convert(doc)
        // tensor creates msub/msup/msubsup elements
        assertTrue(result.contains("<msub") || result.contains("<msup") || result.contains("<msubsup"))
    }

    @Test
    fun testTabular() {
        val doc = parser.parse("\\begin{tabular}{cc} a & b \\\\ c & d \\end{tabular}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mtable>"))
    }

    @Test
    fun testRef() {
        val doc = parser.parse("\\ref{eq:1}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mtext>eq:1</mtext>"))
    }

    @Test
    fun testEqRef() {
        val doc = parser.parse("\\eqref{eq:1}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mo>(</mo>"))
        assertTrue(result.contains("<mtext>eq:1</mtext>"))
    }

    @Test
    fun testXmlEscaping() {
        val doc = parser.parse("a < b")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("&lt;"))
    }

    @Test
    fun testEmptyDocument() {
        val doc = parser.parse("")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.startsWith("<math"))
        assertTrue(result.endsWith("</math>"))
    }

    @Test
    fun testSmash() {
        val doc = parser.parse("\\smash{x}")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<mpadded"))
    }

    @Test
    fun testNegation() {
        val doc = parser.parse("\\not= b")
        val result = MathMLVisitor.convert(doc)
        assertTrue(result.contains("<menclose"))
    }

    @Test
    fun testNestedFontSizeUsesAbsoluteDeclarationScale() {
        val doc = parser.parse("{\\small {\\Huge x} {\\normalsize y}}")
        val result = MathMLVisitor.convert(doc)

        assertTrue(result.contains("mathsize=\"90%\""), result)
        assertTrue(result.contains("mathsize=\"276.444%\""), result)
        assertTrue(result.contains("mathsize=\"111.111%\""), result)
    }
}
