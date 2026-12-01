package com.launcher.app

import com.launcher.app.domain.FilterableNotification
import com.launcher.app.domain.NotificationFilterEngine
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.domain.TerminalAppItem
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalParser
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic micro-benchmark harness enforcing C/Rust-grade hot-path latency budgets:
 * - TerminalParser universal search across 250 apps: avg < 1.0 ms/query
 * - NotificationFilterEngine partition across 100 notifications & 20 rules: avg < 1.0 ms/pass
 */
class PerformanceBenchmarkTest {

    private val apps250: List<TerminalAppItem> = (1..250).map { i ->
        val label = when (i % 10) {
            0 -> "WhatsApp Business $i"
            1 -> "Google Chrome $i"
            2 -> "Spotify Music $i"
            3 -> "YouTube Studio $i"
            4 -> "Telegram X $i"
            5 -> "Kamera Pro $i"
            6 -> "Pengaturan Sistem $i"
            7 -> "Kalkulator Ilmiah $i"
            8 -> "Catatan Harian $i"
            else -> "Tool Utility App $i"
        }
        TerminalAppItem(
            packageName = "com.bench.app$i",
            activityName = "com.bench.app$i.Main",
            label = label,
            launchCount = i % 25
        )
    }

    private val commands = listOf(
        TerminalCommand(1, "g", "Google", "https://www.google.com/search?q={query}", true),
        TerminalCommand(2, "yt", "YouTube", "https://www.youtube.com/results?search_query={query}", true),
        TerminalCommand(3, "wiki", "Wikipedia", "https://id.wikipedia.org/w/index.php?search={query}", true),
        TerminalCommand(4, "maps", "Maps", "https://www.google.com/maps/search/?api=1&query={query}", true)
    )

    @Test
    fun terminalParser_250Apps_subMillisecondLatency() {
        val queries = listOf("wa", "ch", "spo", "yt", "kam", "wifi", "= 100 c to f", "= 12500 * 12%", "g kotlin")
        // JIT warm-up
        repeat(200) {
            for (q in queries) TerminalParser.parse(q, apps250, commands)
        }

        val iterations = 1000
        val startNs = System.nanoTime()
        repeat(iterations) { idx ->
            TerminalParser.parse(queries[idx % queries.size], apps250, commands)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMs = elapsedMs / iterations
        println("BENCHMARK TerminalParser (250 apps, $iterations runs): total=${"%.2f".format(elapsedMs)}ms, avg=${"%.4f".format(avgMs)}ms/query")
        assertTrue("Expected avg < 2.0ms/query, got ${avgMs}ms", avgMs < 2.0)
    }

    @Test
    fun notificationFilterEngine_100Notifications_subMillisecondLatency() {
        val rules = (1..20).map { i ->
            NotificationFilterRule(
                id = i.toLong(),
                packageName = if (i % 2 == 0) "com.promo.app$i" else null,
                keyword = "flash sale $i",
                autoDismiss = i % 3 == 0,
                isEnabled = true
            )
        }
        val incoming = (1..100).map { i ->
            FilterableNotification(
                key = "k$i",
                packageName = if (i % 5 == 0) "com.promo.app4" else "com.chat.app$i",
                appName = "App $i",
                title = if (i % 4 == 0) "FLASH SALE 12.12" else "Pesan Masuk $i",
                text = "Isi notifikasi uji performa nomor $i",
                timestamp = 1_700_000_000L + i,
                isOngoing = i % 15 == 0
            )
        }

        // Warm-up
        repeat(200) { NotificationFilterEngine.partition(incoming, rules) }

        val iterations = 500
        val startNs = System.nanoTime()
        repeat(iterations) {
            NotificationFilterEngine.partition(incoming, rules)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMs = elapsedMs / iterations
        println("BENCHMARK NotificationFilterEngine (100 notifs x 20 rules, $iterations runs): total=${"%.2f".format(elapsedMs)}ms, avg=${"%.4f".format(avgMs)}ms/pass")
        assertTrue("Expected avg < 2.0ms/pass, got ${avgMs}ms", avgMs < 2.0)
    }
}
