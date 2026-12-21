package com.hrm.latex.renderer

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.use
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontProviderFactory
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.measure.LatexMeasurerState
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.hrm.latex.renderer.model.systemLatexFontFamilies
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A stack overflow thrown while a formula is measured never leaves the renderer; fatal errors propagate. */
class LatexErrorContainmentTest {
    private val density = Density(2f)
    private val fonts = systemLatexFontFamilies()
    private val formula = "\\frac{a^2 + b}{\\sqrt{c}}"

    /** Measures as the default provider does until it maps a run of text, then throws as an overflow would. */
    private class OverflowingProvider(base: MathFontProvider) : MathFontProvider by base {
        @Volatile
        var calls = 0

        override fun transformText(
            text: String,
            role: MathFontRole,
            fontWeight: FontWeight?,
            fontStyle: FontStyle?
        ): String {
            calls++
            throw StackOverflowError()
        }
    }

    /** Throws a fatal error that is not a stack overflow. */
    private class FatalProvider(base: MathFontProvider) : MathFontProvider by base {
        override fun transformText(
            text: String,
            role: MathFontRole,
            fontWeight: FontWeight?,
            fontStyle: FontStyle?
        ): String = throw AssertionError("fatal")
    }

    private fun overflowingConfig(provider: MathFontProvider) =
        LatexConfig(fontFamilies = fonts, theme = LatexTheme.light(), mathFontProvider = provider)

    @Test
    fun measurerFallsBackToTheSourceWhenMeasuringThrowsAnError() {
        val provider = OverflowingProvider(MathFontProviderFactory.create(fonts))
        val config = overflowingConfig(provider)
        val measurer = LatexMeasurerState(
            density = density,
            textMeasurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            fontFamilies = fonts,
            defaultConfig = config
        )

        val dimensions = assertNotNull(measurer.measure(formula, config))
        assertTrue(dimensions.widthPx > 0f && dimensions.heightPx > 0f)
        assertNotNull(measurer.inlineContent(formula, config))
        assertTrue(provider.calls > 0, "the formula should have been measured")
    }

    @Test
    fun measurerDoesNotSwallowFatalErrorsOtherThanStackOverflow() {
        val config = overflowingConfig(FatalProvider(MathFontProviderFactory.create(fonts)))
        val measurer = LatexMeasurerState(
            density = density,
            textMeasurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr),
            fontFamilies = fonts,
            defaultConfig = config
        )

        assertFailsWith<AssertionError> { measurer.measure(formula, config) }
    }

    @Test
    fun latexShowsTheSourceWhenMeasuringThrowsAnError() {
        val provider = OverflowingProvider(MathFontProviderFactory.create(fonts))
        val config = overflowingConfig(provider)
        // An error that leaves composition ends the scene's recomposer here, as it ends an Android app.
        val escaped = Collections.synchronizedList(mutableListOf<Throwable>())
        val context = Dispatchers.Unconfined + CoroutineExceptionHandler { _, error -> escaped += error }
        ImageComposeScene(SCENE_WIDTH, SCENE_HEIGHT, density, coroutineContext = context) {
            Latex(formula, config = config, isDarkTheme = false)
        }.use { scene ->
            // Latex() parses in the background; the provider is first called once the parsed formula is measured.
            val deadline = System.currentTimeMillis() + PARSE_TIMEOUT_MS
            var frame = 0L
            scene.render(0)
            while (provider.calls == 0) {
                check(System.currentTimeMillis() < deadline) { "Latex() did not measure the formula within $PARSE_TIMEOUT_MS ms" }
                Thread.sleep(10)
                scene.render(++frame * FRAME_NANOS)
            }
            val pixels = scene.render(++frame * FRAME_NANOS).toComposeImageBitmap().toPixelMap()
            val errorInk = (0 until pixels.height).sumOf { y ->
                (0 until pixels.width).count { x ->
                    val color = pixels[x, y]
                    color.alpha > 0.5f && color.red > 0.59f && color.green < 0.45f && color.blue < 0.45f
                }
            }
            assertEquals(emptyList(), escaped.toList())
            assertTrue(errorInk > 20, "a formula that cannot be measured shows its source in the error color")
        }
    }

    private companion object {
        const val SCENE_WIDTH = 400
        const val SCENE_HEIGHT = 200
        const val PARSE_TIMEOUT_MS = 5_000L
        const val FRAME_NANOS = 16_000_000L
    }
}
