package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** 账单导入（微信/支付宝）、通用 CSV 与本地提醒计划的边界用例 */
class ImportAndNotifyTest {

    private val accounts = listOf(Account("acc_wechat", "微信", "wechat", 0))
    private val categories = listOf(Category("cat_food", "餐饮", "🍜", "expense", "#F97316"))
    private val empty = LedgerData(accounts = accounts, categories = categories)

    // ---------------- CsvIo ----------------

    @Test
    fun parseRowsHandlesQuotesAndCrlf() {
        val rows = CsvIo.parseRows("a,b\r\n\"x,1\",\"he said \"\"hi\"\"\"\r\n")
        assertEquals(listOf("a", "b"), rows[0])
        assertEquals(listOf("x,1", "he said \"hi\""), rows[1])
        assertEquals(2, rows.size)
    }

    @Test
    fun csvImportReportsMissingHeader() {
        val result = CsvIo.import("foo,bar\n1,2", empty)
        assertTrue(result.transactions.isEmpty())
        assertEquals(listOf("未找到表头，请至少包含：日期、类型、金额"), result.errors)
    }

    @Test
    fun csvImportCountsInvalidRows() {
        val csv = """
            日期,类型,金额,分类,账户,转入账户,备注
            2026-12-01,支出,25.50,餐饮,微信,,午餐
            2026-13-01,支出,10.00,餐饮,微信,,坏日期
            2026-12-02,未知,10.00,餐饮,微信,,坏类型
            2026-12-03,支出,0,餐饮,微信,,零金额
            2026-12-04,支出,10.00,餐饮,,,缺账户
            2026-12-05,转账,10.00,,微信,微信,同账户转账
        """.trimIndent()
        val result = CsvIo.import(csv, empty)
        assertEquals(1, result.transactions.size)
        assertEquals(5, result.skipped)
        assertEquals(5, result.errors.size)
        assertEquals(6, result.totalRows)
        assertEquals(2550L, result.transactions.first().amount)
        // 账本里已有「微信」账户，直接复用，不再新建
        assertTrue(result.newAccounts.isEmpty())
        assertEquals("acc_wechat", result.transactions.first().accountId)
    }

    @Test
    fun csvExportDefusesFormulaAndImportRestoresIt() {
        val data = empty.copy(
            transactions = listOf(
                Transaction(id = "t1", type = "expense", amount = 1000, date = "2026-12-01", categoryId = "cat_food", accountId = "acc_wechat", note = "=SUM(A1)"),
            ),
        )
        val csv = CsvIo.export(data)
        assertTrue(csv.contains("'=SUM(A1)"))
        val back = CsvIo.import(csv, empty)
        assertEquals(1, back.transactions.size)
        assertEquals("=SUM(A1)", back.transactions.first().note)
    }

    @Test
    fun mergeKeepsLocalAndAddsNew() {
        val local = Transaction(id = "t1", type = "expense", amount = 100, date = "2026-12-01", accountId = "acc_wechat")
        val current = empty.copy(transactions = listOf(local))
        val incoming = LedgerData(
            transactions = listOf(
                local.copy(amount = 999),
                Transaction(id = "t2", type = "expense", amount = 200, date = "2026-12-02", accountId = "acc_wechat"),
            ),
        )
        val merged = CsvIo.merge(current, incoming)
        assertEquals(2, merged.transactions.size)
        assertEquals(100L, merged.transactions.first { it.id == "t1" }.amount)
    }

    // ---------------- BillImport ----------------

    private val wechatHeader = listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "备注")

    @Test
    fun parsesWechatBillAndCountsSkips() {
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-01 12:30:00", "商户消费", "美团外卖", "午餐", "支出", "¥36.00", "零钱", "支付成功", "4200001234567890", ""),
            listOf("2026-12-01 13:00:00", "商户消费", "某商户", "商品", "支出", "¥10.00", "零钱", "交易关闭", "4200001234567891", ""),
            listOf("2026-12-01 14:00:00", "微信红包", "某人", "红包", "/", "¥5.00", "零钱", "支付成功", "4200001234567892", ""),
        )
        val parsed = BillImport.parseRows(rows)
        assertTrue(parsed != null)
        requireNotNull(parsed)
        assertEquals("wechat", parsed.source)
        assertEquals(1, parsed.rows.size)
        assertEquals(3, parsed.totalRows)
        assertEquals(2, parsed.skipped)
        assertEquals(1, parsed.closed)
        assertEquals(1, parsed.nonFlow)
        val row = parsed.rows.first()
        assertEquals("2026-12-01", row.date)
        assertEquals("expense", row.type)
        assertEquals(3600L, row.amount)
        assertEquals("美团外卖 · 午餐", row.note)
        assertEquals("4200001234567890", row.externalId)
        assertEquals(listOf("零钱"), parsed.paymentMethods)
    }

    @Test
    fun parsesAlipayBill() {
        val rows = listOf(
            listOf("交易时间", "交易分类", "交易对方", "对方账号", "商品说明", "收/支", "金额", "收/付款方式", "交易状态", "交易订单号", "商家订单号", "备注"),
            listOf("2026-12-02 08:00:00", "餐饮美食", "饿了么", "", "早餐", "支出", "25.50", "余额", "交易成功", "2026120200001234", "", ""),
        )
        val parsed = BillImport.parseRows(rows)
        assertTrue(parsed != null)
        requireNotNull(parsed)
        assertEquals("alipay", parsed.source)
        assertEquals(1, parsed.rows.size)
        assertEquals(2550L, parsed.rows.first().amount)
        assertEquals("饿了么 · 早餐", parsed.rows.first().note)
        assertEquals("余额", parsed.rows.first().paymentMethod)
    }

    @Test
    fun rejectsUnknownBillFormat() {
        assertNull(BillImport.parseRows(listOf(listOf("foo", "bar", "baz", "qux"))))
    }

    @Test
    fun invalidAmountIsReported() {
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-01 12:30:00", "商户消费", "美团外卖", "午餐", "支出", "abc", "零钱", "支付成功", "4200001234567890", ""),
        )
        val parsed = BillImport.parseRows(rows)
        requireNotNull(parsed)
        assertTrue(parsed.rows.isEmpty())
        assertEquals(1, parsed.invalid)
        assertEquals(1, parsed.errors.size)
    }

    @Test
    fun matchCategoryPrefersLongestKeyword() {
        val rules = listOf(
            BillRule("r1", "expense", listOf("美团"), "购物"),
            BillRule("r2", "expense", listOf("美团外卖"), "餐饮"),
        )
        assertEquals("餐饮", BillImport.matchCategory("expense", "美团外卖", rules))
        assertEquals("购物", BillImport.matchCategory("expense", "美团买菜", rules))
        assertNull(BillImport.matchCategory("income", "美团外卖", rules))
        assertNull(BillImport.matchCategory("expense", "", rules))
    }

    @Test
    fun normalizeRulesDropsInvalidAndCaps() {
        val cleaned = BillImport.normalizeRules(
            listOf(
                BillRule("", "expense", listOf(" 餐饮 ", "餐饮", "", "外卖"), " 餐饮 "),
                BillRule("bad-type", "weird", listOf("x"), "分类"),
                BillRule("no-keyword", "expense", emptyList(), "分类"),
            ),
        )
        assertEquals(1, cleaned.size)
        assertEquals(listOf("餐饮", "外卖"), cleaned.first().keywords)
        assertEquals("餐饮", cleaned.first().category)
        assertTrue(cleaned.first().id.startsWith("rule"))

        val capped = BillImport.normalizeRules(
            listOf(BillRule("r", "expense", (1..20).map { "k$it" }, "分类")),
        )
        assertEquals(BillImport.MAX_KEYWORDS, capped.first().keywords.size)
        assertEquals(BillImport.DEFAULT_RULES, BillImport.normalizeRules(null))
    }

    @Test
    fun buildSkipsDuplicatesAndCreatesMissingCategory() {
        val data = empty.copy(
            transactions = listOf(
                Transaction(id = "t1", type = "expense", amount = 3600, date = "2026-12-01", categoryId = "cat_food", accountId = "acc_wechat", externalId = "E1"),
            ),
        )
        val parsed = BillImport.ParseResult(
            source = "wechat",
            rows = listOf(
                BillImport.Row("2026-12-01", "expense", 3600, "美团外卖 · 午餐", "美团外卖 午餐", "E1", "零钱"),
                BillImport.Row("2026-12-02", "expense", 2550, "饿了么", "饿了么 早餐", "E2", "零钱"),
                BillImport.Row("2026-12-02", "expense", 2550, "饿了么", "饿了么 早餐", "E2", "零钱"),
                BillImport.Row("2026-12-03", "expense", 1200, "地铁", "地铁", null, "零钱"),
            ),
            totalRows = 4,
        )
        val build = BillImport.build(parsed, data, BillImport.DEFAULT_RULES, baseTime = 1_000L)
        assertEquals(2, build.transactions.size)
        assertEquals(2, build.duplicates)
        assertTrue(build.newAccounts.isEmpty())
        assertEquals(1, build.newCategories.size)
        assertEquals("交通", build.newCategories.first().name)
        assertTrue(build.transactions.all { it.accountId == "acc_wechat" })
        assertTrue(build.categoryCounts.isNotEmpty())
    }

    // ---------------- NotifyPlan ----------------

    @Test
    fun disabledPrefsPlanNothing() {
        val plan = NotifyPlan.build(empty, NotifyPrefs(enabled = false), nowMillis = NotifyPlan.dateAtMillis("2026-12-10", "08:00"))
        assertTrue(plan.isEmpty())
    }

    @Test
    fun dailyReminderSkipsBookedDays() {
        val data = empty.copy(
            transactions = listOf(
                Transaction(id = "t1", type = "expense", amount = 100, date = "2026-12-10", accountId = "acc_wechat"),
                Transaction(id = "t2", type = "expense", amount = 100, date = "2026-12-11", accountId = "acc_wechat"),
            ),
        )
        val prefs = NotifyPrefs(enabled = true, bills = false, monthly = false, daily = true, dailyTime = "21:00")
        val plan = NotifyPlan.build(data, prefs, nowMillis = NotifyPlan.dateAtMillis("2026-12-10", "08:00"))
        assertTrue(plan.isNotEmpty())
        assertEquals("daily:2026-12-12", plan.first().key)
        assertTrue(plan.none { it.key == "daily:2026-12-10" || it.key == "daily:2026-12-11" })
    }

    @Test
    fun subscriptionReminderOnlyWhenEnabled() {
        val sub = Subscription(
            id = "sub1", name = "Netflix", amount = 4500, cycle = "monthly", status = "auto",
            reminderEnabled = true, remindDays = 2, reminderTime = "09:00",
            startDate = "2026-12-01", accountId = "acc_wechat", ledgerCategoryId = "cat_food",
        )
        val prefs = NotifyPrefs(enabled = true, bills = true, monthly = false, daily = false)
        val now = NotifyPlan.dateAtMillis("2026-12-10", "08:00")
        val plan = NotifyPlan.build(empty.copy(subscriptions = listOf(sub)), prefs, nowMillis = now)
        assertEquals(1, plan.size)
        assertEquals("subscription", plan.first().kind)
        assertTrue(plan.first().key.startsWith("subscription:sub1:"))
        assertTrue(plan.first().atMillis > now)

        val muted = NotifyPlan.build(empty.copy(subscriptions = listOf(sub.copy(reminderEnabled = false))), prefs, nowMillis = now)
        assertTrue(muted.isEmpty())
    }

    @Test
    fun monthlySummaryPlannedForNextMonths() {
        val prefs = NotifyPrefs(enabled = true, bills = false, daily = false, monthly = true)
        val plan = NotifyPlan.build(empty, prefs, nowMillis = NotifyPlan.dateAtMillis("2026-12-10", "08:00"))
        val keys = plan.map { it.key }
        assertTrue(keys.contains("monthly:2026-12"))
        assertTrue(keys.contains("monthly:2027-01"))
        assertTrue(keys.contains("monthly:2027-02"))
        assertEquals(plan.sortedBy { it.atMillis }, plan)
    }

    @Test
    fun notifyPrefsNormalizeInvalidValues() {
        val normalized = NotifyPrefs(
            enabled = true, billLeadDays = 99, billTime = "25:00", monthlyTime = "9:30", dailyTime = "abc",
        ).normalized()
        assertEquals(30, normalized.billLeadDays)
        assertEquals("09:00", normalized.billTime)
        assertEquals("09:30", normalized.monthlyTime)
        assertEquals("21:00", normalized.dailyTime)
    }

    @Test
    fun hashIdIsStableAndDateAtMillisKeepsTime() {
        assertEquals(NotifyPlan.hashId("daily:2026-12-18"), NotifyPlan.hashId("daily:2026-12-18"))
        assertTrue(NotifyPlan.hashId("daily:2026-12-18") > 0)
        assertNotEquals(NotifyPlan.hashId("daily:2026-12-18"), NotifyPlan.hashId("daily:2026-12-19"))

        val cal = Calendar.getInstance().apply { timeInMillis = NotifyPlan.dateAtMillis("2026-12-18", "21:30") }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(18, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
        assertEquals(0, cal.get(Calendar.SECOND))
    }
}
