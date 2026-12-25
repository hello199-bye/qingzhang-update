package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Budget
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerStore
import com.xiaoman.ledger.data.RecurringRule
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerMathTest {
    private val accounts = listOf(
        Account("a", "微信", "wechat", 10_000),
        Account("b", "银行卡", "debit", 0),
    )
    private val categories = listOf(
        com.xiaoman.ledger.data.Category("food", "餐饮", "🍜", "expense", "#F97316"),
        com.xiaoman.ledger.data.Category("salary", "工资", "💼", "income", "#0B8464"),
    )

    @Test
    fun moneyFormatting() {
        assertEquals("1,234.56", Money.formatCents(123_456))
        assertEquals("¥1,234.56", Money.formatMoney(123_456))
        assertEquals("−¥5.00", Money.formatMoney(-500))
        assertEquals(1234L, Money.parseAmountToCents("12.34"))
        assertEquals(1200L, Money.parseAmountToCents("12"))
        assertNull(Money.parseAmountToCents("abc"))
        assertEquals("12.3", Money.normalizeAmountText("１２．３元"))
        assertEquals("12.5", Money.centsToInput(1250))
        assertEquals("12", Money.centsToInput(1200))
    }

    @Test
    fun percentFormatting() {
        assertEquals("16%", Money.percent(0.1584f))
        assertEquals("40%", Money.percent(0.3977f))
        assertEquals("0%", Money.percent(0f))
        assertEquals("<1%", Money.percent(0.004f))
        assertEquals("100%", Money.percent(1f))
        assertEquals("0%", Money.percent(-0.004f))
        assertEquals("0%", Money.percent(Float.NaN))
    }

    @Test
    fun dateHelpers() {
        assertEquals("2025-12", Dates.addMonths("2026-01", -1))
        assertEquals("2026-02-28", Dates.addMonthsAnchored("2026-01-31", 1))
        assertEquals("2026-02-28", Dates.nextOccurrence("2026-01-31", "monthly", "2026-01-31"))
        assertEquals("2026-04-30", Dates.nextOccurrence("2026-01-30", "quarterly", "2026-01-30"))
        assertEquals("2026-02-01", Dates.addDaysISO("2026-01-31", 1))
        assertEquals(30, Dates.daysInMonth(2026, 4))
        assertEquals("2026年12月", Dates.monthLabel("2026-12"))
    }

    @Test
    fun balancesAndNetWorth() {
        val data = LedgerData(
            accounts = accounts,
            categories = categories,
            transactions = listOf(
                Transaction("t1", "income", 5_000, "2026-12-01", "salary", "a"),
                Transaction("t2", "expense", 2_000, "2026-12-02", "food", "a"),
                Transaction("t3", "transfer", 3_000, "2026-12-03", null, "a", "b"),
            ),
        )
        val balances = LedgerMath.balancesUntil(data, "2026-12-31")
        assertEquals(10_000L, balances["a"])
        assertEquals(3_000L, balances["b"])
        assertEquals(13_000L, LedgerMath.netWorth(data).net)
        assertEquals(15_000L, LedgerMath.netWorthUntil(data, "2026-12-01").net)
    }

    @Test
    fun refundReducesExpense() {
        val tx = Transaction("t1", "expense", 1_000, "2026-12-01", "food", "a")
        val refund = Adjustment("adj1", "t1", "refund", 400, 400, "received", "2026-12-02", "2026-12-02", "a")
        val data = LedgerData(accounts = accounts, categories = categories, transactions = listOf(tx), adjustments = listOf(refund))
        assertEquals(600L, LedgerMath.sumTotals(data.transactions, data.adjustments).expense)
        assertEquals(9_400L, LedgerMath.balancesUntil(data, "2026-12-31")["a"])
    }

    @Test
    fun categoryBreakdownAndBudget() {
        val data = LedgerData(
            accounts = accounts,
            categories = categories,
            budgets = listOf(Budget("total", 5_000), Budget("food", 2_000)),
            transactions = listOf(
                Transaction("t1", "expense", 2_500, "2026-12-05", "food", "a"),
                Transaction("t2", "income", 8_000, "2026-12-06", "salary", "a"),
                Transaction("t3", "transfer", 1_000, "2026-12-07", null, "a", "b"),
            ),
        )
        val slices = LedgerMath.categoryBreakdown(data.transactions, data.categories, "expense", data.adjustments)
        assertEquals(1, slices.size)
        assertEquals(2_500L, slices[0].amount)
        assertEquals(1f, slices[0].share)

        val overview = LedgerMath.budgetOverview(data, "2026-12")
        assertTrue(overview.hasTotal)
        assertEquals(2_500L, overview.spentTotal)
        assertEquals(0.5f, overview.ratio)
        assertEquals(1, overview.rows.size)
        assertEquals(2_500L, overview.rows[0].spent)
        assertEquals(-500L, overview.rows[0].remaining)
    }

    @Test
    fun subscriptionsMath() {
        val monthly = Subscription(id = "s1", name = "视频", amount = 2_500, cycle = "monthly", startDate = "2026-01-15")
        assertEquals("2026-04-15", LedgerMath.nextRenewalISO(monthly, "2026-03-20"))

        val weekly = Subscription(id = "s2", name = "周卡", amount = 500, cycle = "weekly", startDate = "2026-03-01")
        assertEquals("2026-03-22", LedgerMath.nextRenewalISO(weekly, "2026-03-17"))

        val once = Subscription(id = "s3", name = "买断", amount = 9_900, cycle = "once", startDate = "2026-03-10")
        assertEquals("2026-03-10", LedgerMath.nextRenewalISO(once, "2026-03-17"))

        val usd = Subscription(id = "s4", name = "AI", amount = 1_000, currency = "USD", cycle = "monthly", startDate = "2026-01-01")
        val (m, y) = LedgerMath.subscriptionTotals(listOf(monthly, usd))
        assertEquals(2_500L + 7_200L, m)
        assertEquals((2_500L + 7_200L) * 12, y)
    }

    @Test
    fun recurringMaterialization() {
        val rule = RecurringRule(
            id = "r1", name = "房租", type = "expense", amount = 300_000, categoryId = "food",
            accountId = "a", frequency = "monthly", nextDate = "2026-01-31", anchorDate = "2026-01-31",
        )
        val data = LedgerData(accounts = accounts, categories = categories, recurring = listOf(rule))
        val first = LedgerMath.materializeRecurring(data, "2026-03-01")!!
        assertEquals(listOf("2026-01-31", "2026-02-28"), first.transactions.map { it.date })
        assertEquals("2026-03-31", first.rules[0].nextDate)

        val settled = data.copy(transactions = first.transactions, recurring = first.rules)
        assertNull(LedgerMath.materializeRecurring(settled, "2026-03-01"))
    }

    @Test
    fun normalizationDropsBrokenData() {
        val raw = """{"version":1,"transactions":[{"id":"t1","type":"expense","amount":100,"date":"2026-12-01","accountId":"missing","categoryId":"nope"},{"id":"t2","type":"expense","amount":0,"date":"2026-12-01","accountId":"x"}],"accounts":[],"categories":[]}"""
        val parsed = LedgerStore.decode(raw)!!
        assertEquals(1, parsed.transactions.size)
        assertEquals(3, parsed.accounts.size)
        assertTrue(parsed.categories.isNotEmpty())
        assertEquals("acc_wechat", parsed.transactions[0].accountId)
        assertNull(parsed.transactions[0].categoryId)
    }
}
