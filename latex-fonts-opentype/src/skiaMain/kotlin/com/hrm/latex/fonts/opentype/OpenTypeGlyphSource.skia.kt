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

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.translate
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Typeface
import org.jetbrains.skia.impl.use

internal actual fun createOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? = try {
    Data.makeFromBytes(font.copyFontBytes()).use { data ->
        FontMgr.default.makeFromData(data)?.let { SkiaOpenTypeGlyphSource(font, it) }
    }
} catch (_: Exception) {
    // MATH 元数据有效不保证平台能够读取字体轮廓，不能在此破坏原有回退。
    null
}

private class SkiaOpenTypeGlyphSource(
    override val font: OpenTypeMathFont,
    private val typeface: Typeface,
) : OpenTypeGlyphSource {
    private val glyphs = LinkedHashMap<Pair<Int, Float>, OpenTypeGlyph>()
    private var closed = false

    override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? {
        require(glyphId in 0 until font.glyphCount) { "Glyph ID outside this font" }
        require(fontSizePx.isFinite() && fontSizePx > 0f) { "Expected a finite positive font size" }
        if (closed) return null
        val key = glyphId to fontSizePx
        glyphs[key]?.let { return it }

        val glyph = Font(typeface, fontSizePx).use { nativeFont ->
            val glyphIds = shortArrayOf(glyphId.toShort())
            val advance = nativeFont.getWidths(glyphIds).single()
            val bounds = nativeFont.getBounds(glyphIds).single()
            val nativePath = nativeFont.getPath(glyphIds[0]) ?: return@use null
            // 复制后只保留 Compose Path，避免原生 Font/Path 关闭后闭包仍引用它们。
            val path = nativePath.use {
                val outline = it.asComposePath()
                Path().apply {
                    fillType = outline.fillType
                    addPath(outline)
                }
            }
            OpenTypeGlyph(
                advancePx = advance,
                inkBounds = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom),
            ) { color, x, y ->
                translate(left = x, top = y) { drawPath(path, color) }
            }
        } ?: return null

        if (glyphs.size >= 128) glyphs.remove(glyphs.keys.first())
        glyphs[key] = glyph
        return glyph
    }

    override fun close() {
        if (closed) return
        closed = true
        glyphs.clear()
        typeface.close()
    }
}
