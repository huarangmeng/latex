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

package com.hrm.latex.renderer.utils

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path

/**
 * 字形精确墨水边界。
 *
 * 由平台原生 API 测量得到，表示字形实际绘制像素的精确矩形区域。
 * 所有值均为像素 (px) 单位。
 *
 * 坐标系以 baseline 为 y=0 原点：
 * - ascentPx > 0 表示 baseline 以上的墨水高度
 * - descentPx > 0 表示 baseline 以下的墨水高度
 * - inkHeight = ascentPx + descentPx
 *
 * @property ascentPx baseline 以上的墨水高度（正值，向上为正）
 * @property descentPx baseline 以下的墨水高度（正值，向下为正）
 * @property inkWidth 墨水区域宽度
 * @property inkHeight 墨水区域总高度 = ascentPx + descentPx
 */
class GlyphBounds(
    val ascentPx: Float,
    val descentPx: Float,
    val inkWidth: Float,
    /** Signed outline bounds relative to the baseline; accents can sit entirely above it. */
    val inkTopPx: Float,
    val inkBottomPx: Float
) {
    constructor(ascentPx: Float, descentPx: Float, inkWidth: Float) :
        this(ascentPx, descentPx, inkWidth, -ascentPx, descentPx)

    val inkHeight: Float get() = ascentPx + descentPx

    internal var outline: BundledGlyphOutline? = null
}

/** 同一个可信字体的轮廓、墨迹边界及基线原点；测量后直接绘制该轮廓。 */
internal class BundledGlyphOutline(val path: Path, val bounds: Rect, val advance: Float)

internal expect fun prepareBundledGlyphOutline(text: String, fontSizePx: Float, fontBytes: ByteArray): BundledGlyphOutline?

/**
 * 使用平台原生 API 测量字形的精确墨水边界。
 *
 * 各平台实现：
 * - Android: android.graphics.Paint.getTextBounds() + Typeface.createFromAsset()
 * - JVM: org.jetbrains.skia.Font.measureText() + Typeface.makeFromData()
 * - iOS/macOS: org.jetbrains.skia.Font (Compose Native 底层也是 Skia)
 * - JS/WASM: org.jetbrains.skia.Font (Compose for Web 底层也是 Skia)
 *
 * @param text 要测量的文本（通常是单个字符或运算符符号）
 * @param fontSizePx 字号大小，像素单位
 * @param fontBytes KaTeX TTF 字体文件的字节数据，使用期间须保持不变；原生字体按数组身份复用
 * @param fontWeightValue 字重值 (100-900)，默认 400 (Normal)
 * @return 精确的墨水边界；测量失败或 Skia 原字体含缺字 glyph 0 时返回 null，
 *   调用方必须保留 Compose 实际 TextLayoutResult 的边界，不能用 .notdef 边界裁剪 fallback 字形。
 */
expect fun measureGlyphBounds(
    text: String,
    fontSizePx: Float,
    fontBytes: ByteArray,
    fontWeightValue: Int = 400
): GlyphBounds?

/** Skia's glyph lookup can crash the process on an unpaired UTF-16 surrogate (FreeType does); skip measuring it. */
internal fun String.hasLoneSurrogate(): Boolean {
    var index = 0
    while (index < length) {
        val char = this[index++]
        if (char.isLowSurrogate()) return true
        if (char.isHighSurrogate() && (index == length || !this[index++].isLowSurrogate())) return true
    }
    return false
}
