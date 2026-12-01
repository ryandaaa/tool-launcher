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
    val launchCount: Int = 0,
    val labelLower: String = label.lowercase()
)

data class TerminalCommand(
    val id: Long = 0L,
    val prefix: String,
    val label: String,
    val urlTemplate: String,
    val isPinnedChip: Boolean = true
)

data class SystemSettingShortcut(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>
)

sealed interface MathResult {
    data class Success(val expression: String, val value: Double, val formatted: String) : MathResult
    data class Incomplete(val expression: String) : MathResult
    data class Error(val expression: String, val message: String) : MathResult
}

sealed interface TerminalResult {
    data class CalculatorResult(val mathResult: MathResult) : TerminalResult
    data class UnitConversionResult(
        val expression: String,
        val formattedResult: String,
        val copyValue: String
    ) : TerminalResult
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
    data class SystemSettingAction(
        val setting: SystemSettingShortcut
    ) : TerminalResult
}

object UnitConverter {
    private val pattern = Regex("""^\s*([-+]?\d+(?:\.\d+)?)\s*([a-zA-Z]+)\s+(?:to|ke|in)\s+([a-zA-Z]+)\s*$""", RegexOption.IGNORE_CASE)

    private val lengthToMeters = mapOf(
        "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
        "in" to 0.0254, "ft" to 0.3048, "yd" to 0.9144, "mi" to 1609.344
    )

    private val massToGrams = mapOf(
        "mg" to 0.001, "g" to 1.0, "kg" to 1000.0, "oz" to 28.349523125, "lb" to 453.59237
    )

    private val dataToBytes = mapOf(
        "b" to 1.0, "kb" to 1024.0, "mb" to 1024.0 * 1024.0,
        "gb" to 1024.0 * 1024.0 * 1024.0, "tb" to 1024.0 * 1024.0 * 1024.0 * 1024.0
    )

    private val timeToSeconds = mapOf(
        "s" to 1.0, "sec" to 1.0, "detik" to 1.0,
        "min" to 60.0, "menit" to 60.0,
        "h" to 3600.0, "hr" to 3600.0, "jam" to 3600.0,
        "d" to 86400.0, "hari" to 86400.0
    )

    fun tryConvert(rawExpr: String): TerminalResult.UnitConversionResult? {
        val match = pattern.matchEntire(rawExpr) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = match.groupValues[2].lowercase()
        val to = match.groupValues[3].lowercase()

        val converted = convertTemperature(value, from, to)
            ?: convertLinear(value, from, to, lengthToMeters)
            ?: convertLinear(value, from, to, massToGrams)
            ?: convertLinear(value, from, to, dataToBytes)
            ?: convertLinear(value, from, to, timeToSeconds)
            ?: return null

        val formattedNum = MathEvaluator.formatNumber(converted)
        return TerminalResult.UnitConversionResult(
            expression = rawExpr.trim(),
            formattedResult = "$formattedNum $to",
            copyValue = formattedNum
        )
    }

    private fun convertLinear(value: Double, from: String, to: String, table: Map<String, Double>): Double? {
        val f = table[from] ?: return null
        val t = table[to] ?: return null
        return value * f / t
    }

    private fun convertTemperature(value: Double, from: String, to: String): Double? {
        val valid = setOf("c", "f", "k")
        if (from !in valid || to !in valid) return null
        val celsius = when (from) {
            "c" -> value
            "f" -> (value - 32.0) * 5.0 / 9.0
            "k" -> value - 273.15
            else -> return null
        }
        return when (to) {
            "c" -> celsius
            "f" -> celsius * 9.0 / 5.0 + 32.0
            "k" -> celsius + 273.15
            else -> null
        }
    }
}

object SystemSettingsCatalog {
    val ALL = listOf(
        SystemSettingShortcut("wifi", "Wi-Fi & Internet", "Pengaturan jaringan dan Wi-Fi", listOf("wifi", "wi-fi", "internet", "jaringan", "data")),
        SystemSettingShortcut("bluetooth", "Bluetooth", "Perangkat Bluetooth terhubung", listOf("bluetooth", "bt", "headset", "tws")),
        SystemSettingShortcut("battery", "Baterai", "Penggunaan daya dan hemat baterai", listOf("baterai", "battery", "daya", "power")),
        SystemSettingShortcut("display", "Layar & Kecerahan", "Kecerahan, refresh rate, tampilan", listOf("layar", "display", "kecerahan", "brightness", "hz")),
        SystemSettingShortcut("sound", "Suara & Volume", "Volume media, dering, getar", listOf("suara", "sound", "volume", "audio", "dering")),
        SystemSettingShortcut("storage", "Penyimpanan", "Kapasitas memori internal", listOf("penyimpanan", "storage", "memori")),
        SystemSettingShortcut("apps", "Aplikasi", "Kelola aplikasi terinstal", listOf("aplikasi", "apps", "kelola app")),
        SystemSettingShortcut("notifications", "Akses Notifikasi", "Izin Notification Listener", listOf("notifikasi", "notification", "akses notif")),
        SystemSettingShortcut("home", "Default Home", "Pilih launcher utama Android", listOf("home", "launcher", "default")),
        SystemSettingShortcut("location", "Lokasi / GPS", "Pengaturan lokasi perangkat", listOf("lokasi", "location", "gps"))
    )

    fun match(query: String): List<SystemSettingShortcut> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val result = ArrayList<SystemSettingShortcut>(3)
        for (i in 0 until ALL.size) {
            val item = ALL[i]
            var hit = item.title.contains(q, ignoreCase = true)
            if (!hit) {
                val kws = item.keywords
                for (k in 0 until kws.size) {
                    val kw = kws[k]
                    if (kw.contains(q) || q.contains(kw)) {
                        hit = true
                        break
                    }
                }
            }
            if (hit) {
                result.add(item)
                if (result.size == 3) break
            }
        }
        return result
    }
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

        // 1. Inline Calculator OR Offline Unit Converter: "= <expr>"
        if (trimmedStart.startsWith("=")) {
            val expr = trimmedStart.substring(1).trim()
            if (expr.isEmpty()) {
                return listOf(TerminalResult.CalculatorResult(MathResult.Incomplete("")))
            }
            UnitConverter.tryConvert(expr)?.let { conv ->
                return listOf(conv)
            }
            return listOf(TerminalResult.CalculatorResult(MathEvaluator.evaluate(expr)))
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

        // 4. Universal Search Mode: Fuzzy App Ranking + System Settings Shortcuts
        val query = trimmedStart.trim()
        val appResults = rankApps(query, apps)
            .take(maxAppResults)
            .map { (app, score) -> TerminalResult.AppLaunchAction(app, score) }
        val settingResults = SystemSettingsCatalog.match(query)
            .map { TerminalResult.SystemSettingAction(it) }

        return buildList {
            addAll(appResults)
            addAll(settingResults)
        }
    }

    fun encodeQuery(query: String): String {
        return URLEncoder.encode(query, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private val rankedComparator = Comparator<Pair<TerminalAppItem, Int>> { a, b ->
        val scoreCmp = b.second.compareTo(a.second)
        if (scoreCmp != 0) return@Comparator scoreCmp
        val launchCmp = b.first.launchCount.compareTo(a.first.launchCount)
        if (launchCmp != 0) return@Comparator launchCmp
        a.first.labelLower.compareTo(b.first.labelLower)
    }

    private val emptyQueryComparator = Comparator<TerminalAppItem> { a, b ->
        val launchCmp = b.launchCount.compareTo(a.launchCount)
        if (launchCmp != 0) return@Comparator launchCmp
        a.labelLower.compareTo(b.labelLower)
    }

    fun rankApps(query: String, apps: List<TerminalAppItem>): List<Pair<TerminalAppItem, Int>> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            val copy = ArrayList<TerminalAppItem>(apps.size)
            copy.addAll(apps)
            copy.sortWith(emptyQueryComparator)
            val out = ArrayList<Pair<TerminalAppItem, Int>>(copy.size)
            for (i in 0 until copy.size) {
                val app = copy[i]
                out.add(app to app.launchCount)
            }
            return out
        }

        val matches = ArrayList<Pair<TerminalAppItem, Int>>(16)
        for (i in 0 until apps.size) {
            val app = apps[i]
            val matchScore = scoreAppMatch(q, app.labelLower)
            if (matchScore > 0) {
                val usageBoost = minOf(app.launchCount * 5, 150)
                matches.add(app to (matchScore + usageBoost))
            }
        }
        matches.sortWith(rankedComparator)
        return matches
    }

    private fun isWordSeparator(c: Char): Boolean {
        return c == ' ' || c == '-' || c == '_' || c == '.'
    }

    private fun hasWordStartingWith(target: String, query: String): Boolean {
        val tLen = target.length
        val qLen = query.length
        if (qLen > tLen) return false
        var i = 0
        while (i <= tLen - qLen) {
            if (i == 0 || isWordSeparator(target[i - 1])) {
                if (target.regionMatches(i, query, 0, qLen, ignoreCase = false)) {
                    return true
                }
            }
            i++
        }
        return false
    }

    internal fun scoreAppMatch(query: String, target: String): Int {
        val qLen = query.length
        val tLen = target.length
        if (qLen == 0 || tLen == 0) return 0
        if (tLen == qLen && target == query) return 1000
        if (target.startsWith(query)) return 800 - (tLen - qLen).coerceAtMost(100)

        if (hasWordStartingWith(target, query)) {
            return 650 - (tLen - qLen).coerceAtMost(100)
        }

        val subIndex = target.indexOf(query)
        if (subIndex >= 0) {
            return 500 - subIndex * 5
        }

        var qIdx = 0
        var consecutive = 0
        var maxConsecutive = 0
        var wordBoundaryHits = 0
        var firstHit = -1

        var tIdx = 0
        while (tIdx < tLen && qIdx < qLen) {
            val ch = target[tIdx]
            if (ch == query[qIdx]) {
                if (firstHit == -1) firstHit = tIdx
                val isBoundary = tIdx == 0 || isWordSeparator(target[tIdx - 1])
                if (isBoundary) wordBoundaryHits++
                consecutive++
                if (consecutive > maxConsecutive) maxConsecutive = consecutive
                qIdx++
            } else {
                consecutive = 0
            }
            tIdx++
        }

        if (qIdx == qLen) {
            val base = 250
            val boundaryBonus = wordBoundaryHits * 35
            val consecutiveBonus = maxConsecutive * 20
            val positionPenalty = (firstHit.coerceAtLeast(0)) * 4
            val lengthPenalty = (tLen - qLen).coerceAtMost(60)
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

        val last = tokens.last()
        if (last is Token.Op || last is Token.LParen) {
            return MathResult.Incomplete(expression)
        }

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
                ch == ',' -> i++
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
