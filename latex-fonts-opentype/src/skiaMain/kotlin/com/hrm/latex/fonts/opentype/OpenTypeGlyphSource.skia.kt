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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import com.hrm.latex.renderer.font.MathSingleGlyph
import com.hrm.latex.renderer.font.PreparedMathRun
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.TextBlob
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface
import org.jetbrains.skia.impl.use

@Composable
internal actual fun rememberPlatformOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? =
    remember(font) { createOpenTypeGlyphSource(font) }

internal actual fun createOpenTypeGlyphSource(font: OpenTypeMathFont): OpenTypeGlyphSource? = try {
    font.withFontBytes { Data.makeFromBytes(it) }.use { data ->
        FontMgr.default.makeFromData(data)?.let { SkiaOpenTypeGlyphSource(font, it) }
    }
} catch (_: Exception) {
    // MATH 元数据有效不保证平台能够读取字体轮廓，不能在此破坏原有回退。
    null
}

private class SkiaOpenTypeGlyphSource(
    override val font: OpenTypeMathFont,
    private val typeface: Typeface,
) : OpenTypeGlyphSource, OpenTypeMathRunSource {
    // 缓存和原生字体共用一把锁，关闭时等待当前轮廓读取完成。
    private val lock = SynchronizedObject()
    private val glyphs = LinkedHashMap<Pair<Int, Float>, OpenTypeGlyph>()
    private var closed = false
    private val mathRuns = LinkedHashMap<Pair<String, Float>, PreparedMathRun>()

    override fun prepareSingleGlyph(text: String, fontSizePx: Float): MathSingleGlyph? {
        val scalar = lastCodePointOrNull(text) ?: return null
        if (text.length != if (scalar > 0xffff) 2 else 1) return null
        return prepareMathRun(text, fontSizePx)?.singleGlyph
    }

    override fun prepareMathRun(text: String, fontSizePx: Float): PreparedMathRun? = synchronized(lock) {
        if (closed || !fontSizePx.isFinite() || fontSizePx <= 0f || !isSupportedMathRun(text)) return null
        val key = text to fontSizePx
        mathRuns[key]?.let { return it }
        val prepared = try {
            Font(typeface, fontSizePx).use { nativeFont ->
                TextLine.make(text, nativeFont).use line@ { line ->
                    val ids = line.glyphs
                    val positions = line.positions
                    val advance = line.width
                    if (ids.size !in 1..MAX_MATH_RUN_GLYPHS || positions.size != ids.size * 2 ||
                        ids.any { (it.toInt() and 0xffff) !in 1 until font.glyphCount } ||
                        positions.any { !it.isFinite() } || !advance.isFinite() || advance < 0f
                    ) return@line null
                    val sameTypeface = line.textBlob?.use { blob ->
                        TextBlob.TextBlobIter(blob).use runs@ { runs ->
                            var offset = 0
                            while (runs.hasNext()) {
                                val run = runs.next()
                                val matches = run.typeface.use { it.uniqueId == typeface.uniqueId }
                                if (!matches || offset + run.glyphs.size > ids.size ||
                                    run.glyphs.indices.any { run.glyphs[it] != ids[offset + it] }
                                ) return@runs false
                                offset += run.glyphs.size
                            }
                            offset == ids.size
                        }
                    } ?: false
                    if (!sameTypeface) return@line null
                    val paths = ArrayList<Path>(ids.size)
                    var bounds: Rect? = null
                    for (index in ids.indices) {
                        val nativePath = nativeFont.getPath(ids[index]) ?: return@line null
                        val ink = nativePath.computeTightBounds()
                        if (ink.isEmpty) {
                            nativePath.close()
                            return@line null
                        }
                        // 强持有零拷贝路径，淘汰缓存或关闭 source 后旧布局仍能绘制。
                        paths += nativePath.asComposePath()
                        val x = positions[index * 2]
                        val y = positions[index * 2 + 1]
                        val placed = Rect(ink.left + x, ink.top + y, ink.right + x, ink.bottom + y)
                        if (!placed.left.isFinite() || !placed.top.isFinite() ||
                            !placed.right.isFinite() || !placed.bottom.isFinite()
                        ) return@line null
                        bounds = bounds?.let {
                            Rect(minOf(it.left, placed.left), minOf(it.top, placed.top),
                                maxOf(it.right, placed.right), maxOf(it.bottom, placed.bottom))
                        } ?: placed
                    }
                    val inkBounds = bounds ?: return@line null
                    val scale = fontSizePx / font.unitsPerEm
                    val id = ids.last().toInt() and 0xffff
                    val italicCorrection = font.italicCorrection(id) * scale
                    val draw: DrawScope.(Color, Float, Float) -> Unit = { color, x, y ->
                        for (index in paths.indices) {
                            translate(left = x + positions[index * 2], top = y + positions[index * 2 + 1]) {
                                drawPath(paths[index], color)
                            }
                        }
                    }
                    val scalar = lastCodePointOrNull(text)
                    // shortcut: 非零 GPOS 单 glyph 先仅提供 run，待 kern 原点转换验证后再开放。
                    val single = if (ids.size == 1 && scalar != null &&
                        text.length == (if (scalar > 0xffff) 2 else 1) && positions[0] == 0f && positions[1] == 0f
                    ) MathSingleGlyph(
                        advancePx = advance,
                        inkBoundsPx = inkBounds,
                        italicCorrectionPx = italicCorrection,
                        topAccentAttachmentPx = font.topAccentAttachment(id)?.times(scale) ?: advance / 2f,
                        kern = { corner, height -> font.mathKern(id, corner, height / scale) * scale },
                        draw = draw,
                    ) else null
                    PreparedMathRun(advance, inkBounds, italicCorrection, single, draw)
                }
            }
        } catch (_: Exception) {
            null
        } ?: return null
        if (mathRuns.size >= 128) mathRuns.remove(mathRuns.keys.first())
        mathRuns[key] = prepared
        prepared
    }

    override fun glyph(glyphId: Int, fontSizePx: Float): OpenTypeGlyph? = synchronized(lock) {
        require(glyphId in 0 until font.glyphCount) { "Glyph ID outside this font" }
        require(fontSizePx.isFinite() && fontSizePx > 0f) { "Expected a finite positive font size" }
        if (closed || glyphId == 0) return null
        val key = glyphId to fontSizePx
        glyphs[key]?.let { return it }

        val glyph = Font(typeface, fontSizePx).use { nativeFont ->
            val glyphIds = shortArrayOf(glyphId.toShort())
            val advance = nativeFont.getWidths(glyphIds).single()
            val bounds = nativeFont.getBounds(glyphIds).single()
            val nativePath = nativeFont.getPath(glyphIds[0]) ?: return@use null
            if (nativePath.isEmpty) {
                nativePath.close()
                return@use null
            }
            // 零拷贝包装强持有原生 Path；不能提前 close，旧布局仍可能在缓存淘汰后重绘。
            val path = nativePath.asComposePath()
            OpenTypeGlyph(
                advancePx = advance,
                inkBounds = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom),
            ) { color, x, y ->
                translate(left = x, top = y) { drawPath(path, color) }
            }
        } ?: return null

        if (glyphs.size >= 128) glyphs.remove(glyphs.keys.first())
        glyphs[key] = glyph
        glyph
    }

    override fun close() = synchronized(lock) {
        if (closed) return@synchronized
        closed = true
        glyphs.clear()
        mathRuns.clear()
        typeface.close()
    }
}
