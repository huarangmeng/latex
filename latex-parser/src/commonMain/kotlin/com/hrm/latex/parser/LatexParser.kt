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

import com.hrm.latex.base.log.HLog
import com.hrm.latex.parser.component.handler.ACTIVE_MATH_CODE
import com.hrm.latex.parser.component.ChemicalParser
import com.hrm.latex.parser.component.CommandParser
import com.hrm.latex.parser.component.CustomCommand
import com.hrm.latex.parser.component.CustomEnvironment
import com.hrm.latex.parser.component.EnvironmentParser
import com.hrm.latex.parser.component.LatexParserContext
import com.hrm.latex.parser.component.LatexTokenStream
import com.hrm.latex.parser.component.isScopeCloser
import com.hrm.latex.parser.component.handler.ParseUtils
import com.hrm.latex.parser.model.LatexNode
import com.hrm.latex.parser.model.LatexNode.Style.StyleType
import com.hrm.latex.parser.model.SourceRange
import com.hrm.latex.parser.tokenizer.LatexToken
import com.hrm.latex.parser.tokenizer.LatexTokenizer

private const val TEX_MATH_ITALIC_GREEK = "ΓΔΘΛΞΠΣΥΦΨΩαβγδεζηθικλμνξοπρστυφχψωϵϑϖϱςϕ"
private const val TEX_MATH_SYMBOLS = "−·×∗÷⋄±∓⊕⊖⊗⊘⊙○∘•"

/** What a formula the parser could not finish shows as, its source in the error colour. */
internal const val UNFINISHED_PARSE_MESSAGE = "Formula could not be parsed"

/** What an input above the parser's size limit shows as, its source in the error colour. */
internal const val INPUT_TOO_LONG_MESSAGE = "Formula too long to parse"

/** Largest source accepted by a parse; larger inputs show their source as an error. */
internal const val MAX_INPUT_LENGTH = 500_000

/** Stack overflows unwind the stack and leave parsing usable; other fatal errors are rethrown. */
internal fun Throwable.isStackOverflow(): Boolean {
    val name = this::class.simpleName
    if (name == "StackOverflowError" || name == "RangeError") return true
    val message = message ?: return false
    return message.contains("stack overflow", ignoreCase = true) ||
        message.contains("call stack size exceeded", ignoreCase = true)
}

/**
 * LaTeX 语法解析器
 *
 * 组件化架构:
 * - [LatexTokenStream]: Token 流管理
 * - [EnvironmentParser]: 环境解析
 * - [CommandParser]: 命令解析
 */
class LatexParser {

    companion object {
        private const val TAG = "LatexParser"
    }

    /**
     * 解析 LaTeX 字符串
     */
    fun parse(input: String): LatexNode.Document {
        if (input.length > MAX_INPUT_LENGTH) return tooLongDocument(input)
        HLog.d(TAG) { "开始解析 LaTeX: $input" }
        return try {
            val tokens = LatexTokenizer(input).tokenize()
            ParseSession(tokens, input.length, input).parse()
        } catch (error: Throwable) {
            if (!error.isStackOverflow()) throw error
            HLog.w(TAG) { "解析失败: $error" }
            ParseSession.errorDocument(UNFINISHED_PARSE_MESSAGE, input, input.length)
        }
    }

    /**
     * 解析 LaTeX 字符串，返回包含 AST 和结构化诊断信息的 ParseResult
     *
     * 相比 [parse] 方法，此方法额外返回解析过程中收集的所有诊断信息，
     * 支持诊断面板 API、错误过滤和分类查询。
     */
    fun parseWithDiagnostics(input: String): ParseResult {
        if (input.length > MAX_INPUT_LENGTH) {
            return errorResult(
                input,
                INPUT_TOO_LONG_MESSAGE,
                "$INPUT_TOO_LONG_MESSAGE (${input.length} > $MAX_INPUT_LENGTH)"
            )
        }
        HLog.d(TAG) { "开始解析 LaTeX (带诊断): $input" }
        return try {
            val tokens = LatexTokenizer(input).tokenize()
            val session = ParseSession(tokens, input.length, input)
            val document = session.parse()
            ParseResult(document, session.diagnostics.toList())
        } catch (error: Throwable) {
            if (!error.isStackOverflow()) throw error
            HLog.w(TAG) { "解析失败: $error" }
            errorResult(input, UNFINISHED_PARSE_MESSAGE)
        }
    }

    /**
     * 从 token 列表直接解析（供增量解析器使用，避免二次分词）
     *
     * Without the source text, a formula rejected for nesting too deep is an empty [LatexNode.Error].
     */
    fun parse(tokens: List<LatexToken>, inputLength: Int): LatexNode.Document = parse(tokens, inputLength, null)

    internal fun parse(tokens: List<LatexToken>, inputLength: Int, source: String?): LatexNode.Document {
        HLog.d(TAG) { "从 token 列表解析, token 数: ${tokens.size}" }
        return try {
            ParseSession(tokens, inputLength, source).parse()
        } catch (error: Throwable) {
            if (!error.isStackOverflow()) throw error
            HLog.w(TAG) { "解析失败: $error" }
            ParseSession.errorDocument(UNFINISHED_PARSE_MESSAGE, source, inputLength)
        }
    }

    private fun tooLongDocument(input: String): LatexNode.Document =
        ParseSession.errorDocument(INPUT_TOO_LONG_MESSAGE, input, input.length)

    private fun errorResult(
        input: String,
        documentMessage: String,
        diagnosticMessage: String = documentMessage
    ): ParseResult {
        val range = SourceRange(0, input.length)
        val document = ParseSession.errorDocument(documentMessage, input, input.length)
        val diagnostic = ParseDiagnostic(range, diagnosticMessage, ParseDiagnostic.Severity.ERROR)
        return ParseResult(document, listOf(diagnostic))
    }

    class ParseException(message: String) : Exception(message)
}

/** 顶层表达式的解析检查点，记录已消费位置、最远前瞻位置和已构建的节点。 */
internal class ExpressionCheckpoint(
    val node: LatexNode?,
    val startIndex: Int,
    val previousAtStart: LatexToken?,
    val nextIndex: Int,
    val previous: LatexToken?,
    val observedThrough: Int,
    val deepestLevel: Int,
)

/**
 * 解析会话：封装单次解析的所有可变状态。
 *
 * 每次 [LatexParser.parse] 创建一个新的 ParseSession，
 * 解析完成后即被丢弃，不存在跨调用的状态污染。
 */
internal class ParseSession(
    tokens: List<LatexToken>,
    private val inputLength: Int,
    private val source: String? = null,
    private val checkpoints: MutableList<ExpressionCheckpoint>? = null,
    private val preservedSuffix: List<ExpressionCheckpoint> = emptyList(),
) : LatexParserContext {

    companion object {
        private const val TAG = "ParseSession"
        private val infixCommands = setOf("over", "atop", "choose", "brack", "brace", "above")

        /**
         * Deepest tree a parse returns, so renderers and visitors that recurse over it fit a
         * 512 KiB thread stack, the iOS secondary-thread default (measured on the JVM). Plain groups
         * nest 126 deep; `\frac`, `\sqrt`, other commands with a braced argument, braced scripts and
         * environments 63, fewer when every level also has scripts. Every scope, argument, optional
         * bracketed argument, delimiter body and environment cell charges its tree levels before
         * descending ([pushScope], [parseArgument], [enterTreeLevels]), so the parser stops before
         * recursing past the trees it accepts.
         */
        internal const val MAX_TREE_DEPTH = 128

        /** Parser recursion cap; a braced group costs two frames ([parseExpression], [parseFactor]). */
        private const val MAX_RECURSION = 2 * MAX_TREE_DEPTH

        /** Tree levels charged per frame: a frame builds at most a node and its argument group. */
        private const val LEVELS_PER_FRAME = 2

        /**
         * Groups a macro may expand inside its own expansion. Low enough that a macro recursing
         * through groups (`\def\loop{\frac{1}{\loop}}`) stops with a macro error, which keeps the
         * rest of the formula, before [MAX_TREE_DEPTH] rejects the whole formula.
         */
        internal const val MAX_MACRO_GROUP_DEPTH = MAX_TREE_DEPTH / 3

        /** Levels [deepestLevel] leaves out, such as the document root. */
        internal const val UNCOUNTED_LEVELS = 8

        /**
         * The whole input as one error holding [source] as text, which renderers draw in the error
         * colour, as KaTeX shows a formula it cannot render with `throwOnError: false`.
         */
        internal fun errorDocument(message: String, source: String?, inputLength: Int): LatexNode.Document {
            val range = SourceRange(0, inputLength)
            val recovered = source?.let { listOf(LatexNode.TextMode(it, sourceRange = range)) } ?: emptyList()
            return LatexNode.Document(listOf(LatexNode.Error(message, recovered, range)), sourceRange = range)
        }

        /** Whether any node lies [limit] or more levels below [root]; iterative, so safe at any depth. */
        internal fun treeDepthExceeds(root: LatexNode, limit: Int): Boolean {
            var nodes = arrayOfNulls<LatexNode>(64)
            var depths = IntArray(64)
            nodes[0] = root
            var size = 1
            while (size > 0) {
                size--
                val node = nodes[size]!!
                val depth = depths[size]
                nodes[size] = null
                if (depth >= limit) return true
                val children = node.children()
                if (size + children.size > nodes.size) {
                    val capacity = maxOf(nodes.size * 2, size + children.size)
                    nodes = nodes.copyOf(capacity)
                    depths = depths.copyOf(capacity)
                }
                for (child in children) {
                    nodes[size] = child
                    depths[size] = depth + 1
                    size++
                }
            }
            return false
        }
    }

    override var tokenStream = LatexTokenStream(tokens)
        private set
    internal val hasIncompleteStructure: Boolean get() = tokenStream.hasIncompleteStructure
    internal var completePrefixEnd = 0
        private set
    private var commandValues: MutableMap<String, CustomCommand>? = null
    override val customCommands: Map<String, CustomCommand> get() = commandValues ?: emptyMap()
    private var environmentValues: MutableMap<String, CustomEnvironment>? = null
    override val customEnvironments: Map<String, CustomEnvironment> get() = environmentValues ?: emptyMap()
    override var globalAssignment: Boolean = false
    override fun expandTokens(tokens: List<LatexToken>): List<LatexToken> = commandParser.expandTokens(tokens)
    private var lengthValues: MutableMap<String, String>? = null
    override val lengths: Map<String, String> get() = lengthValues ?: emptyMap()
    private var colorValues: MutableMap<String, String>? = null
    override val colors: Map<String, String> get() = colorValues ?: emptyMap()
    private var mathCodeValues: MutableMap<Char, Int>? = null
    override val mathCodes: Map<Char, Int> get() = mathCodeValues ?: emptyMap()
    override var inTextMode = false
    private var mathCodeChanges: MutableMap<Int, MutableMap<Char, Int?>>? = null
    override var scopeDepth = 0
        private set
    private var commandChanges: MutableMap<Int, MutableMap<String, CustomCommand?>>? = null
    private var environmentChanges: MutableMap<Int, MutableMap<String, CustomEnvironment?>>? = null
    private var colorChanges: MutableMap<Int, MutableMap<String, String?>>? = null
    private var lengthChanges: MutableMap<Int, MutableMap<String, String?>>? = null

    override fun pushScope() {
        requireRoomForLevels(1)
        scopeDepth++
    }

    override fun enterTreeLevels(count: Int) {
        requireRoomForLevels(count)
        argumentLevels += count
    }

    override fun exitTreeLevels(count: Int) {
        argumentLevels -= count
    }
    override fun popScope() {
        commandValues?.let { restore(it, commandChanges) }
        environmentValues?.let { restore(it, environmentChanges) }
        colorValues?.let { restore(it, colorChanges) }
        lengthValues?.let { restore(it, lengthChanges) }
        mathCodeValues?.let { restore(it, mathCodeChanges) }
        scopeDepth--
    }

    private fun <K, T> restore(values: MutableMap<K, T>, changes: MutableMap<Int, MutableMap<K, T?>>?) {
        changes?.remove(scopeDepth)?.forEach { (name, previous) ->
            if (previous == null) values.remove(name) else values[name] = previous
        }
    }

    /** Record only the first write to a name in this scope; ordinary groups allocate nothing. */
    private fun <K, T> assign(
        values: MutableMap<K, T>, changes: MutableMap<Int, MutableMap<K, T?>>?,
        name: K, value: T, global: Boolean = false
    ): MutableMap<Int, MutableMap<K, T?>>? {
        var log = changes
        if (global) {
            log?.values?.forEach { it.remove(name) }
        } else if (scopeDepth > 0) {
            if (log == null) log = mutableMapOf()
            val scope = log.getOrPut(scopeDepth) { mutableMapOf() }
            if (!scope.containsKey(name)) scope[name] = values[name]
        }
        values[name] = value
        return log
    }

    override fun defineCommand(command: CustomCommand, global: Boolean) {
        commandChanges = assign(commandValues ?: mutableMapOf<String, CustomCommand>().also { commandValues = it }, commandChanges, command.name, command, global)
    }
    override fun defineEnvironment(environment: CustomEnvironment) {
        environmentChanges = assign(environmentValues ?: mutableMapOf<String, CustomEnvironment>().also { environmentValues = it }, environmentChanges, environment.name, environment, globalAssignment)
        globalAssignment = false
    }
    override fun defineColor(name: String, value: String) {
        colorChanges = assign(colorValues ?: mutableMapOf<String, String>().also { colorValues = it }, colorChanges, name, value)
    }
    override fun defineLength(name: String, value: String) {
        lengthChanges = assign(lengthValues ?: mutableMapOf<String, String>().also { lengthValues = it }, lengthChanges, name, value, globalAssignment)
        globalAssignment = false
    }
    override fun defineMathCode(character: Char, code: Int) {
        val values = mathCodeValues ?: mutableMapOf<Char, Int>().also { mathCodeValues = it }
        mathCodeChanges = assign(values, mathCodeChanges, character, code, globalAssignment)
        globalAssignment = false
        tokenStream.invalidateExpansion()
    }

    override fun isCommandDefined(name: String): Boolean = commandParser.isDefined(name)

    override val diagnostics: MutableList<ParseDiagnostic> = mutableListOf()

    private val environmentParser = EnvironmentParser(this)
    private val chemicalParser = ChemicalParser(this)
    private val commandParser = CommandParser(this, chemicalParser)

    init {
        tokenStream.commandParser = commandParser
        tokenStream.diagnostics = diagnostics
    }

    internal fun parsePreview(): LatexNode.Document? {
        tokenStream.canDeferPreview = true
        return try {
            parse()
        } catch (_: LatexTokenStream.PreviewDeferred) {
            null
        } finally {
            tokenStream.canDeferPreview = false
        }
    }

    internal fun parseProgressivePreview(unfinishedUnitStart: Int?): LatexNode.Document {
        tokenStream.progressivePreview = true
        tokenStream.unfinishedPreviewUnitStart = unfinishedUnitStart
        return parse()
    }

    fun parse(): LatexNode.Document {
        val children = try {
            parseMathList(checkpoints) { false }
        } catch (_: NestingTooDeep) {
            return tooDeep()
        }

        val document = LatexNode.Document(
            children,
            sourceRange = SourceRange(0, inputLength)
        )
        if (deepestLevel + UNCOUNTED_LEVELS > MAX_TREE_DEPTH && treeDepthExceeds(document, MAX_TREE_DEPTH)) {
            return tooDeep()
        }
        HLog.d(TAG) { "解析成功，生成 ${children.size} 个节点, 诊断: ${diagnostics.size} 条" }
        return document
    }

    /**
     * Rejects the whole input, as KaTeX does with `throwOnError: false`: the source is shown as
     * text in the error colour. Never a partial tree, which would silently drop input.
     */
    private fun tooDeep(): LatexNode.Document {
        // 深度上限是确定的错误，当前输入作为一个整体展示错误结果。
        tokenStream.hasIncompleteStructure = false
        val message = "Nesting deeper than $MAX_TREE_DEPTH levels"
        diagnostics.add(ParseDiagnostic(SourceRange(0, inputLength), message, ParseDiagnostic.Severity.ERROR))
        return errorDocument(message, source, inputLength)
    }

    private class NestingTooDeep : RuntimeException()

    /** Tree levels above the current parse position; at least [LEVELS_PER_FRAME] per parse frame. */
    private var levels = 0

    /** Commands, scripts, optional arguments and delimiter bodies enclosing the current position. */
    private var argumentLevels = 0

    /**
     * Each scope (a group, an environment or one of its cells) and each command or script holding
     * an argument puts a tree level above everything parsed inside it. Other constructs that parse
     * children through their own entry points (optional bracketed arguments, `\left...\right`,
     * `\substack`, `\ce`, cell-wrapped environments) charge their levels with [enterTreeLevels].
     * A level that would leave no room for the next node rejects the formula now, before the
     * parser recurses any deeper, rather than once the tree is built. A command that unwraps or
     * discards its braced argument builds fewer levels than it is charged, but recurses as deep as
     * one that keeps it, so it is held to the same depth.
     */
    private fun requireRoomForLevels(levels: Int) {
        if (scopeDepth + argumentLevels + levels + 1 >= MAX_TREE_DEPTH) throw NestingTooDeep()
    }

    /**
     * An upper bound on the depth of the tree built so far, less [UNCOUNTED_LEVELS]. Typical
     * formulas stay far below [MAX_TREE_DEPTH], so the exact [treeDepthExceeds] walk is skipped.
     */
    internal var deepestLevel = 0
        private set

    override fun accountForTreeDepth(depth: Int) {
        if (depth > MAX_TREE_DEPTH) throw NestingTooDeep()
        deepestLevel += depth
    }

    override fun parseExpression(): LatexNode? = nested { parseExpressionAtDepth() }

    private fun parseExpressionAtDepth(): LatexNode? {
        val startOffset = tokenStream.currentSourceOffset()
        var node = parseFactor() ?: return null
        var wraps = 0
        while (true) {
            val token = tokenStream.peek()
            if (token is LatexToken.Prime) {
                val primes = mutableListOf<LatexNode>()
                while (tokenStream.peek() is LatexToken.Prime) {
                    val prime = tokenStream.advance() as LatexToken.Prime
                    primes.add(LatexNode.Symbol("prime", "′", sourceRange = prime.range))
                }
                if (node.hasSuperscript()) {
                    reportDoubleSuperscript(token.range)
                } else {
                    chargeScript(++wraps)
                    node = LatexNode.Superscript(
                        node,
                        LatexNode.Group(primes),
                        sourceRange = tokenStream.rangeFrom(startOffset)
                    )
                }
            } else if (token is LatexToken.Superscript) {
                tokenStream.advance()
                val exponent = parseScriptContent()
                node =
                    if (node.hasPrimeOnlySuperscript()) {
                        node.appendToPrimeSuperscript(exponent, tokenStream.rangeFrom(startOffset))
                    } else if (node.hasSuperscript()) {
                        reportDoubleSuperscript(token.range)
                        node
                    } else {
                        chargeScript(++wraps)
                        LatexNode.Superscript(
                            node,
                            exponent,
                            sourceRange = tokenStream.rangeFrom(startOffset)
                        )
                    }
            } else if (token is LatexToken.Subscript) {
                tokenStream.advance()
                val index = parseScriptContent()
                chargeScript(++wraps)
                node = LatexNode.Subscript(
                    node, index,
                    sourceRange = tokenStream.rangeFrom(startOffset)
                )
            } else {
                break
            }
        }
        if (wraps > 1) requireShallow(node)
        return node
    }

    /**
     * This frame's levels cover one script; each further one (`x_1_1…`) wraps the whole node one
     * level deeper. A chain longer than the tree limit is rejected before anything recurses down it.
     */
    private fun chargeScript(wraps: Int) {
        if (wraps > MAX_TREE_DEPTH) throw NestingTooDeep()
        if (wraps > 1) deepestLevel++
    }

    override fun noteScriptWrap(base: LatexNode) {
        var node = base
        var wraps = 1
        while (true) {
            node = when (node) {
                is LatexNode.Subscript -> node.base
                is LatexNode.Superscript -> node.base
                else -> break
            }
            if (++wraps > MAX_TREE_DEPTH) throw NestingTooDeep()
        }
        deepestLevel++
        if (wraps > 1) requireShallow(base)
    }

    /**
     * A chain of scripts adds levels without recursing, over arguments that may hold chains too,
     * so once [deepestLevel] allows a tree that deep, the chain is checked before a command walks
     * it. A single script needs no check: its frame's levels cover it.
     */
    private fun requireShallow(node: LatexNode) {
        if (deepestLevel + UNCOUNTED_LEVELS > MAX_TREE_DEPTH && treeDepthExceeds(node, MAX_TREE_DEPTH)) {
            throw NestingTooDeep()
        }
    }

    private fun LatexNode.hasSuperscript(): Boolean =
        when (this) {
            is LatexNode.Superscript -> true
            is LatexNode.Subscript -> base.hasSuperscript()
            else -> false
        }

    private fun LatexNode.hasPrimeOnlySuperscript(): Boolean =
        this is LatexNode.Superscript && exponent.isPrimeOnly()

    private fun LatexNode.isPrimeOnly(): Boolean =
        this is LatexNode.Group &&
            children.isNotEmpty() &&
            children.all { child -> child is LatexNode.Symbol && child.symbol == "prime" }

    private fun LatexNode.appendToPrimeSuperscript(
        exponent: LatexNode,
        range: SourceRange
    ): LatexNode =
        (this as LatexNode.Superscript).copy(
            exponent = LatexNode.Group((this.exponent as LatexNode.Group).children + exponent),
            sourceRange = range
        )

    private fun reportDoubleSuperscript(range: SourceRange) {
        diagnostics.add(
            ParseDiagnostic(
                range = range,
                message = "Double superscript",
                severity = ParseDiagnostic.Severity.ERROR,
                category = ParseDiagnostic.Category.INVALID_ARGUMENT
            )
        )
    }

    override fun parseFactor(): LatexNode? = nested { parseFactorAtDepth() }

    /**
     * Every recursive parse passes through [parseExpression] (groups, scripts) or [parseFactor]
     * (commands, unbraced arguments, environments), so counting both bounds the parser's stack.
     * The tree can still outgrow the recursion (script chains, declarations), so [deepestLevel]
     * also charges the levels built without recursing.
     */
    private inline fun nested(parse: () -> LatexNode?): LatexNode? {
        val outerLevels = levels
        if (outerLevels >= LEVELS_PER_FRAME * MAX_RECURSION) throw NestingTooDeep()
        levels = outerLevels + LEVELS_PER_FRAME
        if (levels > deepestLevel) deepestLevel = levels
        try {
            return parse()
        } finally {
            levels = outerLevels
        }
    }

    private fun parseFactorAtDepth(): LatexNode? {
        when (val token = tokenStream.peek()) {
            is LatexToken.Text -> {
                tokenStream.advance()
                return if (token.literal) LatexNode.TextMode(token.content, sourceRange = token.range)
                    else mathText(token)
            }

            is LatexToken.Command -> {
                val cmdStart = token.range.start
                tokenStream.advance()
                val result = commandParser.parseCommand(token.name)
                return if (result?.sourceRange == null && result != null) {
                    result.withSourceRange(tokenStream.rangeFrom(cmdStart))
                } else {
                    result
                }
            }

            is LatexToken.BeginEnvironment -> {
                return environmentParser.parseEnvironment()
            }

            is LatexToken.LeftBrace -> {
                return parseGroup()
            }

            is LatexToken.Superscript, is LatexToken.Subscript -> {
                tokenStream.advance()
                return null
            }

            is LatexToken.Whitespace -> {
                tokenStream.advance()
                val type = if (token.content == "\u00A0") LatexNode.Space.SpaceType.NON_BREAKING
                    else LatexNode.Space.SpaceType.SOURCE
                return LatexNode.Space(type, sourceRange = token.range)
            }

            is LatexToken.NewLine -> {
                tokenStream.advance()
                return LatexNode.NewLine(sourceRange = token.range)
            }

            is LatexToken.LeftBracket -> {
                tokenStream.advance()
                return mathText(LatexToken.Text("[", token.range))
            }

            is LatexToken.RightBracket -> {
                tokenStream.advance()
                return mathText(LatexToken.Text("]", token.range))
            }

            is LatexToken.Ampersand -> {
                tokenStream.advance()
                return LatexNode.Text("&", sourceRange = token.range)
            }

            is LatexToken.Prime -> {
                tokenStream.advance()
                diagnostics.add(
                    ParseDiagnostic(
                        range = token.range,
                        message = "Prime requires a base",
                        severity = ParseDiagnostic.Severity.WARNING,
                        category = ParseDiagnostic.Category.UNEXPECTED_TOKEN
                    )
                )
                return LatexNode.Symbol("prime", "′", sourceRange = token.range)
            }

            is LatexToken.MathShift -> {
                return parseMathMode(token)
            }

            is LatexToken.EOF -> return null
            else -> {
            // P1: 记录诊断而非静默丢弃
                val range = token?.range
                if (range != null) {
                    diagnostics.add(
                        ParseDiagnostic(
                            range = range,
                            message = "Unexpected token: $token",
                            severity = ParseDiagnostic.Severity.WARNING,
                            category = ParseDiagnostic.Category.UNEXPECTED_TOKEN
                        )
                    )
                }
                tokenStream.advance()
                return null
            }
        }
    }

    override fun parseGroup(): LatexNode.Group {
        val opening = requireNotNull(tokenStream.advance())
        return parseScopedGroup(opening, explicit = false)
    }

    override fun parseCommandGroup(command: String): LatexNode.Group =
        parseScopedGroup(requireNotNull(tokenStream.peek(-1)), explicit = command == "begingroup")

    /** All group spellings share declaration normalization and local definition lifetime. */
    private fun parseScopedGroup(opening: LatexToken, explicit: Boolean): LatexNode.Group {
        pushScope()
        try {
            val children = parseMathList { it.isScopeCloser() }
            val closed = tokenStream.consumeClosing { closing ->
                if (explicit) closing is LatexToken.Command && closing.name == "endgroup"
                else closing is LatexToken.RightBrace || closing is LatexToken.Command && closing.name == "egroup"
            }
            if (!closed) {
                // Leave a mismatched closer for the enclosing group (or top-level recovery).
                diagnostics.add(
                    ParseDiagnostic(
                        range = opening.range,
                        message = if (explicit) "Missing \\endgroup" else "Missing }",
                        severity = ParseDiagnostic.Severity.ERROR,
                        category = ParseDiagnostic.Category.MISSING_BRACE
                    )
                )
            }
            return LatexNode.Group(children, sourceRange = tokenStream.rangeFrom(opening.range.start))
        } finally {
            popScope()
        }
    }

    override fun parseNestedMathList(isTerminator: (LatexToken?) -> Boolean): List<LatexNode> {
        val outerLevels = levels
        // A CD cell or label can add a group below the diagram or connector.
        levels++
        deepestLevel = maxOf(deepestLevel, levels)
        return try { parseMathList(isTerminator = isTerminator) } finally { levels = outerLevels }
    }

    override fun parseNestedMathList(tokens: List<LatexToken>): List<LatexNode> {
        if (tokens.isEmpty()) return emptyList()
        val outer = tokenStream
        val end = tokens.last().range.end
        // The label's EOF bounds macro arguments without marking the outer input incomplete.
        tokenStream = LatexTokenStream(tokens + LatexToken.EOF(SourceRange(end, end))).also {
            it.commandParser = commandParser
            it.diagnostics = diagnostics
            it.invalidateExpansion()
        }
        return try {
            parseNestedMathList { it == null || it is LatexToken.EOF }
        } finally {
            tokenStream = outer
            outer.invalidateExpansion()
        }
    }

    private fun parseMathList(
        checkpoints: MutableList<ExpressionCheckpoint>? = null,
        isTerminator: (LatexToken?) -> Boolean,
    ): List<LatexNode> {
        if (checkpoints != null) tokenStream.trackLookahead = true
        val listStart = tokenStream.currentSourceOffset()
        val children = mutableListOf<LatexNode>()
        checkpoints?.lastOrNull()?.let { last ->
            for (checkpoint in checkpoints) checkpoint.node?.let(children::add)
            tokenStream.resumeAt(last.nextIndex, last.previous, last.observedThrough)
            deepestLevel = last.deepestLevel
            completePrefixEnd = tokenStream.previousEndOffset()
        }
        var infixNumerator: List<LatexNode>? = null
        var infixRange: SourceRange? = null
        var infixCommand: String? = null
        var aboveDimension: String? = null
        var suffixIndex = 0

        while (!tokenStream.isEOF() && !isTerminator(tokenStream.peek())) {
            val token = tokenStream.peek()
            if (token is LatexToken.Command &&
                token.name in infixCommands &&
                infixNumerator == null
            ) {
                // 中缀命令依赖整个数学列表，分母的解析状态不能作为顶层恢复点。
                if (checkpoints != null) tokenStream.trackLookahead = false
                tokenStream.advance()
                // 分数最多给当前数学列表增加三层，由调用方离开解析帧时恢复。
                deepestLevel += 3
                levels += 3
                infixNumerator = normalizeStyleDeclarations(children.toList())
                infixRange = token.range
                infixCommand = token.name
                if (token.name == "above") {
                    aboveDimension = ParseUtils.parseDimension(this, tokenStream)
                }
                children.clear()
                continue
            }
            val start = tokenStream.sourceIndex
            val previousAtStart = tokenStream.previousToken
            if (checkpoints != null && tokenStream.trackLookahead && suffixIndex < preservedSuffix.size) {
                while (suffixIndex < preservedSuffix.size && preservedSuffix[suffixIndex].startIndex < start) suffixIndex++
                val suffix = preservedSuffix.getOrNull(suffixIndex)
                if (suffix?.startIndex == start && suffix.previousAtStart == previousAtStart &&
                    canSaveCheckpoint()
                ) {
                    // 等长编辑后，后缀的 token 和源码位置都保持一致。只有解析器状态也与
                    // 原检查点一致时才接回后缀，后续仍由同一数学列表处理。
                    for (index in suffixIndex until preservedSuffix.size) {
                        val checkpoint = preservedSuffix[index]
                        checkpoint.node?.let(children::add)
                        checkpoints.add(checkpoint)
                    }
                    val last = preservedSuffix.last()
                    tokenStream.resumeAt(last.nextIndex, last.previous, maxOf(last.observedThrough, tokenStream.observedThrough))
                    deepestLevel = maxOf(last.deepestLevel, deepestLevel)
                    recordCompletePrefix()
                    suffixIndex = preservedSuffix.size
                    continue
                }
            }

            val node = parseExpression()
            if (node != null) children.add(node)
            if (checkpoints != null) recordCompletePrefix()
            if (checkpoints != null && tokenStream.trackLookahead) {
                // 检查点只保存可独立复用的顶层表达式。出现宏展开、定义或尚未消费的
                // 插入 token 时停止记录，避免复用时漏掉这些状态。外层数学列表仍负责
                // 中缀运算和样式声明归一化，复用节点与新解析节点一起参与这些处理。
                if (!canSaveCheckpoint()) {
                    tokenStream.trackLookahead = false
                } else {
                    checkpoints.add(ExpressionCheckpoint(
                        node, start, previousAtStart, tokenStream.sourceIndex,
                        tokenStream.previousToken, tokenStream.observedThrough, deepestLevel,
                    ))
                }
            }
        }

        val normalizedChildren = normalizeStyleDeclarations(children)
        return infixNumerator?.let { numerator ->
            val separatorRange = requireNotNull(infixRange)
            val listEnd = tokenStream.previousEndOffset()
            val top = LatexNode.Group(
                numerator,
                sourceRange = SourceRange(listStart, separatorRange.start)
            )
            val bottom = LatexNode.Group(
                normalizedChildren,
                sourceRange = SourceRange(separatorRange.end, listEnd)
            )
            val combinedRange = SourceRange(listStart, listEnd)
            val combined = when (infixCommand) {
                "brack", "brace" -> LatexNode.Delimited(
                    left = if (infixCommand == "brack") "[" else "{",
                    right = if (infixCommand == "brack") "]" else "}",
                    content = listOf(LatexNode.Fraction(
                        top, bottom, style = LatexNode.Fraction.FractionStyle.RULELESS, sourceRange = combinedRange
                    )),
                    sourceRange = combinedRange
                )
                "choose" -> LatexNode.Binomial(
                    top = top,
                    bottom = bottom,
                    sourceRange = combinedRange
                )
                "atop" -> LatexNode.Fraction(
                    numerator = top,
                    denominator = bottom,
                    style = LatexNode.Fraction.FractionStyle.RULELESS,
                    sourceRange = combinedRange
                )
                "above" -> {
                    val zeroRule = aboveDimension.orEmpty().matches(
                        Regex("""[+-]?0+(?:\.0+)?(?:[A-Za-z]+)?""")
                    )
                    LatexNode.Fraction(
                        numerator = top,
                        denominator = bottom,
                        style = if (zeroRule) {
                            LatexNode.Fraction.FractionStyle.RULELESS
                        } else {
                            LatexNode.Fraction.FractionStyle.NORMAL
                        },
                        sourceRange = combinedRange
                    )
                }
                else -> LatexNode.Fraction(
                    numerator = top,
                    denominator = bottom,
                    style = LatexNode.Fraction.FractionStyle.NORMAL,
                    sourceRange = combinedRange
                )
            }
            listOf(combined)
        } ?: normalizedChildren
    }

    private fun canSaveCheckpoint(): Boolean =
        !hasExpansionState() && colorValues == null && lengthValues == null &&
            !globalAssignment && scopeDepth == 0 && !inTextMode && !hasIncompleteStructure

    private fun hasExpansionState(): Boolean =
        commandParser.hasExpanded || commandValues != null || environmentValues != null ||
            mathCodeValues != null || tokenStream.hasPendingTokens

    private fun recordCompletePrefix() {
        if (!hasIncompleteStructure && !tokenStream.hasPendingTokens) {
            completePrefixEnd = maxOf(completePrefixEnd, tokenStream.previousEndOffset())
        }
    }


    override fun parseArgument(): LatexNode? {
        tokenStream.skipWhitespace()
        val token = tokenStream.peekRequiredToken() ?: return null
        if (token.isScopeCloser()) return null
        requireRoomForLevels(1)
        argumentLevels++
        try {
            return when (token) {
                is LatexToken.LeftBrace -> parseGroup()
                is LatexToken.Text -> {
                    // A literal (`\verb`) token is one atom, never split into characters.
                    if (token.literal) return parseFactor()
                    mathText(tokenStream.consumeTextAtom() ?: return null)
                }
                else -> parseFactor()
            }
        } finally {
            argumentLevels--
        }
    }

    private fun mathText(token: LatexToken.Text): LatexNode {
        val code = if (inTextMode) null else mathCodeValues?.let { codes ->
            token.content.singleOrNull()?.let(codes::get)
        }
        // TeX's math hyphen uses the minus glyph; text and explicit mathcodes keep their meaning.
        if (!inTextMode && code == null && token.content == "-") {
            return LatexNode.Symbol("minus", "−", sourceRange = token.range)
        }
        if (code == null || code == ACTIVE_MATH_CODE) return LatexNode.Text(token.content, token.range)
        val family = code shr 8 and 0xf
        val slot = code and 0xff
        val atomClass = when (code shr 12) {
            1 -> LatexNode.MathClass.AtomClass.OP
            2 -> LatexNode.MathClass.AtomClass.BIN
            3 -> LatexNode.MathClass.AtomClass.REL
            4 -> LatexNode.MathClass.AtomClass.OPEN
            5 -> LatexNode.MathClass.AtomClass.CLOSE
            6 -> LatexNode.MathClass.AtomClass.PUNCT
            else -> LatexNode.MathClass.AtomClass.ORD
        }
        val glyph = when {
            family == 1 && slot < TEX_MATH_ITALIC_GREEK.length -> TEX_MATH_ITALIC_GREEK[slot]
            family == 2 && slot < TEX_MATH_SYMBOLS.length -> TEX_MATH_SYMBOLS[slot]
            else -> slot.toChar()
        }
        val text = LatexNode.Text(glyph.toString(), token.range)
        val content = when {
            glyph.isLetter() && family == 0 && code shr 12 != 7 -> LatexNode.Style(listOf(text), LatexNode.Style.StyleType.ROMAN)
            glyph.isLetter() && family == 1 -> LatexNode.Style(listOf(text), LatexNode.Style.StyleType.ITALIC)
            else -> text
        }
        return LatexNode.MathClass(listOf(content), atomClass, token.range)
    }

    override fun parseTextArgument(): LatexNode? {
        val previous = inTextMode
        inTextMode = true
        if (mathCodes.isNotEmpty()) tokenStream.invalidateExpansion()
        return try { parseArgument() } finally {
            inTextMode = previous
            tokenStream.invalidateExpansion()
        }
    }

    private fun parseMathMode(openToken: LatexToken.MathShift): LatexNode {
        val startOffset = openToken.range.start
        val count = openToken.count
        if (tokenStream.canDeferPreview && !hasExpansionState()) {
            // 起始标记来自源码且没有进入展开，只有另一个同宽度标记才可能关闭它。
            tokenStream.requirePreviewCloser(minimum = 2) { LatexToken.MathShift(count) }
        }
        tokenStream.advance()

        val previous = inTextMode
        inTextMode = false
        val children = try {
            parseMathList { token -> token.isScopeCloser() || token is LatexToken.MathShift && token.count == count }
        } finally {
            inTextMode = previous
        }
        tokenStream.consumeClosing { it is LatexToken.MathShift && it.count == count }

        val range = tokenStream.rangeFrom(startOffset)
        return if (count == 2) {
            LatexNode.DisplayMath(children, sourceRange = range)
        } else {
            LatexNode.InlineMath(children, sourceRange = range)
        }
    }

    /** A braced script recurses through one [parseExpression] per level, so it counts a second frame here. */
    private fun parseScriptContent(): LatexNode {
        return nested { parseArgument() } ?: LatexNode.Text("")
    }

    override fun normalizeStyleDeclarations(nodes: List<LatexNode>): List<LatexNode> {
        if (nodes.none { it.isStyleDeclaration() }) return nodes
        val result = mutableListOf<LatexNode>()
        val activeDeclarations = mutableListOf<LatexNode>()
        val segment = mutableListOf<LatexNode>()

        fun flushSegment() {
            if (segment.isEmpty()) return
            if (activeDeclarations.isEmpty()) {
                result.addAll(segment)
            } else {
                // Each declaration wraps the segment in up to two levels (a style and its group).
                deepestLevel += 2 * activeDeclarations.size
                result.add(wrapWithDeclarations(segment.toList(), activeDeclarations))
            }
            segment.clear()
        }

        var index = 0
        while (index < nodes.size) {
            val node = nodes[index]
            if (node.isStyleDeclaration()) {
                flushSegment()
                updateActiveDeclaration(activeDeclarations, node)
                index++
                while (index < nodes.size && (nodes[index] as? LatexNode.Space)?.type == LatexNode.Space.SpaceType.SOURCE) {
                    index++
                }
            } else {
                segment.add(node)
                index++
            }
        }
        flushSegment()
        return result
    }

    private fun LatexNode.isStyleDeclaration(): Boolean = when (this) {
        is LatexNode.Color -> isDeclaration
        is LatexNode.Style -> content.isEmpty()
        is LatexNode.MathStyle -> content.isEmpty()
        is LatexNode.FontSize -> content.isEmpty()
        else -> false
    }

    private fun updateActiveDeclaration(activeDeclarations: MutableList<LatexNode>, declaration: LatexNode) {
        if (declaration is LatexNode.Style) {
            val type = resolveShapeDeclaration(declaration.styleType, activeDeclarations)
            activeDeclarations.removeAll { it is LatexNode.Style && type.supersedes(it.styleType) }
            activeDeclarations.add(if (type == declaration.styleType) declaration else declaration.copy(styleType = type))
            return
        }
        val existingIndex = activeDeclarations.indexOfLast { existing ->
            (existing is LatexNode.Color && declaration is LatexNode.Color) ||
                (existing is LatexNode.MathStyle && declaration is LatexNode.MathStyle) ||
                (existing is LatexNode.FontSize && declaration is LatexNode.FontSize)
        }
        if (existingIndex >= 0) {
            activeDeclarations[existingIndex] = declaration
        } else {
            activeDeclarations.add(declaration)
        }
    }

    private fun resolveShapeDeclaration(type: StyleType, declarations: List<LatexNode>): StyleType {
        if (type != StyleType.TEXT_UPRIGHT && type != StyleType.TEXT_EMPHASIS) return type
        // Resolve a locally known slope before deduplication drops its declaration.
        val previousSlope = declarations.asReversed().firstNotNullOfOrNull {
            (it as? LatexNode.Style)?.styleType?.slopedShape
        }
        return when (previousSlope) {
            true -> StyleType.TEXT_STRAIGHTEN
            false -> if (type == StyleType.TEXT_UPRIGHT) StyleType.TEXT_NORMAL_SHAPE else StyleType.TEXT_ITALIC
            null -> if (type == StyleType.TEXT_EMPHASIS &&
                declarations.any { it is LatexNode.Style && it.styleType == StyleType.TEXT_EMPHASIS }
            ) StyleType.TEXT_INHERIT_SLOPE else type
        }
    }

    private fun wrapWithDeclarations(content: List<LatexNode>, declarations: List<LatexNode>): LatexNode {
        var body = content
        for (declaration in declarations.asReversed()) {
            val range = mergeRange(body)
            val node = when (declaration) {
                is LatexNode.Color -> declaration.copy(
                    content = body, isDeclaration = false,
                    sourceRange = declaration.sourceRange.mergeWith(range)
                )
                is LatexNode.Style -> declaration.copy(
                    content = listOf(if (body.size == 1) body[0] else LatexNode.Group(body, range)),
                    sourceRange = declaration.sourceRange.mergeWith(range)
                )
                is LatexNode.MathStyle -> declaration.copy(
                    content = body,
                    sourceRange = declaration.sourceRange.mergeWith(range)
                )
                is LatexNode.FontSize -> declaration.copy(
                    content = body,
                    sourceRange = declaration.sourceRange.mergeWith(range)
                )
                else -> if (body.size == 1) body[0] else LatexNode.Group(body, range)
            }
            body = listOf(node)
        }
        return body.single()
    }

    private fun mergeRange(nodes: List<LatexNode>): SourceRange? {
        return nodes.mapNotNull { it.sourceRange }.reduceOrNull { acc, range -> acc.merge(range) }
    }

    private fun SourceRange?.mergeWith(other: SourceRange?): SourceRange? = when {
        this != null && other != null -> merge(other)
        this != null -> this
        else -> other
    }
}
