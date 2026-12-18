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
        "数学字母与混合粗斜体" to """x+h+\alpha+\Gamma+\mathrm{ABC}+\mathbf{x1}+\mathit{x1}""",
        "Right-side MathKern (font-dependent)" to """V_A+V_A^z+V^z_A+z^A+V^{z_A}+\omega^f""",
        "分式与嵌套上下标" to """\frac{x_i^2+\alpha}{1+\frac{1}{n}}+x^{y^z}+\sum_{i=1}^{n}a_i""",
        "根指数与无横线分式" to """\sqrt[123]{\frac{1}{x}}+\binom{n}{k}""",
        "极限与积分" to """\lim_{n\to\infty}a_n+\int_0^1 x^2\,dx=\frac{1}{3}""",
        "重音定位与正体底字" to """\hat{x}+\hat{\Gamma}+\vec{\Gamma}+\overline{AB}""",
        "模参数保留数学布局" to """x\pmod{x}+a\pod{\frac{b}{c}}""",
        "纵向变体与拼装" to """\left(\frac{1}{1+\frac{1}{1+\frac{1}{1+x}}}\right)""",
        "Wide accents: variants and fallback" to """\widehat{x}+\widehat{xy}+\widehat{a+b+c+d+e}""",
        "Wide tilde: finite variants and vector fallback" to """\widetilde{x}+\widetilde{xy}+\widetilde{xyz}+\widetilde{a+b+c+d+e}""",
        "Horizontal braces: variants and assembly" to """\overbrace{xy}^{n}+\underbrace{a+b+c+d+e+f}_{m}""",
        "Simple labelled arrows" to """A\xrightarrow[below]{long label}B\xleftarrow{back}C""",
        "Text and display operators" to """{\textstyle\sum_{i=1}^{n}i}\qquad{\displaystyle\sum_{i=1}^{n}i}""",
        "AMS commutative diagram" to """\begin{CD}A @>f>g> B \\ @VaVbV @AcAdA \\ C @= D\end{CD}"""
    )
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (glyphs == null) "OpenType metrics; existing glyph fallback on this platform" else "OpenType metrics and vertical/horizontal glyph assembly (draft)")
        examples.forEach { (title, latex) ->
            Text(title)
            Latex(latex, config = config)
        }
    }
}
