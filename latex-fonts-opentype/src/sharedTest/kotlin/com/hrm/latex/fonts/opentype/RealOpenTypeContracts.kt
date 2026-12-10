// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.fonts.opentype

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.hrm.latex.renderer.font.MathDisplayOperatorProvider
import com.hrm.latex.renderer.font.MathKernCorner
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlin.math.ceil
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal const val stixFontFile = "STIXTwoMath-Regular.otf"
internal const val stixDisplaySumGlyph = 1647
internal const val displaySumSample = "{\\textstyle\\sum}+{\\displaystyle\\sum}"
internal const val diagramSample = "\\begin{CD} A @>f>g> B \\\\ @VaVbV @AcAdA \\\\ C @= D \\end{CD}"
internal val diagramArrowSamples = listOf("""\begin{CD}\\@VVV\end{CD}""", """\begin{CD}\\@AAA\end{CD}""")
internal val realFontFiles = listOf("NewCMMath-Regular.otf", stixFontFile)

/** A real source spy must retain the optional run capability rather than force the fallback. */
internal class RecordingGlyphSource(private val delegate: OpenTypeGlyphSource) :
    OpenTypeGlyphSource by delegate, OpenTypeMathRunSource {
    val glyphIds = mutableListOf<Int>()
    val runs = mutableListOf<String>()
    override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? {
        glyphIds += glyphId
        return delegate.glyph(glyphId, fontSizePx)
    }
    override fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph? =
        delegate.prepareSingleGlyph(text, fontSizePx)

    override fun prepareMathRun(text: String, fontSizePx: Float): PreparedMathRun? {
        runs += text
        return (delegate as OpenTypeMathRunSource).prepareMathRun(text, fontSizePx)
    }
}

internal fun assertRealGlyphsAndMathKern(source: OpenTypeGlyphSource, filename: String) {
    val font = source.font
    val size = 48f
    assertTrue(font.unitsPerEm > 0 && font.glyphCount > 1000)
    val id = font.glyphId('A'.code)
    assertTrue(id > 0)
    val glyph = assertNotNull(source.glyph(id, size))
    assertTrue(glyph.advancePx > 0f)
    assertInkContained(glyph.inkBounds) { color, x, y -> glyph.draw(this, color, x, y) }
    val scale = size / font.unitsPerEm
    // Design-unit oracles from the two pinned fonts, independent of provider delegation.
    val italicV = font.glyphId(0x1d449)
    val kerns = if (filename.startsWith("NewCM")) listOf(0f to -100, 500f to -100)
        else listOf(155f to -222, 156f to -118, 279f to -118, 280f to 202)
    val preparedV = assertNotNull(source.prepareSingleGlyph(scalar(0x1d449), size))
    for ((height, expected) in kerns) {
        assertEquals(expected, font.mathKern(italicV, MathKernCorner.BOTTOM_RIGHT, height))
        assertEquals(expected * scale, preparedV.mathKern(MathKernCorner.BOTTOM_RIGHT, height * scale), 0.001f)
    }
    // Other corners/glyphs also exercise the real single-glyph/run bridge.
    val candidates = (0x1d434..0x1d44d).toList() + (0x1d49c..0x1d4b5).toList()
    var found = false
    outer@ for (codePoint in candidates) {
        val gid = font.glyphId(codePoint)
        if (gid == 0) continue
        for (corner in MathKernCorner.entries) for (height in listOf(-1f, 0f, 0.25f, 0.5f, 1f)) {
            val units = height * font.unitsPerEm
            val expected = font.mathKern(gid, corner, units)
            if (expected == 0) continue
            val text = scalar(codePoint)
            val single = assertNotNull(source.prepareSingleGlyph(text, size), "Real kern glyph U+${codePoint.toString(16)}")
            assertEquals(expected * scale, single.mathKern(corner, units * scale), 0.001f)
            assertInkContained(single.inkBoundsPx) { color, x, y -> single.draw(this, color, x, y) }
            val run = assertNotNull((source as OpenTypeMathRunSource).prepareMathRun(text, size))
            val runSingle = assertNotNull(run.singleGlyph)
            assertEquals(single.mathKern(corner, units * scale), runSingle.mathKern(corner, units * scale), 0.001f)
            found = true
            break@outer
        }
    }
    assertTrue(found, "The pinned real font must exercise a nonzero MathKern")
}

internal fun assertRealVariantsAndAssembly(source: OpenTypeGlyphSource) {
    val spy = RecordingGlyphSource(source)
    val font = source.font
    val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), spy)
    val size = 36f
    val scale = size / font.unitsPerEm
    for ((codePoint, vertical) in listOf('('.code to true, 0x23de to false)) {
        val construction = assertNotNull(font.variants(font.glyphId(codePoint), vertical))
        assertTrue(construction.variants.size > 1)
        val variant = construction.variants.maxBy { it.advance }
        val minimum = variant.advance * scale - 0.01f
        spy.glyphIds.clear()
        if (vertical) {
            val layout = assertNotNull(provider.stretchVertical(codePoint, size, minimum))
            assertInkContained(Rect(0f, 0f, layout.widthPx, layout.heightPx)) { color, x, y ->
                layout.draw(this, color, x, y)
            }
        } else {
            val layout = assertNotNull(provider.stretchHorizontal(codePoint, size, minimum))
            assertInkContained(Rect(0f, 0f, layout.widthPx, layout.heightPx)) { color, x, y ->
                layout.draw(this, color, x, y)
            }
        }
        assertEquals(listOf(variant.glyphId), spy.glyphIds, "Must use the actual variant, not synthetic stretching")
        val assembly = assertNotNull(construction.assembly)
        assertTrue(assembly.parts.any { it.isExtender })
        spy.glyphIds.clear()
        val large = variant.advance * scale + size * 5f
        if (vertical) {
            val layout = assertNotNull(provider.stretchVertical(codePoint, size, large))
            assertTrue(layout.heightPx > minimum)
            assertInkContained(Rect(0f, 0f, layout.widthPx, layout.heightPx)) { color, x, y ->
                layout.draw(this, color, x, y)
            }
        } else {
            val layout = assertNotNull(provider.stretchHorizontal(codePoint, size, large))
            assertTrue(layout.advancePx >= large - 0.01f)
            assertInkContained(Rect(0f, 0f, layout.widthPx, layout.heightPx)) { color, x, y ->
                layout.draw(this, color, x, y)
            }
        }
        assertEquals(assembly.parts.map { it.glyphId }.toSet(), spy.glyphIds.toSet(),
            "Every real assembly part must reach the platform source")
    }
}

internal fun assertRealDisplaySum(source: OpenTypeGlyphSource) {
    val spy = RecordingGlyphSource(source)
    val font = source.font
    val provider = font.provider(FontFamily.Serif, systemLatexFontFamilies(), spy)
    val size = 48f
    val codePoint = '∑'.code
    val base = assertNotNull(source.glyph(font.glyphId(codePoint), size))
    val minimum = provider.displayOperatorMinHeight(size)
    assertEquals(1800, font.constants.displayOperatorMinHeight)
    assertNull(provider.stretchVertical(codePoint, size, minimum), "The strict stretch contract is unchanged")
    val display = assertNotNull((provider as MathDisplayOperatorProvider).prepareDisplayOperator(codePoint, size, minimum))
    assertEquals(listOf(stixDisplaySumGlyph), spy.glyphIds)
    assertTrue(display.heightPx > base.inkBounds.height)
    assertInkContained(Rect(0f, 0f, display.widthPx, display.heightPx)) { color, x, y ->
        display.draw(this, color, x, y)
    }
}

internal fun assertRealMathRuns(source: OpenTypeGlyphSource) {
    val runs = source as OpenTypeMathRunSource
    for (size in listOf(24f, 48f)) for (text in listOf("ABC", "\uD835\uDC34\uD835\uDC35\uD835\uDC36")) {
        val run = assertNotNull(runs.prepareMathRun(text, size), text)
        assertNull(run.singleGlyph, "A multi-glyph run must not inherit one glyph's kern/attachment")
        assertTrue(run.advancePx > size)
        assertTrue(run.inkBoundsPx.width > size && run.inkBoundsPx.height > size / 2f)
        assertSame(run, runs.prepareMathRun(text, size), "Warm runs reuse the prepared geometry")
        assertInkContained(run.inkBoundsPx) { color, x, y -> run.draw(this, color, x, y) }
    }
    val one = assertNotNull(runs.prepareMathRun("A", 48f))
    assertNotNull(one.singleGlyph)
    assertTrue(assertNotNull(runs.prepareMathRun("ABC", 48f)).advancePx > one.advancePx * 2f)
    val loneSurrogate = charArrayOf(0xd800.toChar()).concatToString()
    assertEquals(0xd800, loneSurrogate.single().code)
    assertNull(runs.prepareMathRun(loneSurrogate, 48f))
    assertNull(runs.prepareMathRun("\uDBFF\uDFFF", 48f), "Missing glyph must not become .notdef")
    assertNull(runs.prepareMathRun("ABC", Float.NaN))
    assertNull(runs.prepareMathRun("ABC", 0f))
}

/** Owns/ends the source; keep last in a composition that also exercises disposal. */
internal fun assertCacheAndClose(source: OpenTypeGlyphSource) {
    val id = source.font.glyphId('A'.code)
    val first = assertNotNull(source.glyph(id, 36f))
    assertSame(first, source.glyph(id, 36f))
    val before = renderInk(first.inkBounds) { color, x, y -> first.draw(this, color, x, y) }.pixels()
    val runSource = source as OpenTypeMathRunSource
    val run = assertNotNull(runSource.prepareMathRun("ABC", 36f))
    val runBefore = renderInk(run.inkBoundsPx) { color, x, y -> run.draw(this, color, x, y) }.pixels()
    repeat(140) {
        assertNotNull(source.glyph(id, 10f + it))
        assertNotNull(runSource.prepareMathRun("ABC", 10f + it))
    }
    val after = renderInk(first.inkBounds) { color, x, y -> first.draw(this, color, x, y) }.pixels()
    assertContentEquals(before, after, "Eviction must not invalidate geometry retained by a live layout")
    val reloaded = assertNotNull(source.glyph(id, 36f))
    assertEquals(first.inkBounds, reloaded.inkBounds)
    assertEquals(first.advancePx, reloaded.advancePx)
    source.close()
    source.close()
    assertNull(source.glyph(id, 36f))
    assertNull(source.prepareSingleGlyph("A", 36f))
    assertNull(runSource.prepareMathRun("ABC", 36f))
    assertContentEquals(before, renderInk(first.inkBounds) { color, x, y -> first.draw(this, color, x, y) }.pixels())
    assertContentEquals(runBefore, renderInk(run.inkBoundsPx) { color, x, y -> run.draw(this, color, x, y) }.pixels())
}

internal fun scalar(value: Int): String = if (value <= 0xffff) value.toChar().toString() else
    "${(0xd800 + ((value - 0x10000) shr 10)).toChar()}${(0xdc00 + ((value - 0x10000) and 1023)).toChar()}"

internal fun ImageBitmap.pixels(): IntArray = IntArray(width * height).also { readPixels(it) }

internal fun renderInk(bounds: Rect, draw: DrawScope.(Color, Float, Float) -> Unit): ImageBitmap {
    assertTrue(!bounds.isEmpty && bounds.width.isFinite() && bounds.height.isFinite())
    val width = ceil(bounds.width).toInt() + 16
    val height = ceil(bounds.height).toInt() + 16
    val bitmap = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
        drawRect(Color.Transparent)
        draw(Color.Black, 8f - bounds.left, 8f - bounds.top)
    }
    return bitmap
}

internal fun assertInkContained(bounds: Rect, draw: DrawScope.(Color, Float, Float) -> Unit) {
    val image = renderInk(bounds, draw)
    var ink = 0
    for ((index, pixel) in image.pixels().withIndex()) {
        if ((pixel ushr 24) <= 64) continue
        ink++
        val x = index % image.width
        val y = index / image.width
        assertTrue(x >= 7 && y >= 7 && x <= ceil(bounds.width).toInt() + 9 &&
            y <= ceil(bounds.height).toInt() + 9, "Ink ($x,$y) escapes $bounds")
    }
    assertTrue(ink > 8, "Expected actual outline ink, not a nonempty image/container")
}

/** For the pinned ABC sample, arrow and letters must have a real empty pixel row between them. */
internal fun assertOverarrowGap(image: ImageBitmap) {
    val pixels = image.pixels()
    val rows = (0 until image.height).filter { y ->
        (0 until image.width).any { x -> (pixels[y * image.width + x] ushr 24) > 64 }
    }
    val gaps = rows.zipWithNext().count { (above, below) -> below > above + 1 }
    assertEquals(1, gaps, "The arrow and ABC must form separate ink bands, not touching outlines")
}

/** A standalone vertical arrow has no hole across its shaft. */
internal fun assertContinuousVerticalInk(image: ImageBitmap) {
    val pixels = image.pixels()
    val rows = (0 until image.height).filter { y ->
        (0 until image.width).any { x -> (pixels[y * image.width + x] ushr 24) > 64 }
    }
    assertTrue(rows.size > 8, "Expected a visible vertical arrow")
    assertEquals(rows.last() - rows.first() + 1, rows.size, "A fixed-size arrow must have no empty row through its shaft")
}

/** Pixel agreement includes missing sections, not just nonempty or similarly sized output. */
internal fun assertMatchingInk(actual: ImageBitmap, expected: ImageBitmap) {
    assertEquals(expected.width, actual.width)
    assertEquals(expected.height, actual.height)
    val a = actual.pixels()
    val b = expected.pixels()
    for ((left, right) in listOf(a to b, b to a)) {
        var ink = 0
        var missing = 0
        for (index in left.indices) {
            if ((left[index] ushr 24) <= 64) continue
            ink++
            val x = index % actual.width
            val y = index / actual.width
            val covered = (maxOf(0, y - 1)..minOf(actual.height - 1, y + 1)).any { row ->
                (maxOf(0, x - 1)..minOf(actual.width - 1, x + 1)).any { column ->
                    (right[row * actual.width + column] ushr 24) > 64
                }
            }
            if (!covered) missing++
        }
        assertTrue(ink > 8)
        assertTrue(missing <= ink * 0.01f, "$missing of $ink ink pixels differ beyond one antialiasing pixel")
    }
}
