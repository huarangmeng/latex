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


package com.hrm.latex.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.hrm.latex.fonts.opentype.OpenTypeMathFont
import com.hrm.latex.fonts.opentype.rememberOpenTypeGlyphSource
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexFontFamilies

/** Host supplies the same authorized font as bytes and FontFamily; no font is bundled or downloaded. */
@Composable
fun OpenTypeMathPreview(
    fontBytes: ByteArray,
    fontFamily: FontFamily,
    fallback: LatexFontFamilies,
    modifier: Modifier = Modifier
) {
    val font = remember(fontBytes) { OpenTypeMathFont(fontBytes) }
    val glyphs = rememberOpenTypeGlyphSource(font)
    val config = remember(font, fontFamily, fallback, glyphs) {
        LatexConfig(
            fontFamilies = font.fontFamilies(fontFamily, fallback),
            mathFontProvider = font.provider(fontFamily, fallback, glyphs)
        )
    }
    val examples = listOf(
        "Math alphabet and upright text" to """x+h+\alpha+\Gamma+\mathrm{ABC}+\mathbf{x}+\mathit{x}""",
        "Fractions and scripts" to """\frac{x_i^2+\alpha}{1+\frac{1}{n}}+\sum_{i=1}^{n}a_i""",
        "Limits and integral" to """\lim_{n\to\infty}a_n+\int_0^1 x^2\,dx=\frac{1}{3}""",
        "Accent attachment" to """\hat{x}+\vec{v}+\overline{AB}""",
        "Vertical variant and assembly" to """\left(\frac{1}{1+\frac{1}{1+\frac{1}{1+x}}}\right)"""
    )
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (glyphs == null) "OpenType metrics; this platform uses the existing delimiter fallback" else "OpenType metrics and vertical glyph assembly (draft, not verified)")
        examples.forEach { (title, latex) ->
            Text(title)
            Latex(latex, config = config)
        }
    }
}
