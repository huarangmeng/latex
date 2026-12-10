// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.parser.component

import com.hrm.latex.parser.ParseDiagnostic
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.DiagramConnector.Kind
import com.hrm.latex.parser.model.SourceRange
import com.hrm.latex.parser.tokenizer.LatexToken
import com.hrm.latex.parser.tokenizer.inheritExpansion

internal class CommutativeDiagramParser(private val context: LatexParserContext) {
    private val stream get() = context.tokenStream

    fun parse(): LatexNode.CommutativeDiagram {
        val rows = mutableListOf<List<LatexNode>>()
        stream.skipWhitespace()
        while (!stream.isEOF() && !stream.peek().endsDiagram()) {
            rows.add(parseRow(verticalRow = rows.size % 2 == 1))
            if (!stream.peek().endsDiagramRow()) break
            stream.advance()
            stream.skipWhitespace()
        }
        return LatexNode.CommutativeDiagram(rows)
    }

    private fun parseRow(verticalRow: Boolean): List<LatexNode> {
        val row = mutableListOf<LatexNode>()
        var trailingGap = false
        var needsObject = false
        while (true) {
            context.pushScope()
            try {
                val content = readPart()
                val marker = consume('@')
                if (marker == null) {
                    if (stream.peek() is LatexToken.Ampersand) {
                        row.add(content ?: LatexNode.Group(emptyList()))
                        stream.advance()
                        trailingGap = false
                        needsObject = true
                        continue
                    }
                    if (content != null || needsObject) row.add(content ?: LatexNode.Group(emptyList()))
                    else if (trailingGap) row.removeAt(row.lastIndex)
                    return row
                }

                val (edge, vertical) = readConnector(marker.range, verticalRow)
                if (vertical) {
                    // Vertical edges occupy the current object's column and skip the horizontal slot.
                    row.add(if (content == null) edge else LatexNode.Group(
                        content.children + edge, SourceRange(content.sourceRange!!.start, edge.sourceRange!!.end),
                    ))
                    row.add(LatexNode.Group(emptyList()))
                    trailingGap = true
                    needsObject = false
                } else {
                    row.add(content ?: LatexNode.Group(emptyList()))
                    row.add(edge)
                    trailingGap = false
                    needsObject = true
                }
            } finally {
                context.popScope()
            }
        }
    }

    private fun readConnector(mark: SourceRange, verticalRow: Boolean): Pair<LatexNode, Boolean> {
        val token = stream.peek()
        val delimiter = (token as? LatexToken.Text)?.takeUnless { it.literal }?.content?.firstOrNull()
        val kind = when (delimiter) {
            '>', ')' -> Kind.RIGHT
            '<', '(' -> Kind.LEFT
            'A' -> Kind.UP
            'V' -> Kind.DOWN
            '=' -> Kind.HORIZONTAL_EQUAL
            '|' -> Kind.VERTICAL_EQUAL
            '.' -> Kind.NONE
            else -> if (token is LatexToken.Command && token.name in listOf("vert", "|")) Kind.VERTICAL_EQUAL else null
        }
        if (kind == null) return error(mark, "Expected a CD connector after @") to verticalRow
        if (delimiter != null) consume(delimiter) else stream.advance()
        val vertical = kind == Kind.UP || kind == Kind.DOWN || kind == Kind.VERTICAL_EQUAL ||
            kind == Kind.NONE && verticalRow
        val minWidth = context.lengths["minCDarrowwidth"] ?: "2.5pc"
        val hasLabels = kind == Kind.LEFT || kind == Kind.RIGHT || kind == Kind.UP || kind == Kind.DOWN
        val first = if (hasLabels) readLabel(checkNotNull(delimiter)) else null
        if (hasLabels && consume(checkNotNull(delimiter)) == null) {
            return error(stream.rangeFrom(mark.start), "Missing '$delimiter' after the first CD label", first) to vertical
        }
        val second = if (hasLabels) readLabel(checkNotNull(delimiter)) else null
        if (hasLabels && consume(checkNotNull(delimiter)) == null) {
            return error(stream.rangeFrom(mark.start), "Missing '$delimiter' after the second CD label", first, second) to vertical
        }
        return LatexNode.DiagramConnector(kind, first, second, minWidth, stream.rangeFrom(mark.start)) to vertical
    }

    private fun readLabel(delimiter: Char): LatexNode.Group? {
        context.pushScope()
        return try { readPart(delimiter) } finally { context.popScope() }
    }

    private fun readPart(delimiter: Char? = null): LatexNode.Group? {
        stream.skipWhitespace()
        val start = stream.currentSourceOffset()
        val content = context.parseNestedMathList { token ->
            token.endsDiagram() || token.endsDiagramRow() || token is LatexToken.Ampersand ||
                splitAtSeparator(token, delimiter)
        }.dropLastWhile { it is LatexNode.Space && it.type == LatexNode.Space.SpaceType.SOURCE }
        if (content.isEmpty()) return null
        return LatexNode.Group(content, SourceRange(start, content.last().sourceRange?.end?.coerceAtLeast(start)
            ?: stream.previousEndOffset().coerceAtLeast(start)))
    }

    private fun splitAtSeparator(token: LatexToken?, delimiter: Char?): Boolean {
        if (token !is LatexToken.Text || token.literal) return false
        val separator = token.content.indexOfFirst { it == '@' || it == delimiter }
        if (separator <= 0) return separator == 0
        val boundary = (token.range.start + separator).coerceAtMost(token.range.end)
        stream.replaceHead(listOf(
            token.copy(content = token.content.substring(0, separator), range = SourceRange(token.range.start, boundary)).inheritExpansion(token),
            token.copy(content = token.content.substring(separator), range = SourceRange(boundary, token.range.end)).inheritExpansion(token),
        ))
        return false
    }

    private fun consume(character: Char): LatexToken.Text? {
        val token = stream.peek() as? LatexToken.Text ?: return null
        if (token.literal || token.content.firstOrNull() != character) return null
        return stream.consumeTextPrefix(token, 1)
    }

    private fun error(range: SourceRange, message: String, vararg recovered: LatexNode?): LatexNode.Error {
        if (stream.isEOF()) stream.peekRequiredToken()
        context.diagnostics.add(ParseDiagnostic(range, message, ParseDiagnostic.Severity.ERROR, ParseDiagnostic.Category.INVALID_ARGUMENT))
        return LatexNode.Error(message, recovered.filterNotNull(), range)
    }

    private fun LatexToken?.endsDiagram(): Boolean = isScopeCloser() || this is LatexToken.MathShift

    private fun LatexToken?.endsDiagramRow(): Boolean = this is LatexToken.NewLine ||
        this is LatexToken.Command && (name == "cr" || name == "newline")
}
