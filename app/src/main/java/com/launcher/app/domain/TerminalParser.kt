package com.launcher.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs

data class TerminalAppItem(
    val packageName: String,
    val activityName: String,
    val label: String,
    val launchCount: Int = 0
)

data class TerminalCommand(
    val id: Long = 0L,
    val prefix: String,
    val label: String,
    val urlTemplate: String,
    val isPinnedChip: Boolean = true
)

sealed interface MathResult {
    data class Success(val expression: String, val value: Double, val formatted: String) : MathResult
    data class Incomplete(val expression: String) : MathResult
    data class Error(val expression: String, val message: String) : MathResult
}

sealed interface TerminalResult {
    data class CalculatorResult(val mathResult: MathResult) : TerminalResult
    data class WebCommandAction(
        val command: TerminalCommand,
        val rawQuery: String,
        val encodedUrl: String
    ) : TerminalResult
    data class AppLaunchAction(
        val app: TerminalAppItem,
        val score: Int
    ) : TerminalResult
    data class AppInfoAction(
        val app: TerminalAppItem,
        val score: Int
    ) : TerminalResult
}

object TerminalParser {

    fun parse(
        rawInput: String,
        apps: List<TerminalAppItem>,
        commands: List<TerminalCommand>,
        maxAppResults: Int = 12
    ): List<TerminalResult> {
        val trimmedStart = rawInput.trimStart()
        if (trimmedStart.isEmpty()) {
            return apps
                .sortedWith(
                    compareByDescending<TerminalAppItem> { it.launchCount }
                        .thenBy { it.label.lowercase() }
                )
                .take(maxAppResults)
                .map { TerminalResult.AppLaunchAction(it, it.launchCount) }
        }

        // 1. Inline Calculator Mode: "= <expr>" or "=<expr>"
        if (trimmedStart.startsWith("=")) {
            val expr = trimmedStart.substring(1).trim()
            val result = if (expr.isEmpty()) {
                MathResult.Incomplete("")
            } else {
                MathEvaluator.evaluate(expr)
            }
            return listOf(TerminalResult.CalculatorResult(result))
        }

        // 2. App Info Mode: "! <app_name>"
        if (trimmedStart.startsWith("! ") || trimmedStart == "!") {
            val query = trimmedStart.removePrefix("!").trim()
            val matchedApps = if (query.isEmpty()) {
                apps.sortedWith(
                    compareByDescending<TerminalAppItem> { it.launchCount }
                        .thenBy { it.label.lowercase() }
                ).take(maxAppResults).map { it to it.launchCount }
            } else {
                rankApps(query, apps).take(maxAppResults)
            }
            return matchedApps.map { (app, score) -> TerminalResult.AppInfoAction(app, score) }
        }

        // 3. Quoteless Prefix Web Command: "<prefix><space><query>"
        val spaceIndex = trimmedStart.indexOf(' ')
        if (spaceIndex > 0) {
            val firstToken = trimmedStart.substring(0, spaceIndex).lowercase()
            val matchedCommand = commands.firstOrNull { it.prefix.equals(firstToken, ignoreCase = true) }
            if (matchedCommand != null) {
                val rawQuery = trimmedStart.substring(spaceIndex + 1).trim()
                val encodedQuery = encodeQuery(rawQuery)
                val encodedUrl = matchedCommand.urlTemplate.replace("{query}", encodedQuery)
                val primary = TerminalResult.WebCommandAction(
                    command = matchedCommand,
                    rawQuery = rawQuery,
                    encodedUrl = encodedUrl
                )
                val secondaryApps = if (rawQuery.isNotEmpty()) {
                    rankApps(rawQuery, apps)
                        .take(3)
                        .map { (app, score) -> TerminalResult.AppLaunchAction(app, score) }
                } else {
                    emptyList()
                }
                return buildList {
                    add(primary)
                    addAll(secondaryApps)
                }
            }
        }

        // 4. Default Mode: Fuzzy / Subsequence + Prefix App Search with launchCount boost
        val query = trimmedStart.trim()
        return rankApps(query, apps)
            .take(maxAppResults)
            .map { (app, score) -> TerminalResult.AppLaunchAction(app, score) }
    }

    fun encodeQuery(query: String): String {
        return URLEncoder.encode(query, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    fun rankApps(query: String, apps: List<TerminalAppItem>): List<Pair<TerminalAppItem, Int>> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            return apps
                .sortedWith(
                    compareByDescending<TerminalAppItem> { it.launchCount }
                        .thenBy { it.label.lowercase() }
                )
                .map { it to it.launchCount }
        }

        return apps.mapNotNull { app ->
            val matchScore = scoreAppMatch(q, app.label.lowercase())
            if (matchScore <= 0) {
                null
            } else {
                // Boost by launchCount without letting frequency drown out exact/prefix matches
                val usageBoost = minOf(app.launchCount * 5, 150)
                app to (matchScore + usageBoost)
            }
        }.sortedWith(
            compareByDescending<Pair<TerminalAppItem, Int>> { it.second }
                .thenByDescending { it.first.launchCount }
                .thenBy { it.first.label.lowercase() }
        )
    }

    internal fun scoreAppMatch(query: String, target: String): Int {
        if (query.isEmpty() || target.isEmpty()) return 0
        if (target == query) return 1000
        if (target.startsWith(query)) return 800 - (target.length - query.length).coerceAtMost(100)

        // Word-start prefix match (e.g., "music" in "YouTube Music")
        val words = target.split(' ', '-', '_', '.')
        if (words.any { it.startsWith(query) }) {
            return 650 - (target.length - query.length).coerceAtMost(100)
        }

        // Contiguous substring match
        val subIndex = target.indexOf(query)
        if (subIndex >= 0) {
            return 500 - subIndex * 5
        }

        // Acronym / initials match (e.g., "wa" -> "WhatsApp" or "ytm" -> "YouTube Music")
        var qIdx = 0
        var consecutive = 0
        var maxConsecutive = 0
        var wordBoundaryHits = 0
        var firstHit = -1

        for (tIdx in target.indices) {
            if (qIdx < query.length && target[tIdx] == query[qIdx]) {
                if (firstHit == -1) firstHit = tIdx
                val isBoundary = tIdx == 0 ||
                    target[tIdx - 1] in charArrayOf(' ', '-', '_', '.') ||
                    (tIdx > 0 && target[tIdx - 1].isLowerCase() && target[tIdx].isUpperCase())
                if (isBoundary) wordBoundaryHits++
                consecutive++
                if (consecutive > maxConsecutive) maxConsecutive = consecutive
                qIdx++
            } else {
                consecutive = 0
            }
        }

        if (qIdx == query.length) {
            val base = 250
            val boundaryBonus = wordBoundaryHits * 35
            val consecutiveBonus = maxConsecutive * 20
            val positionPenalty = (firstHit.coerceAtLeast(0)) * 4
            val lengthPenalty = (target.length - query.length).coerceAtMost(60)
            return (base + boundaryBonus + consecutiveBonus - positionPenalty - lengthPenalty).coerceAtLeast(10)
        }

        return 0
    }
}

object MathEvaluator {

    private sealed interface Token {
        data class Number(val value: Double) : Token
        data class Op(val char: Char) : Token
        data object Percent : Token
        data object LParen : Token
        data object RParen : Token
    }

    fun evaluate(expression: String): MathResult {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return MathResult.Incomplete(expression)

        val tokens = tokenize(trimmed) ?: return MathResult.Error(expression, "Karakter tidak valid")
        if (tokens.isEmpty()) return MathResult.Incomplete(expression)

        // Check for obvious trailing incomplete tokens
        val last = tokens.last()
        if (last is Token.Op || last is Token.LParen) {
            return MathResult.Incomplete(expression)
        }

        // Check unmatched open parentheses
        val openCount = tokens.count { it is Token.LParen }
        val closeCount = tokens.count { it is Token.RParen }
        if (openCount > closeCount) {
            return MathResult.Incomplete(expression)
        }
        if (closeCount > openCount) {
            return MathResult.Error(expression, "Kurung tidak seimbang")
        }

        return try {
            val parser = Parser(tokens)
            val result = parser.parseExpression()
            if (parser.hasMore()) {
                MathResult.Error(expression, "Ekspresi tidak valid")
            } else if (result.isNaN() || result.isInfinite()) {
                MathResult.Error(expression, "Tidak dapat membagi dengan nol")
            } else {
                MathResult.Success(
                    expression = trimmed,
                    value = result,
                    formatted = formatNumber(result)
                )
            }
        } catch (e: ArithmeticException) {
            MathResult.Error(expression, e.message ?: "Kesalahan aritmatika")
        } catch (_: IncompleteExpressionException) {
            MathResult.Incomplete(expression)
        } catch (e: IllegalArgumentException) {
            MathResult.Error(expression, e.message ?: "Ekspresi tidak valid")
        }
    }

    private class IncompleteExpressionException : RuntimeException()

    private fun tokenize(input: String): List<Token>? {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> i++
                ch.isDigit() || ch == '.' -> {
                    val start = i
                    var dotCount = 0
                    while (i < input.length && (input[i].isDigit() || input[i] == '.')) {
                        if (input[i] == '.') dotCount++
                        i++
                    }
                    if (dotCount > 1) return null
                    val numStr = input.substring(start, i)
                    val value = numStr.toDoubleOrNull() ?: return null
                    tokens.add(Token.Number(value))
                }
                ch == '+' || ch == '-' || ch == '*' || ch == '/' -> {
                    tokens.add(Token.Op(ch))
                    i++
                }
                ch == 'x' || ch == 'X' || ch == '×' -> {
                    tokens.add(Token.Op('*'))
                    i++
                }
                ch == '÷' -> {
                    tokens.add(Token.Op('/'))
                    i++
                }
                ch == '%' -> {
                    tokens.add(Token.Percent)
                    i++
                }
                ch == '(' -> {
                    tokens.add(Token.LParen)
                    i++
                }
                ch == ')' -> {
                    tokens.add(Token.RParen)
                    i++
                }
                ch == ',' -> {
                    // Allow comma as thousands separator only when surrounded by digits, else ignore
                    i++
                }
                else -> return null
            }
        }
        return tokens
    }

    private data class TermValue(val value: Double, val isPercent: Boolean)

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0

        fun hasMore(): Boolean = pos < tokens.size

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun consume(): Token = tokens[pos++]

        fun parseExpression(): Double {
            var left = parseTerm().value
            while (true) {
                val next = peek()
                if (next is Token.Op && (next.char == '+' || next.char == '-')) {
                    consume()
                    val right = parseTerm()
                    val rhs = if (right.isPercent) left * right.value else right.value
                    left = if (next.char == '+') left + rhs else left - rhs
                } else {
                    break
                }
            }
            return left
        }

        private fun parseTerm(): TermValue {
            val first = parseFactor()
            var left = first.value
            var isPurePercent = first.isPercent
            while (true) {
                val next = peek()
                if (next is Token.Op && (next.char == '*' || next.char == '/')) {
                    consume()
                    val right = parseFactor()
                    isPurePercent = false
                    left = if (next.char == '*') {
                        left * right.value
                    } else {
                        if (right.value == 0.0) throw ArithmeticException("Tidak dapat membagi dengan nol")
                        left / right.value
                    }
                } else {
                    break
                }
            }
            return TermValue(left, isPurePercent)
        }

        private fun parseFactor(): TermValue {
            val next = peek() ?: throw IncompleteExpressionException()
            return when (next) {
                is Token.Op -> {
                    if (next.char == '+') {
                        consume()
                        parseFactor()
                    } else if (next.char == '-') {
                        consume()
                        val f = parseFactor()
                        TermValue(-f.value, f.isPercent)
                    } else {
                        throw IllegalArgumentException("Operator tidak terduga: ${next.char}")
                    }
                }
                is Token.Number -> {
                    consume()
                    var value = next.value
                    var isPct = false
                    while (peek() is Token.Percent) {
                        consume()
                        value /= 100.0
                        isPct = true
                    }
                    TermValue(value, isPct)
                }
                is Token.LParen -> {
                    consume()
                    val value = parseExpression()
                    val closing = peek() ?: throw IncompleteExpressionException()
                    if (closing !is Token.RParen) {
                        throw IllegalArgumentException("Kurung tutup diharapkan")
                    }
                    consume()
                    var result = value
                    var isPct = false
                    while (peek() is Token.Percent) {
                        consume()
                        result /= 100.0
                        isPct = true
                    }
                    TermValue(result, isPct)
                }
                else -> throw IllegalArgumentException("Token tidak valid")
            }
        }
    }

    internal fun formatNumber(value: Double): String {
        if (abs(value) < 1e-12) return "0"
        val bd = BigDecimal.valueOf(value)
            .setScale(6, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return bd.toPlainString()
    }
}
