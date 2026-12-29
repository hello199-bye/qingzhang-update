package com.xiaoman.ledger.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 订阅编辑页日期浮层：紧凑小月历的格子生成（周一起始、前后月补位灰显） */
class SubscriptionCalendarTest {
    @Test
    fun buildsSixWeeksStartingMonday() {
        val rows = buildSeCalendarRows("2026-12")
        assertEquals(6, rows.size)
        assertTrue(rows.all { it.size == 7 })
        // 2026-12-01 是周二，周一起始时首格应为 2026-11-30（上月补位）
        assertEquals("2026-11-30", rows[0][0].iso)
        assertFalse(rows[0][0].inMonth)
        assertEquals("2026-12-01", rows[0][1].iso)
        assertTrue(rows[0][1].inMonth)
        assertEquals(1, rows[0][1].day)
        assertEquals("2026-12-31", rows[4][3].iso)
        assertTrue(rows[4][3].inMonth)
        // 最后一行尾部是下月补位
        assertFalse(rows[5][5].inMonth)
        assertEquals("2027-01-09", rows[5][5].iso)
    }

    @Test
    fun sundayFirstDayNeedsSixLeadingCells() {
        // 2026-02-01 是周日，周一起始时需要 6 个上月补位格
        val rows = buildSeCalendarRows("2026-02")
        assertEquals("2026-01-26", rows[0][0].iso)
        assertFalse(rows[0][0].inMonth)
        assertEquals("2026-02-01", rows[0][6].iso)
        assertTrue(rows[0][6].inMonth)
    }

    @Test
    fun containsAllDaysOfMonthInOrder() {
        val rows = buildSeCalendarRows("2026-08")
        val inMonth = rows.flatten().filter { it.inMonth }.map { it.day }
        assertEquals((1..31).toList(), inMonth)
    }
}
