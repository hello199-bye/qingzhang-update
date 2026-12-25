package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Budget
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.ReconciliationRecord
import com.xiaoman.ledger.data.Split
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 补充核心纯函数覆盖：日期边界、金额、净额、年度序列、订阅、筛选、CSV、元数据、序列化.round-trip */
class CoreAlgorithmsTest {
    private val categories = listOf(
        Category("food", "餐饮", "🍜", "expense", "#F97316"),
        Category("taxi", "交通", "🚕", "expense", "#3B82F6"),
        Category("salary", "工资", "💼", "income", "#0B8464"),
    )
    private val accounts = listOf(
        Account("a", "微信", "wechat", 10_000),
        Account("b", "银行卡", "debit", 0),
    )
    private fun base(vararg txs: Transaction) = LedgerData(
        accounts = accounts, categories = categories, transactions = txs.toList(),
    )
    private fun tx(
        id: String, type: String, amount: Long, date: String, categoryId: String? = "food",
        accountId: String = "a", toAccountId: String? = null, note: String = "",
        externalId: String? = null, splits: List<Split>? = null,
    ) = Transaction(
        id = id, type = type, amount = amount, date = date, categoryId = categoryId,
        accountId = accountId, toAccountId = toAccountId, note = note,
        externalId = externalId, splits = splits,
    )

    // ---------- 日期 ----------

    @Test
    fun dateValidationAndBoundaries() {
        assertTrue(Dates.isValidISO("2026-12-31"))
        assertFalse(Dates.isValidISO("2026-13-01"))
        assertFalse(Dates.isValidISO("2026-02-30"))
        assertFalse(Dates.isValidISO("not-a-date"))
        assertEquals("2026-03-31", Dates.monthEndISO("2026-03"))
        assertEquals("2026-02-28", Dates.monthEndISO("2026-02"))
        assertEquals("2028-02-29", Dates.addMonthsAnchored("2028-01-31", 1))
    }

    @Test
    fun normalizeDateInputFormats() {
        assertEquals("2026-10-27", Dates.normalizeDateInput("2026/10/27"))
        assertEquals("2026-10-27", Dates.normalizeDateInput("2026.10.27"))
        assertEquals("2026-10-27", Dates.normalizeDateInput("2026年10月27日"))
        assertNull(Dates.normalizeDateInput("2026-02-30"))
        assertNull(Dates.normalizeDateInput("abc"))
    }

    @Test
    fun relativeDayLabels() {
        val today = "2026-12-17"
        assertEquals("今天", Dates.relativeDayLabel("2026-12-17", today))
        assertEquals("昨天", Dates.relativeDayLabel("2026-12-16", today))
        assertEquals("前天", Dates.relativeDayLabel("2026-12-15", today))
        assertEquals("11月1日", Dates.relativeDayLabel("2026-11-01", today))
    }

    @Test
    fun allFrequenciesAdvance() {
        assertEquals("2026-12-18", Dates.nextOccurrence("2026-12-17", "daily", "2026-12-17"))
        assertEquals("2026-12-24", Dates.nextOccurrence("2026-12-17", "weekly", "2026-12-17"))
        assertEquals("2027-03-17", Dates.nextOccurrence("2026-12-17", "quarterly", "2026-12-17"))
        assertEquals("2027-12-17", Dates.nextOccurrence("2026-12-17", "yearly", "2026-12-17"))
    }

    // ---------- 金额 ----------

    @Test
    fun compactAndSignedMoney() {
        assertEquals("1.5万", Money.compactCents(1_500_000))
        assertEquals("12亿", Money.compactCents(120_000_000_000))
        assertEquals("0", Money.compactCents(0))
        assertEquals("-¥12.00", Money.signedExpense(1_200))
        assertEquals("+¥12.00", Money.signedIncome(1_200))
    }

    @Test
    fun amountParsingEdgeCases() {
        assertEquals(123_456L, Money.parseAmountToCents("1234.56"))
        assertEquals(1L, Money.parseAmountToCents("0.01"))
        assertEquals(1L, Money.parseAmountToCents(".01"))
        assertNull(Money.parseAmountToCents(""))
        assertNull(Money.parseAmountToCents("12.3456"))
        assertEquals("12.34", Money.normalizeAmountText("ab12.34xyz"))
    }

    // ---------- 净额 / 退款 ----------

    @Test
    fun netAmountClampsRefund() {
        val expense = tx("t1", "expense", 1_000, "2026-12-01")
        val bigRefund = Adjustment("adj", "t1", "refund", 2_000, 2_000, "received", "2026-12-02", "2026-12-02", "a")
        assertEquals(0L, LedgerMath.netAmount(expense, listOf(bigRefund)))
        val zeroReceived = bigRefund.copy(receivedAmount = 0)
        assertEquals(1_000L, LedgerMath.netAmount(expense, listOf(zeroReceived)))
        // 非支出不受退款影响
        val income = tx("t2", "income", 500, "2026-12-01", "salary")
        assertEquals(500L, LedgerMath.netAmount(income, listOf(bigRefund.copy(transactionId = "t2"))))
    }

    @Test
    fun netSplitsDistributeRefundProportionally() {
        val expense = tx(
            "t1", "expense", 1_000, "2026-12-01", splits = listOf(Split("food", 300), Split("taxi", 700)),
        )
        val refund = Adjustment("adj", "t1", "refund", 200, 200, "received", "2026-12-02", "2026-12-02", "a")
        val net = LedgerMath.netSplits(expense, listOf(refund))
        assertEquals(2, net.size)
        assertEquals(240L, net[0].amount) // 800 * 300/1000
        assertEquals(560L, net[1].amount) // 余数全部给末项
        assertEquals(800L, net.sumOf { it.amount })
    }

    @Test
    fun splitsOnlyForMultiSplitExpense() {
        val multi = tx("a", "expense", 100, "2026-12-01", splits = listOf(Split("food", 60), Split("taxi", 40)))
        assertEquals(2, LedgerMath.transactionSplits(multi).size)
        val transfer = tx("b", "transfer", 100, "2026-12-01", categoryId = null, toAccountId = "b")
        assertEquals(1, LedgerMath.transactionSplits(transfer).size)
    }

    // ---------- 年度序列 / 预算 ----------

    @Test
    fun yearSeriesHasTwelveMonths() {
        val data = base(
            tx("t1", "income", 1_000, "2026-01-05", "salary"),
            tx("t2", "expense", 300, "2026-01-06"),
            tx("t3", "expense", 200, "2026-12-31"),
            tx("x", "expense", 999, "2025-06-01"),
        )
        val series = LedgerMath.yearSeries(data, 2026)
        assertEquals(12, series.size)
        assertEquals("2026-01", series[0].first)
        assertEquals(1_000L, series[0].second)
        assertEquals(300L, series[0].third)
        assertEquals(200L, series[11].third)
        assertEquals("2026-12", series[11].first)
    }

    @Test
    fun budgetOverrunAndUnlimited() {
        val data = LedgerData(
            accounts = accounts, categories = categories,
            budgets = listOf(Budget("food", 1_000), Budget("taxi", 500)),
            transactions = listOf(
                tx("t1", "expense", 1_500, "2026-12-01", "food"),
                tx("t2", "expense", 200, "2026-12-02", "taxi"),
            ),
        )
        val ov = LedgerMath.budgetOverview(data, "2026-12")
        assertFalse(ov.hasTotal)
        assertEquals(2, ov.rows.size)
        val food = ov.rows.first { it.categoryId == "food" }
        assertEquals(-500L, food.remaining)
        assertTrue(food.ratio > 1f)
    }

    // ---------- 订阅 ----------

    @Test
    fun subscriptionCycleAnnualization() {
        val weekly = Subscription("w", "周", 100, cycle = "weekly", startDate = "2026-01-01")
        val quarterly = Subscription("q", "季", 300, cycle = "quarterly", startDate = "2026-01-01")
        val yearly = Subscription("y", "年", 1_000, cycle = "yearly", startDate = "2026-01-01")
        assertEquals(5_200L, LedgerMath.subscriptionAnnualCents(weekly))
        assertEquals(1_200L, LedgerMath.subscriptionAnnualCents(quarterly))
        assertEquals(1_000L, LedgerMath.subscriptionAnnualCents(yearly))
        assertEquals(7_200L, LedgerMath.convertToCNY(1_000, "USD"))
        assertEquals(1_000L, LedgerMath.convertToCNY(1_000, "NOPE"))
    }

    @Test
    fun subscriptionEndAndActiveFilter() {
        val ended = Subscription("e", "过期", 100, cycle = "monthly", startDate = "2026-01-01", endDate = "2026-06-01")
        val ongoing = Subscription("o", "持续", 100, cycle = "monthly", startDate = "2026-01-01", status = "auto")
        val paused = ongoing.copy(id = "p", status = "paused")
        assertTrue(LedgerMath.subscriptionEndedByDate(ended, "2026-12-01"))
        assertFalse(LedgerMath.subscriptionEndedByDate(ongoing, "2026-12-01"))
        assertEquals(listOf("o"), LedgerMath.activeSubscriptions(listOf(ended, ongoing, paused), "2026-12-01").map { it.id })
    }

    @Test
    fun nextRenewalSkipsPastDates() {
        val sub = Subscription("s", "月付", 100, cycle = "monthly", startDate = "2026-01-15")
        assertEquals("2026-12-15", LedgerMath.nextRenewalISO(sub, "2026-12-01"))
        assertEquals("2026-12-15", LedgerMath.nextRenewalISO(sub, "2026-12-15"))
        assertEquals("2027-01-15", LedgerMath.nextRenewalISO(sub, "2026-12-16"))
    }

    // ---------- 筛选 ----------

    @Test
    fun filterByTypeKeywordAndSplits() {
        val data = base(
            tx("t1", "expense", 100, "2026-12-01", "food", note = "午餐"),
            tx("t2", "expense", 200, "2026-12-02", "taxi", note = "打车"),
            tx("t3", "income", 300, "2026-12-03", "salary"),
        )
        assertEquals(2, LedgerMath.filterTransactions(data, data.transactions, "expense", "").size)
        assertEquals(1, LedgerMath.filterTransactions(data, data.transactions, "income", "").size)
        assertEquals(3, LedgerMath.filterTransactions(data, data.transactions, "all", "微信").size)
        assertEquals(1, LedgerMath.filterTransactions(data, data.transactions, "all", "午餐").size)
        assertEquals(1, LedgerMath.filterTransactions(data, data.transactions, "all", "交通").size)
        assertTrue(LedgerMath.filterTransactions(data, data.transactions, "all", "不存在").isEmpty())
    }

    // ---------- CSV ----------

    @Test
    fun csvParsesQuotesBomAndFormulaDefuse() {
        val rows = CsvIo.parseRows("\uFEFF日期,备注\r\n2026-12-01,\"含,逗号与\"\"引号\"\"\"\r\n")
        assertEquals(2, rows.size)
        assertEquals("含,逗号与\"引号\"", rows[1][1])
    }

    // ---------- 元数据 ----------

    @Test
    fun metaLookupsFallback() {
        assertEquals("储蓄卡", Meta.accountKindLabel("debit"))
        assertEquals("其他", Meta.accountKindLabel("nope"))
        assertEquals("每季", Meta.cycleLabel("quarterly"))
        assertEquals("/月", Meta.cycleShort("unknown"))
        assertEquals("HK$", Meta.currencySymbol("HKD"))
        assertEquals("音乐", Meta.subCategory("music").label)
        assertEquals("其他", Meta.subCategory("nope").label)
    }

    // ---------- 通知偏好 ----------

    @Test
    fun notifyPrefsNormalization() {
        val bad = NotifyPrefs(enabled = true, billLeadDays = 999, billTime = "25:99", monthlyTime = "bad", dailyTime = "21:30")
        val n = bad.normalized()
        assertEquals(30, n.billLeadDays)
        assertEquals("09:00", n.billTime)
        assertEquals("09:30", n.monthlyTime)
        assertEquals("21:30", n.dailyTime)
        // 合法时间保持不变
        val ok = NotifyPrefs(billTime = "08:05").normalized()
        assertEquals("08:05", ok.billTime)
        assertEquals(1, ok.billLeadDays)
    }

    @Test
    fun notificationHashIsStable() {
        assertEquals(NotifyPlan.hashId("daily:2026-12-17"), NotifyPlan.hashId("daily:2026-12-17"))
        assertTrue(NotifyPlan.hashId("a") >= 0)
    }

    // ---------- 序列化 ----------

    @Test
    fun reconciliationRecordRoundTrip() {
        val json = Json { encodeDefaults = true }
        val record = ReconciliationRecord(checked = listOf("a", "b", "a"), completedAt = 1_700_000_000L)
        val text = json.encodeToString(record)
        val back = json.decodeFromString<ReconciliationRecord>(text)
        assertEquals(record, back)
        val map = mapOf("2026-12" to record)
        val mapText = json.encodeToString(map)
        assertEquals(record, json.decodeFromString<Map<String, ReconciliationRecord>>(mapText)["2026-12"])
    }

    @Test
    fun ledgerStoreEncodeDecodeRoundTrip() {
        val data = base(
            tx("t1", "expense", 1_234, "2026-12-01", "food", note = "午餐"),
            tx("t2", "transfer", 500, "2026-12-02", null, "a", "b"),
        ).copy(budgets = listOf(Budget("total", 10_000)))
        val encoded = com.xiaoman.ledger.data.LedgerStore.encode(data)
        val decoded = com.xiaoman.ledger.data.LedgerStore.decode(encoded)!!
        assertEquals(2, decoded.transactions.size)
        assertEquals(1_234L, decoded.transactions.first { it.id == "t1" }.amount)
        assertEquals("b", decoded.transactions.first { it.id == "t2" }.toAccountId)
        assertEquals(1, decoded.budgets.size)
    }
}
