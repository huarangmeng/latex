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

package com.hrm.latex.renderer.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.RadicalDegreeMetrics
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.layout.NodeLayout
import com.hrm.latex.renderer.layout.measurer.RootMeasurer
import com.hrm.latex.renderer.model.RenderContext
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VerticalDelimiterGeometryTest {

    @Test
    fun stretchingSingleBarDoesNotScaleStrokeWidth() {
        val regular = geometry(lineCount = 1, targetHeight = 20f)
        val stretched = geometry(lineCount = 1, targetHeight = 80f)

        assertEquals(0.8f, regular.strokeWidth)
        assertEquals(regular.strokeWidth, stretched.strokeWidth)
        assertEquals(80f, stretched.height)
        assertEquals(1, stretched.lineCenters.size)
        assertEquals(stretched.width / 2f, stretched.lineCenters.single())
    }

    @Test
    fun doubleBarUsesTwoThinSymmetricLines() {
        val geometry = geometry(lineCount = 2, targetHeight = 60f)

        assertEquals(0.8f, geometry.strokeWidth)
        assertEquals(2, geometry.lineCenters.size)
        assertTrue(geometry.lineCenters[0] < geometry.width / 2f)
        assertTrue(geometry.lineCenters[1] > geometry.width / 2f)
        assertEquals(
            geometry.width,
            geometry.lineCenters[0] + geometry.lineCenters[1],
            absoluteTolerance = 1e-5f
        )
    }

    @Test
    fun rootDegreeMetricsUseRaisedBottomAndIncludeSignedKernsInBounds() {
        val index = NodeLayout(60f, 30f, 24f) { _, _ -> }
        val provider = object : MathFontProvider by katexMathFontProvider(systemLatexFontFamilies()) {
            override fun radicalDegreeMetrics(fontSizePx: Float) = RadicalDegreeMetrics(0.6f, 3f, -8f)
        }
        val layout = rootLayout(index, provider)
        assertEquals(87.6f, layout.width, 0.0001f)
        assertEquals(54f, layout.height, 0.0001f)
        assertEquals(52f, layout.baseline, 0.0001f)
        val tallerBody = rootLayout(index, provider, targetHeight = 60f)
        assertEquals(60f, tallerBody.height, 0.0001f)
        assertEquals(58f, tallerBody.baseline, 0.0001f)

        val negativeKerns = object : MathFontProvider by provider {
            override fun radicalDegreeMetrics(fontSizePx: Float) = RadicalDegreeMetrics(0.6f, -4f, -70f)
        }
        val overhanging = rootLayout(index, negativeKerns)
        assertEquals(70f, overhanging.width, 0.0001f)
        assertEquals(layout.height, overhanging.height)
        assertEquals(layout.baseline, overhanging.baseline)
    }

    @Test
    fun rootWithoutDegreeNeverQueriesKernsAndLegacyPlacementKeepsItsBounds() {
        val provider = object : MathFontProvider by katexMathFontProvider(systemLatexFontFamilies()) {
            override fun radicalDegreeMetrics(fontSizePx: Float): RadicalDegreeMetrics = error("No degree")
        }
        val plain = rootLayout(null, provider)
        assertEquals(32.6f, plain.width, 0.0001f)
        assertEquals(40f, plain.height, 0.0001f)
        assertEquals(38f, plain.baseline, 0.0001f)

        val legacy = rootLayout(NodeLayout(4f, 8f, 6f) { _, _ -> })
        assertEquals(plain.width, legacy.width)
        assertEquals(plain.height, legacy.height)
        assertEquals(plain.baseline, legacy.baseline)
        val longIndex = rootLayout(NodeLayout(60f, 30f, 24f) { _, _ -> })
        assertEquals(60f, longIndex.width)
        assertEquals(58f, longIndex.height, 0.0001f)
        assertEquals(56f, longIndex.baseline, 0.0001f)
    }

    private fun rootLayout(
        index: NodeLayout?,
        provider: MathFontProvider? = null,
        targetHeight: Float = 40f,
    ): NodeLayout =
        RootMeasurer().layoutRoot(
            surd = NodeLayout(20f, 40f, 32f) { _, _ -> },
            content = NodeLayout(10f, 10f, 8f) { _, _ -> },
            index = index,
            ruleThickness = 0.8f,
            fontSizePx = 20f,
            context = RenderContext(fontSize = 20.sp, color = Color.Black, mathFontProvider = provider),
            targetHeight = targetHeight,
        )

    private fun geometry(lineCount: Int, targetHeight: Float): VerticalDelimiterGeometry =
        DelimiterRenderer.calculateVerticalDelimiterGeometry(
            lineCount = lineCount,
            advanceWidth = 5.56f,
            targetHeight = targetHeight,
            fontSizePx = 20f,
            strokeWidth = 0.8f
        )
}
