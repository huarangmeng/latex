// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.parser.component

import com.hrm.latex.parser.ParseDiagnostic
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.DiagramConnector.Kind
import com.hrm.latex.parser.model.SourceRange
import com.hrm.latex.parser.tokenizer.LatexToken
import com.hrm.latex.parser.tokenizer.inheritExpansion

internal class CommutativeDiagramParser(
    private val context: LatexParserContext,
    private val consumeOptionalRowSpacing: () -> LatexNode.RowGap?,
) {
    private val stream get() = context.tokenStream

    fun parse(): LatexNode.CommutativeDiagram {
        val rows = mutableListOf<List<LatexNode>>()
        val rowGaps = mutableListOf<LatexNode.RowGap?>()
        stream.skipWhitespace()
        while (!stream.isEOF() && !stream.peek().endsDiagram()) {
            rows.add(parseRow(verticalRow = rows.size % 2 == 1))
            val separator = stream.peek()
            if (!separator.endsDiagramRow()) break
            stream.advance()
            stream.skipWhitespace()
            rowGaps.add(if (separator is LatexToken.NewLine) consumeOptionalRowSpacing() else null)
            stream.skipWhitespace()
        }
        return LatexNode.CommutativeDiagram(rows, rowGaps = rowGaps.take((rows.size - 1).coerceAtLeast(0)))
    }

    private fun parseRow(verticalRow: Boolean): List<LatexNode> {
        val row = mutableListOf<LatexNode>()
        var trailingGap = false
        var pendingObject: SourceRange? = null
        while (true) {
            context.pushScope()
            try {
                val content = readPart()
                val marker = consume('@')
                if (marker == null) {
                    val separator = stream.peek()
                    if (separator is LatexToken.Ampersand) {
                        row.add(content ?: LatexNode.Group(emptyList()))
                        stream.advance()
                        trailingGap = false
                        pendingObject = separator.range
                        continue
                    }
                    when {
                        content != null -> row.add(content)
                        trailingGap -> row.removeAt(row.lastIndex)
                        pendingObject != null -> {
                            // Keep the destination cell even when the connector already has a diagnostic.
                            if (row.last() !is LatexNode.Error) {
                                context.diagnostics.add(ParseDiagnostic(
                                    pendingObject, "Missing object at the end of a CD row",
                                    ParseDiagnostic.Severity.ERROR, ParseDiagnostic.Category.INVALID_ARGUMENT,
                                ))
                            }
                            row.add(LatexNode.Group(emptyList()))
                        }
                    }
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
                    pendingObject = null
                } else {
                    row.add(content ?: LatexNode.Group(emptyList()))
                    row.add(edge)
                    trailingGap = false
                    pendingObject = edge.sourceRange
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
            else -> if (token is LatexToken.Command && (token.name == "vert" || token.name == "|")) Kind.VERTICAL_EQUAL else null
        }
        if (kind == null) return error(mark, "Expected a CD connector after @") to verticalRow
        if (delimiter != null) consume(delimiter) else stream.advance()
        val vertical = kind == Kind.UP || kind == Kind.DOWN || kind == Kind.VERTICAL_EQUAL ||
            kind == Kind.NONE && verticalRow
        val minWidth = context.lengths["minCDarrowwidth"] ?: "2.5pc"
        if (kind != Kind.LEFT && kind != Kind.RIGHT && kind != Kind.UP && kind != Kind.DOWN) {
            return LatexNode.DiagramConnector(kind, null, null, minWidth, stream.rangeFrom(mark.start)) to vertical
        }
        val labelDelimiter = checkNotNull(delimiter)
        val (first, firstClosed) = readLabel(labelDelimiter)
        if (!firstClosed) return error(stream.rangeFrom(mark.start), "Missing '$delimiter' after the first CD label", first) to vertical
        val (second, secondClosed) = readLabel(labelDelimiter)
        if (!secondClosed) return error(stream.rangeFrom(mark.start), "Missing '$delimiter' after the second CD label", first, second) to vertical
        return LatexNode.DiagramConnector(kind, first, second, minWidth, stream.rangeFrom(mark.start)) to vertical
    }

    private fun readLabel(delimiter: Char): Pair<LatexNode.Group?, Boolean> {
        val tokens = mutableListOf<LatexToken>()
        // AMS scans delimited arguments before expanding macros in their contents.
        val closed = stream.raw {
            stream.skipWhitespace()
            var depth = 0
            val environments = ArrayDeque<String>()
            while (true) {
                val token = stream.peek() ?: break
                if (token is LatexToken.EOF) break
                if (depth == 0) {
                    if (token !is LatexToken.EndEnvironment && token.endsDiagram()) break
                    if (environments.isEmpty() && (token.endsDiagramRow() || token is LatexToken.Ampersand)) break
                }
                when (token) {
                    is LatexToken.LeftBrace -> depth++
                    is LatexToken.RightBrace -> depth--
                    is LatexToken.BeginEnvironment -> environments.addLast(token.name)
                    is LatexToken.EndEnvironment -> {
                        if (environments.lastOrNull() != token.name) break
                        environments.removeLast()
                    }
                    is LatexToken.Text -> if (depth == 0 && environments.isEmpty() && !token.literal) {
                        val separator = token.content.indexOfFirst { it == delimiter || it == '@' }
                        if (separator >= 0) {
                            if (separator > 0) tokens.add(stream.consumeTextPrefix(token, separator))
                            return@raw token.content[separator] == delimiter && consume(delimiter) != null
                        }
                    }
                    else -> Unit
                }
                tokens.add(checkNotNull(stream.advance()))
            }
            false
        }
        if (tokens.isEmpty()) return null to closed
        context.pushScope()
        val content = try {
            context.parseNestedMathList(tokens).withoutTrailingWhitespace()
        } finally {
            context.popScope()
        }
        val label = group(content, tokens.first().range.start, tokens.last().range.end)
        return label to closed
    }

    private fun readPart(): LatexNode.Group? {
        stream.skipWhitespace()
        val start = stream.currentSourceOffset()
        val content = context.parseNestedMathList { token ->
            token.endsDiagram() || token.endsDiagramRow() || token is LatexToken.Ampersand || splitAtConnectors(token)
        }.withoutTrailingWhitespace()
        return group(content, start, stream.previousEndOffset())
    }

    private fun List<LatexNode>.withoutTrailingWhitespace() =
        dropLastWhile { it is LatexNode.Space && it.type == LatexNode.Space.SpaceType.SOURCE }

    private fun group(content: List<LatexNode>, start: Int, end: Int): LatexNode.Group? =
        if (content.isEmpty()) null else LatexNode.Group(content, SourceRange(start, (content.last().sourceRange?.end ?: end).coerceAtLeast(start)))

    private fun splitAtConnectors(token: LatexToken?): Boolean {
        if (token !is LatexToken.Text || token.literal) return false
        val first = token.content.indexOf('@')
        if (first < 0) return false
        if (first == 0 && token.content.indexOf('@', 1) < 0) return true
        // Split once so consuming a run of adjacent connectors never copies a long suffix repeatedly.
        stream.replaceHead(buildList {
            var start = 0
            var separator = first
            while (separator >= 0) {
                if (separator > start) add(token.slice(start, separator))
                start = separator
                separator = token.content.indexOf('@', separator + 1)
            }
            add(token.slice(start, token.content.length))
        })
        return first == 0
    }

    private fun LatexToken.Text.slice(start: Int, end: Int) = copy(
        content = content.substring(start, end),
        range = SourceRange((range.start + start).coerceAtMost(range.end), (range.start + end).coerceAtMost(range.end)),
    ).inheritExpansion(this)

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
