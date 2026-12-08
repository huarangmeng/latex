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

package com.hrm.latex.renderer.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.katexMathFontProvider
import kotlin.test.Test
import kotlin.test.assertEquals

class RenderStyleFontSizeTest {
    @Test
    fun fontSizeDeclarationUsesBaseFontSizeInsteadOfCurrentFontSize() {
        val context = RenderContext(
            fontSize = 20.sp,
            baseFontSize = 20.sp,
            color = Color.Black
        )

        val small = context.applyFontSize(LatexNode.FontSize.SizeType.SMALL)
        val hugeInsideSmall = small.applyFontSize(LatexNode.FontSize.SizeType.HUGE_2)

        assertEquals(18f, small.fontSize.value, 0.001f)
        assertEquals(49.76f, hugeInsideSmall.fontSize.value, 0.001f)
    }

    @Test
    fun providerScalesStayRelativeToTextAcrossEveryStyleEntry() {
        val context = RenderContext(fontSize = 20.sp, color = Color.Black, mathFontProvider = provider(0.8f, 0.6f))
        val script = context.toScriptStyle()
        val scriptScript = script.toScriptStyle()

        assertEquals(16f, script.fontSize.value, 0.001f)
        assertEquals(12f, scriptScript.fontSize.value, 0.001f)
        assertEquals(12f, scriptScript.toScriptStyle().fontSize.value, 0.001f)
        assertEquals(20f, context.toFractionChildStyle().fontSize.value, 0.001f)
        assertEquals(16f, context.toFractionChildStyle().toFractionChildStyle().fontSize.value, 0.001f)
        assertEquals(12f, script.toFractionChildStyle().fontSize.value, 0.001f)
        assertEquals(16f, context.toLimitStyle().fontSize.value, 0.001f)
        assertEquals(12f, script.toLimitStyle().fontSize.value, 0.001f)
        assertEquals(12f, context.applyMathStyle(LatexNode.MathStyle.MathStyleType.SCRIPT_SCRIPT).fontSize.value, 0.001f)
        assertEquals(20f, scriptScript.applyMathStyle(LatexNode.MathStyle.MathStyleType.TEXT).fontSize.value, 0.001f)
        assertEquals(14.4f, script.applyFontSize(LatexNode.FontSize.SizeType.SMALL).fontSize.value, 0.001f)
        assertEquals(10.8f, script.applyFontSize(LatexNode.FontSize.SizeType.SMALL).toScriptStyle().fontSize.value, 0.001f)
        assertEquals(12f, scriptScript.applyFontSize(LatexNode.FontSize.SizeType.NORMAL_SIZE).fontSize.value, 0.001f)
    }

    @Test
    fun absentOrInvalidProviderScalesKeepDefaultRatiosAndNeverDivideByZero() {
        val providers = listOf(null, katexMathFontProvider(systemLatexFontFamilies())) +
            listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).flatMap {
                listOf(provider(it, 0.5f), provider(0.7f, it))
            }
        for (provider in providers) {
            val context = RenderContext(fontSize = 20.sp, color = Color.Black, mathFontProvider = provider)
            val script = context.toScriptStyle()
            val scriptScript = script.toScriptStyle()
            assertEquals(14f, script.fontSize.value, 0.001f)
            assertEquals(10f, scriptScript.fontSize.value, 0.001f)
            assertEquals(10f, scriptScript.toScriptStyle().fontSize.value, 0.001f)
            assertEquals(20f, scriptScript.applyMathStyle(LatexNode.MathStyle.MathStyleType.TEXT).fontSize.value, 0.001f)
        }
    }

    private fun provider(script: Float, scriptScript: Float): MathFontProvider =
        object : MathFontProvider by katexMathFontProvider(systemLatexFontFamilies()) {
            override fun scriptScaleFactor(scriptLevel: Int): Float = when (scriptLevel) {
                0 -> 1f
                1 -> script
                else -> scriptScript
            }
        }
}
