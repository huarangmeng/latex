package com.hrm.latex.renderer.layout

import com.hrm.latex.renderer.layout.measurer.calculateInkAccentVerticalPlacement
import com.hrm.latex.renderer.layout.measurer.calculateKaTeXAccentVerticalPlacement
import kotlin.test.Test
import kotlin.test.assertEquals

class AccentPlacementTest {
    @Test
    fun customAccentInkStaysAboveTheBaseAndPreservesItsBaseline() {
        val placement = calculateInkAccentVerticalPlacement(
            baseHeight = 20f, baseBaseline = 16f, accentInkHeight = 5f, gap = 1f
        )
        assertEquals(6f, placement.contentY)
        assertEquals(0f, placement.accentY)
        assertEquals(22f, placement.baseline)
        assertEquals(26f, placement.totalHeight)
        assertEquals(1f, placement.contentY - (placement.accentY + 5f))
    }

    @Test
    fun hatUsesKaTeXNegativeClearanceInsteadOfPositiveGap() {
        val placement = calculateKaTeXAccentVerticalPlacement(
            baseHeight = 0.43056f,
            baseDepth = 0f,
            accentHeight = 0.69444f,
            accentDepth = 0f,
            xHeight = 0.431f
        )

        assertEquals(0.69444f, placement.totalHeight, 0.00001f)
        assertEquals(0.69444f, placement.baseline, 0.00001f)
        assertEquals(0.26388f, placement.contentY, 0.00001f)
        assertEquals(0f, placement.accentY, 0.00001f)
    }
}
