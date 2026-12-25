package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillWeekTest {
    private fun sub(
        id: String = "s",
        name: String = "Netflix",
        amount: Long = 2_500,
        currency: String = "CNY",
        cycle: String = "monthly",
        categoryId: String = "media",
        color: String = "#E50914",
        colorKey: String? = null,
        iconKind: String = "emoji",
        icon: String = "✨",
        status: String = "auto",
        reminderTime: String = "09:00",
        startDate: String = "2026-12-17",
        endDate: String? = null,
        createdAt: Long = 0,
    ) = Subscription(
        id = id, name = name, amount = amount, currency = currency, cycle = cycle,
        categoryId = categoryId, color = color, colorKey = colorKey, iconKind = iconKind,
        icon = icon, status = status, reminderTime = reminderTime, startDate = startDate,
        endDate = endDate, createdAt = createdAt,
    )

    @Test
    fun weeklyOccurrence() {
        val s = sub(cycle = "weekly", startDate = "2026-12-01")
        assertEquals(listOf("2026-12-15"), subscriptionOccurrenceDates(s, "2026-12-14", "2026-12-20"))
        assertEquals(listOf("2026-12-01"), subscriptionOccurrenceDates(s, "2026-12-01", "2026-12-01"))
        assertEquals(listOf("2026-12-01", "2026-12-08"), subscriptionOccurrenceDates(s, "2026-12-01", "2026-12-14"))
    }

    @Test
    fun monthlyAnchorsToStartDay() {
        val s = sub(startDate = "2026-01-31")
        assertEquals(
            listOf("2026-02-28", "2026-03-31"),
            subscriptionOccurrenceDates(s, "2026-02-01", "2026-03-31"),
        )
    }

    @Test
    fun quarterlyAndYearly() {
        val q = sub(cycle = "quarterly", startDate = "2026-01-10")
        assertEquals(listOf("2026-10-10"), subscriptionOccurrenceDates(q, "2026-10-05", "2026-10-11"))
        assertEquals(emptyList<String>(), subscriptionOccurrenceDates(q, "2026-12-14", "2026-12-20"))
        val y = sub(cycle = "yearly", startDate = "2024-12-16")
        assertEquals(listOf("2026-12-16"), subscriptionOccurrenceDates(y, "2026-12-14", "2026-12-20"))
    }

    @Test
    fun onceAndEndDateCutoff() {
        val once = sub(cycle = "once", startDate = "2026-12-16")
        assertEquals(listOf("2026-12-16"), subscriptionOccurrenceDates(once, "2026-12-14", "2026-12-20"))
        assertEquals(emptyList<String>(), subscriptionOccurrenceDates(once, "2026-12-17", "2026-12-23"))
        val ended = sub(startDate = "2026-10-05", endDate = "2026-12-05")
        assertEquals(emptyList<String>(), subscriptionOccurrenceDates(ended, "2026-12-14", "2026-12-20"))
        assertEquals(listOf("2026-12-05"), subscriptionOccurrenceDates(ended, "2026-12-01", "2026-12-20"))
    }

    @Test
    fun emptyStartDateFallsBackToRangeStart() {
        val s = sub(startDate = "")
        assertEquals(listOf("2026-12-14"), subscriptionOccurrenceDates(s, "2026-12-14", "2026-12-20"))
    }

    @Test
    fun buildWeekOrdersBillsAndPicksDefaultDay() {
        val subs = listOf(
            sub(id = "a", name = "Netflix", amount = 2_500, reminderTime = "09:00", createdAt = 1),
            sub(id = "b", name = "Spotify", amount = 1_500, categoryId = "music", color = "#1DB954", reminderTime = "08:00", createdAt = 2),
            sub(id = "c", name = "ChatGPT", status = "paused"),
            sub(id = "d", name = "Weekly", cycle = "weekly", startDate = "2026-12-15", reminderTime = "10:00"),
        )
        val week = buildBillWeek(subs, "2026-12-17")
        assertEquals("2026-12-14", week.weekStart)
        assertEquals("2026-12-20", week.weekEnd)
        assertEquals(7, week.days.size)
        assertEquals("一", week.days[0].weekday)
        assertEquals("日", week.days[6].weekday)
        assertTrue(week.days[3].isToday)
        assertEquals(17, week.days[3].dayOfMonth)
        // 今天（周四）有 Spotify + Netflix，按提醒时间排序
        assertEquals(listOf("Spotify", "Netflix"), week.days[3].bills.map { it.name })
        assertEquals(listOf("Weekly"), week.days[1].bills.map { it.name })
        assertEquals("2026-12-17", week.defaultIso)
        assertTrue(week.hasBills)
        // 暂停的订阅不计入
        assertTrue(week.days.none { day -> day.bills.any { it.name == "ChatGPT" } })
    }

    @Test
    fun defaultDayFallsBackToFirstBillDayOrToday() {
        val week = buildBillWeek(listOf(sub(id = "x", startDate = "2026-12-19")), "2026-12-17")
        assertEquals("2026-12-19", week.defaultIso)
        val empty = buildBillWeek(emptyList(), "2026-12-17")
        assertFalse(empty.hasBills)
        assertEquals("2026-12-17", empty.defaultIso)
    }

    @Test
    fun dueBillUsesBrandToneGlyphAndEmojiFallback() {
        val bill = buildBillWeek(listOf(sub(id = "a", name = "Netflix", categoryId = "media")), "2026-12-17")
            .days[3].bills.first()
        assertEquals("#E50914", bill.tone)
        assertEquals(BillGlyph.Play, bill.glyph)
        assertEquals("✨", bill.emoji)
        assertEquals("订阅", bill.kind)
        assertEquals("每月", bill.cycleLabel)

        val custom = buildBillWeek(
            listOf(sub(id = "b", name = "自定义服务", categoryId = "music", color = "#DDFF72", iconKind = "app", icon = "https://example.com/a.png")),
            "2026-12-17",
        ).days[3].bills.first()
        // 浅色 accent 时用渐变的 to 色做底，保证色块可见
        assertEquals("#6A7A36", custom.tone)
        assertEquals(BillGlyph.Note, custom.glyph)
        assertEquals("🎵", custom.emoji)
    }

    @Test
    fun labelsAndAmounts() {
        val week = buildBillWeek(
            listOf(
                sub(id = "a", name = "Netflix", amount = 2_500, reminderTime = "09:00"),
                sub(id = "b", name = "Spotify", amount = 1_500, categoryId = "music", color = "#1DB954", reminderTime = "08:00"),
            ),
            "2026-12-17",
        )
        assertEquals("12月17日 周四，Spotify ¥15.00 等 2 笔 到期", billDayLabel(week.days[3]))
        assertEquals("12月14日 周一，没有账单", billDayLabel(week.days[0]))
        val single = buildBillWeek(listOf(sub(id = "a", name = "Netflix", amount = 2_500)), "2026-12-17")
        assertEquals("12月17日 周四，Netflix ¥25.00 到期", billDayLabel(single.days[3]))
        assertEquals("¥25.00", formatBillAmount(2_500, "CNY"))
        assertEquals("$5.00", formatBillAmount(500, "USD"))
        assertEquals("−HK$1.25", formatBillAmount(-125, "HKD"))
        assertEquals("#20211f", readableInkHex("#DDFF72"))
        assertEquals("#ffffff", readableInkHex("#E50914"))
    }
}
