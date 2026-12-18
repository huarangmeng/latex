// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
@file:OptIn(org.jetbrains.compose.resources.InternalResourceApi::class)

package com.hrm.latex.fonts.opentype

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.renderer.export.ExportConfig
import com.hrm.latex.renderer.export.ImageFormat
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.export.SvgExportConfig
import com.hrm.latex.renderer.export.rememberLatexExporter
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.readResourceBytes
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.svg.SVGDOM
import kotlin.coroutines.coroutineContext
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.ui.text.platform.Font as ByteFont

/** The same real font/source tests execute on JVM, macOS, iOS Simulator, JS and Wasm. */
class RealOpenTypePlatformTest {
    @Test
    fun realGlyphsAndMathKern() = runTest {
        withFonts { name, _, source -> assertRealGlyphsAndMathKern(source, name) }
    }

    @Test
    fun realVerticalAndHorizontalVariantsAndParts() = runTest {
        withFonts { name, _, source ->
            assertRealVariantsAndAssembly(source)
            if (name == stixFontFile) assertRealDisplaySum(source)
        }
    }

    @Test
    fun realMathRunsMatchTheOriginalPlatformFont() = runTest {
        withFonts { _, bytes, source ->
            assertRealMathRuns(source)
            // Independent original-font shaping reference, never a sum of scalar advances.
            Data.makeFromBytes(bytes).use { data ->
                assertNotNull(FontMgr.default.makeFromData(data)).use { typeface ->
                    for (size in listOf(24f, 48f)) {
                        Font(typeface, size).use { font ->
                            for (text in listOf("ABC", "\uD835\uDC34\uD835\uDC35\uD835\uDC36")) {
                                val actual = assertNotNull((source as OpenTypeMathRunSource).prepareMathRun(text, size))
                                TextLine.make(text, font).use { line ->
                                    assertEquals(line.width, actual.advancePx, 0.001f)
                                    val ids = line.glyphs
                                    val positions = line.positions
                                    assertTrue(ids.size > 1)
                                    val reference = renderInk(actual.inkBoundsPx) { color, x, y ->
                                        for (index in ids.indices) {
                                            val path = assertNotNull(font.getPath(ids[index])).asComposePath()
                                            translate(x + positions[index * 2], y + positions[index * 2 + 1]) {
                                                drawPath(path, color)
                                            }
                                        }
                                    }
                                    val rendered = renderInk(actual.inkBoundsPx) { color, x, y ->
                                        actual.draw(this, color, x, y)
                                    }
                                    assertMatchingInk(rendered, reference)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun realCacheEvictionAndClose() = runTest {
        withFonts { _, _, source -> assertCacheAndClose(source) }
    }

    @Test
    fun realPublicPngAndSvgExportsPreserveRunAndAssemblyInk() = runTest {
        withFonts { name, bytes, source ->
            val spy = RecordingGlyphSource(source)
            val family = FontFamily(ByteFont("real-opentype-$name", bytes))
            val fallback = systemLatexFontFamilies()
            val config = LatexConfig(
                fontSize = 32.sp,
                fontFamilies = source.font.fontFamilies(family, fallback),
                mathFontProvider = source.font.provider(family, fallback, spy),
            )
            withExporter(config) { exporter ->
                if (name == stixFontFile) for (formula in diagramArrowSamples) {
                    val png = assertNotNull(exporter.export(formula, config,
                        ExportConfig(scale = 1f, format = ImageFormat.PNG, transparentBackground = true)))
                    assertContinuousVerticalInk(png.imageBitmap)
                }
                val formulas = buildList {
                    add("\\mathrm{ABC}")
                    add("\\overrightarrow{\\mathrm{ABC}}")
                    add("\\left(\\frac{1}{\\frac{1}{\\frac{1}{x}}}\\right)+\\overbrace{a+b+c+d+e+f+g}^{n}")
                    add(diagramSample)
                    if (name == stixFontFile) add(displaySumSample)
                }
                for (formula in formulas) {
                    spy.runs.clear()
                    spy.glyphIds.clear()
                    val png = assertNotNull(exporter.export(formula, config,
                        ExportConfig(scale = 1f, format = ImageFormat.PNG, transparentBackground = true)))
                    val svg = assertNotNull(exporter.exportSvg(formula, config,
                        SvgExportConfig(transparentBackground = true)))
                    assertEquals(png.width, svg.width)
                    assertEquals(png.height, svg.height)
                    assertContains(svg.svg, "<path")
                    assertFalse("<text" in svg.svg || "<image" in svg.svg)
                    if ("overrightarrow" in formula) assertOverarrowGap(png.imageBitmap)
                    when {
                        "ABC" in formula -> assertTrue(spy.runs.any { it == "ABC" }, "Exporter must reach the real run source")
                        formula == displaySumSample -> assertEquals(setOf(stixDisplaySumGlyph), spy.glyphIds.toSet())
                        formula != diagramSample -> assertTrue(spy.glyphIds.size > 2, "Assembly must request real platform glyphs")
                    }
                    Image.makeFromEncoded(assertNotNull(png.bytes)).use { decoded ->
                        assertMatchingInk(decoded.toComposeImageBitmap(), png.imageBitmap)
                    }
                    Data.makeFromBytes(svg.bytes).use { data ->
                        SVGDOM(data).use { dom ->
                            Surface.makeRasterN32Premul(svg.width, svg.height).use { surface ->
                                surface.canvas.clear(org.jetbrains.skia.Color.TRANSPARENT)
                                dom.setContainerSize(svg.width.toFloat(), svg.height.toFloat())
                                dom.render(surface.canvas)
                                surface.makeImageSnapshot().use { vector ->
                                    assertMatchingInk(vector.toComposeImageBitmap(), png.imageBitmap)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun withFonts(block: suspend (String, ByteArray, OpenTypeGlyphSource) -> Unit) {
        awaitOpenTypeGraphics()
        for (name in realFontFiles) {
            val bytes = readResourceBytes("composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts/$name")
            val font = OpenTypeMathFont(bytes)
            val source = assertNotNull(createOpenTypeGlyphSource(font), "$name: platform source cannot be a null fallback")
            try { block(name, bytes, source) } finally { source.close() }
        }
    }

    private suspend fun withExporter(config: LatexConfig, block: (LatexExporterState) -> Unit) {
        val recomposer = Recomposer(coroutineContext + BroadcastFrameClock())
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        var exporter: LatexExporterState? = null
        try {
            composition.setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalFontFamilyResolver provides createFontFamilyResolver(),
                ) { exporter = rememberLatexExporter(config) }
            }
            block(assertNotNull(exporter))
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }
}

internal expect suspend fun awaitOpenTypeGraphics()
