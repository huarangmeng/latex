package com.hrm.latex.renderer.model

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.renderer.export.LatexExporterState
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontProviderFactory
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.loadKatexFonts
import com.hrm.latex.renderer.layout.measureNode
import com.hrm.latex.renderer.measure.LatexMeasurerState
import kotlinx.coroutines.runBlocking
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class LatexFontConfigTest {
    private val serif = systemLatexFontFamilies().copy(
        main = FontFamily.Serif,
        math = FontFamily.Serif
    )
    private val monospace = serif.copy(
        main = FontFamily.Monospace,
        math = FontFamily.Monospace
    )
    private val density = Density(1f)
    private val textMeasurer = TextMeasurer(
        defaultFontFamilyResolver = createFontFamilyResolver(),
        defaultDensity = density,
        defaultLayoutDirection = LayoutDirection.Ltr
    )
    private val formula = "\\text{WWWWiiii}"

    @Test
    fun publishedConstructorAndCopyDescriptorsStillLink() {
        val parameters = arrayOf(
            Long::class.javaPrimitiveType!!, LatexTheme::class.java, LineBreakingConfig::class.java,
            HighlightConfig::class.java, Boolean::class.javaPrimitiveType!!, Function3::class.java,
            Function1::class.java, Boolean::class.javaPrimitiveType!!, LatexFontFamilies::class.java, Map::class.java
        )
        val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
        LatexConfig::class.java.getConstructor(*parameters, marker)
        val constructor = LatexConfig::class.java.getConstructor(*parameters, Int::class.javaPrimitiveType, marker)
        val defaults = constructor.newInstance(0L, null, null, null, false, null, null, false, null, null, 1023, null) as LatexConfig
        assertEquals(LatexConfig(), defaults)

        val provider = MathFontProviderFactory.create(serif)
        val original = LatexConfig(fontSize = 32.sp, fontFamilies = serif, mathFontProvider = provider)
        LatexConfig::class.java.getMethod("copy-6Vu8dJo", *parameters)
        val copy = LatexConfig::class.java.getMethod(
            "copy-6Vu8dJo\$default", LatexConfig::class.java, *parameters, Int::class.javaPrimitiveType, Any::class.java
        )
        val copied = copy.invoke(null, original, 0L, null, null, null, false, null, null, false, null, null, 1023, null) as LatexConfig
        assertEquals(original, copied)
        assertSame(provider, copied.mathFontProvider)
    }

    @Test
    fun configuredFontsOverrideFallbackAndItsCachedProvider() {
        val context = LatexConfig(fontFamilies = monospace).toContext(
            isDark = false,
            fontFamilies = serif,
            provider = MathFontProviderFactory.create(serif)
        )

        assertSame(monospace, context.fontFamilies)
        assertEquals(FontFamily.Monospace, context.fontFamily)
        assertEquals(
            FontFamily.Monospace,
            assertNotNull(context.mathFontProvider).fontFamilyFor(MathFontRole.ROMAN)
        )
    }

    @Test
    fun explicitMetricsProviderSurvivesContextCreation() {
        val defaults = MathFontProviderFactory.create(serif)
        val provider = object : MathFontProvider by defaults {
            override fun axisHeight(fontSizePx: Float) = fontSizePx * 0.3f
        }
        val context = LatexConfig(fontFamilies = serif, mathFontProvider = provider).toContext(
            isDark = false,
            fontFamilies = monospace,
            provider = MathFontProviderFactory.create(monospace)
        )
        assertSame(provider, context.mathFontProvider)
        assertEquals(6f, provider.axisHeight(20f))
    }

    @Test
    fun fontOverridesInvalidateMeasurementCacheAndMatchSvgExport() {
        val measurer = LatexMeasurerState(density, textMeasurer, serif)
        val exporter = LatexExporterState(density, textMeasurer, serif)
        val serifConfig = LatexConfig(fontFamilies = serif)
        val monoConfig = serifConfig.copy(fontFamilies = monospace)

        val serifSize = assertNotNull(measurer.measure(formula, serifConfig))
        val monoSize = assertNotNull(measurer.measure(formula, monoConfig))
        assertNotEquals(serifSize.widthPx, monoSize.widthPx)
        assertEquals(serifSize, measurer.measure(formula, serifConfig))

        for ((config, size) in listOf(serifConfig to serifSize, monoConfig to monoSize)) {
            val svg = assertNotNull(exporter.exportSvg(formula, config))
            assertEquals(ceil(size.widthPx).toInt(), svg.width)
            assertEquals(ceil(size.heightPx).toInt(), svg.height)
        }
    }

    @Test
    fun equivalentByteCopiesMeasureTheSameWithAnExistingProvider() {
        val fonts = runBlocking { loadKatexFonts() }
        val copied = fonts.copy(mathBytes = assertNotNull(fonts.mathBytes).copyOf())
        assertEquals(fonts, copied)
        val provider = MathFontProviderFactory.create(fonts)
        fun dimensions(families: LatexFontFamilies): Pair<Float, Float> {
            val context = LatexConfig(fontSize = 40.sp, fontFamilies = families).toContext(false, fonts, provider)
            val layout = measureNode(LatexNode.Text("x"), context, textMeasurer, density)
            return layout.height to layout.baseline
        }
        assertEquals(dimensions(fonts), dimensions(copied))
    }

    @Test
    fun copyingBundledFontsKeepsDimensionsAndChangingTheMathFaceInvalidatesThem() {
        val bundled = runBlocking { loadKatexFonts() }
        val original = LatexConfig(fontSize = 40.sp, fontFamilies = bundled)
        val copied = original.copy(fontFamilies = bundled.copy())
        val shared = LatexMeasurerState(density, textMeasurer, bundled)
        val fresh = LatexMeasurerState(density, textMeasurer, bundled)
        val first = assertNotNull(shared.measure("x", original))
        assertEquals(first, fresh.measure("x", copied))
        assertEquals(first, shared.measure("x", copied))
        val originalPlaceholder = assertNotNull(shared.inlineContent("x", original)).placeholder
        assertEquals(originalPlaceholder, assertNotNull(fresh.inlineContent("x", copied)).placeholder)
        assertEquals(first, fresh.measure("x", original.copy(fontFamilies = bundled.copy(main = FontFamily.Monospace))))
        val differentBytes = original.copy(fontFamilies = bundled.copy(mathBytes = bundled.mainBytes))
        val noMathBytes = original.copy(fontFamilies = bundled.copy(mathBytes = null))
        assertEquals(assertNotNull(fresh.measure("x", noMathBytes)), fresh.measure("x", differentBytes))
        val mono = bundled.copy(math = FontFamily.Monospace)
        val replaced = original.copy(fontFamilies = mono)
        val expected = assertNotNull(fresh.measure("x", replaced))
        assertNotEquals(first, expected)
        assertEquals(expected, shared.measure("x", replaced))
        assertEquals(expected, fresh.measure("x", original.copy(fontFamilies = mono.copy(mathBytes = null))))
        assertEquals(first, shared.measure("x", original))
        val expectedPlaceholder = assertNotNull(fresh.inlineContent("x", replaced)).placeholder
        assertEquals(expectedPlaceholder, assertNotNull(shared.inlineContent("x", replaced)).placeholder)
    }

    @Test
    fun stateOperationsInheritCreationConfigAndAllowExplicitOverrides() {
        val config = LatexConfig(fontSize = 32.sp, fontFamilies = monospace)
        val measurer = LatexMeasurerState(density, textMeasurer, monospace, config)
        val exporter = LatexExporterState(density, textMeasurer, monospace, config)

        assertEquals(measurer.measure(formula, config), measurer.measure(formula))
        assertEquals(exporter.exportSvg(formula, config), exporter.exportSvg(formula))
        assertEquals(
            measurer.measureBatch(listOf(formula), config),
            measurer.measureBatch(listOf(formula))
        )
        val inline = assertNotNull(measurer.inlineContent(formula))
        assertEquals(measurer.inlineContent(formula, config), inline)

        val overrideConfig = config.copy(fontSize = 16.sp, fontFamilies = serif)
        assertNotEquals(measurer.measure(formula), measurer.measure(formula, overrideConfig))
        assertNotEquals(exporter.exportSvg(formula), exporter.exportSvg(formula, overrideConfig))
    }
}
