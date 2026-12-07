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

/** 数学字体度量；不依赖具体字体格式，可由可选模块提供。数值均为布局像素。 */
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

    /** 返回已准备的真实纵向变体／拼装；无字形绘制后端或无对应字形时使用既有回退。 */
    fun stretchVertical(codePoint: Int, fontSizePx: Float, minimumHeightPx: Float): MathGlyphLayout? = null

    /** 展示模式大算子最小高度；仅在已提供字形变体后端时使用。 */
    fun displayOperatorMinHeight(fontSizePx: Float): Float = fontSizePx

    fun axisHeight(fontSizePx: Float): Float
    fun fractionRuleThickness(fontSizePx: Float): Float
    fun fractionNumeratorDisplayGap(fontSizePx: Float): Float
    fun fractionNumeratorGap(fontSizePx: Float): Float
    fun fractionDenominatorDisplayGap(fontSizePx: Float): Float
    fun fractionDenominatorGap(fontSizePx: Float): Float
    fun fractionNumeratorShiftUp(fontSizePx: Float, displayStyle: Boolean, hasRule: Boolean): Float
    fun fractionDenominatorShiftDown(fontSizePx: Float, displayStyle: Boolean): Float
    fun superscriptShiftUp(fontSizePx: Float): Float
    fun superscriptShiftUp(fontSizePx: Float, displayStyle: Boolean, crampedStyle: Boolean): Float =
        superscriptShiftUp(fontSizePx)
    fun subscriptShiftDown(fontSizePx: Float): Float
    fun subscriptShiftDown(fontSizePx: Float, hasSuperscript: Boolean): Float =
        subscriptShiftDown(fontSizePx)
    fun superscriptDrop(fontSizePx: Float): Float = 0f
    fun subscriptDrop(fontSizePx: Float): Float = 0f
    fun xHeight(fontSizePx: Float): Float
    fun spaceAfterScript(fontSizePx: Float): Float = fontSizePx * 0.05f
    fun subSuperscriptGapMin(fontSizePx: Float): Float
    fun radicalDisplayVerticalGap(fontSizePx: Float): Float
    fun radicalVerticalGap(fontSizePx: Float): Float
    fun radicalRuleThickness(fontSizePx: Float): Float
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
