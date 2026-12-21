package com.hrm.latex.renderer.layout

import com.hrm.latex.parser.model.LatexNode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Compose [androidx.compose.ui.unit.Constraints] can only hold some combinations of width and height. */
class LayoutLimitsTest {

    @Test
    fun should_reject_sources_or_trees_over_the_layout_budget() {
        assertFalse(exceedsLayoutBudget(100, listOf(LatexNode.Text("x"))))
        assertTrue(exceedsLayoutBudget(100_001, listOf(LatexNode.Text("x"))))
        assertTrue(exceedsLayoutBudget(10, List(20_001) { LatexNode.Text("x") }))
    }

    @Test
    fun should_accept_sizes_compose_constraints_can_hold() {
        assertTrue(fitsComposeLayout(0f, 0f))
        assertTrue(fitsComposeLayout(100f, 100f))
        assertTrue(fitsComposeLayout(262_142f, 8_190f))
        assertTrue(fitsComposeLayout(8_190f, 262_142f))
        assertTrue(fitsComposeLayout(8_191f, 65_534f))
        assertTrue(fitsComposeLayout(65_534f, 8_191f))
        // Fractional sizes round up before the check.
        assertTrue(fitsComposeLayout(262_141.1f, 8_190f))
    }

    @Test
    fun should_reject_sizes_compose_constraints_cannot_hold() {
        assertFalse(fitsComposeLayout(Float.NaN, 10f))
        assertFalse(fitsComposeLayout(10f, Float.NaN))
        assertFalse(fitsComposeLayout(-1f, 10f))
        assertFalse(fitsComposeLayout(10f, -1f))
        assertFalse(fitsComposeLayout(Float.POSITIVE_INFINITY, 10f))
        assertFalse(fitsComposeLayout(262_143f, 10f))
        assertFalse(fitsComposeLayout(10f, 262_143f))
        assertFalse(fitsComposeLayout(262_142f, 8_191f))
        assertFalse(fitsComposeLayout(8_191f, 65_535f))
        assertFalse(fitsComposeLayout(32_768f, 32_768f))
        assertFalse(fitsComposeLayout(262_142.1f, 8_190f))
    }
}
