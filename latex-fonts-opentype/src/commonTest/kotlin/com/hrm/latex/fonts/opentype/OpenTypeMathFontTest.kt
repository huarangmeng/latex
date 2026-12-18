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

package com.hrm.latex.fonts.opentype

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.MathKernCorner
import com.hrm.latex.renderer.font.MathRunProvider
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenTypeMathFontTest {
    @Test
    fun providerMapsOnlyCoveredScalarsAndPreservesUnpairedSurrogates() {
        val font = OpenTypeMathFont(fixture())
        val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies())
        val mixed = "A" + unicode(0x210e, 0x1d465) + "α\ud800"
        assertEquals(mixed, provider.transformText("Ahxα\ud800", MathFontRole.MATH_ITALIC, null, null))
        assertEquals("x", provider.transformText("x", MathFontRole.MATH_ITALIC, FontWeight.Bold, FontStyle.Normal))
        val bmpOnly = OpenTypeMathFont(fixture(format4 = true)).provider(FontFamily.Serif, systemLatexFontFamilies())
        assertEquals("A", bmpOnly.transformText("A", MathFontRole.MATH_ITALIC, null, null))
    }

    @Test
    fun verticalVariantKeepsBaselineInsideShortInkBox() {
        val source = object : OpenTypeGlyphSource {
            override val font = OpenTypeMathFont(fixture())
            override fun glyph(glyphId: Int, fontSizePx: Float) =
                OpenTypeGlyph(20f, Rect(0f, -10f, 20f, 0f)) { _, _, _ -> }
            override fun close() = Unit
        }
        val layout = requireNotNull(source.font.stretchVerticalGlyph(source, 0x1d465, 100f, 60f))
        assertEquals(10f, layout.heightPx)
        assertEquals(layout.heightPx, layout.baselineFromTopPx)
    }

    @Test
    fun readsUnitsCoverageAndVariantMetadataFromAnOwnedResource() {
        val bytes = fixture()
        val font = OpenTypeMathFont(bytes)
        bytes.fill(0)
        assertEquals(1000, font.unitsPerEm)
        assertEquals(250, font.constants[OpenTypeMathConstant.AXIS_HEIGHT])
        assertEquals(80, font.constants.scriptPercentScaleDown)
        assertEquals(6, font.glyphId(0x1d465))
        assertEquals(0, font.glyphId('z'.code))
        assertEquals(40, font.italicCorrection(6))
        assertEquals(0, font.italicCorrection(3))
        assertEquals(280, font.topAccentAttachment(2))
        assertEquals(520, font.topAccentAttachment(6))
        assertNull(font.topAccentAttachment(3))
        assertEquals(20, font.minConnectorOverlap)
        val construction = requireNotNull(font.variants(6))
        assertEquals(listOf(OpenTypeMathVariant(6, 800), OpenTypeMathVariant(7, 1200)), construction.variants)
        val assembly = requireNotNull(construction.assembly)
        assertEquals(30, assembly.italicCorrection)
        assertTrue(assembly.parts.first().isExtender)
        assertEquals(9, assembly.parts.last().glyphId)
        assertNull(font.variants(6, vertical = false))
    }

    @Test
    fun mathKernUsesAllCornersAndUpperBoundIncludingConstantAndMissingCorners() {
        val bytes = fixture(kern = true)
        val font = OpenTypeMathFont(bytes)
        bytes.fill(0)
        val tr = MathKernCorner.TOP_RIGHT
        for ((height, expected) in listOf(-101f to -80, -100f to -20, -99f to -20,
            199.99f to -20, 200f to 50, 200.01f to 50, 10000f to 50)) {
            assertEquals(expected, font.mathKern(6, tr, height), "height=$height")
        }
        assertEquals(-100, font.mathKern(6, MathKernCorner.BOTTOM_RIGHT, -10000f))
        assertEquals(-100, font.mathKern(6, MathKernCorner.BOTTOM_RIGHT, 10000f))
        assertEquals(15, font.mathKern(6, MathKernCorner.TOP_LEFT, 0f))
        assertEquals(86, font.mathKern(6, MathKernCorner.BOTTOM_LEFT, 0f))
        assertEquals(0, font.mathKern(2, tr, 0f))
        assertEquals(0, OpenTypeMathFont(fixture()).mathKern(6, tr, 0f))
        val absent = fixture(kern = true).also { it.put16(tableOffset(it, 3) + 338, 0) }
        assertEquals(0, OpenTypeMathFont(absent).mathKern(6, MathKernCorner.TOP_LEFT, 0f))
        assertFailsWith<IllegalArgumentException> { font.mathKern(16, tr, 0f) }
        assertFailsWith<IllegalArgumentException> { font.mathKern(6, tr, Float.NaN) }
    }

    @Test
    fun rejectsMalformedMathKernOffsetsCountsOrderingAndDeviceReferences() {
        val mutations: List<(ByteArray, Int) -> Unit> = listOf(
            { b, m -> b.put16(m + 230, 0xffff) }, // MathKernInfo outside MATH
            { b, m -> b.put16(m + 332, 2) }, // Coverage points into header
            { b, m -> b.put16(m + 334, 2) }, // Coverage/count mismatch
            { b, m -> b.put16(m + 336, 4) }, // corner points into records
            { b, m -> b.put16(m + 336, 0xffff) },
            { b, m -> b.put16(m + 350, 0xffff) }, // n heights needs n+1 values
            { b, m -> b.put16(m + 356, -100) }, // duplicate, not increasing
            { b, m -> b.put16(m + 356, -101) }, // descending
            { b, m -> b.put16(m + 354, 2) }, // device points into height array
            { b, m -> b.put16(m + 354, 0xffff) },
        )
        for (mutate in mutations) {
            val bytes = fixture(kern = true)
            mutate(bytes, tableOffset(bytes, 3))
            assertFailsWith<IllegalArgumentException> { OpenTypeMathFont(bytes) }
        }
    }

    @Test
    fun cmap4AppliesRangeOffsetAndDeltaWithoutExpandingUnicode() {
        val font = OpenTypeMathFont(fixture(format4 = true))
        assertEquals(2, font.glyphId('A'.code))
        assertEquals(0, font.glyphId('B'.code))
        assertEquals(0, font.glyphId(0xffff))
        assertEquals(0, font.glyphId(0x1d465))
        assertFailsWith<IllegalArgumentException> { font.glyphId(0xd800) }
    }

    @Test
    fun providerUsesMathMetricsButPreservesOtherFontRolesAndSizeFamilies() {
        val fallback = systemLatexFontFamilies().copy(
            ams = FontFamily.Monospace, amsBytes = byteArrayOf(1),
            size1 = FontFamily.SansSerif, size1Bytes = byteArrayOf(2),
        )
        val font = OpenTypeMathFont(fixture())
        val provider = font.provider(FontFamily.Serif, fallback)
        assertFalse(provider.usesKaTeXSizeFonts)
        assertEquals(25f, provider.axisHeight(100f), 0.0001f)
        assertEquals(4f, provider.fractionRuleThickness(100f), 0.0001f)
        assertEquals(43f, provider.xHeight(100f), 0.0001f)
        val x = unicode(0x1d465)
        assertEquals(4f, provider.italicCorrection(x, 100f), 0.0001f)
        assertEquals(52f, provider.topAccentAttachment(x, 100f, 60f), 0.0001f)
        assertEquals(30f, provider.topAccentAttachment("z", 100f, 60f), 0.0001f)
        assertSame(provider.fontBytes(MathFontRole.ROMAN), provider.fontBytes(MathFontRole.MATH_ITALIC))
        assertSame(fallback.amsBytes, provider.fontBytes(MathFontRole.BLACKBOARD_BOLD))
        assertEquals(fallback.ams, provider.fontFamilyFor(MathFontRole.BLACKBOARD_BOLD))
        assertEquals(FontFamily.Serif, provider.fontFamilyFor(MathFontRole.DELIMITER))
        assertEquals(x, provider.transformText("x", MathFontRole.MATH_ITALIC, null, null))
        assertEquals("x", provider.transformText("x", MathFontRole.ROMAN, FontWeight.Bold, FontStyle.Italic))
        assertEquals(0, font.glyphId(0x1d431))
        val families = font.fontFamilies(FontFamily.Serif, fallback)
        assertEquals(FontFamily.Serif, families.main)
        assertSame(families.mainBytes, families.mathBytes)
        assertSame(families.mainBytes, provider.fontBytes(MathFontRole.MATH_ITALIC))
        assertSame(families.mainBytes, font.fontFamilies(FontFamily.Serif, fallback).mainBytes)
        requireNotNull(families.mainBytes).fill(0)
        assertEquals(6, font.glyphId(0x1d465))
        assertEquals(40, font.italicCorrection(6))
        assertSame(fallback.size1Bytes, families.size1Bytes)
        assertEquals(fallback.size1, families.size1)
    }

    @Test
    fun providerUsesScriptRootDegreeAndStackConstantsWithoutKaTeXDelegation() {
        val bytes = fixture()
        val mathOffset = tableOffset(bytes, 3)
        fun constant(constant: OpenTypeMathConstant, value: Int) {
            bytes.put16(mathOffset + 18 + constant.ordinal * 4, value)
        }
        constant(OpenTypeMathConstant.SUPERSCRIPT_BASELINE_DROP_MAX, 150)
        constant(OpenTypeMathConstant.SUBSCRIPT_BASELINE_DROP_MIN, 80)
        constant(OpenTypeMathConstant.RADICAL_KERN_BEFORE_DEGREE, 100)
        constant(OpenTypeMathConstant.RADICAL_KERN_AFTER_DEGREE, -200)
        constant(OpenTypeMathConstant.STACK_BOTTOM_SHIFT_DOWN, 300)
        constant(OpenTypeMathConstant.STACK_BOTTOM_DISPLAY_STYLE_SHIFT_DOWN, 400)
        constant(OpenTypeMathConstant.STACK_GAP_MIN, 80)
        constant(OpenTypeMathConstant.STACK_DISPLAY_STYLE_GAP_MIN, 160)
        constant(OpenTypeMathConstant.FRACTION_DENOMINATOR_SHIFT_DOWN, 500)
        val provider = OpenTypeMathFont(bytes).provider(FontFamily.Serif, systemLatexFontFamilies())
        assertEquals(1f, provider.scriptScaleFactor(0))
        assertEquals(0.8f, provider.scriptScaleFactor(1))
        assertEquals(0.6f, provider.scriptScaleFactor(2))
        assertEquals(15f, provider.superscriptDrop(100f, 70f), 0.0001f)
        assertEquals(8f, provider.subscriptDrop(100f, 70f), 0.0001f)
        assertEquals(30f, provider.fractionDenominatorShiftDown(100f, false, false), 0.0001f)
        assertEquals(40f, provider.fractionDenominatorShiftDown(100f, true, false), 0.0001f)
        assertEquals(50f, provider.fractionDenominatorShiftDown(100f, false, true), 0.0001f)
        assertEquals(8f, provider.stackGapMin(100f, false), 0.0001f)
        assertEquals(16f, provider.stackGapMin(100f, true), 0.0001f)
        val degree = requireNotNull(provider.radicalDegreeMetrics(100f))
        assertEquals(0.6f, degree.bottomRaiseRatio, 0.0001f)
        assertEquals(10f, degree.kernBeforePx, 0.0001f)
        assertEquals(-20f, degree.kernAfterPx, 0.0001f)
    }

    @Test
    fun mathAlphabetHandlesGreekPlanckHAndUtf16WithoutChangingOtherText() {
        assertEquals(unicode(0x1d434, 0x210e, 0x1d465), mathAlphabet("Ahx"))
        assertEquals(unicode(0x1d400, 0x1d421, 0x1d431), mathAlphabet("Ahx", bold = true, italic = false))
        assertEquals(unicode(0x1d468, 0x1d489, 0x1d499), mathAlphabet("Ahx", bold = true))
        assertEquals(unicode(0x1d6e2, 0x1d70d, 0x1d6fa, 0x1d717, 0x1d715), mathAlphabet("ΑςΩϑ∂"))
        assertEquals("xα", mathAlphabet("xα", italic = false))
        val unchanged = "123 + 中文 " + unicode(0x1f642, 0x1d465) + "\ud800"
        assertEquals(unchanged, mathAlphabet(unchanged))
    }

    @Test
    fun verticalAssemblyUsesBottomToTopOriginsAndBoundedExtenders() {
        val bottom = OpenTypeMathGlyphPart(1, 50, 50, 200, false)
        val extender = OpenTypeMathGlyphPart(2, 50, 50, 400, true)
        val top = OpenTypeMathGlyphPart(3, 50, 50, 200, false)
        val assembly = OpenTypeMathGlyphAssembly(0, listOf(bottom, extender, top))
        val plan = requireNotNull(planGlyphAssembly(assembly, 20, 1100.0))
        assertEquals(listOf(bottom, extender, extender, top), plan.parts)
        assertEquals(0.0, plan.origins.first())
        assertTrue((1 until plan.origins.size).all { plan.origins[it] > plan.origins[it - 1] })
        assertTrue(plan.origins.last() + top.fullAdvance >= 1100.0 - 1e-8)
        for (index in 0 until plan.parts.lastIndex) {
            val overlap = plan.parts[index].fullAdvance - (plan.origins[index + 1] - plan.origins[index])
            assertTrue(overlap in 20.0..50.0)
        }
        assertNull(planGlyphAssembly(assembly, 51, 1100.0))
        assertNull(planGlyphAssembly(assembly, 20, Double.POSITIVE_INFINITY))
        assertNull(planGlyphAssembly(assembly, 20, 1e20))
    }

    @Test
    fun verticalAssemblyLimitsActualOverlapInsteadOfRejectingLongConnectors() {
        val bottom = OpenTypeMathGlyphPart(1, 0, 250, 200, false)
        val top = OpenTypeMathGlyphPart(2, 50, 0, 200, false)
        val assembly = OpenTypeMathGlyphAssembly(0, listOf(bottom, top))
        val plan = requireNotNull(planGlyphAssembly(assembly, 20, 360.0))
        assertEquals(160.0, plan.origins[1], 0.00001)
        assertEquals(360.0, plan.origins[1] + top.fullAdvance, 0.00001)
        assertNull(planGlyphAssembly(assembly, 51, 360.0))

        val longBoth = assembly.copy(parts = listOf(bottom, top.copy(startConnectorLength = 250)))
        val bounded = requireNotNull(planGlyphAssembly(longBoth, 20, 200.0))
        assertTrue(bounded.origins[1] >= bounded.origins[0])
        assertNull(planGlyphAssembly(longBoth, 201, 360.0))
    }

    @Test
    fun sharedAssemblyKeepsSymmetricExtendersAndRejectsInvalidOrExcessiveWork() {
        val left = OpenTypeMathGlyphPart(1, 0, 60, 200, false)
        val extender = OpenTypeMathGlyphPart(2, 80, 80, 100, true)
        val middle = OpenTypeMathGlyphPart(3, 60, 60, 200, false)
        val right = OpenTypeMathGlyphPart(4, 60, 0, 200, false)
        val assembly = OpenTypeMathGlyphAssembly(0, listOf(left, extender, middle, extender, right))
        val plan = requireNotNull(planGlyphAssembly(assembly, 20, 950.0))
        assertEquals(listOf(1, 2, 2, 2, 3, 2, 2, 2, 4), plan.parts.map { it.glyphId })
        assertTrue(plan.origins.last() + right.fullAdvance >= 950.0)
        for (i in 0 until plan.parts.lastIndex) {
            val overlap = plan.parts[i].fullAdvance - (plan.origins[i + 1] - plan.origins[i])
            assertTrue(overlap >= 20.0 && overlap <= minOf(plan.parts[i].endConnectorLength, plan.parts[i + 1].startConnectorLength))
        }
        assertNull(planGlyphAssembly(assembly.copy(parts = listOf(left, extender, right.copy(startConnectorLength = 0))), 20, 950.0))
        assertNull(planGlyphAssembly(assembly.copy(parts = emptyList()), 20, 1.0))
        assertNull(planGlyphAssembly(assembly.copy(parts = List(4097) { left }), 20, 1.0))
        assertNull(planGlyphAssembly(assembly, 20, -1.0))
        assertNull(planGlyphAssembly(assembly, 20, 1e12))
        assertNull(planGlyphAssembly(assembly.copy(parts = listOf(extender.copy(fullAdvance = 20))), 20, 1000.0))
        assertNull(planGlyphAssembly(assembly.copy(parts = listOf(left.copy(fullAdvance = -1))), 20, 1.0))
    }

    @Test
    fun horizontalVariantsUseChosenGlyphAdvanceInkAndAttachmentWithoutScaling() {
        val font = OpenTypeMathFont(horizontalFixture(kern = true))
        assertEquals(-20, font.mathKern(6, MathKernCorner.TOP_RIGHT, 0f))
        val requested = mutableListOf<Pair<Int, Float>>()
        val source = object : OpenTypeGlyphSource {
            override val font = font
            override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph {
                requested += glyphId to fontSizePx
                return OpenTypeGlyph(if (glyphId == 6) 90f else 130f, Rect(-5f, -20f, 95f, -10f)) { _, _, _ -> }
            }
            override fun close() = Unit
        }
        val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), source)
        val small = requireNotNull(provider.stretchHorizontal(0x1d465, 100f, 80f))
        assertEquals(90f, small.advancePx)
        assertEquals(Rect(-5f, -20f, 95f, -10f), small.inkBounds)
        assertEquals(5f, small.origin.x)
        assertEquals(20f, small.origin.y)
        assertEquals(100f, small.widthPx)
        assertEquals(10f, small.heightPx)
        assertEquals(52f, small.topAccentAttachmentPx)
        val larger = requireNotNull(provider.stretchHorizontal(0x1d465, 100f, 81f))
        assertEquals(130f, larger.advancePx)
        assertEquals(65f, larger.topAccentAttachmentPx)
        assertEquals(listOf(6 to 100f, 7 to 100f), requested)
        assertNull(provider.stretchHorizontal('z'.code, 100f, 80f))
        assertNull(provider.stretchHorizontal('A'.code, 100f, 80f))
        assertNull(provider.stretchHorizontal(0xd800, 100f, 80f))
        assertNull(provider.stretchHorizontal(0x1d465, Float.NaN, 80f))
        assertNull(provider.stretchHorizontal(0x1d465, 100f, Float.POSITIVE_INFINITY))
        assertEquals(2, requested.size)
    }

    @Test
    fun horizontalAssemblyResolvesEachPartOnceAndRejectsUnavailableOrInvalidGlyphs() {
        val font = OpenTypeMathFont(horizontalFixture())
        val requested = mutableListOf<Int>()
        var missing: Int? = null
        var badBounds = false
        val source = object : OpenTypeGlyphSource {
            override val font = font
            override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? {
                requested += glyphId
                if (glyphId == missing) return null
                return OpenTypeGlyph(70f, if (badBounds) Rect.Zero else Rect(0f, 5f, 70f, 15f)) { _, _, _ -> }
            }
            override fun close() = Unit
        }
        val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), source)
        val assembly = requireNotNull(provider.stretchHorizontal(0x1d465, 100f, 200f))
        assertEquals(listOf(8, 9), requested)
        assertEquals(200f, assembly.advancePx, 0.001f)
        assertEquals(assembly.advancePx / 2f, assembly.topAccentAttachmentPx)
        assertEquals(-5f, assembly.origin.y)
        assertEquals(10f, assembly.heightPx)
        assertEquals(assembly.advancePx, assembly.inkBounds.right, 0.001f)
        missing = 9
        assertNull(provider.stretchHorizontal(0x1d465, 100f, 200f))
        missing = null
        badBounds = true
        assertNull(provider.stretchHorizontal(0x1d465, 100f, 200f))
        assertNull(provider.stretchHorizontal(0x1d465, 100f, Float.MAX_VALUE))
    }

    @Test
    fun metricsOnlyProviderDoesNotPretendToProvideGlyphPaths() {
        val font = OpenTypeMathFont(fixture())
        val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies())
        assertNull(provider.stretchVertical(0x1d465, 20f, 100f))
        assertNull(provider.prepareSingleGlyph(unicode(0x1d465), MathFontRole.MATH_ITALIC, 20f, null, null))
        val horizontal = OpenTypeMathFont(horizontalFixture()).provider(FontFamily.Serif, systemLatexFontFamilies())
        assertNull(horizontal.stretchHorizontal(0x1d465, 20f, 10f))
        assertNull(horizontal.stretchHorizontal(0x1d465, 20f, 100f))
    }

    @Test
    fun runCapabilityKeepsOwnedNormalStylesAndReusesSingleGlyphWithoutGuessingMissingSources() {
        val font = OpenTypeMathFont(fixture())
        val glyph = MathSingleGlyph(12f, Rect(-1f, -10f, 13f, 2f), 1f, 6f,
            kern = { _, _ -> 0f }) { _, _, _ -> }
        val single = PreparedMathRun(12f, glyph.inkBoundsPx, 1f, glyph) { _, _, _ -> }
        val multi = PreparedMathRun(24f, Rect(-1f, -10f, 25f, 2f)) { _, _, _ -> }
        val requests = mutableListOf<String>()
        val source = object : OpenTypeGlyphSource, OpenTypeMathRunSource {
            override val font = font
            override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? = null
            override fun prepareMathRun(text: String, fontSizePx: Float): PreparedMathRun {
                requests += text
                return if (text == "A") single else multi
            }
            override fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph? =
                error("Run capability must be reused")
            override fun close() = Unit
        }
        val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), source)
        val runs = provider as MathRunProvider
        assertSame(multi, runs.prepareMathRun("ABC", MathFontRole.MATH_ITALIC, 20f, FontWeight.Normal, FontStyle.Normal))
        assertSame(single, runs.prepareMathRun("A", MathFontRole.ROMAN, 20f, null, null))
        assertSame(glyph, provider.prepareSingleGlyph("A", MathFontRole.ROMAN, 20f, null, null))
        assertEquals(listOf("ABC", "A", "A"), requests)
        assertNull(provider.prepareSingleGlyph("ABC", MathFontRole.ROMAN, 20f, null, null))
        for (role in MathFontRole.entries.filter { it != MathFontRole.ROMAN && it != MathFontRole.MATH_ITALIC }) {
            assertNull(runs.prepareMathRun("ABC", role, 20f, null, null))
        }
        assertNull(runs.prepareMathRun("ABC", MathFontRole.ROMAN, 20f, FontWeight.Bold, null))
        assertNull(runs.prepareMathRun("ABC", MathFontRole.MATH_ITALIC, 20f, null, FontStyle.Italic))
        assertNull(runs.prepareMathRun("ABC", MathFontRole.ROMAN, Float.NaN, null, null))
        assertNull(runs.prepareMathRun("A\u0301B", MathFontRole.ROMAN, 20f, null, null))
        assertEquals(3, requests.size)
        val metricsOnly = font.provider(FontFamily.Serif, systemLatexFontFamilies()) as MathRunProvider
        assertNull(metricsOnly.prepareMathRun("ABC", MathFontRole.ROMAN, 20f, null, null))
        val oldSource = object : OpenTypeGlyphSource {
            override val font = font
            override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? = null
            override fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph = glyph
            override fun close() = Unit
        }
        val oldProvider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), oldSource)
        assertNull((oldProvider as MathRunProvider).prepareMathRun("ABC", MathFontRole.ROMAN, 20f, null, null))
        assertSame(glyph, oldProvider.prepareSingleGlyph("A", MathFontRole.ROMAN, 20f, null, null))
        assertSame(glyph, oldProvider.prepareMathRun("A", MathFontRole.ROMAN, 20f, null, null)?.singleGlyph)
    }

    @Test
    fun supportedRunsBoundUtf16AndGlyphWorkAndRejectUncertainScriptsAsAWhole() {
        for (text in listOf("ABC123", "αΓ∂→", "±×÷¬", unicode(0x1d434, 0x1d435, 0x1d436), "A".repeat(128))) {
            assertTrue(isSupportedMathRun(text), text)
        }
        // 用 CharArray 在运行时构造非法 UTF-16，避免 JS 字符串常量编码将代理项替换为问号。
        val loneHigh = charArrayOf(0xd800.toChar(), 'A').concatToString()
        val loneLow = charArrayOf('A', 0xdc00.toChar()).concatToString()
        assertEquals(0xd800, loneHigh.first().code)
        assertEquals(0xdc00, loneLow.last().code)
        for (text in listOf("", "A".repeat(129), unicode(0x1d434).repeat(129), "A\u0301B", "A\u200dB",
            "A\ufe0f", "A\nB", "A B", "中文", "مرحبا", "אב", unicode(0x1f642), loneHigh, loneLow)) {
            assertFalse(isSupportedMathRun(text), text)
        }
    }

    @Test
    fun rejectsMissingMathAndMalformedOffsetsFormatsAndCounts() {
        val missingMath = fixture().also { it.put32(12 + 3 * 16, tag("NONE")) }
        assertFailsWith<IllegalArgumentException> { OpenTypeMathFont(missingMath) }
        val mutations: List<(ByteArray) -> Unit> = listOf(
            { it.put32(12 + 3 * 16 + 8, 0x80000000L) },
            { it.put32(12 + 3 * 16 + 12, 0xffffffffL) },
            { it.put16(tableOffset(it, 3) + 4, 0) },
            { it.put16(tableOffset(it, 3) + 240, 99) },
            { it.put16(tableOffset(it, 3) + 268, 1) },
            { it.put16(tableOffset(it, 3) + 238, 0xffff) },
            { it.put16(tableOffset(it, 3) + 282, 0xffff) },
            { it.put32(tableOffset(it, 2) + 24, 0xffffffffL) },
        )
        for (mutate in mutations) {
            val bytes = fixture().also(mutate)
            assertFailsWith<IllegalArgumentException> { OpenTypeMathFont(bytes) }
        }
        assertFailsWith<IllegalArgumentException> { OpenTypeMathFont(fixture().dropLast(1).toByteArray()) }
        val badRange = fixture(format4 = true).also { it.put16(tableOffset(it, 2) + 12 + 28, 0xfffe) }
        assertFailsWith<IllegalArgumentException> { OpenTypeMathFont(badRange) }
    }
}

/** 手工构造只含表元数据的小 SFNT，不含下载字体、轮廓或第三方字体资源。 */
private fun fixture(format4: Boolean = false, kern: Boolean = false): ByteArray {
    val head = ByteArray(54).also {
        it.put32(0, 0x10000)
        it.put32(12, 0x5f0f3cf5)
        it.put16(18, 1000)
    }
    val maxp = ByteArray(6).also { it.put32(0, 0x5000); it.put16(4, 16) }
    val math = ByteArray(if (kern) 390 else 332).also {
        it.put16(0, 1)
        it.put16(4, 10)
        it.put16(6, 224)
        it.put16(8, 276)
        it.put16(10, 80)
        it.put16(12, 60)
        it.put16(16, 1500)
        it.put16(18 + OpenTypeMathConstant.AXIS_HEIGHT.ordinal * 4, 250)
        it.put16(18 + OpenTypeMathConstant.FRACTION_RULE_THICKNESS.ordinal * 4, 40)
        it.put16(222, 60)
        it.put16(224, 8)
        it.put16(226, 24)
        if (kern) {
            it.put16(230, 332 - 224)
            it.put16(332, 12) // MathKern coverage
            it.put16(334, 1)
            listOf(18, 40, 46, 52).forEachIndexed { corner, offset -> it.put16(336 + corner * 2, offset) }
            it.put16(344, 1)
            it.put16(346, 1)
            it.put16(348, 6)
            it.put16(350, 2) // two heights, three values
            listOf(-100, 200, -80, -20, 50).forEachIndexed { index, value -> it.put16(352 + index * 4, value) }
            it.put16(374, 15) // TL constant
            it.put16(380, -100) // BR constant
            it.put16(386, 86) // BL constant
        }
        // Italic correction: format 1 Coverage, glyph 6 -> 40.
        it.put16(232, 8)
        it.put16(234, 1)
        it.put16(236, 40)
        it.put16(240, 1)
        it.put16(242, 1)
        it.put16(244, 6)
        // Top accent: format 2 Coverage, two nonadjacent single-glyph ranges.
        it.put16(248, 12)
        it.put16(250, 2)
        it.put16(252, 280)
        it.put16(256, 520)
        it.put16(260, 2)
        it.put16(262, 2)
        it.put16(264, 2)
        it.put16(266, 2)
        it.put16(270, 6)
        it.put16(272, 6)
        it.put16(274, 1)
        // One vertical construction, two ready-made variants and two assembly parts.
        it.put16(276, 20)
        it.put16(278, 12)
        it.put16(282, 1)
        it.put16(286, 18)
        it.put16(288, 1)
        it.put16(290, 1)
        it.put16(292, 6)
        it.put16(294, 12)
        it.put16(296, 2)
        it.put16(298, 6)
        it.put16(300, 800)
        it.put16(302, 7)
        it.put16(304, 1200)
        it.put16(306, 30)
        it.put16(310, 2)
        repeat(2) { index ->
            val record = 312 + index * 10
            it.put16(record, 8 + index)
            it.put16(record + 2, 100)
            it.put16(record + 4, 100)
            it.put16(record + 6, 700)
            it.put16(record + 8, if (index == 0) 1 else 0)
        }
    }
    val os2 = ByteArray(88).also { it.put16(0, 2); it.put16(86, 430) }
    val tables = listOf("head" to head, "maxp" to maxp, "cmap" to cmapFixture(format4), "MATH" to math, "OS/2" to os2)
    val size = 12 + tables.size * 16 + tables.sumOf { (_, data) -> (data.size + 3) / 4 * 4 }
    return ByteArray(size).also { file ->
        file.put32(0, 0x4f54544f)
        file.put16(4, tables.size)
        var offset = 12 + tables.size * 16
        tables.forEachIndexed { index, (name, data) ->
            val record = 12 + index * 16
            file.put32(record, tag(name))
            file.put32(record + 8, offset.toLong())
            file.put32(record + 12, data.size.toLong())
            data.copyInto(file, offset)
            offset += (data.size + 3) / 4 * 4
        }
    }
}

/** 复用同一纯元数据 construction，改为水平 Coverage，不引入字体文件。 */
private fun horizontalFixture(kern: Boolean = false): ByteArray = fixture(kern = kern).also {
    val math = tableOffset(it, 3)
    it.put16(math + 278, 0)
    it.put16(math + 280, 12)
    it.put16(math + 282, 0)
    it.put16(math + 284, 1)
}

private fun cmapFixture(format4: Boolean): ByteArray {
    val subtable = if (format4) ByteArray(34).also {
        it.put16(0, 4)
        it.put16(2, it.size)
        it.put16(6, 4)
        it.put16(8, 4)
        it.put16(10, 1)
        it.put16(14, 65)
        it.put16(16, 0xffff)
        it.put16(20, 65)
        it.put16(22, 0xffff)
        it.put16(24, 1)
        it.put16(26, 1)
        it.put16(28, 4)
        it.put16(32, 1)
    } else ByteArray(76).also {
        it.put16(0, 12)
        it.put32(4, it.size.toLong())
        it.put32(12, 5)
        listOf(65 to 2, 104 to 3, 120 to 4, 0x210e to 5, 0x1d465 to 6).forEachIndexed { index, (cp, glyph) ->
            val record = 16 + index * 12
            it.put32(record, cp.toLong())
            it.put32(record + 4, cp.toLong())
            it.put32(record + 8, glyph.toLong())
        }
    }
    return ByteArray(12 + subtable.size).also {
        it.put16(2, 1)
        it.put16(4, 3)
        it.put16(6, if (format4) 1 else 10)
        it.put32(8, 12)
        subtable.copyInto(it, 12)
    }
}

private fun ByteArray.put16(offset: Int, value: Int) {
    this[offset] = (value ushr 8).toByte()
    this[offset + 1] = value.toByte()
}

private fun ByteArray.put32(offset: Int, value: Long) {
    put16(offset, (value ushr 16).toInt())
    put16(offset + 2, value.toInt())
}

private fun tableOffset(bytes: ByteArray, index: Int): Int {
    val offset = 12 + index * 16 + 8
    var result = 0
    repeat(4) { result = (result shl 8) or (bytes[offset + it].toInt() and 0xff) }
    return result
}

private fun tag(name: String): Long = name.fold(0L) { value, char -> (value shl 8) or char.code.toLong() }

private fun unicode(vararg codePoints: Int): String = buildString {
    for (cp in codePoints) {
        if (cp <= 0xffff) append(cp.toChar()) else {
            append((0xd800 + ((cp - 0x10000) ushr 10)).toChar())
            append((0xdc00 + ((cp - 0x10000) and 0x3ff)).toChar())
        }
    }
}
