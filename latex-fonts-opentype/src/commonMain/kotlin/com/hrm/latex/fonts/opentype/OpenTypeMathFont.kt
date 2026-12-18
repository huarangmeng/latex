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

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.hrm.latex.renderer.font.MathDisplayOperatorProvider
import com.hrm.latex.renderer.font.MathFontProvider
import com.hrm.latex.renderer.font.MathFontRole
import com.hrm.latex.renderer.font.MathGlyphLayout
import com.hrm.latex.renderer.font.MathHorizontalGlyphLayout
import com.hrm.latex.renderer.font.MathKernCorner
import com.hrm.latex.renderer.font.MathRunProvider
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun
import com.hrm.latex.renderer.font.RadicalDegreeMetrics
import com.hrm.latex.renderer.font.katexMathFontProvider
import com.hrm.latex.renderer.model.LatexFontFamilies
import com.hrm.latex.fonts.opentype.OpenTypeMathConstant.*

/**
 * 独立 SFNT/OpenType MATH 度量资源；复制输入，拒绝缺失 MATH、损坏地址或超出资源上限的数据。
 *
 * 不加载或解析 CFF/glyf 轮廓；可选 [OpenTypeGlyphSource] 提供真实字形绘制及单 glyph MathKern。
 * 调用方应自行将同一字体加载为 Compose [FontFamily]，并负责字体许可。
 */
class OpenTypeMathFont(bytes: ByteArray) {
    private val resource = run {
        fontRequire(bytes.size in 12..32 * 1024 * 1024, "file must be between 12 bytes and 32 MiB")
        bytes.copyOf()
    }
    val unitsPerEm: Int
    val glyphCount: Int
    private val cmap: UnicodeCmap
    private val math: MathTable
    private val xHeightUnits: Int?

    init {
        val tables = SfntTables(resource)
        val head = tables.required("head")
        head.check(0, 54)
        fontRequire(head.u32(0) == 0x00010000L && head.u32(12) == 0x5f0f3cf5L, "invalid head header")
        unitsPerEm = head.u16(18)
        fontRequire(unitsPerEm in 16..16384, "invalid head.unitsPerEm")
        val maxp = tables.required("maxp")
        val maxpVersion = maxp.u32(0)
        fontRequire(maxpVersion == 0x00005000L || maxpVersion == 0x00010000L, "unsupported maxp version")
        maxp.check(0, if (maxpVersion == 0x00010000L) 32 else 6)
        glyphCount = maxp.u16(4)
        fontRequire(glyphCount > 0, "empty glyph set")
        val budget = FontReadBudget()
        cmap = readCmap(tables.required("cmap"), glyphCount, budget)
        math = MathTable(tables.required("MATH"), glyphCount, budget)
        xHeightUnits = tables.optional("OS/2")?.let { os2 ->
            if (os2.u16(0) >= 2) {
                os2.check(0, 88)
                os2.i16(86).takeIf { it > 0 }
            } else null
        }
    }

    val constants: OpenTypeMathConstants get() = math.constants
    val mathMinorVersion: Int get() = math.minorVersion

    // Compose 的公开接口要求 ByteArray，按需共享一份绘制副本，隔离私有解析数据。
    private val renderingBytes by lazy { resource.copyOf() }

    /** 仅供平台同步复制到原生字体，回调不得修改或保留数组。 */
    internal fun <T> withFontBytes(read: (ByteArray) -> T): T = read(resource)

    /** 装配连接的最小重叠，单位为字体设计单位。 */
    val minConnectorOverlap: Int get() = math.minConnectorOverlap

    /** Unicode scalar 到 glyph ID；未覆盖返回标准 .notdef ID 0，不做 shaping。 */
    fun glyphId(codePoint: Int): Int {
        require(codePoint in 0..0x10ffff && codePoint !in 0xd800..0xdfff) { "Expected a Unicode scalar value" }
        val glyph = cmap.glyphId(codePoint)
        fontRequire(glyph in 0 until glyphCount, "cmap glyph exceeds maxp glyph count")
        return glyph
    }

    /** 设计单位；Coverage 未提供该 glyph 时按 MATH 标准返回零。 */
    fun italicCorrection(glyphId: Int): Int {
        checkGlyph(glyphId)
        return math.italicCorrection(glyphId)
    }

    /** 设计单位；高度在 glyph 基线以上为正，等于分界高度时取后一段，缺角返回 0。 */
    fun mathKern(glyphId: Int, corner: MathKernCorner, correctionHeight: Float): Int {
        checkGlyph(glyphId)
        require(correctionHeight.isFinite()) { "Expected a finite correction height" }
        return math.mathKern(glyphId, corner, correctionHeight)
    }

    /** 设计单位；缺少 attachment 时返回 null，排版方可采用 advance / 2。 */
    fun topAccentAttachment(glyphId: Int): Int? {
        checkGlyph(glyphId)
        return math.topAccentAttachment(glyphId)
    }

    fun isExtendedShape(glyphId: Int): Boolean {
        checkGlyph(glyphId)
        return math.isExtendedShape(glyphId)
    }

    /** 只查询指定 glyph 的元数据，不为整个 Unicode 或所有字形分配矩阵。 */
    fun variants(glyphId: Int, vertical: Boolean = true): OpenTypeMathGlyphConstruction? {
        checkGlyph(glyphId)
        return math.construction(glyphId, vertical)
    }

    private fun checkGlyph(glyphId: Int) {
        require(glyphId in 0 until glyphCount) { "Glyph ID outside this font" }
    }

    /** 仅替换 main/math 及其字节；AMS、花体、等宽、KaTeX Size 字体全部保留。 */
    fun fontFamilies(fontFamily: FontFamily, fallback: LatexFontFamilies): LatexFontFamilies {
        val fontBytes = renderingBytes
        return fallback.copy(main = fontFamily, math = fontFamily, mainBytes = fontBytes, mathBytes = fontBytes)
    }

    /**
     * 使用 MATH 设计单位度量；其他字体角色委托既有 provider。
     *
     * 返回的 fontBytes 在本 provider 内身份稳定，调用方必须将其视为只读；
     * 它与解析资源隔离，外部修改不会污染已解析的表。无 OS/2.sxHeight 时仅 xHeight 委托 fallback。
     * glyphs 必须属于此字体，由调用方管理生命周期；未提供时保留核心的字形回退。
     */
    fun provider(
        fontFamily: FontFamily,
        fallback: LatexFontFamilies,
        glyphs: OpenTypeGlyphSource? = null,
    ): MathFontProvider {
        require(glyphs == null || glyphs.font === this) { "Glyph source must belong to this font" }
        val delegate = katexMathFontProvider(fallback)
        val font = this
        fun scale(value: Int, size: Float): Float = value.toFloat() / unitsPerEm * size
        fun metric(constant: OpenTypeMathConstant, size: Float): Float = scale(constants[constant], size)
        fun usesMathFont(role: MathFontRole): Boolean = role == MathFontRole.ROMAN ||
            role == MathFontRole.MATH_ITALIC || role == MathFontRole.LARGE_OPERATOR || role == MathFontRole.DELIMITER
        fun lastGlyph(text: String): Int? = lastCodePointOrNull(text)?.let { glyphId(it) }?.takeIf { it != 0 }

        return object : MathFontProvider by delegate, MathRunProvider, MathDisplayOperatorProvider {
            override val usesKaTeXSizeFonts: Boolean get() = false
            override fun transformText(text: String, role: MathFontRole, fontWeight: FontWeight?, fontStyle: FontStyle?): String =
                if (role == MathFontRole.MATH_ITALIC) mapMathAlphabet(
                    text,
                    bold = (fontWeight?.weight ?: FontWeight.Normal.weight) >= FontWeight.SemiBold.weight,
                    italic = fontStyle != FontStyle.Normal,
                ) { glyphId(it) != 0 } else text

            override fun prepareMathRun(
                text: String, role: MathFontRole, fontSizePx: Float,
                fontWeight: FontWeight?, fontStyle: FontStyle?,
            ): PreparedMathRun? {
                if (role != MathFontRole.ROMAN && role != MathFontRole.MATH_ITALIC ||
                    (fontWeight != null && fontWeight != FontWeight.Normal) ||
                    (fontStyle != null && fontStyle != FontStyle.Normal) ||
                    !fontSizePx.isFinite() || fontSizePx <= 0f || !isSupportedMathRun(text)
                ) return null
                if (glyphs is OpenTypeMathRunSource) return glyphs.prepareMathRun(text, fontSizePx)
                val scalar = lastCodePointOrNull(text) ?: return null
                if (text.length != if (scalar > 0xffff) 2 else 1) return null
                val glyph = glyphs?.prepareSingleGlyph(text, fontSizePx) ?: return null
                return PreparedMathRun(glyph.advancePx, glyph.inkBoundsPx, glyph.italicCorrectionPx, glyph) { color, x, y ->
                    glyph.draw(this, color, x, y)
                }
            }

            override fun prepareSingleGlyph(
                text: String, role: MathFontRole, fontSizePx: Float,
                fontWeight: FontWeight?, fontStyle: FontStyle?,
            ): MathSingleGlyph? {
                val scalar = lastCodePointOrNull(text) ?: return null
                if (text.length != if (scalar > 0xffff) 2 else 1) return null
                if (role == MathFontRole.DELIMITER) {
                    if ((fontWeight != null && fontWeight != FontWeight.Normal) ||
                        (fontStyle != null && fontStyle != FontStyle.Normal) ||
                        !fontSizePx.isFinite() || fontSizePx <= 0f || !isSupportedMathRun(text)
                    ) return null
                    return glyphs?.prepareSingleGlyph(text, fontSizePx)
                }
                return prepareMathRun(text, role, fontSizePx, fontWeight, fontStyle)?.singleGlyph
            }

            override fun stretchVertical(codePoint: Int, fontSizePx: Float, minimumHeightPx: Float): MathGlyphLayout? =
                font.stretchVerticalGlyph(glyphs, codePoint, fontSizePx, minimumHeightPx)

            override fun prepareDisplayOperator(codePoint: Int, fontSizePx: Float, preferredHeightPx: Float): MathGlyphLayout? =
                font.stretchVerticalGlyph(glyphs, codePoint, fontSizePx, preferredHeightPx, preferLargestVariant = true)

            override fun stretchHorizontal(codePoint: Int, fontSizePx: Float, minimumWidthPx: Float): MathHorizontalGlyphLayout? =
                font.stretchHorizontalGlyph(glyphs, codePoint, fontSizePx, minimumWidthPx)
            override fun displayOperatorMinHeight(fontSizePx: Float) = scale(constants.displayOperatorMinHeight, fontSizePx)
            override fun scriptScaleFactor(scriptLevel: Int): Float = when {
                scriptLevel <= 0 -> 1f
                scriptLevel == 1 -> constants.scriptPercentScaleDown / 100f
                else -> constants.scriptScriptPercentScaleDown / 100f
            }.takeIf { it > 0f } ?: delegate.scriptScaleFactor(scriptLevel)
            override fun axisHeight(fontSizePx: Float) = metric(AXIS_HEIGHT, fontSizePx)
            override fun fractionRuleThickness(fontSizePx: Float) = metric(FRACTION_RULE_THICKNESS, fontSizePx)
            override fun fractionNumeratorDisplayGap(fontSizePx: Float) = metric(FRACTION_NUM_DISPLAY_STYLE_GAP_MIN, fontSizePx)
            override fun fractionNumeratorGap(fontSizePx: Float) = metric(FRACTION_NUMERATOR_GAP_MIN, fontSizePx)
            override fun fractionDenominatorDisplayGap(fontSizePx: Float) = metric(FRACTION_DENOM_DISPLAY_STYLE_GAP_MIN, fontSizePx)
            override fun fractionDenominatorGap(fontSizePx: Float) = metric(FRACTION_DENOMINATOR_GAP_MIN, fontSizePx)
            override fun fractionNumeratorShiftUp(fontSizePx: Float, displayStyle: Boolean, hasRule: Boolean) = metric(
                when {
                    hasRule && displayStyle -> FRACTION_NUMERATOR_DISPLAY_STYLE_SHIFT_UP
                    hasRule -> FRACTION_NUMERATOR_SHIFT_UP
                    displayStyle -> STACK_TOP_DISPLAY_STYLE_SHIFT_UP
                    else -> STACK_TOP_SHIFT_UP
                }, fontSizePx,
            )
            override fun fractionDenominatorShiftDown(fontSizePx: Float, displayStyle: Boolean) =
                fractionDenominatorShiftDown(fontSizePx, displayStyle, hasRule = true)
            override fun fractionDenominatorShiftDown(fontSizePx: Float, displayStyle: Boolean, hasRule: Boolean) = metric(
                when {
                    hasRule && displayStyle -> FRACTION_DENOMINATOR_DISPLAY_STYLE_SHIFT_DOWN
                    hasRule -> FRACTION_DENOMINATOR_SHIFT_DOWN
                    displayStyle -> STACK_BOTTOM_DISPLAY_STYLE_SHIFT_DOWN
                    else -> STACK_BOTTOM_SHIFT_DOWN
                }, fontSizePx,
            )
            override fun stackGapMin(fontSizePx: Float, displayStyle: Boolean) = metric(
                if (displayStyle) STACK_DISPLAY_STYLE_GAP_MIN else STACK_GAP_MIN, fontSizePx,
            )
            override fun superscriptShiftUp(fontSizePx: Float) = metric(SUPERSCRIPT_SHIFT_UP, fontSizePx)
            override fun superscriptShiftUp(fontSizePx: Float, displayStyle: Boolean, crampedStyle: Boolean) =
                metric(if (crampedStyle) SUPERSCRIPT_SHIFT_UP_CRAMPED else SUPERSCRIPT_SHIFT_UP, fontSizePx)
            override fun subscriptShiftDown(fontSizePx: Float) = metric(SUBSCRIPT_SHIFT_DOWN, fontSizePx)
            override fun subscriptShiftDown(fontSizePx: Float, hasSuperscript: Boolean) = subscriptShiftDown(fontSizePx)
            override fun superscriptDrop(fontSizePx: Float) = metric(SUPERSCRIPT_BASELINE_DROP_MAX, fontSizePx)
            override fun subscriptDrop(fontSizePx: Float) = metric(SUBSCRIPT_BASELINE_DROP_MIN, fontSizePx)
            override fun superscriptDrop(baseFontSizePx: Float, scriptFontSizePx: Float) = superscriptDrop(baseFontSizePx)
            override fun subscriptDrop(baseFontSizePx: Float, scriptFontSizePx: Float) = subscriptDrop(baseFontSizePx)
            override fun xHeight(fontSizePx: Float) = xHeightUnits?.let { scale(it, fontSizePx) } ?: delegate.xHeight(fontSizePx)
            override fun spaceAfterScript(fontSizePx: Float) = metric(SPACE_AFTER_SCRIPT, fontSizePx)
            override fun subSuperscriptGapMin(fontSizePx: Float) = metric(SUB_SUPERSCRIPT_GAP_MIN, fontSizePx)
            override fun radicalDisplayVerticalGap(fontSizePx: Float) = metric(RADICAL_DISPLAY_STYLE_VERTICAL_GAP, fontSizePx)
            override fun radicalVerticalGap(fontSizePx: Float) = metric(RADICAL_VERTICAL_GAP, fontSizePx)
            override fun radicalRuleThickness(fontSizePx: Float) = metric(RADICAL_RULE_THICKNESS, fontSizePx)
            override fun radicalDegreeMetrics(fontSizePx: Float) = RadicalDegreeMetrics(
                bottomRaiseRatio = constants.radicalDegreeBottomRaisePercent / 100f,
                kernBeforePx = metric(RADICAL_KERN_BEFORE_DEGREE, fontSizePx),
                kernAfterPx = metric(RADICAL_KERN_AFTER_DEGREE, fontSizePx),
            )
            override fun upperLimitGap(fontSizePx: Float, limitDepthPx: Float) = maxOf(
                metric(UPPER_LIMIT_GAP_MIN, fontSizePx), metric(UPPER_LIMIT_BASELINE_RISE_MIN, fontSizePx) - limitDepthPx,
            )
            override fun lowerLimitGap(fontSizePx: Float, limitHeightPx: Float) = maxOf(
                metric(LOWER_LIMIT_GAP_MIN, fontSizePx), metric(LOWER_LIMIT_BASELINE_DROP_MIN, fontSizePx) - limitHeightPx,
            )
            override fun italicCorrection(glyphChar: String, fontSizePx: Float): Float =
                lastGlyph(glyphChar)?.let { scale(font.italicCorrection(it), fontSizePx) } ?: 0f
            override fun topAccentAttachment(glyphChar: String, fontSizePx: Float, glyphAdvancePx: Float): Float =
                lastGlyph(glyphChar)?.let { font.topAccentAttachment(it) }?.let { scale(it, fontSizePx) } ?: glyphAdvancePx / 2f
            override fun fontFamilyFor(role: MathFontRole): FontFamily =
                if (usesMathFont(role)) fontFamily else delegate.fontFamilyFor(role)
            override fun fontBytes(role: MathFontRole): ByteArray? =
                if (usesMathFont(role)) renderingBytes else delegate.fontBytes(role)
        }
    }
}
