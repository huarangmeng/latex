@file:OptIn(org.jetbrains.compose.resources.InternalResourceApi::class)

package com.hrm.latex.renderer

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.renderer.export.ExportConfig
import com.hrm.latex.renderer.export.ImageFormat
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.export.SvgExportConfig
import com.hrm.latex.renderer.font.loadKatexFonts
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.layout.measureNode
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.textStyle
import com.hrm.latex.renderer.model.toContext
import com.hrm.latex.renderer.utils.DelimiterRenderer
import com.hrm.latex.renderer.utils.measureGlyphBounds
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.readResourceBytes
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.svg.SVGDOM
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs the same byte-font, glyph and export contracts on JVM and Apple Native. */
class SkiaPlatformRenderingTest {
    @Test
    fun byteFontsMeasureGlyphsAndRenderPortableSvgAndEncodedImages() = runTest {
        val resources = mutableListOf<String>()
        val fonts = loadKatexFonts { path ->
            resources += path
            readResourceBytes(path).also { bytes ->
                // Every bundled KaTeX resource is a TrueType font, not an empty fixture.
                assertTrue(bytes.size > 4, path)
                assertEquals(listOf<Byte>(0, 1, 0, 0), bytes.take(4), path)
            }
        }
        assertEquals(20, resources.toSet().size)
        val bytes = assertNotNull(fonts.mainBytes)
        val glyph = assertNotNull(measureGlyphBounds("Ag", 24f, bytes))
        assertTrue(glyph.ascentPx > 0f)
        assertTrue(glyph.descentPx > 0f)
        assertTrue(glyph.inkWidth > 0f)
        val largeGlyph = assertNotNull(measureGlyphBounds("Ag", 48f, bytes))
        assertTrue(largeGlyph.inkHeight > glyph.inkHeight * 1.5f)
        assertTrue(largeGlyph.inkWidth > glyph.inkWidth * 1.5f)
        val density = Density(1f)
        val exporter = LatexExporterState(
            density,
            TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            fonts,
        )
        val formula = """\frac{a}{b} + \sqrt{x} + \mathbb{R}"""
        val config = LatexConfig(fontSize = 24.sp)
        val svg = assertNotNull(
            exporter.exportSvg(formula, config, SvgExportConfig(transparentBackground = true)),
        )
        assertContains(svg.svg, "<path")
        assertFalse("<text" in svg.svg, "Portable SVG must embed byte-font outlines")
        assertFalse("<image" in svg.svg)
        val width = svg.width
        val height = svg.height
        Data.makeFromBytes(svg.bytes).use { data ->
            SVGDOM(data).use { dom ->
                Surface.makeRasterN32Premul(width, height).use { surface ->
                    surface.canvas.clear(Color.WHITE)
                    dom.setContainerSize(width.toFloat(), height.toFloat())
                    dom.render(surface.canvas)
                    surface.makeImageSnapshot().use { assertFormulaPixels(it) }
                }
            }
        }
        for (format in ImageFormat.entries) {
            val result = assertNotNull(
                exporter.export(formula, config, ExportConfig(scale = 1f, format = format)),
            )
            Image.makeFromEncoded(assertNotNull(result.bytes)).use { image ->
                assertEquals(result.width, image.width)
                assertEquals(result.height, image.height)
                assertFormulaPixels(image)
            }
        }
    }

    @Test
    fun wideTildeCompositionHasMatchingPngAndSvgInk() = runTest {
        val density = Density(1f)
        val exporter = LatexExporterState(density,
            TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            loadKatexFonts { readResourceBytes(it) })
        val samples = listOf(
            """\widetilde{x}""", """\widetilde{abcdefgh}""", """\widetilde{}""",
            """\widetilde{\widetilde{AB}+\tilde{x}}_i^2""",
            """x^{\widetilde{AB}}_{\widetilde{xy}}""",
            """\widetilde{\frac{a+b}{c+d}}""",
            """\skew{-9}\widetilde{AB}+\skew9\widetilde{AB}""",
        )
        for (source in samples) for (scale in listOf(1f, 2f)) {
            val config = LatexConfig(fontSize = 24.sp)
            val png = assertNotNull(exporter.export(source, config,
                ExportConfig(scale = scale, transparentBackground = true)))
            val svg = assertNotNull(exporter.exportSvg(source, config, SvgExportConfig(scale = scale)))
            assertEquals(png.width, svg.width, source)
            assertEquals(png.height, svg.height, source)
            assertFalse("<text" in svg.svg || "<image" in svg.svg, "The fallback is vector ink, not a font variant")
            Image.makeFromEncoded(assertNotNull(png.bytes)).use { image ->
                Bitmap().use { raster ->
                    assertTrue(raster.allocN32Pixels(png.width, png.height))
                    assertTrue(image.readPixels(raster))
                    Data.makeFromBytes(svg.bytes).use { data ->
                        SVGDOM(data).use { dom ->
                            Surface.makeRasterN32Premul(svg.width, svg.height).use { surface ->
                                surface.canvas.clear(Color.TRANSPARENT)
                                dom.setContainerSize(svg.width.toFloat(), svg.height.toFloat())
                                dom.render(surface.canvas)
                                surface.makeImageSnapshot().use { vectorImage ->
                                    Bitmap().use { vector ->
                                        assertTrue(vector.allocN32Pixels(svg.width, svg.height))
                                        assertTrue(vectorImage.readPixels(vector))
                                        assertMatchingInk(raster, vector, source)
                                        assertMatchingInk(vector, raster, source)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Allow only one pixel of rasterizer antialiasing, not missing decoration ink. */
    private fun assertMatchingInk(actual: Bitmap, expected: Bitmap, source: String) {
        var ink = 0
        var unmatched = 0
        for (y in 0 until actual.height) for (x in 0 until actual.width) {
            if (Color.getA(actual.getColor(x, y)) <= 64) continue
            ink++
            val matched = (maxOf(0, y - 1)..minOf(expected.height - 1, y + 1)).any { row ->
                (maxOf(0, x - 1)..minOf(expected.width - 1, x + 1)).any { column ->
                    Color.getA(expected.getColor(column, row)) > 64
                }
            }
            if (!matched) unmatched++
        }
        assertTrue(ink > 2, source)
        assertTrue(unmatched <= ink * 0.01f, "$source: $unmatched of $ink ink pixels differ by more than one pixel")
    }

    @Test
    fun missingGlyphsKeepComposeFallbackBoundsAcrossSizesAndCacheEviction() = runTest {
        val fonts = loadKatexFonts { readResourceBytes(it) }
        val density = Density(1f)
        val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
        for (bytes in listOf(assertNotNull(fonts.mainBytes), assertNotNull(fonts.mathBytes))) {
            for (size in listOf(16f, 32f, 64f)) {
                assertNotNull(measureGlyphBounds("Ag", size, bytes), "Covered text keeps precise bounds")
                for (text in listOf("中", "中文", "x中g")) {
                    assertNull(measureGlyphBounds(text, size, bytes), "Do not measure .notdef: $text / $size")
                }
            }
            val before = assertNotNull(measureGlyphBounds("Ag", 32f, bytes))
            // Distinct array identities exceed both platform caches' capacity without new fonts.
            repeat(33) { assertNull(measureGlyphBounds("x中g", 32f, bytes.copyOf())) }
            assertNull(measureGlyphBounds("中", 64f, bytes))
            val after = assertNotNull(measureGlyphBounds("Ag", 32f, bytes))
            assertEquals(before.inkTopPx, after.inkTopPx)
            assertEquals(before.inkBottomPx, after.inkBottomPx)
            assertEquals(before.inkWidth, after.inkWidth)
        }
        for (size in listOf(16, 32, 64)) {
            val context = LatexConfig(fontSize = size.sp).toContext(false, fonts)
            for (text in listOf("中", "中文", "x中g")) {
                val math = measurer.measure(AnnotatedString(text),
                    context.copy(fontFamily = fonts.math, fontStyle = FontStyle.Italic).textStyle())
                val node = measureNode(LatexNode.Text(text), context, measurer, density)
                assertEquals(math.size.height.toFloat(), node.height)
                assertEquals(math.firstBaseline, node.baseline)
                val main = measurer.measure(AnnotatedString(text), context.textStyle())
                val delimiter = DelimiterRenderer.measureText(text, context, measurer, fonts.mainBytes, density)
                assertEquals(main.size.height.toFloat(), delimiter.height)
                assertEquals(main.firstBaseline, delimiter.baseline)
            }
        }
    }

    @Test
    fun fallbackOperatorsAndTextAccentsPreserveTheMeasuredLineAndDescent() = runTest {
        val fonts = loadKatexFonts { readResourceBytes(it) }
        val density = Density(1f)
        val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
        val context = LatexConfig(fontSize = 40.sp).toContext(false, fonts)
        // A symbolic operator can require fallback even in the Size2 family.
        val text = "中+"
        assertNull(measureGlyphBounds(text, 40f, assertNotNull(fonts.size2Bytes)))
        val operator = measureNode(LatexNode.BigOperator(text, limitsMode = LatexNode.BigOperator.LimitsMode.LIMITS),
            context, measurer, density)
        val direct = measurer.measure(AnnotatedString(text),
            context.copy(fontFamily = fonts.size2, fontStyle = FontStyle.Normal).textStyle())
        assertEquals(direct.size.height.toFloat(), operator.height)
        assertEquals(direct.firstBaseline, operator.baseline)

        val baseNode = LatexNode.TextMode("中")
        val base = measureNode(baseNode, context, measurer, density)
        val dot = assertNotNull(measureGlyphBounds(".", 40f, assertNotNull(fonts.mainBytes)))
        val accented = measureNode(LatexNode.TextAccent(baseNode, LatexNode.TextAccent.Kind.DOT_BELOW),
            context, measurer, density)
        val gap = assertNotNull(context.mathFontProvider).xHeight(40f) / 4f
        assertEquals(base.height + gap + dot.inkBottomPx - dot.inkTopPx, accented.height, 0.001f)
        assertEquals(base.baseline, accented.baseline)
    }

    @Test
    fun unpairedSurrogatesMeasureAndRenderWithoutCrashing() = runTest {
        val fonts = loadKatexFonts { readResourceBytes(it) }
        val bytes = assertNotNull(fonts.mainBytes)
        // Skia's FreeType glyph lookup aborts the process on an unpaired UTF-16 surrogate.
        for (text in listOf("\uD835", "\uDD04", "a\uD835b", "a\uDD04\uD835")) {
            assertNull(measureGlyphBounds(text, 24f, bytes), text)
        }
        // A streamed formula can end between the two halves of a pair.
        val density = Density(1f)
        val exporter = LatexExporterState(
            density,
            TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            fonts,
        )
        for (formula in listOf("x\uD835", "x^{\uDD04}", "\\frac{\uD835}{y}")) {
            assertNotNull(exporter.export(formula, LatexConfig(fontSize = 24.sp)), formula)
            assertNotNull(exporter.exportSvg(formula, LatexConfig(fontSize = 24.sp)), formula)
        }
    }

    @Test
    fun formulaNestedTooDeepRendersItsSourceInTheErrorColor() = runTest {
        val density = Density(1f)
        val exporter = LatexExporterState(
            density,
            TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            loadKatexFonts { readResourceBytes(it) },
        )
        val formula = "\\sqrt{".repeat(300) + "x" + "}".repeat(300)
        val result = assertNotNull(exporter.export(formula, LatexConfig(fontSize = 24.sp)))
        Image.makeFromEncoded(assertNotNull(result.bytes)).use { image ->
            Bitmap().use { bitmap ->
                assertTrue(bitmap.allocN32Pixels(image.width, image.height))
                assertTrue(image.readPixels(bitmap))
                var errorInk = 0
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getColor(x, y)
                    if (Color.getR(pixel) > 150 && Color.getG(pixel) < 100 && Color.getB(pixel) < 100) errorInk++
                }
                assertTrue(errorInk > 20, "Expected the source in the error color, found $errorInk pixels")
            }
        }
    }

    /** Decode and inspect actual ink; nonempty XML/encoded bytes cannot prove rendering. */
    private fun assertFormulaPixels(image: Image) {
        Bitmap().use { bitmap ->
            assertTrue(bitmap.allocN32Pixels(image.width, image.height))
            assertTrue(image.readPixels(bitmap))
            var inkPixels = 0
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getColor(x, y)
                    if (Color.getA(pixel) > 128 && Color.getR(pixel) < 128 &&
                        Color.getG(pixel) < 128 && Color.getB(pixel) < 128
                    ) inkPixels++
                }
            }
            assertTrue(inkPixels > 20, "Expected formula ink, found $inkPixels pixels")
        }
    }
}
