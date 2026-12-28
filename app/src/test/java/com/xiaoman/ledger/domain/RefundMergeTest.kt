package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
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
        assertEquals("已退款 ¥1.25", RefundMerge.refundTagText(125L))
        assertEquals("已退款 ¥1.25 · 2 笔", RefundMerge.refundTagText(125L, 2))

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
    fun linksMultiplePartialRefundsToSameExpense() {
        val second = income.copy(id = "inc2", amount = 75, date = "2026-12-03", note = "美团外卖 部分退款")
        val third = income.copy(id = "inc3", amount = 1, date = "2026-12-04")
        val data = base.copy(transactions = listOf(expense, income, second, third))

        val once = RefundMerge.link(data, "exp", "inc", now = 1_000L)!!
        assertEquals(125L, RefundMerge.linkedRefundAmount(once.adjustments))
        val twice = RefundMerge.link(once, "exp", "inc2", now = 2_000L)!!
        assertEquals(2, twice.adjustments.size)
        assertEquals(listOf("exp", "inc3"), twice.transactions.map { it.id })
        assertEquals(200L, RefundMerge.linkedRefundAmount(twice.adjustments))
        assertEquals(200L, RefundMerge.linkedRefunds(twice.adjustments).sumOf { it.linkedTransaction!!.amount })
        assertEquals(0L, RefundMerge.netExpenseAmount(twice.transactions.first { it.id == "exp" }, twice.adjustments))
        val totals = LedgerMath.sumTotals(twice.transactions, twice.adjustments)
        assertEquals(0L, totals.expense)
        assertEquals(1L, totals.income) // 未关联的 1 分收入仍作为普通收入

        // 累计退款不能超过原支出
        assertNull(RefundMerge.link(twice, "exp", "inc3", now = 3_000L))

        // 持久化后仍保留多条关联退款
        val decoded = LedgerStore.decode(LedgerStore.encode(twice))!!
        assertEquals(2, decoded.adjustments.size)
        assertEquals(setOf("inc", "inc2"), decoded.adjustments.mapNotNull { it.linkedTransaction?.id }.toSet())
        assertEquals(0L, LedgerMath.sumTotals(decoded.transactions, decoded.adjustments).expense)

        // 只取消其中一笔：对应的那笔收入还原，另一笔仍保持关联
        val firstAdj = twice.adjustments.first { it.linkedTransaction?.id == "inc" }
        val unlinkedOne = RefundMerge.unlink(twice, "exp", firstAdj.id)!!
        assertEquals(setOf("exp", "inc", "inc3"), unlinkedOne.transactions.map { it.id }.toSet())
        assertEquals(1, unlinkedOne.adjustments.size)
        assertEquals(75L, RefundMerge.linkedRefundAmount(unlinkedOne.adjustments))
        val oneTotals = LedgerMath.sumTotals(unlinkedOne.transactions, unlinkedOne.adjustments)
        assertEquals(125L, oneTotals.expense)
        assertEquals(126L, oneTotals.income) // 还原的 125 + 未关联的 1

        // 取消全部：两笔收入都还原
        val unlinkedAll = RefundMerge.unlink(twice, "exp")!!
        assertEquals(setOf("exp", "inc", "inc2", "inc3"), unlinkedAll.transactions.map { it.id }.toSet())
        assertTrue(unlinkedAll.adjustments.isEmpty())
    }

    @Test
    fun trimmingExpenseAmountUnlinksExcessRefundsAndRestoresIncomes() {
        val second = income.copy(id = "inc2", amount = 75, date = "2026-12-03", note = "美团外卖 部分退款")
        val data = base.copy(transactions = listOf(expense, income, second))
        val merged = RefundMerge.link(data, "exp", "inc", now = 1_000L)!!
        val both = RefundMerge.link(merged, "exp", "inc2", now = 2_000L)!!
        assertEquals(200L, RefundMerge.linkedRefundAmount(both.adjustments))

        // 金额调到 150：取消最新关联的 75，保留较早的 125，收入 inc2 还原
        val fitted = RefundMerge.fitExpenseRefunds(both, "exp", 150L)
        assertEquals(125L, RefundMerge.linkedRefundAmount(fitted.adjustments))
        assertEquals(setOf("exp", "inc2"), fitted.transactions.map { it.id }.toSet())
        // 支出金额改为 150 后，净额 = 150 - 125 = 25
        val fittedExpense = fitted.transactions.first { it.id == "exp" }.copy(amount = 150L)
        assertEquals(25L, RefundMerge.netExpenseAmount(fittedExpense, fitted.adjustments))

        // 金额调到 50：两笔都超出，全部取消并还原两笔收入
        val none = RefundMerge.fitExpenseRefunds(both, "exp", 50L)
        assertTrue(none.adjustments.isEmpty())
        assertEquals(setOf("exp", "inc", "inc2"), none.transactions.map { it.id }.toSet())

        // 未超额时原样返回（同一对象）
        assertTrue(RefundMerge.fitExpenseRefunds(both, "exp", 300L) === both)
    }

    @Test
    fun claimableRemainingCountsPendingAdjustments() {
        val pending = Adjustment(
            id = "adj_pending", transactionId = "exp", kind = "reimbursement",
            amount = 150, receivedAmount = 0, status = "pending",
        )
        // 已登记 150（未到账）同样占用额度：剩余 50，125 的退款收入不能再关联
        assertEquals(50L, RefundMerge.claimableRemaining(expense, listOf(pending)))
        assertEquals(50L, RefundMerge.refundableRemaining(expense, listOf(pending)))
        assertNull(RefundMerge.link(base.copy(adjustments = listOf(pending)), "exp", "inc", now = 1_000L))
        // 全额占用时剩余为 0，任何退款都不能再关联
        val full = pending.copy(amount = 200)
        assertEquals(0L, RefundMerge.claimableRemaining(expense, listOf(full)))
        assertNull(RefundMerge.link(base.copy(adjustments = listOf(full)), "exp", "inc", now = 1_000L))
        // 未占用完时仍可关联不超过剩余额度的退款
        val small = Transaction(id = "inc2", type = "income", amount = 50, date = "2026-12-03", categoryId = "income", accountId = "acc")
        val linked = RefundMerge.link(base.copy(transactions = listOf(expense, income, small), adjustments = listOf(pending)), "exp", "inc2", now = 1_000L)
        assertTrue(linked != null)
        // 已登记 150 + 已关联 50 占满 200，剩余额度为 0
        assertEquals(0L, RefundMerge.claimableRemaining(expense, linked!!.adjustments))
    }

    @Test
    fun adjustBadgeAndSummaryCoverLinkedAndRegistered() {
        val linked = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        val linkedAdj = linked.adjustments
        assertEquals("退", RefundMerge.adjustBadge(linkedAdj))
        assertEquals("已退款 ¥1.25", RefundMerge.adjustSummaryText(expense, linkedAdj))

        val pendingReimburse = Adjustment(
            id = "adj_p", transactionId = "exp", kind = "reimbursement",
            amount = 80, receivedAmount = 0, status = "pending",
        )
        val receivedReimburse = pendingReimburse.copy(id = "adj_r", receivedAmount = 50, status = "partial")
        assertEquals("报", RefundMerge.adjustBadge(listOf(pendingReimburse)))
        assertEquals("含退款报销", RefundMerge.adjustSummaryText(expense, listOf(pendingReimburse)))
        assertEquals("退报 ¥0.50", RefundMerge.adjustSummaryText(expense, listOf(receivedReimburse)))
        // 同时有退款与报销时标签显示「退/报」
        assertEquals("退/报", RefundMerge.adjustBadge(linkedAdj + pendingReimburse))
        assertEquals("", RefundMerge.adjustBadge(emptyList()))
        assertEquals("", RefundMerge.adjustSummaryText(expense, emptyList()))
    }

    @Test
    fun searchHaystackIncludesRefundInfoAndNetAmount() {
        val merged = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        val haystack = LedgerMath.buildHaystacks(merged).getValue("exp")
        assertTrue(haystack.contains("退款"))
        assertTrue(haystack.contains("美团外卖 退款"))
        // 原金额与净额都能被搜到
        assertTrue(haystack.contains("2.00"))
        assertTrue(haystack.contains("0.75"))
        assertEquals(emptyList<String>(), LedgerMath.filterTransactions(merged, merged.transactions, "all", "退款").map { it.id })
    }

    @Test
    fun csvExportIncludesLinkedRefundIncome() {
        val merged = RefundMerge.link(base, "exp", "inc", now = 1_000L)!!
        val csv = CsvIo.export(merged)
        assertTrue(csv.contains("2026-12-01,支出,2.00,餐饮,微信,,美团外卖 · 午餐"))
        assertTrue(csv.contains("2026-12-02,收入,1.25,退款,微信,,美团外卖 退款"))
    }

    @Test
    fun normalizeLedgerRejectsInvalidDates() {
        val data = LedgerData(
            accounts = accounts,
            categories = categories,
            transactions = listOf(
                Transaction(id = "good", type = "expense", amount = 100, date = "2026-12-01", categoryId = "food", accountId = "acc"),
                Transaction(id = "bad1", type = "expense", amount = 100, date = "2026-13-40", categoryId = "food", accountId = "acc"),
                Transaction(id = "bad2", type = "income", amount = 100, date = "not-a-date", categoryId = "income", accountId = "acc"),
            ),
        )
        val normalized = LedgerStore.normalizeLedger(data)
        assertEquals(listOf("good"), normalized.transactions.map { it.id })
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

    @Test
    fun detectsMultiplePartialRefundsForOneExpense() {
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-01 12:30:00", "商户消费", "美团外卖", "午餐", "支出", "¥20.00", "零钱", "支付成功", "M1", ""),
            listOf("2026-12-03 09:00:00", "退款", "美团外卖", "退款", "收入", "¥12.50", "零钱", "已存入零钱", "M2", ""),
            listOf("2026-12-04 10:00:00", "退款", "美团外卖", "退款", "收入", "¥7.50", "零钱", "已存入零钱", "M3", ""),
            listOf("2026-12-02 10:00:00", "退款", "饿了么", "退款", "收入", "¥3.00", "零钱", "已存入零钱", "M4", ""),
        )
        val parsed = BillImport.parseRows(rows)!!
        val build = BillImport.build(
            parsed,
            LedgerData(accounts = accounts, categories = categories),
            BillImport.DEFAULT_RULES,
            baseTime = 1_000L,
        )
        val cands = build.suspectedRefunds
        assertEquals(2, cands.size)
        assertEquals(setOf(cands[0].expenseId, cands[1].expenseId).size, 1)
        val refundTotal = cands.sumOf { cand -> build.transactions.first { it.id == cand.incomeId }.amount }
        assertEquals(2_000L, refundTotal)
        // 逐条合并后同一支出可合计为全额退款
        var data = LedgerData(accounts = accounts, categories = categories, transactions = build.transactions)
        cands.forEach { cand ->
            data = RefundMerge.link(data, cand.expenseId, cand.incomeId, now = 1_000L)!!
        }
        assertEquals(2, data.adjustments.size)
        assertEquals(0L, LedgerMath.sumTotals(data.transactions, data.adjustments).expense)
    }

    @Test
    fun reimportIgnoresIncomesAlreadyLinkedAsRefund() {
        val rows = listOf(
            wechatHeader,
            listOf("2026-12-01 12:30:00", "商户消费", "美团外卖", "午餐", "支出", "¥20.00", "零钱", "支付成功", "R1", ""),
            listOf("2026-12-03 09:00:00", "退款", "美团外卖", "退款", "收入", "¥12.50", "零钱", "已存入零钱", "R2", ""),
        )
        val parsed = BillImport.parseRows(rows)!!
        val build = BillImport.build(
            parsed,
            LedgerData(accounts = accounts, categories = categories),
            BillImport.DEFAULT_RULES,
            baseTime = 1_000L,
        )
        val cand = build.suspectedRefunds.single()
        var merged = LedgerData(
            accounts = accounts + build.newAccounts,
            categories = categories + build.newCategories,
            transactions = build.transactions,
        )
        merged = RefundMerge.link(merged, cand.expenseId, cand.incomeId, now = 1_000L)!!
        assertEquals(1, merged.adjustments.size)

        // 再次导入同一份账单：已合并的退款收入也必须被判为重复，不能重新导入或再次提示合并
        val again = BillImport.build(parsed, merged, BillImport.DEFAULT_RULES, baseTime = 2_000L)
        assertTrue(again.transactions.isEmpty())
        assertEquals(2, again.duplicates)
        assertTrue(again.suspectedRefunds.isEmpty())

        // 没有 externalId 的账单行按指纹同样去重（退款收入在账本里已关联、不在 transactions 中）
        val parsedNoId = parsed.copy(rows = parsed.rows.map { if (it.type == "income") it.copy(externalId = null) else it })
        val buildNoId = BillImport.build(
            parsedNoId,
            LedgerData(accounts = accounts, categories = categories),
            BillImport.DEFAULT_RULES,
            baseTime = 4_000L,
        )
        val candNoId = buildNoId.suspectedRefunds.single()
        val mergedNoId = RefundMerge.link(
            LedgerData(
                accounts = accounts + buildNoId.newAccounts,
                categories = categories + buildNoId.newCategories,
                transactions = buildNoId.transactions,
            ),
            candNoId.expenseId, candNoId.incomeId, now = 4_000L,
        )!!
        val againNoId = BillImport.build(parsedNoId, mergedNoId, BillImport.DEFAULT_RULES, baseTime = 5_000L)
        assertTrue(againNoId.transactions.isEmpty())
        assertEquals(2, againNoId.duplicates)
        assertTrue(againNoId.suspectedRefunds.isEmpty())
    }
}
