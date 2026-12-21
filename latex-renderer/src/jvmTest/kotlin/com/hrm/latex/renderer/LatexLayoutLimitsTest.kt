package com.hrm.latex.renderer

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.use
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.measure.LatexMeasurerState
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import java.util.Collections
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A formula too wide or tall for a Compose layout shows its source as an error instead of crashing it. */
class LatexLayoutLimitsTest {
    private val density = Density(2f)
    private val fonts = systemLatexFontFamilies()
    private val config = LatexConfig(fontFamilies = fonts, theme = LatexTheme.light())

    /**
     * A wide kern, a tall delimiter, a long run of commands, and a formula rejected as nested too
     * deep, whose 40,001-character source is itself too wide for one line.
     */
    private val tooLarge = listOf(
        "x\\kern99999em x",
        "\\left(\\rule{1pt}{100000pt}\\right)",
        "\\operatorname".repeat(3000) + "x",
        "{".repeat(20_000) + "x" + "}".repeat(20_000),
    )

    private fun measurer() = LatexMeasurerState(
        density = density,
        textMeasurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
        fontFamilies = fonts,
        defaultConfig = config
    )

    @Test
    fun measuredFormulasFitAComposeLayout() {
        val measurer = measurer()
        for (formula in tooLarge) {
            val dimensions = assertNotNull(measurer.measure(formula, config), formula.take(40))
            // Throws as Modifier.size does for a size that Constraints cannot hold.
            Constraints.fixed(ceil(dimensions.widthPx).toInt(), ceil(dimensions.heightPx).toInt())
        }
    }

    @Test
    fun latexShowsTheSourceOfAFormulaTooLargeToLayOutInTheErrorColor() {
        for (formula in tooLarge) {
            val pixels = renderUntilInked(formula) { Latex(formula, config = config, isDarkTheme = false) }
            assertTrue(pixels.errorInk() > MIN_ERROR_INK, "${formula.take(40)}: expected the source in the error color")
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun editorCanvasShowsAnErrorForAFormulaTooLargeToLayOut() {
        val document = LatexParser().parse("x\\kern99999em x")
        val escaped = Collections.synchronizedList(mutableListOf<Throwable>())
        val context = Dispatchers.Unconfined + CoroutineExceptionHandler { _, error -> escaped += error }
        ImageComposeScene(SCENE_WIDTH, SCENE_HEIGHT, density, coroutineContext = context) {
            LatexEditorCanvas(children = document.children, config = config, isDarkTheme = false)
        }.use { scene ->
            val pixels = scene.render(0).toComposeImageBitmap().toPixelMap()
            assertEquals(emptyList(), escaped.toList())
            assertTrue(pixels.errorInk() > MIN_ERROR_INK, "expected the editor fallback in the error color")
        }
    }

    @Test
    fun exporterShowsTheSourceOfATooLargeFormulaAndRefusesHugeBitmaps() {
        val exporter = LatexExporterState(
            density = density,
            textMeasurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            fontFamilies = fonts,
            defaultConfig = config
        )
        for (formula in listOf("x\\kern99999em x", "\\left(\\rule{1pt}{100000pt}\\right)")) {
            val svg = assertNotNull(exporter.exportSvg(formula, config), formula.take(40))
            assertTrue(svg.width <= 10_000 && svg.height <= 10_000, "fallback export fits: ${svg.width}x${svg.height}")
        }
        val raster = assertNotNull(exporter.export("x\\kern99999em x", config), "large formula exports an error image")
        assertTrue(raster.width <= 10_000 && raster.height <= 10_000)
        // Fits Compose's layout bounds but would allocate a ~160 million pixel bitmap.
        assertNull(exporter.export("\\rule{20000pt}{2000pt}", config), "huge bitmap is refused")
    }

    @Test
    fun inlineContentOfAFormulaTooLargeToLayOutFitsItsText() {
        val measurer = measurer()
        for (formula in tooLarge) {
            val content = assertNotNull(measurer.inlineContent(formula, config), formula.take(40))
            val text = buildAnnotatedString {
                append("a ")
                appendInlineContent(INLINE_ID, formula)
                append(" b")
            }
            val pixels = renderUntilInked(formula) { BasicText(text, inlineContent = mapOf(INLINE_ID to content)) }
            assertTrue(pixels.errorInk() > MIN_ERROR_INK, "${formula.take(40)}: expected the source in the error color")
        }
    }

    /** Latex() parses in the background, so frames are drawn until ink appears; an error that leaves layout fails here. */
    private fun renderUntilInked(formula: String, content: @Composable () -> Unit): PixelMap {
        val escaped = Collections.synchronizedList(mutableListOf<Throwable>())
        val context = Dispatchers.Unconfined + CoroutineExceptionHandler { _, error -> escaped += error }
        return ImageComposeScene(SCENE_WIDTH, SCENE_HEIGHT, density, coroutineContext = context) { content() }.use { scene ->
            val deadline = System.currentTimeMillis() + PARSE_TIMEOUT_MS
            var frame = 0L
            var pixels = scene.render(0).toComposeImageBitmap().toPixelMap()
            while (escaped.isEmpty() && pixels.errorInk() <= MIN_ERROR_INK) {
                check(System.currentTimeMillis() < deadline) { "${formula.take(40)}: nothing drawn within $PARSE_TIMEOUT_MS ms" }
                Thread.sleep(10)
                pixels = scene.render(++frame * FRAME_NANOS).toComposeImageBitmap().toPixelMap()
            }
            assertEquals(emptyList(), escaped.toList(), formula.take(40))
            pixels
        }
    }

    /** Pixels in either theme's error color: inline content follows the system theme, not the config. */
    private fun PixelMap.errorInk(): Int {
        var count = 0
        for (y in 0 until height) for (x in 0 until width) {
            val color = this[x, y]
            if (color.alpha > 0.5f && color.red > 0.59f && color.green < 0.45f && color.blue < 0.45f) count++
        }
        return count
    }

    private companion object {
        const val SCENE_WIDTH = 400
        const val SCENE_HEIGHT = 200
        const val PARSE_TIMEOUT_MS = 10_000L
        const val FRAME_NANOS = 16_000_000L
        const val MIN_ERROR_INK = 20
        const val INLINE_ID = "math"
    }
}
