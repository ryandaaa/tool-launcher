package com.launcher.app

import com.launcher.app.domain.FilterableNotification
import com.launcher.app.domain.NotificationBucket
import com.launcher.app.domain.NotificationFilterEngine
import com.launcher.app.domain.NotificationFilterRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterEngineTest {

    private fun notif(
        key: String = "k1",
        pkg: String = "com.shopee.id",
        title: String = "Flash Sale Dimulai!",
        text: String = "Diskon 90% khusus hari ini",
        isOngoing: Boolean = false
    ) = FilterableNotification(
        key = key,
        packageName = pkg,
        appName = "Shopee",
        title = title,
        text = text,
        timestamp = 1_700_000_000_000L,
        isOngoing = isOngoing
    )

    @Test
    fun packageOnlyRule_mutesAllNotificationsFromPackage() {
        val rules = listOf(NotificationFilterRule(id = 1, packageName = "com.shopee.id", keyword = null, autoDismiss = false))
        val decision = NotificationFilterEngine.evaluate(notif(), rules)
        assertEquals(NotificationBucket.MUTED, decision.bucket)
        assertFalse(decision.shouldAutoDismiss)

        val otherApp = NotificationFilterEngine.evaluate(notif(pkg = "com.whatsapp", title = "Budi", text = "Halo"), rules)
        assertEquals(NotificationBucket.INBOX, otherApp.bucket)
    }

    @Test
    fun globalKeywordRule_matchesCaseInsensitivelyInTitleOrText() {
        val rules = listOf(NotificationFilterRule(id = 2, packageName = null, keyword = "flash sale", autoDismiss = true))
        val decision = NotificationFilterEngine.evaluate(notif(pkg = "com.tokopedia.tkpd"), rules)
        assertEquals(NotificationBucket.MUTED, decision.bucket)
        assertTrue(decision.shouldAutoDismiss)
    }

    @Test
    fun combinedPackageAndKeywordRule_requiresBothToMatch() {
        val rules = listOf(
            NotificationFilterRule(id = 3, packageName = "com.shopee.id", keyword = "promo", autoDismiss = true)
        )
        val noKwMatch = NotificationFilterEngine.evaluate(notif(title = "Paket tiba", text = "Kurir di depan"), rules)
        assertEquals(NotificationBucket.INBOX, noKwMatch.bucket)

        val bothMatch = NotificationFilterEngine.evaluate(notif(title = "PROMO gajian", text = "Cek sekarang"), rules)
        assertEquals(NotificationBucket.MUTED, bothMatch.bucket)
        assertTrue(bothMatch.shouldAutoDismiss)
    }

    @Test
    fun disabledRule_isIgnored() {
        val rules = listOf(
            NotificationFilterRule(id = 4, packageName = "com.shopee.id", keyword = null, autoDismiss = true, isEnabled = false)
        )
        val decision = NotificationFilterEngine.evaluate(notif(), rules)
        assertEquals(NotificationBucket.INBOX, decision.bucket)
        assertFalse(decision.shouldAutoDismiss)
    }

    @Test
    fun ongoingNotification_fallsBackToMutedWithoutAutoDismiss() {
        val rules = listOf(
            NotificationFilterRule(id = 5, packageName = null, keyword = "berjalan di latar belakang", autoDismiss = true)
        )
        val ongoing = notif(
            pkg = "android",
            title = "Sistem Android",
            text = "Aplikasi berjalan di latar belakang",
            isOngoing = true
        )
        val decision = NotificationFilterEngine.evaluate(ongoing, rules)
        assertEquals(NotificationBucket.MUTED, decision.bucket)
        assertFalse(decision.shouldAutoDismiss)
    }

    @Test
    fun partition_separatesInboxAndMutedCleanly() {
        val rules = listOf(
            NotificationFilterRule(id = 6, packageName = null, keyword = "promo", autoDismiss = false)
        )
        val list = listOf(
            notif(key = "1", pkg = "com.whatsapp", title = "Budi", text = "Jadi ketemu?"),
            notif(key = "2", pkg = "com.shopee.id", title = "Promo 12.12", text = "Gratis ongkir"),
            notif(key = "3", pkg = "com.gmail", title = "Tagihan", text = "Invoice bulan ini")
        )
        val (inbox, muted) = NotificationFilterEngine.partition(list, rules)
        assertEquals(2, inbox.size)
        assertEquals(1, muted.size)
        assertEquals("2", muted.first().key)
    }
}
