package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncIssueDigestTest {

    @Test
    fun subscriptionShowsNameAmountCycleAndStatus() {
        val obj = buildJsonObject {
            put("id", "sub_f8a1467792")
            put("name", "iCloud+ 200GB")
            put("amount", 2100L)
            put("currency", "CNY")
            put("cycle", "monthly")
            put("status", "paused")
            put("startDate", "2026-01-05")
            put("note", "家庭共享")
        }
        val view = SyncIssueDigest.summarize("subscription", obj, LedgerData())!!
        assertEquals("iCloud+ 200GB", view.title)
        val rows = view.rows.toMap()
        assertEquals("¥21.00 / 每月", rows["金额"])
        assertEquals("每月", rows["周期"])
        assertEquals("已暂停", rows["状态"])
        assertEquals("2026-01-05", rows["开始日期"])
        assertEquals("家庭共享", rows["备注"])
    }

    @Test
    fun transactionUsesCategoryAndAccountNamesFromLedger() {
        val data = LedgerData(categories = listOf(Category(id = "cat_food", name = "餐饮", type = "expense")))
        val obj = buildJsonObject {
            put("type", "expense")
            put("amount", 3550L)
            put("date", "2026-12-28")
            put("categoryId", "cat_food")
            put("accountId", "acc_wechat")
            put("note", "午饭")
        }
        val view = SyncIssueDigest.summarize("transaction", obj, data)!!
        assertEquals("支出 ¥35.50", view.title)
        val rows = view.rows.toMap()
        assertEquals("餐饮", rows["分类"])
        assertEquals("acc_wechat", rows["账户"])
        assertEquals("午饭", rows["备注"])
    }

    @Test
    fun invalidOrMissingDataReturnsNullInsteadOfBlankCard() {
        assertNull(SyncIssueDigest.summarize("subscription", null, LedgerData()))
        assertNull(SyncIssueDigest.summarize("unknown", buildJsonObject { put("id", "x") }, LedgerData()))
        assertNull(SyncIssueDigest.summarize("subscription", buildJsonObject { }, LedgerData()))
    }
}
