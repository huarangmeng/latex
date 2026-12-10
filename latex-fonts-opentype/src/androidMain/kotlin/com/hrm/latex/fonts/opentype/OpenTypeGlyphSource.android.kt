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

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun
import java.io.File
import java.nio.ByteBuffer

@Composable
internal actual fun rememberPlatformOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? {
    val cacheDirectory = LocalContext.current.cacheDir
    return remember(font, cacheDirectory) { createAndroidOpenTypeGlyphSource(font, cacheDirectory) }
}

internal actual fun createOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? =
    createAndroidOpenTypeGlyphSource(font, null)

internal fun createAndroidOpenTypeGlyphSource(font: OpenTypeMathFont, cacheDirectory: File?): OpenTypeGlyphSource? = try {
    if (Build.VERSION.SDK_INT < 29 && cacheDirectory == null) null else {
        val bytes = font.copyFontBytes()
        val glyphTypeface = loadTypeface(createGlyphAccessFont(bytes), cacheDirectory)
        val textTypeface = loadTypeface(bytes, cacheDirectory)
        AndroidOpenTypeGlyphSource(font, glyphTypeface, textTypeface)
    }
} catch (_: Exception) {
    // 元数据可读不等于平台可加载轮廓；失败时由宿主选择字体回退。
    null
}

private fun loadTypeface(bytes: ByteArray, cacheDirectory: File?): Typeface {
    if (Build.VERSION.SDK_INT >= 29) {
        val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes)
        buffer.rewind()
        val font = Font.Builder(buffer).build()
        return Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build()).build()
    }
    val file = File.createTempFile("latex-math-", ".otf", requireNotNull(cacheDirectory))
    return try {
        file.writeBytes(bytes)
        Typeface.createFromFile(file)
    } finally {
        file.delete()
    }
}

private class AndroidOpenTypeGlyphSource(
    override val font: OpenTypeMathFont,
    private var glyphTypeface: Typeface?,
    private var textTypeface: Typeface?,
) : OpenTypeGlyphSource, OpenTypeMathRunSource {
    private val glyphs = LinkedHashMap<Pair<Int, Float>, OpenTypeGlyph>()
    private val runs = LinkedHashMap<Pair<String, Float>, PreparedMathRun>()
    private var closed = false

    @Synchronized
    override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? {
        require(glyphId in 0 until font.glyphCount) { "Glyph ID outside this font" }
        require(fontSizePx.isFinite() && fontSizePx > 0f) { "Expected a finite positive font size" }
        if (closed || glyphId == 0) return null
        val key = glyphId to fontSizePx
        glyphs[key]?.let { return it }
        val paint = paint(requireNotNull(glyphTypeface), fontSizePx)
        val alias = String(Character.toChars(glyphAccessCodePoint(glyphId)))
        if (!paint.hasGlyph(alias)) return null
        val nativePath = Path()
        paint.getTextPath(alias, 0, alias.length, 0f, 0f, nativePath)
        if (nativePath.isEmpty) return null
        val advance = paint.getRunAdvance(alias, 0, alias.length, 0, alias.length, false, alias.length)
        val bounds = nativePath.inkBounds()
        if (!advance.isFinite() || advance < 0f || !bounds.isFinite()) return null
        val path = nativePath.asComposePath()
        val glyph = OpenTypeGlyph(advance, bounds) { color, x, y ->
            translate(left = x, top = y) { drawPath(path, color) }
        }
        if (glyphs.size >= CACHE_LIMIT) glyphs.remove(glyphs.keys.first())
        glyphs[key] = glyph
        return glyph
    }

    @Synchronized
    override fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph? {
        if (closed || !fontSizePx.isFinite() || fontSizePx <= 0f || !isSupportedMathRun(text)) return null
        val scalar = lastCodePointOrNull(text) ?: return null
        if (text.length != (if (scalar > 0xffff) 2 else 1)) return null
        val id = font.glyphId(scalar).takeIf { it != 0 } ?: return null
        val glyph = glyph(id, fontSizePx) ?: return null
        val scale = fontSizePx / font.unitsPerEm
        // 这里绘制的是内部别名明确指向的 gid，不声称它是 Compose shaping 的输出。
        return MathSingleGlyph(
            advancePx = glyph.advancePx,
            inkBoundsPx = glyph.inkBounds,
            italicCorrectionPx = font.italicCorrection(id) * scale,
            topAccentAttachmentPx = font.topAccentAttachment(id)?.times(scale) ?: glyph.advancePx / 2f,
            kern = { corner, height -> font.mathKern(id, corner, height / scale) * scale },
        ) { color, x, y -> glyph.draw(this, color, x, y) }
    }

    @Synchronized
    override fun prepareMathRun(text: String, fontSizePx: Float): PreparedMathRun? {
        if (closed || !fontSizePx.isFinite() || fontSizePx <= 0f || !isSupportedMathRun(text)) return null
        val key = text to fontSizePx
        runs[key]?.let { return it }
        var index = 0
        while (index < text.length) {
            val scalar = Character.codePointAt(text, index)
            if (font.glyphId(scalar) == 0) return null
            index += Character.charCount(scalar)
        }
        val scalar = lastCodePointOrNull(text) ?: return null
        val single = if (text.length == (if (scalar > 0xffff) 2 else 1)) prepareSingleGlyph(text, fontSizePx) else null
        val run = if (single != null) {
            PreparedMathRun(single.advancePx, single.inkBoundsPx, single.italicCorrectionPx, single) { color, x, y ->
                single.draw(this, color, x, y)
            }
        } else {
            val paint = paint(requireNotNull(textTypeface), fontSizePx)
            val nativePath = Path()
            paint.getTextPath(text, 0, text.length, 0f, 0f, nativePath)
            val advance = paint.getRunAdvance(text, 0, text.length, 0, text.length, false, text.length)
            val bounds = nativePath.inkBounds()
            if (!advance.isFinite() || advance < 0f || !bounds.isFinite()) return null
            val path = nativePath.asComposePath()
            // 完整数学 run 保留平台的 kerning/连字；未知实际 gid 时不附加猜测的 MathKern。
            PreparedMathRun(advance, bounds) { color, x, y ->
                translate(left = x, top = y) { drawPath(path, color) }
            }
        }
        if (runs.size >= CACHE_LIMIT) runs.remove(runs.keys.first())
        runs[key] = run
        return run
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        glyphs.clear()
        runs.clear()
        glyphTypeface = null
        textTypeface = null
    }

    private fun paint(typeface: Typeface, fontSizePx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = fontSizePx
        isSubpixelText = true
    }

    private fun Path.inkBounds(): Rect {
        if (isEmpty) return Rect.Zero
        val bounds = RectF()
        computeBounds(bounds, true)
        return Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    }

    private fun Rect.isFinite() = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
        width >= 0f && height >= 0f

    private companion object {
        const val CACHE_LIMIT = 128
    }
}
