// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.demo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hrm.latex.parser.IncrementalLatexParser
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.SourceRange
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Deep formulas on an Android runtime, whose debuggable frames are much larger than the JVM's. */
@RunWith(AndroidJUnit4::class)
class DeepFormulaInstrumentationTest {

    /**
     * The deepest group nesting the parser accepts overflows a debuggable app's default thread
     * stack, which is what the Dispatchers.Default threads that Latex() parses on get. The parse
     * then shows the source as an error, as a formula nested too deep does, instead of throwing or
     * showing nothing. Where the stack holds the parse, it is the ordinary tree.
     */
    @Test
    fun parserShowsTheSourceOfAParseThatOverflowsTheStackAsAnError() {
        val formula = "{".repeat(DEEPEST_ACCEPTED_GROUPS) + "x" + "}".repeat(DEEPEST_ACCEPTED_GROUPS)
        var escaped: Throwable? = null
        var document: LatexNode.Document? = null
        runOnThread(stackSize = 0) {
            try {
                document = previewOf(formula)
            } catch (error: Throwable) {
                escaped = error
            }
        }
        assertNull(escaped)

        val error = document?.children?.singleOrNull() as? LatexNode.Error
        if (error == null) {
            var parsed: LatexNode.Document? = null
            runOnThread(LARGE_STACK_BYTES) { parsed = previewOf(formula) }
            assertEquals(parsed, document)
        } else {
            assertEquals(listOf(LatexNode.TextMode(formula, sourceRange = SourceRange(0, formula.length))), error.recovered)
        }
    }

    private fun previewOf(formula: String): LatexNode.Document =
        IncrementalLatexParser(IncrementalLatexParser.PreviewMode.PROGRESSIVE).apply { setInput(formula) }.getPreviewDocument()

    /** Runs [block] on a new thread with [stackSize] bytes of stack, or the default stack for 0. */
    private fun runOnThread(stackSize: Long, block: () -> Unit) {
        val thread = Thread(null, { block() }, "parse", stackSize)
        thread.start()
        thread.join()
    }

    private companion object {
        const val DEEPEST_ACCEPTED_GROUPS = 126
        const val LARGE_STACK_BYTES = 64L shl 20
    }
}
