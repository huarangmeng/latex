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

package com.hrm.latex.renderer.font

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/** 数学字体度量；不依赖具体字体格式，可由可选模块提供。除注明的比例外，数值均为布局像素。 */
interface MathFontProvider {
    /** 配套 KaTeX Size 字体只能用于其原有的字形编码。 */
    val usesKaTeXSizeFonts: Boolean get() = true

    /** 数学字母可映射到字体中的真实样式字形；普通文本与正体命令不参与转换。 */
    fun transformText(
        text: String,
        role: MathFontRole,
        fontWeight: FontWeight?,
        fontStyle: FontStyle?
    ): String = text

    /**
     * 准备一个已转换的数学 Unicode scalar；仅确认实际同字体单 glyph 时返回结果。
     * 普通文本、多码点、fallback 或未支持的合成样式应返回 null，保留 Compose 路径。
     */
    fun prepareSingleGlyph(
        text: String,
        role: MathFontRole,
        fontSizePx: Float,
        fontWeight: FontWeight?,
        fontStyle: FontStyle?,
    ): MathSingleGlyph? = null

    /** 准备达到最小高度的纵向变体／拼装；无法达到时返回 null。 */
    fun stretchVertical(codePoint: Int, fontSizePx: Float, minimumHeightPx: Float): MathGlyphLayout? = null

    /** 真实横向变体／拼装及其 advance、墨迹与附着点；不支持时保留既有自绘回退。 */
    fun stretchHorizontal(codePoint: Int, fontSizePx: Float, minimumWidthPx: Float): MathHorizontalGlyphLayout? = null

    /** 展示模式大算子最小高度；仅在已提供字形变体后端时使用。 */
    fun displayOperatorMinHeight(fontSizePx: Float): Float = fontSizePx

    /** 相对正文字号的比例；0 为正文，1 为 script，2 及以上为 scriptScript。 */
    fun scriptScaleFactor(scriptLevel: Int): Float = when {
        scriptLevel <= 0 -> 1f
        scriptLevel == 1 -> 0.7f
        else -> 0.5f
    }

    fun axisHeight(fontSizePx: Float): Float
    fun fractionRuleThickness(fontSizePx: Float): Float
    fun fractionNumeratorDisplayGap(fontSizePx: Float): Float
    fun fractionNumeratorGap(fontSizePx: Float): Float
    fun fractionDenominatorDisplayGap(fontSizePx: Float): Float
    fun fractionDenominatorGap(fontSizePx: Float): Float
    fun fractionNumeratorShiftUp(fontSizePx: Float, displayStyle: Boolean, hasRule: Boolean): Float
    fun fractionDenominatorShiftDown(fontSizePx: Float, displayStyle: Boolean): Float
    fun fractionDenominatorShiftDown(fontSizePx: Float, displayStyle: Boolean, hasRule: Boolean): Float =
        fractionDenominatorShiftDown(fontSizePx, displayStyle)
    /** 无横线分式／二项式的最小上下间隙。 */
    fun stackGapMin(fontSizePx: Float, displayStyle: Boolean): Float =
        fractionRuleThickness(fontSizePx) * if (displayStyle) 7f else 3f
    fun superscriptShiftUp(fontSizePx: Float): Float
    fun superscriptShiftUp(fontSizePx: Float, displayStyle: Boolean, crampedStyle: Boolean): Float =
        superscriptShiftUp(fontSizePx)
    fun subscriptShiftDown(fontSizePx: Float): Float
    fun subscriptShiftDown(fontSizePx: Float, hasSuperscript: Boolean): Float =
        subscriptShiftDown(fontSizePx)
    fun superscriptDrop(fontSizePx: Float): Float = 0f
    fun subscriptDrop(fontSizePx: Float): Float = 0f
    /** TeX 默认度量按脚本字号；OpenType MATH 的 drop 常量属于基底字体。 */
    fun superscriptDrop(baseFontSizePx: Float, scriptFontSizePx: Float): Float = superscriptDrop(scriptFontSizePx)
    fun subscriptDrop(baseFontSizePx: Float, scriptFontSizePx: Float): Float = subscriptDrop(scriptFontSizePx)
    fun xHeight(fontSizePx: Float): Float
    fun spaceAfterScript(fontSizePx: Float): Float = fontSizePx * 0.05f
    fun subSuperscriptGapMin(fontSizePx: Float): Float
    fun radicalDisplayVerticalGap(fontSizePx: Float): Float
    fun radicalVerticalGap(fontSizePx: Float): Float
    fun radicalRuleThickness(fontSizePx: Float): Float
    /** null 保留既有根指数布局；仅有根指数时使用。 */
    fun radicalDegreeMetrics(fontSizePx: Float): RadicalDegreeMetrics? = null
    fun upperLimitGap(fontSizePx: Float, limitDepthPx: Float): Float
    fun lowerLimitGap(fontSizePx: Float, limitHeightPx: Float): Float
    fun italicCorrection(glyphChar: String, fontSizePx: Float): Float
    fun topAccentAttachment(
        glyphChar: String,
        fontSizePx: Float,
        glyphAdvancePx: Float
    ): Float
    fun fontFamilyFor(role: MathFontRole): FontFamily
    fun fontBytes(role: MathFontRole): ByteArray?
}

/** 展示算子的可选字形能力：目标高度不可达时仍可使用字体已有的较大变体。 */
interface MathDisplayOperatorProvider {
    fun prepareDisplayOperator(codePoint: Int, fontSizePx: Float, preferredHeightPx: Float): MathGlyphLayout?
}

/**
 * 根指数度量。
 * @param bottomRaiseRatio 指数底边相对根号底边提升的比例，以实际根号字形高度为基准。
 * @param kernBeforePx 指数之前的水平间距，可为负。
 * @param kernAfterPx 指数与根号之间的水平间距，可为负。
 */
data class RadicalDegreeMetrics(
    val bottomRaiseRatio: Float,
    val kernBeforePx: Float,
    val kernAfterPx: Float,
)

/** 数学字体的排版角色；具体字体映射由 provider 提供。 */
enum class MathFontRole {
    ROMAN,
    MATH_ITALIC,
    BLACKBOARD_BOLD,
    CALLIGRAPHIC,
    FRAKTUR,
    SCRIPT,
    SANS_SERIF,
    MONOSPACE,
    LARGE_OPERATOR,
    DELIMITER,
}
