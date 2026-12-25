package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Transaction

object Duplicates {
    data class Group(
        val id: String,
        val confidence: String, // high | medium
        val reason: String,
        val transactions: List<Transaction>,
    ) {
        val keepId: String get() = transactions.first().id
    }

    private val SPACES = Regex("\\s+")

    /** 备注归一化：忽略首尾空白、大小写与连续空白差异 */
    private fun noteKey(tx: Transaction): String =
        tx.note.trim().lowercase().replace(SPACES, " ")

    /**
     * 找出疑似重复记账的流水：交易单号相同、同天同账户同金额同备注、或同天同金额同备注但不同账户。
     * 备注不同视为两笔不同的账，不算重复；每组里最早录入的一笔作为推荐保留项。
     */
    fun findGroups(transactions: List<Transaction>): List<Group> {
        val flows = transactions.filter { (it.type == "expense" || it.type == "income") && it.amount > 0 }
        val assigned = HashSet<String>()
        val groups = ArrayList<Group>()

        fun accept(members: List<Transaction>, confidence: String, reason: String) {
            val fresh = members.filter { it.id !in assigned }
            if (fresh.size < 2) return
            val sorted = fresh.sortedBy { it.createdAt }
            sorted.forEach { assigned.add(it.id) }
            groups.add(Group("dup-" + sorted.joinToString("-") { it.id }, confidence, reason, sorted))
        }

        flows.filter { !it.externalId.isNullOrBlank() }
            .groupBy { it.externalId!! }
            .values.filter { it.size >= 2 }
            .forEach { accept(it, "high", "导入交易单号相同") }

        flows.filter { it.externalId.isNullOrBlank() }
            .groupBy { "${it.type}|${it.amount}|${it.date}|${it.accountId}|${noteKey(it)}" }
            .values.filter { it.size >= 2 }
            .forEach { list ->
                val reason = if (noteKey(list.first()).isNotEmpty()) "同一天 · 同账户 · 同金额 · 同备注" else "同一天 · 同账户 · 同金额"
                accept(list, "high", reason)
            }

        flows.filter { it.externalId.isNullOrBlank() && it.id !in assigned }
            .groupBy { "${it.type}|${it.amount}|${it.date}|${noteKey(it)}" }
            .values.filter { it.size >= 2 }
            .forEach { list ->
                if (list.map { it.accountId }.toSet().size < 2) return@forEach
                val reason = if (noteKey(list.first()).isNotEmpty()) "同一天 · 同金额（不同账户）· 同备注" else "同一天 · 同金额（不同账户）"
                accept(list, "medium", reason)
            }

        return groups.sortedWith(
            compareByDescending<Group> { it.transactions.firstOrNull()?.date ?: "" }
                .thenBy { if (it.confidence == "high") 0 else 1 }
                .thenBy { it.id },
        )
    }
}
