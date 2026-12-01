package com.launcher.app

import com.launcher.app.domain.MathResult
import com.launcher.app.domain.SystemSettingsCatalog
import com.launcher.app.domain.TerminalAppItem
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalParser
import com.launcher.app.domain.TerminalResult
import com.launcher.app.domain.UnitConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalParserTest {

    private val defaultCommands = listOf(
        TerminalCommand(1, "g", "Google", "https://www.google.com/search?q={query}", true),
        TerminalCommand(2, "yt", "YouTube", "https://www.youtube.com/results?search_query={query}", true),
        TerminalCommand(3, "wiki", "Wikipedia", "https://id.wikipedia.org/w/index.php?search={query}", true),
        TerminalCommand(4, "maps", "Google Maps", "https://www.google.com/maps/search/?api=1&query={query}", true)
    )

    private val sampleApps = listOf(
        TerminalAppItem("com.whatsapp", "com.whatsapp.Main", "WhatsApp", launchCount = 15),
        TerminalAppItem("com.android.camera", "com.android.camera.Camera", "Kamera", launchCount = 5),
        TerminalAppItem("com.spotify.music", "com.spotify.Main", "Spotify", launchCount = 20),
        TerminalAppItem("com.google.android.apps.youtube.music", "com.ytm.Main", "YouTube Music", launchCount = 8),
        TerminalAppItem("com.android.chrome", "com.chrome.Main", "Chrome", launchCount = 12),
        TerminalAppItem("org.wikipedia", "org.wikipedia.Main", "Wikipedia", launchCount = 2),
        TerminalAppItem("com.weather.a", "com.weather.A", "Weather Alpha", launchCount = 1),
        TerminalAppItem("com.weather.b", "com.weather.B", "Weather Beta", launchCount = 9)
    )

    @Test
    fun quotelessPrefixCommands_googleYoutubeWiki() {
        val gResults = TerminalParser.parse("g wikipedia", sampleApps, defaultCommands)
        val gAction = gResults.first() as TerminalResult.WebCommandAction
        assertEquals("g", gAction.command.prefix)
        assertEquals("wikipedia", gAction.rawQuery)
        assertEquals("https://www.google.com/search?q=wikipedia", gAction.encodedUrl)

        val ytResults = TerminalParser.parse("yt lofi hip hop", sampleApps, defaultCommands)
        val ytAction = ytResults.first() as TerminalResult.WebCommandAction
        assertEquals("yt", ytAction.command.prefix)
        assertEquals("lofi hip hop", ytAction.rawQuery)
        assertEquals("https://www.youtube.com/results?search_query=lofi%20hip%20hop", ytAction.encodedUrl)

        val wikiResults = TerminalParser.parse("WIKI soekarno", sampleApps, defaultCommands)
        val wikiAction = wikiResults.first() as TerminalResult.WebCommandAction
        assertEquals("wiki", wikiAction.command.prefix)
        assertEquals("https://id.wikipedia.org/w/index.php?search=soekarno", wikiAction.encodedUrl)
    }

    @Test
    fun urlEncoding_handlesSpacesAndSpecialCharacters() {
        val results = TerminalParser.parse("g c++ & kotlin? a+b", sampleApps, defaultCommands)
        val action = results.first() as TerminalResult.WebCommandAction
        assertEquals(
            "https://www.google.com/search?q=c%2B%2B%20%26%20kotlin%3F%20a%2Bb",
            action.encodedUrl
        )
    }

    @Test
    fun inlineCalculator_precedenceParenthesesAndPercentages() {
        val r1 = (TerminalParser.parse("= 12 + 8 * 2", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertTrue(r1 is MathResult.Success)
        assertEquals("28", (r1 as MathResult.Success).formatted)

        val r2 = (TerminalParser.parse("= (10 + 5) * 2", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertEquals("30", (r2 as MathResult.Success).formatted)

        val r3 = (TerminalParser.parse("= 150000 * 12%", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertEquals("18000", (r3 as MathResult.Success).formatted)

        val r4 = (TerminalParser.parse("= 100 + 10%", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertEquals("110", (r4 as MathResult.Success).formatted)

        val r5 = (TerminalParser.parse("= 200 - 25%", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertEquals("150", (r5 as MathResult.Success).formatted)
    }

    @Test
    fun inlineCalculator_divisionByZeroAndIncompleteExpressions_neverCrash() {
        val divZero = (TerminalParser.parse("= 10 / 0", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertTrue(divZero is MathResult.Error)

        val incomplete = (TerminalParser.parse("= 12 +", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertTrue(incomplete is MathResult.Incomplete)

        val unclosedParen = (TerminalParser.parse("= (10 + 5", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertTrue(unclosedParen is MathResult.Incomplete)

        val invalidChars = (TerminalParser.parse("= hello", sampleApps, defaultCommands).first() as TerminalResult.CalculatorResult).mathResult
        assertTrue(invalidChars is MathResult.Error)
    }

    @Test
    fun unitConverter_lengthMassTemperatureDataTime() {
        val tempRes = TerminalParser.parse("= 100 c to f", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("212", tempRes.copyValue)
        assertEquals("212 f", tempRes.formattedResult)

        val reverseTemp = TerminalParser.parse("= 32 f in c", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("0", reverseTemp.copyValue)

        val massRes = TerminalParser.parse("= 2.5 kg ke g", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("2500", massRes.copyValue)

        val dataRes = TerminalParser.parse("= 1 gb to mb", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("1024", dataRes.copyValue)

        val timeRes = TerminalParser.parse("= 2 jam ke menit", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("120", timeRes.copyValue)

        val lengthRes = TerminalParser.parse("= 100 cm to m", sampleApps, defaultCommands).first() as TerminalResult.UnitConversionResult
        assertEquals("1", lengthRes.copyValue)

        assertNull(UnitConverter.tryConvert("10 kg to km"))
    }

    @Test
    fun universalSearch_systemSettingsShortcuts() {
        val wifiResults = TerminalParser.parse("wifi", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.SystemSettingAction>()
        assertTrue(wifiResults.any { it.setting.id == "wifi" })

        val btResults = TerminalParser.parse("bluetooth", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.SystemSettingAction>()
        assertTrue(btResults.any { it.setting.id == "bluetooth" })

        val batteryResults = TerminalParser.parse("baterai", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.SystemSettingAction>()
        assertTrue(batteryResults.any { it.setting.id == "battery" })

        assertTrue(SystemSettingsCatalog.match("a").isEmpty())
    }

    @Test
    fun fuzzyAppRanking_andLaunchCountTieBreaking() {
        val waResults = TerminalParser.parse("wa", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.AppLaunchAction>()
        assertTrue(waResults.isNotEmpty())
        assertEquals("WhatsApp", waResults.first().app.label)

        val kamResults = TerminalParser.parse("kam", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.AppLaunchAction>()
        assertEquals("Kamera", kamResults.first().app.label)

        // Launch count tie-breaker: Weather Beta (9) beats Weather Alpha (1)
        val weatherResults = TerminalParser.parse("weather", sampleApps, defaultCommands)
            .filterIsInstance<TerminalResult.AppLaunchAction>()
        assertEquals("Weather Beta", weatherResults.first().app.label)
    }

    @Test
    fun appInfoCommand_returnsAppInfoActions() {
        val results = TerminalParser.parse("! spot", sampleApps, defaultCommands)
        assertTrue(results.isNotEmpty())
        val first = results.first() as TerminalResult.AppInfoAction
        assertEquals("com.spotify.music", first.app.packageName)
    }
}
