package com.hrm.latex.renderer.font

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.hrm.latex.base.log.HLog
import java.io.File

internal actual fun fontFromBytes(
    identity: String,
    bytes: ByteArray,
    weight: FontWeight,
    style: FontStyle,
): Font = MemoryFont(identity, bytes, weight, style)

internal actual fun Font.matchesKatexResource(bytes: ByteArray): Boolean =
    this is MemoryFont && this.bytes.contentEquals(bytes)

private class MemoryFont(
    private val identity: String,
    val bytes: ByteArray,
    override val weight: FontWeight,
    override val style: FontStyle,
) : AndroidFont(FontLoadingStrategy.Blocking, MemoryFontLoader, FontVariation.Settings()) {
    private var attempted = false
    private var typeface: Typeface? = null

    // Compose 可能从多个解析器请求同一字体，平台字体对象也只创建一次。
    @Synchronized
    fun load(context: Context): Typeface {
        if (!attempted) {
            attempted = true
            typeface = try {
                val file = File.createTempFile("latex-font-", ".ttf", context.cacheDir)
                try {
                    file.writeBytes(bytes)
                    if (Build.VERSION.SDK_INT >= 26) {
                        Typeface.Builder(file)
                            .setWeight(weight.weight)
                            .setItalic(style == FontStyle.Italic)
                            .build()
                    } else {
                        Typeface.createFromFile(file)
                    }
                } finally {
                    file.delete()
                }
            } catch (failure: Exception) {
                HLog.e("LatexFonts", "无法创建字体 $identity", failure)
                null
            }
        }
        return typeface ?: Typeface.DEFAULT
    }
}

private object MemoryFontLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? =
        (font as MemoryFont).load(context)

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? =
        loadBlocking(context, font)
}
