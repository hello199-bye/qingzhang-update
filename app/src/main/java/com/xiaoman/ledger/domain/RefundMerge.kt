package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction

/**
 * 关联退款合并：把一笔或多笔收入（退款）关联到同一笔支出，合并为一笔净额展示与统计。
 *
 * 实现方式复用现有 Adjustment（退款/报销）：
 * - 每笔原收入流水从 [LedgerData.transactions] 移出，完整保存在对应 [Adjustment.linkedTransaction] 中（数据不删除）；
 * - 每条 adjustment 记在支出上，receivedAmount = 该笔退款金额，于是现有收支统计、预算、账户余额、
 *   分类构成、洞察与月报都天然按「支出减全部退款」的净额计算，收入侧也不再计入退款；
 * - 支持分次退款：同一支出可关联多笔退款，累计不超过原支出金额；
 * - 取消关联 / 删除某条 adjustment 时把对应的 linkedTransaction 原样还原回 transactions。
 */
object RefundMerge {
    fun isLinked(adjustment: Adjustment): Boolean = adjustment.linkedTransaction != null

    /** 某笔流水上的全部关联退款（分次退款时可能有多条） */
    fun linkedRefunds(adjustments: List<Adjustment>): List<Adjustment> =
        adjustments.filter { it.linkedTransaction != null }

    /** 兼容旧调用：取第一条关联退款 */
    fun linkedRefund(adjustments: List<Adjustment>): Adjustment? =
        adjustments.firstOrNull { it.linkedTransaction != null }

    fun refundAmountOf(adjustment: Adjustment): Long =
        adjustment.receivedAmount.coerceAtMost(adjustment.amount).coerceAtLeast(0L)

    /** 某笔流水已关联的退款合计（多条相加） */
    fun linkedRefundAmount(adjustments: List<Adjustment>): Long =
        linkedRefunds(adjustments).sumOf { refundAmountOf(it) }

    /**
     * 某笔支出还可登记退款/报销或继续关联退款的剩余额度。
     * 已登记记录按登记金额占用额度（不论是否已到账），避免待报销与关联退款叠加超过原支出。
     */
    fun claimableRemaining(expense: Transaction, adjustments: List<Adjustment>): Long {
        if (expense.type != "expense") return 0L
        val claimed = adjustments
            .filter { it.transactionId == expense.id }
            .sumOf { maxOf(0L, it.amount) }
        return (expense.amount - claimed).coerceIn(0L, expense.amount)
    }

    /** 兼容旧调用：与 [claimableRemaining] 同一口径 */
    fun refundableRemaining(expense: Transaction, adjustments: List<Adjustment>): Long =
        claimableRemaining(expense, adjustments)

    fun refundTagText(amount: Long, count: Int = 1): String =
        "已退款 ¥${Money.formatCents(amount)}" + if (count > 1) " · $count 笔" else ""

    /** 行内小标签：退 / 报 / 退/报；没有退款或报销记录时为空串 */
    fun adjustBadge(adjustments: List<Adjustment>): String {
        val hasRefund = adjustments.any { it.kind == "refund" || it.linkedTransaction != null }
        val hasReimburse = adjustments.any { it.kind == "reimbursement" }
        return when {
            hasRefund && hasReimburse -> "退/报"
            hasRefund -> "退"
            hasReimburse -> "报"
            else -> ""
        }
    }

    /** 行内摘要：关联退款显示已退款合计与笔数；其他登记显示已到账冲减额或「含退款报销」 */
    fun adjustSummaryText(expense: Transaction, adjustments: List<Adjustment>): String {
        if (expense.type != "expense" || adjustments.isEmpty()) return ""
        val linked = linkedRefunds(adjustments)
        if (linked.isNotEmpty()) {
            val amount = linkedRefundAmount(linked).coerceAtMost(expense.amount)
            return refundTagText(amount, linked.size)
        }
        val received = adjustments.sumOf { maxOf(0L, it.receivedAmount) }.coerceAtMost(expense.amount)
        return if (received > 0) "退报 ¥${Money.compactCents(received)}" else "含退款报销"
    }

    /** 备注保留原文并在后面标注「已退款 ¥x.xx」 */
    fun noteWithRefund(note: String, refundAmount: Long, count: Int = 1): String {
        if (refundAmount <= 0) return note
        val tag = refundTagText(refundAmount, count)
        val base = note.trim()
        return if (base.isEmpty()) tag else "$base · $tag"
    }

    /** 合并后的净支出金额（仅用于展示；统计侧由 LedgerMath.netAmount 统一计算） */
    fun netExpenseAmount(expense: Transaction, adjustments: List<Adjustment>): Long =
        LedgerMath.netAmount(expense, adjustments)

    fun createLink(expense: Transaction, income: Transaction, now: Long): Adjustment = Adjustment(
        id = Ids.new("adj"),
        transactionId = expense.id,
        kind = "refund",
        amount = income.amount,
        receivedAmount = income.amount,
        status = "received",
        date = income.date,
        receivedDate = income.date,
        accountId = income.accountId.takeIf { it.isNotBlank() },
        note = income.note.take(80),
        createdAt = now,
        updatedAt = now,
        linkedTransaction = income,
    )

    /**
     * 把收入 [incomeId] 关联为支出 [expenseId] 的退款；返回新账本，条件不满足返回 null。
     * 约束：支出必须存在、收入必须存在且为 income、本次金额不超过该支出剩余可关联额度；
     * 同一支出允许分次关联多笔退款。
     */
    fun link(data: LedgerData, expenseId: String, incomeId: String, now: Long = System.currentTimeMillis()): LedgerData? {
        if (expenseId == incomeId) return null
        val expense = data.transactions.firstOrNull { it.id == expenseId && it.type == "expense" } ?: return null
        val income = data.transactions.firstOrNull { it.id == incomeId && it.type == "income" } ?: return null
        if (income.amount <= 0) return null
        if (income.amount > refundableRemaining(expense, data.adjustments)) return null
        val adjustment = createLink(expense, income, now)
        return data.copy(
            transactions = data.transactions.filter { it.id != income.id },
            adjustments = data.adjustments + adjustment,
        )
    }

    /**
     * 取消某笔支出上的关联退款：[adjustmentId] 为 null 时取消该支出的全部关联退款，
     * 否则只取消指定那一条；对应收入原样还原回 transactions，关联 adjustment 移除。
     * 没有可取消的关联退款时返回 null。
     */
    fun unlink(data: LedgerData, expenseId: String, adjustmentId: String? = null): LedgerData? {
        val linked = data.adjustments.filter {
            it.transactionId == expenseId && it.linkedTransaction != null &&
                (adjustmentId == null || it.id == adjustmentId)
        }
        if (linked.isEmpty()) return null
        val targetIds = linked.mapTo(HashSet()) { it.id }
        val existingIds = data.transactions.mapTo(HashSet()) { it.id }
        val restored = linked.mapNotNull { it.linkedTransaction }
            .filter { it.id.isNotBlank() && existingIds.add(it.id) }
        return data.copy(
            transactions = data.transactions + restored,
            adjustments = data.adjustments.filterNot {
                it.transactionId == expenseId && it.id in targetIds && it.linkedTransaction != null
            },
        )
    }

    /**
     * 支出金额被调小后，把超出新金额的关联退款按关联时间从新到旧取消（对应收入还原回独立流水），
     * 保证「已关联退款合计 <= 支出金额」。没有超额时原样返回。
     */
    fun fitExpenseRefunds(data: LedgerData, expenseId: String, amount: Long): LedgerData {
        val linked = data.adjustments
            .filter { it.transactionId == expenseId && it.linkedTransaction != null }
            .sortedByDescending { it.createdAt }
        var total = linked.sumOf { refundAmountOf(it) }
        if (total <= amount) return data
        var cur = data
        for (adj in linked) {
            if (total <= amount) break
            val next = unlink(cur, expenseId, adj.id) ?: continue
            cur = next
            total -= refundAmountOf(adj)
        }
        return cur
    }

    /** 关联退款被随支出删除 / 编辑成非支出时，把原收入还原成独立流水（避免数据丢失） */
    fun restoreLinkedIncomes(
        data: LedgerData,
        adjustments: List<Adjustment>,
    ): List<Transaction> {
        val existingIds = data.transactions.mapTo(HashSet()) { it.id }
        return adjustments.mapNotNull { it.linkedTransaction }
            .filter { it.id.isNotBlank() && existingIds.add(it.id) }
    }
}
