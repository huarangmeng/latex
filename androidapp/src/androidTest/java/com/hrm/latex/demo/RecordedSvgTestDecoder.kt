// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.util.Xml
import androidx.core.graphics.PathParser
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/** Test-only decoder for the recorder's flat path/line/rect output; unknown elements fail closed. */
internal fun rasterizeRecordedSvg(svg: String, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val xml = Xml.newPullParser().apply { setInput(StringReader(svg)) }
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType != XmlPullParser.START_TAG || xml.name == "svg") continue
        fun attr(name: String): String? = xml.getAttributeValue(null, name)
        fun number(name: String, fallback: Float = 0f) = attr(name)?.toFloat() ?: fallback
        val path = when (xml.name) {
            "path" -> requireNotNull(PathParser.createPathFromPathData(requireNotNull(attr("d"))))
            "line" -> Path().apply { moveTo(number("x1"), number("y1")); lineTo(number("x2"), number("y2")) }
            "rect" -> Path().apply {
                addRect(number("x"), number("y"), number("x") + number("width"),
                    number("y") + number("height"), Path.Direction.CW)
            }
            else -> error("Unexpected SVG test element: ${xml.name}; do not silently omit ink")
        }
        if (attr("fill-rule") == "evenodd") path.fillType = Path.FillType.EVEN_ODD
        canvas.save()
        attr("transform")?.let { transform ->
            require(transform.startsWith("matrix(") && transform.endsWith(")"))
            val values = transform.removePrefix("matrix(").removeSuffix(")").split(Regex("[ ,]+")).map(String::toFloat)
            require(values.size == 6)
            canvas.concat(Matrix().apply {
                setValues(floatArrayOf(values[0], values[2], values[4], values[1], values[3], values[5], 0f, 0f, 1f))
            })
        }
        fun paint(style: Paint.Style, color: String, opacity: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = style
            this.color = Color.parseColor(color)
            alpha = (opacity * 255f).toInt().coerceIn(0, 255)
            strokeWidth = number("stroke-width", 1f)
            strokeMiter = number("stroke-miterlimit", 4f)
            strokeCap = Paint.Cap.valueOf((attr("stroke-linecap") ?: "butt").uppercase())
            strokeJoin = Paint.Join.valueOf((attr("stroke-linejoin") ?: "miter").uppercase())
        }
        val fill = attr("fill") ?: "#000000"
        if (fill != "none") canvas.drawPath(path, paint(Paint.Style.FILL, fill, number("fill-opacity", 1f)))
        attr("stroke")?.takeIf { it != "none" }?.let { stroke ->
            canvas.drawPath(path, paint(Paint.Style.STROKE, stroke, number("stroke-opacity", 1f)))
        }
        canvas.restore()
    }
    return bitmap
}
