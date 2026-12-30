package com.xiaoman.ledger.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「我的」页个人卡：游客 / 未登录不得残留上一账号的昵称、头像与记账数据；已登录显示当前账号资料 */
class ProfileCardDisplayTest {
    @Test
    fun guestHidesPreviousAccountProfileAndLedgerStats() {
        val card = buildProfileCardDisplay(
            signedIn = false,
            profileName = "上一账号的昵称",
            profileAvatar = "/data/avatar/prev.png",
            transactionCount = 78,
            accountCount = 4,
            netWorthCents = 147549L,
            trackingDays = 30,
        )
        assertFalse(card.signedIn)
        assertEquals("未登录", card.name)
        assertEquals("", card.avatar)
        assertEquals("点击登录，同步你的账目", card.bio)
        assertEquals("0", card.transactionsValue)
        assertEquals("0", card.accountsValue)
        assertEquals("¥0", card.netValue)
        assertNull(card.trackingDays)
    }

    @Test
    fun signedInShowsCurrentAccountProfileAndStats() {
        val card = buildProfileCardDisplay(
            signedIn = true,
            profileName = "小明",
            profileAvatar = "/data/avatar/a.png",
            transactionCount = 78,
            accountCount = 4,
            netWorthCents = 147549L,
            trackingDays = 30,
        )
        assertTrue(card.signedIn)
        assertEquals("小明", card.name)
        assertEquals("/data/avatar/a.png", card.avatar)
        assertEquals("记录每一笔，心里有数。", card.bio)
        assertEquals("78", card.transactionsValue)
        assertEquals("4", card.accountsValue)
        assertEquals("¥1,475", card.netValue)
        assertEquals(30, card.trackingDays)
    }

    @Test
    fun signedInFormatsNegativeNetWorthAndHidesZeroTrackingDays() {
        val card = buildProfileCardDisplay(
            signedIn = true,
            profileName = "  ",
            profileAvatar = "",
            transactionCount = 1,
            accountCount = 2,
            netWorthCents = -4444L,
            trackingDays = 0,
        )
        assertEquals("青账", card.name)
        assertEquals("", card.avatar)
        assertEquals("−¥44.44", card.netValue)
        assertNull(card.trackingDays)
    }
}
