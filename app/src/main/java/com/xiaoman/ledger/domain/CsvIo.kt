package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction

/** 通用 CSV 账单的导出与导入（对应旧版 csv.ts / merge.ts） */
object CsvIo {
    val HEADERS = listOf("日期", "类型", "金额", "分类", "账户", "转入账户", "备注")

    /** 增强 CSV：保留原字段，追加退款/报销标记、已退报销金额、净额，便于对账与透视 */
    val DETAILED_HEADERS = HEADERS + listOf("退款报销", "已退报销金额", "净额")

    /** 月度汇总 CSV：每月收支、结余与已退报销金额 */
    val MONTHLY_HEADERS = listOf("月份", "收入", "支出", "净结余", "笔数", "已退报销金额")

    private val TYPE_LABEL = mapOf("expense" to "支出", "income" to "收入", "transfer" to "转账")
    private val LABEL_TO_TYPE = mapOf(
        "支出" to "expense", "收入" to "income", "转账" to "transfer",
        "expense" to "expense", "income" to "income", "transfer" to "transfer",
    )
    private val HEADER_ALIASES: Map<String, List<String>> = mapOf(
        "date" to listOf("日期", "date", "时间"),
        "type" to listOf("类型", "收支类型", "type"),
        "amount" to listOf("金额", "amount", "数额"),
        "category" to listOf("分类", "类别", "category"),
        "account" to listOf("账户", "帐户", "account"),
        "toAccount" to listOf("转入账户", "目标账户", "转入", "toaccount", "to"),
        "note" to listOf("备注", "说明", "note", "memo", "remark"),
    )
    private val KEYS = listOf("date", "type", "amount", "category", "account", "toAccount", "note")

    data class CsvImportResult(
        val transactions: List<Transaction> = emptyList(),
        val newAccounts: List<Account> = emptyList(),
        val newCategories: List<Category> = emptyList(),
        val skipped: Int = 0,
        val totalRows: Int = 0,
        val errors: List<String> = emptyList(),
    )

    private fun escapeCell(value: String): String =
        if (Regex("[\",\\r\\n]").containsMatchIn(value)) "\"${value.replace("\"", "\"\"")}\"" else value

    /** 防止 CSV 公式注入：以 = + - @ 开头的文本前加单引号 */
    private fun defuse(value: String): String =
        if (Regex("^[=+\\-@\\t\\r]").containsMatchIn(value)) "'$value" else value

    private fun undefuse(value: String): String =
        if (Regex("^'[=+\\-@\\t\\r]").containsMatchIn(value)) value.substring(1) else value

    fun export(data: LedgerData): String {
        val categories = data.categories.associateBy { it.id }
        val accounts = data.accounts.associateBy { it.id }
        // 已关联为退款的收入保存在 adjustment.linkedTransaction 中，导出时也要输出，避免表格合计与 App 净额对不上
        val linkedIncomes = data.adjustments.mapNotNull { it.linkedTransaction }
            .filter { income -> data.transactions.none { it.id == income.id } }
        val sorted = (data.transactions + linkedIncomes).sortedWith(compareBy({ it.date }, { it.createdAt }))
        val lines = ArrayList<String>()
        lines.add(HEADERS.joinToString(","))
        for (tx in sorted) {
            val row = listOf(
                tx.date,
                TYPE_LABEL[tx.type] ?: "支出",
                String.format(java.util.Locale.US, "%.2f", tx.amount / 100.0),
                defuse(tx.categoryId?.let { categories[it]?.name } ?: ""),
                defuse(accounts[tx.accountId]?.name ?: ""),
                defuse(tx.toAccountId?.let { accounts[it]?.name } ?: ""),
                defuse(tx.note),
            )
            lines.add(row.joinToString(",") { escapeCell(it) })
        }
        return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    }

    private fun money(cents: Long): String = String.format(java.util.Locale.US, "%.2f", cents / 100.0)

    /**
     * 增强导出（只导出，不用于导入）：
     * - 原导出字段 + 退款报销标记（退 / 报 / 退/报；已关联的退款收入行标记「已关联退款」）
     * - 已退报销金额（支出实际冲减额）+ 净额（支出为扣除退款报销后的净额，其余为原金额）
     * 公式注入防抖与引号转义与基础导出一致。
     */
    fun exportDetailed(data: LedgerData): String {
        val categories = data.categories.associateBy { it.id }
        val accounts = data.accounts.associateBy { it.id }
        val adjByTx = LedgerMath.groupAdjustments(data.adjustments)
        val existingIds = data.transactions.mapTo(HashSet()) { it.id }
        val linkedIncomes = data.adjustments.mapNotNull { it.linkedTransaction }
            .filter { it.id.isNotBlank() && it.id !in existingIds }
        val linkedIds = linkedIncomes.mapTo(HashSet()) { it.id }
        val sorted = (data.transactions + linkedIncomes).sortedWith(compareBy({ it.date }, { it.createdAt }))
        val lines = ArrayList<String>()
        lines.add(DETAILED_HEADERS.joinToString(","))
        for (tx in sorted) {
            val adj = adjByTx[tx.id].orEmpty()
            val offset = if (tx.type == "expense") LedgerMath.receivedOffset(adj).coerceAtMost(tx.amount) else 0L
            val badge = when {
                tx.type == "expense" -> RefundMerge.adjustBadge(adj)
                tx.id in linkedIds -> "已关联退款"
                else -> ""
            }
            val net = if (tx.type == "expense") LedgerMath.netAmount(tx, adj) else tx.amount
            val row = listOf(
                tx.date,
                TYPE_LABEL[tx.type] ?: "支出",
                money(tx.amount),
                defuse(tx.categoryId?.let { categories[it]?.name } ?: ""),
                defuse(accounts[tx.accountId]?.name ?: ""),
                defuse(tx.toAccountId?.let { accounts[it]?.name } ?: ""),
                defuse(tx.note),
                badge,
                if (offset > 0) money(offset) else "",
                money(net),
            )
            lines.add(row.joinToString(",") { escapeCell(it) })
        }
        return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    }

    /** 月度汇总导出：按月份升序，支出按扣除退款报销后的净额统计，收入仅统计独立收入流水 */
    fun exportMonthlySummary(data: LedgerData): String {
        val adjByTx = LedgerMath.groupAdjustments(data.adjustments)
        val months = data.transactions.map { Dates.monthOf(it.date) }
            .filter { it.length == 7 }
            .distinct()
            .sorted()
        val lines = ArrayList<String>()
        lines.add(MONTHLY_HEADERS.joinToString(","))
        for (month in months) {
            val txs = data.transactions.filter { Dates.monthOf(it.date) == month }
            var income = 0L
            var expense = 0L
            var offsetTotal = 0L
            for (tx in txs) {
                when (tx.type) {
                    "income" -> income += tx.amount
                    "expense" -> {
                        val adj = adjByTx[tx.id].orEmpty()
                        expense += LedgerMath.netAmount(tx, adj)
                        offsetTotal += LedgerMath.receivedOffset(adj).coerceAtMost(tx.amount)
                    }
                }
            }
            val row = listOf(
                month,
                money(income),
                money(expense),
                money(income - expense),
                txs.size.toString(),
                money(offsetTotal),
            )
            lines.add(row.joinToString(","))
        }
        return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    }

    /** RFC4180 风格 CSV 解析，支持引号包裹、转义引号与换行 */
    fun parseRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        val input = text.removePrefix("\uFEFF")
        var index = 0
        while (index < input.length) {
            val ch = input[index]
            if (inQuotes) {
                if (ch == '"') {
                    if (index + 1 < input.length && input[index + 1] == '"') {
                        field.append('"')
                        index += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
                index += 1
                continue
            }
            when (ch) {
                '"' -> inQuotes = true
                ',' -> {
                    row.add(field.toString())
                    field.clear()
                }
                '\n' -> {
                    row.add(field.toString())
                    field.clear()
                    rows.add(row)
                    row = ArrayList()
                }
                '\r' -> Unit
                else -> field.append(ch)
            }
            index += 1
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun normalizeHeader(value: String): String =
        value.trim().lowercase().replace(Regex("[\\s()（）:：]"), "")

    private fun matchHeader(headers: List<String>): Map<String, Int>? {
        val normalized = headers.map { normalizeHeader(it) }
        val mapping = HashMap<String, Int>()
        for (key in KEYS) {
            val aliases = HEADER_ALIASES[key] ?: continue
            val found = normalized.indexOfFirst { header -> aliases.any { normalizeHeader(it) == header } }
            mapping[key] = found
        }
        if ((mapping["date"] ?: -1) < 0 || (mapping["type"] ?: -1) < 0 || (mapping["amount"] ?: -1) < 0) return null
        return mapping
    }

    fun import(text: String, data: LedgerData, baseTime: Long = System.currentTimeMillis()): CsvImportResult {
        val rows = parseRows(text)
        val transactions = ArrayList<Transaction>()
        val newAccounts = ArrayList<Account>()
        val newCategories = ArrayList<Category>()
        val errors = ArrayList<String>()
        var skipped = 0
        var totalRows = 0
        var headerIndex = -1
        var mapping: Map<String, Int>? = null
        for (i in 0 until minOf(rows.size, 10)) {
            val candidate = matchHeader(rows[i])
            if (candidate != null) {
                headerIndex = i
                mapping = candidate
                break
            }
        }
        if (mapping == null) {
            return CsvImportResult(errors = listOf("未找到表头，请至少包含：日期、类型、金额"))
        }
        val accountByName = HashMap<String, Account>()
        for (a in data.accounts) accountByName[a.name.trim()] = a
        val categoryByKey = HashMap<String, Category>()
        for (c in data.categories) categoryByKey["${c.type}|${c.name.trim()}"] = c
        val palette = Meta.CATEGORY_COLORS

        fun ensureAccount(name: String): Account {
            accountByName[name]?.let { return it }
            val account = Account(
                id = Ids.new("acc"), name = name.take(24), kind = "other", initialBalance = 0, createdAt = baseTime,
            )
            accountByName[name] = account
            newAccounts.add(account)
            return account
        }

        fun ensureCategory(name: String, type: String): Category {
            val key = "$type|$name"
            categoryByKey[key]?.let { return it }
            val category = Category(
                id = Ids.new("cat"), name = name.take(12), emoji = if (type == "expense") "🧾" else "💰",
                type = type, color = palette[newCategories.size % palette.size], createdAt = baseTime,
            )
            categoryByKey[key] = category
            newCategories.add(category)
            return category
        }

        val body = rows.drop(headerIndex + 1)
        totalRows = body.size
        body.forEachIndexed { idx, cells ->
            val line = headerIndex + idx + 2
            val map = mapping
            fun cell(key: String): String {
                val pos = map[key] ?: -1
                return if (pos >= 0) cells.getOrNull(pos)?.trim() ?: "" else ""
            }
            fun fail(message: String) {
                skipped += 1
                if (errors.size < 8) errors.add("第 $line 行：$message")
            }

            val date = Dates.normalizeDateInput(cell("date"))
            if (date == null) {
                fail("日期「${cell("date")}」无法识别")
                return@forEachIndexed
            }
            val type = LABEL_TO_TYPE[cell("type").lowercase()]
            if (type == null) {
                fail("类型「${cell("type")}」无法识别")
                return@forEachIndexed
            }
            val amount = Money.parseAmountToCents(cell("amount"))
            if (amount == null || amount == 0L) {
                fail("金额「${cell("amount")}」无效")
                return@forEachIndexed
            }
            val accountName = undefuse(cell("account"))
            if (accountName.isEmpty()) {
                fail("缺少账户")
                return@forEachIndexed
            }
            val account = ensureAccount(accountName)
            val note = undefuse(cell("note")).take(120)
            var categoryId: String? = null
            var toAccountId: String? = null
            if (type == "transfer") {
                val targetName = undefuse(cell("toAccount"))
                if (targetName.isEmpty()) {
                    fail("转账缺少转入账户")
                    return@forEachIndexed
                }
                if (targetName == accountName) {
                    fail("转出与转入账户相同")
                    return@forEachIndexed
                }
                toAccountId = ensureAccount(targetName).id
            } else {
                val categoryName = undefuse(cell("category")).ifEmpty { if (type == "expense") "其他" else "其他收入" }
                categoryId = ensureCategory(categoryName, type).id
            }
            transactions.add(
                Transaction(
                    id = Ids.new("tx"), type = type, amount = Math.abs(amount), date = date,
                    categoryId = categoryId, accountId = account.id, toAccountId = toAccountId,
                    note = note, createdAt = baseTime + transactions.size,
                ),
            )
        }
        return CsvImportResult(transactions, newAccounts, newCategories, skipped, totalRows, errors)
    }

    /** 合并导入：同 id 保留本机数据，补充新记录；预算按分类补缺 */
    fun merge(current: LedgerData, incoming: LedgerData): LedgerData {
        fun <T> mergeById(existing: List<T>, other: List<T>, id: (T) -> String): List<T> {
            val ids = existing.map(id).toSet()
            val additions = other.filter { id(it) !in ids }
            return if (additions.isEmpty()) existing else existing + additions
        }
        val budgets = LinkedHashMap<String, com.xiaoman.ledger.data.Budget>()
        current.budgets.forEach { budgets[it.categoryId] = it }
        incoming.budgets.forEach { if (!budgets.containsKey(it.categoryId)) budgets[it.categoryId] = it }
        return LedgerData(
            transactions = mergeById(current.transactions, incoming.transactions) { it.id },
            accounts = mergeById(current.accounts, incoming.accounts) { it.id },
            categories = mergeById(current.categories, incoming.categories) { it.id },
            budgets = budgets.values.toList(),
            recurring = mergeById(current.recurring, incoming.recurring) { it.id },
            adjustments = mergeById(current.adjustments, incoming.adjustments) { it.id },
            subscriptions = mergeById(current.subscriptions, incoming.subscriptions) { it.id },
        )
    }
}
