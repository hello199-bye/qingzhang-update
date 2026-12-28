package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Budget
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerStore
import com.xiaoman.ledger.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 关联退款合并：净额统计、取消关联、持久化兜底、导入疑似退款检测 */
class RefundMergeTest {
    private val accounts = listOf(Account("acc", "微信", "wechat", 10_000))
    private val categories = listOf(
        Category("food", "餐饮", "🍜", "expense", "#F97316"),
        Category("income", "退款", "💰", "income", "#0B8464"),
    )
    private val expense = Transaction("exp", "expense", 200, "2026-12-01", "food", "acc", note = "美团外卖 · 午餐")
    private val income = Transaction("inc", "income", 125, "2026-12-02", "income", "acc", note = "美团外卖 退款")
    private val base = LedgerData(accounts = accounts, categories = categories, transactions = listOf(expense, income))

    @Test
    fun linkMergesIntoNetAmountAndStats() {
        val before = LedgerMath.sumTotals(base.transactions, base.adjustments)
        assertEquals(200L, before.expense)
        assertEquals(125L, before.income)
        assertEquals(9_925L, LedgerMath.balancesUntil(base, "2026-12-31")["acc"])

        val merged = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        assertEquals(listOf("exp"), merged.transactions.map { it.id })
        assertEquals(1, merged.adjustments.size)
        val adj = merged.adjustments.single()
        assertTrue(RefundMerge.isLinked(adj))
        assertEquals("exp", adj.transactionId)
        assertEquals("inc", adj.linkedTransaction?.id)
        assertEquals(125L, RefundMerge.linkedRefundAmount(merged.adjustments))
        val kept = merged.transactions.single()
        assertEquals(75L, RefundMerge.netExpenseAmount(kept, merged.adjustments))
        assertEquals("美团外卖 · 午餐 · 已退款 ¥1.25", RefundMerge.noteWithRefund(kept.note, 125L))

        val totals = LedgerMath.sumTotals(merged.transactions, merged.adjustments)
        assertEquals(75L, totals.expense)
        assertEquals(0L, totals.income)
        val month = LedgerMath.monthTotals(merged, "2026-12")
        assertEquals(75L, month.expense)
        assertEquals(0L, month.income)
        val budget = LedgerMath.budgetOverview(merged.copy(budgets = listOf(Budget("total", 1_000))), "2026-12")
        assertEquals(75L, budget.spentTotal)
        // 账户余额不因合并改变
        assertEquals(9_925L, LedgerMath.balancesUntil(merged, "2026-12-31")["acc"])
        // 同一支出不能重复关联
        assertNull(RefundMerge.link(merged, "exp", "inc", now = 2_000L))
    }

    @Test
    fun unlinkRestoresTwoTransactions() {
        val merged = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        val restored = RefundMerge.unlink(merged, "exp")!!
        assertEquals(setOf("exp", "inc"), restored.transactions.map { it.id }.toSet())
        assertTrue(restored.adjustments.isEmpty())
        assertEquals(income, restored.transactions.first { it.id == "inc" })
        val totals = LedgerMath.sumTotals(restored.transactions, restored.adjustments)
        assertEquals(200L, totals.expense)
        assertEquals(125L, totals.income)
        assertNull(RefundMerge.unlink(restored, "exp"))
    }

    @Test
    fun linkRejectsInvalidPairs() {
        assertNull(RefundMerge.link(base, "inc", "exp"))
        assertNull(RefundMerge.link(base, "exp", "exp"))
        assertNull(RefundMerge.link(base, "exp", "missing"))
        val bigger = base.copy(transactions = listOf(expense, income.copy(id = "big", amount = 201)))
        assertNull(RefundMerge.link(bigger, "exp", "big"))
        val transfer = base.copy(transactions = listOf(expense, income.copy(id = "tr", type = "transfer")))
        assertNull(RefundMerge.link(transfer, "exp", "tr"))
    }

    @Test
    fun storeRoundTripKeepsLinkedIncomeAndRestoresOrphans() {
        val merged = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        val decoded = LedgerStore.decode(LedgerStore.encode(merged))!!
        assertEquals(listOf("exp"), decoded.transactions.map { it.id })
        assertEquals(1, decoded.adjustments.size)
        assertEquals("inc", decoded.adjustments.single().linkedTransaction?.id)
        assertEquals(75L, LedgerMath.sumTotals(decoded.transactions, decoded.adjustments).expense)

        // 父支出已不存在（只剩孤立 adjustment）时，读取要把原始收入还原回流水，数据不丢
        val orphan = merged.copy(transactions = emptyList())
        val fixed = LedgerStore.decode(LedgerStore.encode(orphan))!!
        assertEquals(listOf("inc"), fixed.transactions.map { it.id })
        assertTrue(fixed.adjustments.isEmpty())
        assertEquals(125L, LedgerMath.sumTotals(fixed.transactions, fixed.adjustments).income)
    }

    // ---------------- 导入时疑似退款检测 ----------------

    private val wechatHeader = listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "备注")

    @Test
    fun detectsRefundInSameImport() {
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-01 12:30:00", "商户消费", "美团外卖", "午餐", "支出", "¥20.00", "零钱", "支付成功", "W1", ""),
            listOf("2026-12-03 09:00:00", "退款", "美团外卖", "退款", "收入", "¥12.50", "零钱", "已存入零钱", "W2", ""),
            listOf("2026-12-04 10:00:00", "退款", "美团外卖", "退款", "收入", "¥8.00", "零钱", "已存入零钱", "W3", ""),
            listOf("2026-12-02 10:00:00", "退款", "饿了么", "退款", "收入", "¥3.00", "零钱", "已存入零钱", "W4", ""),
            listOf("2026-12-20 10:00:00", "退款", "美团外卖", "退款", "收入", "¥1.00", "零钱", "已存入零钱", "W5", ""),
        )
        val parsed = BillImport.parseRows(rows)!!
        val build = BillImport.build(
            parsed,
            LedgerData(accounts = accounts, categories = categories),
            BillImport.DEFAULT_RULES,
            baseTime = 1_000L,
        )
        assertEquals(5, build.transactions.size)
        val cand = build.suspectedRefunds.single()
        val exp = build.transactions.first { it.id == cand.expenseId }
        val inc = build.transactions.first { it.id == cand.incomeId }
        assertEquals("expense", exp.type)
        assertEquals(2_000L, exp.amount)
        assertEquals("income", inc.type)
        assertEquals(1_250L, inc.amount)
        assertEquals("美团外卖", cand.merchant)
        assertEquals(2, cand.gapDays)
        val block = RefundMerge.createLink(exp, inc, 1_000L)
        assertEquals(750L, RefundMerge.netExpenseAmount(exp, listOf(block)))
    }

    @Test
    fun detectsRefundAgainstExistingExpenseInLedger() {
        val ledger = LedgerData(
            accounts = accounts,
            categories = categories,
            transactions = listOf(expense.copy(id = "old_exp", amount = 2_000, date = "2026-11-30", note = "美团外卖 · 午餐")),
        )
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-02 09:00:00", "退款", "美团外卖", "退款", "收入", "¥12.50", "零钱", "已存入零钱", "W9", ""),
        )
        val parsed = BillImport.parseRows(rows)!!
        val build = BillImport.build(parsed, ledger, BillImport.DEFAULT_RULES, baseTime = 1_000L)
        val cand = build.suspectedRefunds.single()
        assertEquals("old_exp", cand.expenseId)
        assertEquals(build.transactions.single().id, cand.incomeId)
        assertEquals(2, cand.gapDays)
    }
}
