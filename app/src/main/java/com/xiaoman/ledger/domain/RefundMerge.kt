package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction

/**
 * 关联退款合并：把一笔收入（退款）关联到一笔支出，二者合并为一笔净额展示与统计。
 *
 * 实现方式复用现有 Adjustment（退款/报销）：
 * - 原收入流水从 [LedgerData.transactions] 移出，完整保存在 [Adjustment.linkedTransaction] 中（数据不删除）；
 * - 生成的 adjustment 记在支出上，receivedAmount = 退款金额，于是现有收支统计、预算、账户余额、
 *   分类构成、洞察与月报都天然按「支出减退款」的净额计算，收入侧也不再计入退款；
 * - 取消关联 / 删除该 adjustment 时把 linkedTransaction 原样还原回 transactions。
 */
object RefundMerge {
    fun isLinked(adjustment: Adjustment): Boolean = adjustment.linkedTransaction != null

    /** 某笔流水上的关联退款 adjustment（最多一条） */
    fun linkedRefund(adjustments: List<Adjustment>): Adjustment? =
        adjustments.firstOrNull { it.linkedTransaction != null }

    fun linkedRefundAmount(adjustments: List<Adjustment>): Long {
        val refund = linkedRefund(adjustments) ?: return 0L
        return refund.receivedAmount.coerceAtMost(refund.amount).coerceAtLeast(0L)
    }

    fun refundTagText(amount: Long): String = "已退款 ¥${Money.formatCents(amount)}"

    /** 备注保留原文并在后面标注「已退款 ¥x.xx」 */
    fun noteWithRefund(note: String, refundAmount: Long): String {
        if (refundAmount <= 0) return note
        val tag = refundTagText(refundAmount)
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
     * 约束：支出必须存在、收入必须存在且为 income、金额不超过支出、该支出尚未关联退款。
     */
    fun link(data: LedgerData, expenseId: String, incomeId: String, now: Long = System.currentTimeMillis()): LedgerData? {
        if (expenseId == incomeId) return null
        val expense = data.transactions.firstOrNull { it.id == expenseId && it.type == "expense" } ?: return null
        val income = data.transactions.firstOrNull { it.id == incomeId && it.type == "income" } ?: return null
        if (income.amount <= 0 || income.amount > expense.amount) return null
        if (data.adjustments.any { it.transactionId == expenseId && it.linkedTransaction != null }) return null
        val adjustment = createLink(expense, income, now)
        return data.copy(
            transactions = data.transactions.filter { it.id != income.id },
            adjustments = data.adjustments + adjustment,
        )
    }

    /**
     * 取消某笔支出上的关联退款：收入原样还原回 transactions，关联 adjustment 移除。
     * 没有关联退款时返回 null。
     */
    fun unlink(data: LedgerData, expenseId: String): LedgerData? {
        val linked = data.adjustments.filter { it.transactionId == expenseId && it.linkedTransaction != null }
        if (linked.isEmpty()) return null
        val existingIds = data.transactions.mapTo(HashSet()) { it.id }
        val restored = linked.mapNotNull { it.linkedTransaction }
            .filter { it.id.isNotBlank() && existingIds.add(it.id) }
        return data.copy(
            transactions = data.transactions + restored,
            adjustments = data.adjustments.filter { !(it.transactionId == expenseId && it.linkedTransaction != null) },
        )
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
