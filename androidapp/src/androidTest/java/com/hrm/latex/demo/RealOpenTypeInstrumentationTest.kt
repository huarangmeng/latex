// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.demo

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hrm.latex.fonts.opentype.OpenTypeGlyphSource
import com.hrm.latex.fonts.opentype.OpenTypeMathFont
import com.hrm.latex.fonts.opentype.OpenTypeMathRunSource
import com.hrm.latex.fonts.opentype.RecordingGlyphSource
import com.hrm.latex.fonts.opentype.assertCacheAndClose
import com.hrm.latex.fonts.opentype.assertContinuousVerticalInk
import com.hrm.latex.fonts.opentype.assertMatchingInk
import com.hrm.latex.fonts.opentype.assertOverarrowGap
import com.hrm.latex.fonts.opentype.assertRealDisplaySum
import com.hrm.latex.fonts.opentype.assertRealGlyphsAndMathKern
import com.hrm.latex.fonts.opentype.assertRealMathRuns
import com.hrm.latex.fonts.opentype.assertRealVariantsAndAssembly
import com.hrm.latex.fonts.opentype.diagramArrowSamples
import com.hrm.latex.fonts.opentype.diagramSample
import com.hrm.latex.fonts.opentype.displaySumSample
import com.hrm.latex.fonts.opentype.realFontFiles
import com.hrm.latex.fonts.opentype.rememberOpenTypeGlyphSource
import com.hrm.latex.fonts.opentype.renderInk
import com.hrm.latex.fonts.opentype.stixDisplaySumGlyph
import com.hrm.latex.fonts.opentype.stixFontFile
import com.hrm.latex.renderer.export.ExportConfig
import com.hrm.latex.renderer.export.ImageFormat
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.export.SvgExportConfig
import com.hrm.latex.renderer.export.rememberLatexExporter
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Normal target/test APK and Activity composition, including API 23's context-backed font load. */
@RunWith(AndroidJUnit4::class)
class RealOpenTypeInstrumentationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private data class Fixture(val name: String, val bytes: ByteArray, val typeface: Typeface)
    private data class Ready(
        val fixture: Fixture, val source: OpenTypeGlyphSource, val spy: RecordingGlyphSource,
        val exporter: LatexExporterState, val config: LatexConfig,
    )

    @Test
    fun realFontsUsePlatformGlyphsRunsKernAssembliesAndPublicExports() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assertEquals("com.hrm.latex.demo", instrumentation.targetContext.packageName)
        val selected = mutableStateOf<Fixture?>(null)
        var ready: Ready? = null
        compose.runOnUiThread {
            // MainActivity already owns a normal Composition; replace its content through the Activity.
            compose.activity.setContent {
                val fixture = selected.value
                if (fixture != null) {
                    val font = remember(fixture) { OpenTypeMathFont(fixture.bytes) }
                    val source = rememberOpenTypeGlyphSource(font)
                    val spy = remember(source) { source?.let(::RecordingGlyphSource) }
                    val family = remember(fixture) { FontFamily(fixture.typeface) }
                    val fallback = systemLatexFontFamilies()
                    val config = remember(font, family, spy) {
                        LatexConfig(fontSize = 32.sp,
                            fontFamilies = font.fontFamilies(family, fallback),
                            mathFontProvider = font.provider(family, fallback, spy))
                    }
                    val exporter = rememberLatexExporter(config)
                    SideEffect {
                        ready = Ready(fixture, assertNotNull(source, "${fixture.name}: source must exist on this API"),
                            assertNotNull(spy), exporter, config)
                    }
                }
            }
        }
        for (name in realFontFiles) {
            val bytes = instrumentation.context.assets.open(
                "composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts/$name"
            ).use { it.readBytes() }
            val file = File.createTempFile("opentype-reference-", ".otf", instrumentation.targetContext.cacheDir)
            val typeface = try {
                file.writeBytes(bytes)
                Typeface.createFromFile(file)
            } finally { file.delete() }
            compose.runOnIdle { selected.value = Fixture(name, bytes, typeface) }
            compose.waitUntil(30_000) { ready?.fixture?.name == name }
            compose.runOnIdle {
                val current = assertNotNull(ready)
                val source = current.source
                assertRealGlyphsAndMathKern(source, name)
                assertRealVariantsAndAssembly(source)
                if (name == stixFontFile) assertRealDisplaySum(source)
                assertRealMathRuns(source)
                assertOriginalPlatformGeometry(source, typeface)
                assertExports(current)
                assertCacheAndClose(source)
                selected.value = null
            }
            compose.waitForIdle() // onDispose may close again; it must remain idempotent.
            assertNull((assertNotNull(ready).source as OpenTypeMathRunSource).prepareMathRun("ABC", 32f))
        }
    }

    private fun assertOriginalPlatformGeometry(source: OpenTypeGlyphSource, typeface: Typeface) {
        for (size in listOf(24f, 48f)) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = size
                isSubpixelText = true
            }
            val glyph = assertNotNull(source.glyph(source.font.glyphId('A'.code), size))
            val originalA = Path().also { paint.getTextPath("A", 0, 1, 0f, 0f, it) }.asComposePath()
            assertEquals(paint.measureText("A"), glyph.advancePx, 0.05f)
            assertMatchingInk(
                renderInk(glyph.inkBounds) { color, x, y -> glyph.draw(this, color, x, y) },
                renderInk(glyph.inkBounds) { color, x, y -> translate(x, y) { drawPath(originalA, color) } },
            )
            for (text in listOf("ABC", "\uD835\uDC34\uD835\uDC35\uD835\uDC36")) {
                val run = assertNotNull((source as OpenTypeMathRunSource).prepareMathRun(text, size))
                val original = Path().also { paint.getTextPath(text, 0, text.length, 0f, 0f, it) }.asComposePath()
                assertEquals(paint.getRunAdvance(text, 0, text.length, 0, text.length, false, text.length), run.advancePx, 0.05f)
                assertMatchingInk(
                    renderInk(run.inkBoundsPx) { color, x, y -> run.draw(this, color, x, y) },
                    renderInk(run.inkBoundsPx) { color, x, y -> translate(x, y) { drawPath(original, color) } },
                )
            }
        }
    }

    private fun assertExports(ready: Ready) {
        if (ready.fixture.name == stixFontFile) for (formula in diagramArrowSamples) {
            val png = assertNotNull(ready.exporter.export(formula, ready.config,
                ExportConfig(scale = 1f, format = ImageFormat.PNG, transparentBackground = true)))
            assertContinuousVerticalInk(png.imageBitmap)
        }
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "opentype-evidence").apply { mkdirs() }
        val formulas = listOf("\\mathrm{ABC}", "\\overrightarrow{\\mathrm{ABC}}",
            "\\left(\\frac{1}{\\frac{1}{x}}\\right)+\\overbrace{a+b+c+d+e+f+g}^{n}", diagramSample) +
            if (ready.fixture.name == stixFontFile) listOf(displaySumSample) else emptyList()
        for ((index, formula) in formulas.withIndex()) {
            ready.spy.runs.clear()
            ready.spy.glyphIds.clear()
            val png = assertNotNull(ready.exporter.export(formula, ready.config,
                ExportConfig(scale = 1f, format = ImageFormat.PNG, transparentBackground = true)))
            val svg = assertNotNull(ready.exporter.exportSvg(formula, ready.config,
                SvgExportConfig(transparentBackground = true)))
            val encoded = assertNotNull(png.bytes)
            File(output, "${ready.fixture.name}-$index.png").writeBytes(encoded)
            File(output, "${ready.fixture.name}-$index.svg").writeText(svg.svg)
            val decoded = assertNotNull(BitmapFactory.decodeByteArray(encoded, 0, encoded.size))
            try { assertMatchingInk(decoded.asImageBitmap(), png.imageBitmap) } finally { decoded.recycle() }
            assertContains(svg.svg, "<path")
            assertFalse("<text" in svg.svg || "<image" in svg.svg)
            if ("overrightarrow" in formula) assertOverarrowGap(png.imageBitmap)
            assertEquals(png.width, svg.width)
            assertEquals(png.height, svg.height)
            // Decode the actual recorder's vector subset, including transforms, then compare ink.
            val vector = rasterizeRecordedSvg(svg.svg, svg.width, svg.height)
            try { assertMatchingInk(vector.asImageBitmap(), png.imageBitmap) } finally { vector.recycle() }
            when {
                "ABC" in formula -> assertTrue(ready.spy.runs.contains("ABC"))
                formula == displaySumSample -> assertEquals(setOf(stixDisplaySumGlyph), ready.spy.glyphIds.toSet())
                formula != diagramSample -> assertTrue(ready.spy.glyphIds.size > 2)
            }
        }
    }
}
