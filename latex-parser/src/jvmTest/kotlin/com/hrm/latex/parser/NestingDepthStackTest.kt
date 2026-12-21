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

package com.hrm.latex.parser

import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.SourceRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Parsing at the recursion cap on a small thread stack, the case [NestingDepthTest] cannot set up in common code. */
class NestingDepthStackTest {

    @Test
    fun parserReturnsAnErrorDocumentWhenAnAcceptedFormulaOverflowsTheStack() {
        val input = "{".repeat(126) + "x" + "}".repeat(126)
        // Load parser classes on the main stack before trimming the worker stack.
        LatexParser().parse("x")
        var result: Result<Pair<LatexNode.Document, ParseResult>>? = null
        val parse = {
            val document = LatexParser().parse(input)
            document to LatexParser().parseWithDiagnostics(input)
        }
        val thread = Thread(null, { result = runCatching(parse) }, "small-stack", 128L * 1024)
        thread.start()
        thread.join()
        val (document, diagnostics) = result!!.getOrThrow()
        val error = assertIs<LatexNode.Error>(document.children.single())
        assertEquals(listOf(LatexNode.TextMode(input, sourceRange = SourceRange(0, input.length))), error.recovered)
        assertTrue(diagnostics.errors.any { it.message == UNFINISHED_PARSE_MESSAGE })
    }

    @Test
    fun should_reject_nested_scripts_on_a_512_KiB_stack_whole_and_streamed() {
        for (open in listOf("x^{", "x_{")) {
            val input = open.repeat(300) + "x" + "}".repeat(300)
            var result: Result<LatexNode.Document>? = null
            val parse = {
                LatexParser().parse(input)
                IncrementalLatexParser().apply { input.chunked(7).forEach(::append) }.getCurrentDocument()
            }
            val thread = Thread(null, { result = runCatching(parse) }, "small-stack", 512L * 1024)
            thread.start()
            thread.join()
            assertIs<LatexNode.Error>(result!!.getOrThrow().children.single(), open)
        }
    }
}
