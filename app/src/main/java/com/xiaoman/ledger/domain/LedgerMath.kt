package com.xiaoman.ledger.domain

import androidx.compose.runtime.Immutable
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.RecurringRule
import com.xiaoman.ledger.data.Split
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object Ids {
    fun new(prefix: String): String = "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
}

object Dates {
    fun pad2(value: Int): String = value.toString().padStart(2, '0')

    private fun cal(): Calendar = Calendar.getInstance()

    fun todayISO(): String {
        val c = cal()
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun currentMonth(): String = todayISO().substring(0, 7)

    fun fromParts(year: Int, month1: Int, day: Int): String = "%04d-%02d-%02d".format(year, month1, day)

    fun daysInMonth(year: Int, month1: Int): Int {
        val c = Calendar.getInstance()
        c.set(year, month1 - 1, 1)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun isValidISO(iso: String): Boolean {
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(iso)) return false
        val (y, m, d) = iso.split("-").map { it.toInt() }
        if (m < 1 || m > 12 || d < 1) return false
        return d <= daysInMonth(y, m)
    }

    fun addDaysISO(iso: String, delta: Int): String {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val c = Calendar.getInstance()
        c.set(y, m - 1, d)
        c.add(Calendar.DAY_OF_MONTH, delta)
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun addMonths(month: String, delta: Int): String {
        val (y, m) = month.split("-").map { it.toInt() }
        val total = y * 12 + (m - 1) + delta
        val ny = Math.floorDiv(total, 12)
        val nm = Math.floorMod(total, 12) + 1
        return "%04d-%02d".format(ny, nm)
    }

    fun addMonthsAnchored(iso: String, months: Int): String {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val total = y * 12 + (m - 1) + months
        val ny = Math.floorDiv(total, 12)
        val nm = Math.floorMod(total, 12) + 1
        return fromParts(ny, nm, min(d, daysInMonth(ny, nm)))
    }

    fun monthEndISO(month: String): String {
        val (y, m) = month.split("-").map { it.toInt() }
        return fromParts(y, m, daysInMonth(y, m))
    }

    fun dayNumber(iso: String): Long {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        c.clear()
        c.set(y, m - 1, d)
        return c.timeInMillis / 86_400_000L
    }

    fun monthOf(iso: String): String = iso.take(7)

    fun yearOf(iso: String): Int = iso.take(4).toIntOrNull() ?: 0

    fun monthLabel(month: String): String {
        val (y, m) = month.split("-").map { it.toInt() }
        return "${y}年${m}月"
    }

    fun monthShortLabel(month: String): String = "${month.substring(5, 7).toInt()}月"

    fun shortDate(iso: String): String {
        val parts = iso.split("-")
        return "${parts[1].toInt()}月${parts[2].toInt()}日"
    }

    fun longDate(iso: String): String {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        return "${y}年${m}月${d}日"
    }

    private val WEEKDAYS = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

    fun weekdayOf(iso: String): String {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val c = Calendar.getInstance()
        c.set(y, m - 1, d)
        return WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1]
    }

    fun relativeDayLabel(iso: String, today: String = todayISO()): String = when (iso) {
        today -> "今天"
        addDaysISO(today, -1) -> "昨天"
        addDaysISO(today, -2) -> "前天"
        else -> shortDate(iso)
    }

    private fun advanceTo(year: Int, monthIndex: Int, anchorDay: Int): String {
        val total = year * 12 + monthIndex
        val ny = Math.floorDiv(total, 12)
        val nm = Math.floorMod(total, 12) + 1
        return fromParts(ny, nm, min(anchorDay, daysInMonth(ny, nm)))
    }

    fun nextOccurrence(iso: String, frequency: String, anchorISO: String): String {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val anchorDay = anchorISO.split("-").getOrNull(2)?.toIntOrNull() ?: d
        val anchorMonth = anchorISO.split("-").getOrNull(1)?.toIntOrNull() ?: m
        return when (frequency) {
            "daily" -> addDaysISO(iso, 1)
            "weekly" -> addDaysISO(iso, 7)
            "quarterly" -> advanceTo(y, m - 1 + 3, anchorDay)
            "yearly" -> advanceTo(y + 1, anchorMonth - 1, anchorDay)
            else -> advanceTo(y, m, anchorDay) // monthly
        }
    }

    /** 把外部输入的日期（2026/10/27、2026.10.27、2026年10月27日）规整为 YYYY-MM-DD */
    fun normalizeDateInput(input: String): String? {
        val match = Regex("^(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})").find(input.trim()) ?: return null
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        if (month < 1 || month > 12 || day < 1) return null
        if (day > daysInMonth(year, month)) return null
        return fromParts(year, month, day)
    }

    fun timeGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 6 -> "夜深了"
            hour < 11 -> "早上好"
            hour < 14 -> "中午好"
            hour < 18 -> "下午好"
            else -> "晚上好"
        }
    }
}

object Money {
    // DecimalFormat 不是线程安全的；导出、分享图等可能在 IO 线程调用，按线程各自持有一份
    private val formatter = ThreadLocal.withInitial { DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.CHINA)) }

    fun formatCents(cents: Long): String = formatter.get()!!.format(abs(cents) / 100.0)

    fun formatMoney(cents: Long): String = (if (cents < 0) "−" else "") + "¥" + formatCents(cents)

    fun signedExpense(cents: Long): String = "-¥" + formatCents(cents)

    fun signedIncome(cents: Long): String = "+¥" + formatCents(cents)

    /** 比例 → 百分比文案（与原版 percent() 一致：四舍五入，0–1% 之间显示「<1%」） */
    fun percent(ratio: Float): String {
        if (!ratio.isFinite()) return "0%"
        val value = ratio * 100f
        if (value > 0f && value < 1f) return "<1%"
        return "${value.roundToInt()}%"
    }

    fun compactCents(cents: Long): String {
        val yuan = abs(cents) / 100.0
        fun trim(value: Double): String =
            if (value >= 100) value.roundToLong().toString() else String.format(Locale.US, "%.1f", value).removeSuffix(".0")
        return when {
            yuan >= 100_000_000 -> trim(yuan / 100_000_000) + "亿"
            yuan >= 10_000 -> trim(yuan / 10_000) + "万"
            yuan >= 1000 -> String.format(Locale.US, "%,.0f", yuan)
            yuan == 0.0 -> "0"
            yuan == yuan.toLong().toDouble() -> yuan.toLong().toString()
            else -> String.format(Locale.US, "%.2f", yuan)
        }
    }

    fun centsToInput(cents: Long): String {
        val abs = abs(cents) / 100.0
        val text = String.format(Locale.US, "%.2f", abs).removeSuffix(".00").let {
            if (Regex("\\.\\d0$").containsMatchIn(it)) it.dropLast(1) else it
        }
        return if (cents < 0) "-$text" else text
    }

    fun normalizeAmountText(raw: String): String {
        val halfToFull = buildString {
            for (ch in raw) {
                append(
                    when (ch) {
                        in '０'..'９' -> (ch.code - 0xFEE0).toChar()
                        '．' -> '.'
                        else -> ch
                    },
                )
            }
        }
        return halfToFull.filter { it.isDigit() || it == '.' }.take(12)
    }

    fun parseAmountToCents(raw: String): Long? {
        val cleaned = raw.replace(Regex("[¥￥,，\\s]"), "")
        if (!cleaned.any { it.isDigit() }) return null
        if (!Regex("^-?\\d*(\\.\\d{0,2})?$").matches(cleaned)) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        val cents = (value * 100).roundToLong()
        if (abs(cents) > 99_999_999_999L) return null
        return cents
    }
}

object LedgerMath {
    @Immutable
    data class Totals(val income: Long = 0, val expense: Long = 0, val count: Int = 0) {
        val net: Long get() = income - expense
    }

    @Immutable
    data class CategorySlice(
        val categoryId: String,
        val name: String,
        val emoji: String,
        val color: String,
        val amount: Long,
        val share: Float,
    )

    @Immutable
    data class DayGroup(
        val date: String,
        val transactions: List<Transaction>,
        val income: Long,
        val expense: Long,
    )

    @Immutable
    data class AccountBalance(val account: Account, val balance: Long)

    @Immutable
    data class NetWorth(val assets: Long, val liabilities: Long) {
        val net: Long get() = assets - liabilities
    }

    @Immutable
    data class BudgetRow(
        val categoryId: String,
        val name: String,
        val emoji: String,
        val color: String,
        val budget: Long,
        val spent: Long,
    ) {
        val ratio: Float get() = if (budget > 0) spent.toFloat() / budget else 0f
        val remaining: Long get() = budget - spent
    }

    @Immutable
    data class BudgetOverview(
        val hasTotal: Boolean = false,
        val totalBudget: Long = 0,
        val spentTotal: Long = 0,
        val rows: List<BudgetRow> = emptyList(),
    ) {
        val ratio: Float get() = if (totalBudget > 0) spentTotal.toFloat() / totalBudget else 0f
        val remaining: Long get() = totalBudget - spentTotal
    }

    fun transactionSplits(tx: Transaction): List<Split> {
        val splits = tx.splits
        if (tx.type != "transfer" && splits != null && splits.size > 1) return splits
        return listOf(Split(tx.categoryId ?: "", tx.amount))
    }

    fun groupAdjustments(adjustments: List<Adjustment>): Map<String, List<Adjustment>> =
        adjustments.groupBy { it.transactionId }

    fun receivedOffset(adjustments: List<Adjustment>): Long =
        adjustments.sumOf { max(0, it.receivedAmount) }

    fun netAmount(tx: Transaction, adjustments: List<Adjustment>): Long {
        if (tx.type != "expense") return tx.amount
        val offset = min(tx.amount, receivedOffset(adjustments))
        return max(0, tx.amount - offset)
    }

    fun netSplits(tx: Transaction, adjustments: List<Adjustment>): List<Split> {
        val shares = transactionSplits(tx)
        if (tx.type != "expense") return shares
        val offset = min(tx.amount, receivedOffset(adjustments))
        if (offset <= 0) return shares
        val netTotal = tx.amount - offset
        var assigned = 0L
        return shares.mapIndexed { index, share ->
            if (index == shares.size - 1) {
                Split(share.categoryId, netTotal - assigned)
            } else {
                val amount = (netTotal * share.amount) / tx.amount
                assigned += amount
                Split(share.categoryId, amount)
            }
        }
    }

    fun sumTotals(transactions: List<Transaction>, adjustments: List<Adjustment> = emptyList()): Totals {
        val map = groupAdjustments(adjustments)
        var income = 0L
        var expense = 0L
        for (tx in transactions) {
            if (tx.type == "income") income += tx.amount
            else if (tx.type == "expense") expense += netAmount(tx, map[tx.id].orEmpty())
        }
        return Totals(income, expense, transactions.size)
    }

    fun monthTransactions(transactions: List<Transaction>, month: String): List<Transaction> =
        transactions.filter { Dates.monthOf(it.date) == month }

    fun monthTotals(data: LedgerData, month: String): Totals =
        sumTotals(monthTransactions(data.transactions, month), data.adjustments)

    fun categoryBreakdown(
        transactions: List<Transaction>,
        categories: List<Category>,
        type: String,
        adjustments: List<Adjustment>,
    ): List<CategorySlice> {
        val lookup = categories.associateBy { it.id }
        val map = groupAdjustments(adjustments)
        val bucket = LinkedHashMap<String, Long>()
        var total = 0L
        for (tx in transactions) {
            if (tx.type != type) continue
            val shares = if (type == "expense") netSplits(tx, map[tx.id].orEmpty()) else transactionSplits(tx)
            for (share in shares) {
                if (share.amount <= 0) continue
                val key = share.categoryId.ifBlank { "__unknown__" }
                bucket[key] = (bucket[key] ?: 0) + share.amount
                total += share.amount
            }
        }
        val palette = if (type == "expense") EXPENSE_COLORS else INCOME_COLORS
        return bucket.entries.sortedByDescending { it.value }.mapIndexed { index, entry ->
            val category = lookup[entry.key]
            CategorySlice(
                categoryId = entry.key,
                name = category?.name ?: "未分类",
                emoji = category?.emoji ?: "·",
                color = palette[index % palette.size],
                amount = entry.value,
                share = if (total > 0) entry.value.toFloat() / total else 0f,
            )
        }
    }

    fun balancesUntil(data: LedgerData, endISO: String): Map<String, Long> {
        val balances = data.accounts.associate { it.id to it.initialBalance }.toMutableMap()
        for (tx in data.transactions) {
            if (tx.date > endISO) continue
            if (tx.type == "transfer") {
                balances[tx.accountId]?.let { balances[tx.accountId] = it - tx.amount }
                tx.toAccountId?.let { to -> balances[to]?.let { balances[to] = it + tx.amount } }
            } else {
                balances[tx.accountId]?.let {
                    balances[tx.accountId] = it + if (tx.type == "income") tx.amount else -tx.amount
                }
            }
        }
        for (adj in data.adjustments) {
            val accountId = adj.accountId ?: continue
            if (adj.receivedAmount <= 0) continue
            val receivedDate = adj.receivedDate ?: adj.date
            if (receivedDate > endISO) continue
            balances[accountId]?.let { balances[accountId] = it + adj.receivedAmount }
        }
        return balances
    }

    fun accountBalances(data: LedgerData): List<AccountBalance> {
        val balances = balancesUntil(data, "9999-12-31")
        return data.accounts.map { AccountBalance(it, balances[it.id] ?: it.initialBalance) }
    }

    fun netWorthUntil(data: LedgerData, endISO: String): NetWorth {
        val balances = balancesUntil(data, endISO)
        var assets = 0L
        var liabilities = 0L
        for (account in data.accounts) {
            val balance = balances[account.id] ?: account.initialBalance
            if (balance > 0) assets += balance else liabilities += -balance
        }
        return NetWorth(assets, liabilities)
    }

    fun netWorth(data: LedgerData): NetWorth = netWorthUntil(data, "9999-12-31")

    fun budgetOverview(data: LedgerData, month: String): BudgetOverview {
        val totalEntry = data.budgets.find { it.categoryId == "total" }
        val monthTx = monthTransactions(data.transactions, month).filter { it.type == "expense" }
        val map = groupAdjustments(data.adjustments)
        var spentTotal = 0L
        val spentByCategory = HashMap<String, Long>()
        for (tx in monthTx) {
            for (share in netSplits(tx, map[tx.id].orEmpty())) {
                if (share.amount <= 0) continue
                spentTotal += share.amount
                if (share.categoryId.isNotBlank()) {
                    spentByCategory[share.categoryId] = (spentByCategory[share.categoryId] ?: 0) + share.amount
                }
            }
        }
        val categories = data.categories.associateBy { it.id }
        val rows = data.budgets
            .filter { it.categoryId != "total" }
            .mapNotNull { budget ->
                val category = categories[budget.categoryId] ?: return@mapNotNull null
                BudgetRow(
                    categoryId = budget.categoryId,
                    name = category.name,
                    emoji = category.emoji,
                    color = category.color,
                    budget = budget.amount,
                    spent = spentByCategory[budget.categoryId] ?: 0,
                )
            }
            .sortedByDescending { it.ratio }
        return BudgetOverview(
            hasTotal = totalEntry != null,
            totalBudget = totalEntry?.amount ?: 0,
            spentTotal = spentTotal,
            rows = rows,
        )
    }

    fun yearSeries(data: LedgerData, year: Int): List<Triple<String, Long, Long>> {
        val map = groupAdjustments(data.adjustments)
        val rows = (1..12).associate { m ->
            val key = Dates.fromParts(year, m, 1).substring(0, 7)
            key to longArrayOf(0, 0)
        }.toMutableMap()
        for (tx in data.transactions) {
            if (Dates.yearOf(tx.date) != year) continue
            val row = rows[Dates.monthOf(tx.date)] ?: continue
            if (tx.type == "income") row[0] += tx.amount
            else if (tx.type == "expense") row[1] += netAmount(tx, map[tx.id].orEmpty())
        }
        return rows.map { (month, v) -> Triple(month, v[0], v[1]) }
    }

    // ---------------- 订阅 ----------------

    private val rates = mapOf("USD" to 7.2, "HKD" to 0.92, "JPY" to 0.048)

    fun convertToCNY(cents: Long, currency: String): Long {
        if (currency == "CNY") return cents
        val rate = rates[currency] ?: return cents
        return (cents * rate).roundToLong()
    }

    fun subscriptionAnnualCents(sub: Subscription): Long = when (sub.cycle) {
        "weekly" -> sub.amount * 52
        "monthly" -> sub.amount * 12
        "quarterly" -> sub.amount * 4
        "yearly" -> sub.amount
        else -> sub.amount
    }

    fun subscriptionMonthlyCents(sub: Subscription): Long = (subscriptionAnnualCents(sub) / 12.0).roundToLong()

    fun subscriptionEndedByDate(sub: Subscription, today: String = Dates.todayISO()): Boolean {
        if (sub.cycle == "once") return false
        val end = sub.endDate ?: return false
        return Dates.isValidISO(end) && end < today
    }

    fun activeSubscriptions(subs: List<Subscription>, today: String = Dates.todayISO()): List<Subscription> =
        subs.filter { it.status == "auto" && !subscriptionEndedByDate(it, today) }

    /** 折合人民币的每月/每年总支出 */
    fun subscriptionTotals(subs: List<Subscription>): Pair<Long, Long> {
        val active = activeSubscriptions(subs)
        val yearly = active.sumOf { convertToCNY(subscriptionAnnualCents(it), it.currency) }
        return Pair((yearly / 12.0).roundToLong(), yearly)
    }

    fun subscriptionMonthlyCNY(sub: Subscription): Long =
        convertToCNY(subscriptionMonthlyCents(sub), sub.currency)

    fun nextRenewalISO(sub: Subscription, today: String = Dates.todayISO()): String {
        val start = if (Dates.isValidISO(sub.startDate)) sub.startDate else today
        if (sub.cycle == "once") return start
        if (start >= today) return start
        if (sub.cycle == "weekly") {
            val days = Dates.dayNumber(today) - Dates.dayNumber(start)
            val steps = max(1, ceil(days / 7.0).toInt())
            return Dates.addDaysISO(start, steps * 7)
        }
        val monthsPer = when (sub.cycle) {
            "quarterly" -> 3
            "yearly" -> 12
            else -> 1
        }
        val sy = start.substring(0, 4).toInt()
        val sm = start.substring(5, 7).toInt()
        val ty = today.substring(0, 4).toInt()
        val tm = today.substring(5, 7).toInt()
        val monthDiff = (ty - sy) * 12 + (tm - sm)
        var steps = max(1, ceil(monthDiff / monthsPer.toDouble()).toInt())
        var candidate = Dates.addMonthsAnchored(start, steps * monthsPer)
        var guard = 0
        while (candidate < today && guard < 2400) {
            steps += 1
            candidate = Dates.addMonthsAnchored(start, steps * monthsPer)
            guard += 1
        }
        return candidate
    }

    fun daysUntil(iso: String, today: String = Dates.todayISO()): Long = Dates.dayNumber(iso) - Dates.dayNumber(today)

    // ---------------- 定期账单物化 ----------------

    @Immutable
    data class Materialized(val transactions: List<Transaction>, val rules: List<RecurringRule>)

    fun materializeRecurring(data: LedgerData, today: String): Materialized? {
        val created = ArrayList<Transaction>()
        val baseTime = System.currentTimeMillis()
        var changed = false
        val rules = data.recurring.map { rule ->
            if (!rule.active) return@map rule
            val endDate = rule.endDate
            val due = ArrayList<String>()
            var cursor = rule.nextDate
            var guard = 0
            while (cursor <= today && guard < 500) {
                if (endDate == null || cursor <= endDate) due.add(cursor)
                cursor = Dates.nextOccurrence(cursor, rule.frequency, rule.anchorDate)
                guard += 1
            }
            if (due.isEmpty()) {
                if (cursor == rule.nextDate) return@map rule
                changed = true
                return@map rule.copy(nextDate = cursor)
            }
            changed = true
            val existing = data.transactions.filter { it.recurringId == rule.id }.map { it.date }.toSet()
            for (date in due) {
                if (date in existing) continue
                created.add(
                    Transaction(
                        id = Ids.new("tx"),
                        type = rule.type,
                        amount = rule.amount,
                        date = date,
                        categoryId = rule.categoryId,
                        accountId = rule.accountId,
                        note = rule.note.ifBlank { rule.name },
                        createdAt = baseTime + created.size,
                        recurringId = rule.id,
                    ),
                )
            }
            rule.copy(nextDate = cursor)
        }
        if (!changed) return null
        return Materialized(created, rules)
    }

    // ---------------- 列表分组与筛选 ----------------

    fun groupByDay(transactions: List<Transaction>, adjustments: List<Adjustment>): List<DayGroup> {
        val map = groupAdjustments(adjustments)
        val groups = LinkedHashMap<String, Triple<MutableList<Transaction>, LongArray, Long>>()
        // value: (txs, [income, expense], createdAt? not needed)
        for (tx in transactions) {
            val entry = groups.getOrPut(tx.date) { Triple(ArrayList(), longArrayOf(0, 0), 0L) }
            entry.first.add(tx)
            if (tx.type == "income") entry.second[0] += tx.amount
            else if (tx.type == "expense") entry.second[1] += netAmount(tx, map[tx.id].orEmpty())
        }
        return groups.entries
            .sortedByDescending { it.key }
            .map { (date, value) ->
                DayGroup(
                    date = date,
                    transactions = value.first.sortedByDescending { it.createdAt },
                    income = value.second[0],
                    expense = value.second[1],
                )
            }
    }

    /** 单笔流水的搜索串：备注 + 分类 + 账户 + 金额（带/不带千分位），已转小写 */
    private fun haystackOf(
        tx: Transaction,
        categories: Map<String, Category>,
        accounts: Map<String, Account>,
        adjustments: List<Adjustment> = emptyList(),
    ): String = buildString {
        append(tx.note).append(' ')
        tx.categoryId?.let { append(categories[it]?.name ?: "").append(' ') }
        tx.splits?.forEach { append(categories[it.categoryId]?.name ?: "").append(' ') }
        append(accounts[tx.accountId]?.name ?: "").append(' ')
        tx.toAccountId?.let { append(accounts[it]?.name ?: "") }
        // 金额也能搜：输入 36 / 36.5 / 1,136.50 / 1136.50 均可命中
        val amt = Money.formatCents(tx.amount)
        append(' ').append(amt).append(' ').append(amt.replace(",", ""))
        // 退款/报销：搜索「退款」「报销」、原退款收入备注或净额也能找到这笔支出
        if (tx.type == "expense" && adjustments.isNotEmpty()) {
            adjustments.forEach { adj ->
                append(if (adj.kind == "refund") " 退款" else " 报销")
                adj.linkedTransaction?.let { income ->
                    append(' ').append(income.note)
                    income.categoryId?.let { append(' ').append(categories[it]?.name ?: "") }
                    append(' ').append(accounts[income.accountId]?.name ?: "")
                }
            }
            append(' ').append(RefundMerge.adjustSummaryText(tx, adjustments))
            val netAmt = Money.formatCents(netAmount(tx, adjustments))
            append(' ').append(netAmt).append(' ').append(netAmt.replace(",", ""))
        }
    }.lowercase()

    /**
     * 预先算好每笔流水的搜索串（账本不变时可一直复用）。
     * 搜索框每敲一个字都要重新过滤，提前缓存可避免反复拼字符串。
     */
    fun buildHaystacks(data: LedgerData): Map<String, String> {
        val categories = data.categories.associateBy { it.id }
        val accounts = data.accounts.associateBy { it.id }
        val adjByTx = groupAdjustments(data.adjustments)
        return data.transactions.associate { tx ->
            tx.id to haystackOf(tx, categories, accounts, adjByTx[tx.id].orEmpty())
        }
    }

    fun filterTransactions(
        data: LedgerData,
        transactions: List<Transaction>,
        type: String,
        keyword: String,
        haystacks: Map<String, String>? = null,
    ): List<Transaction> {
        val kw = keyword.trim().lowercase()
        if (kw.isEmpty()) {
            return if (type == "all") transactions else transactions.filter { it.type == type }
        }
        val categories = if (haystacks == null) data.categories.associateBy { it.id } else emptyMap()
        val accounts = if (haystacks == null) data.accounts.associateBy { it.id } else emptyMap()
        return transactions.filter { tx ->
            if (type != "all" && tx.type != type) return@filter false
            val haystack = haystacks?.get(tx.id) ?: haystackOf(tx, categories, accounts)
            haystack.contains(kw)
        }
    }

    val EXPENSE_COLORS = listOf("#FF9500", "#007AFF", "#34C759", "#AF52DE", "#FF3B30", "#5856D6", "#8E8E93")
    val INCOME_COLORS = listOf("#248A3D", "#34C759", "#00C7BE", "#32ADE6", "#007AFF", "#5AC8FA", "#5856D6")
}

// ---------------- 元数据 ----------------

data class AssetMeta(val id: String, val label: String, val emoji: String, val color: String)

object Meta {
    val ACCOUNT_KINDS = listOf(
        AssetMeta("wechat", "微信", "💬", "#22C55E"),
        AssetMeta("alipay", "支付宝", "🅰️", "#3B82F6"),
        AssetMeta("cash", "现金", "💵", "#F59E0B"),
        AssetMeta("debit", "储蓄卡", "🏦", "#0EA5E9"),
        AssetMeta("credit", "信用卡", "💳", "#8B5CF6"),
        AssetMeta("other", "其他", "📦", "#94A3B8"),
    )

    fun accountKindLabel(kind: String): String = ACCOUNT_KINDS.find { it.id == kind }?.label ?: "其他"
    fun accountKindEmoji(kind: String): String = ACCOUNT_KINDS.find { it.id == kind }?.emoji ?: "📦"
    fun accountKindColor(kind: String): String = ACCOUNT_KINDS.find { it.id == kind }?.color ?: "#94A3B8"

    val SUB_CATEGORIES = listOf(
        AssetMeta("productivity", "效率", "⚡", "#007AFF"),
        AssetMeta("media", "影音", "🎬", "#8B5CF6"),
        AssetMeta("music", "音乐", "🎵", "#EC4899"),
        AssetMeta("cloud", "云服务", "☁️", "#3B82F6"),
        AssetMeta("software", "软件", "🛠️", "#14B8A6"),
        AssetMeta("game", "游戏", "🎮", "#F59E0B"),
        AssetMeta("other", "其他", "✨", "#94A3B8"),
    )

    fun subCategory(id: String): AssetMeta = SUB_CATEGORIES.find { it.id == id } ?: SUB_CATEGORIES.last()

    @Immutable
    data class CycleMeta(val id: String, val label: String, val short: String)
    val SUB_CYCLES = listOf(
        CycleMeta("weekly", "每周", "/周"),
        CycleMeta("monthly", "每月", "/月"),
        CycleMeta("quarterly", "每季", "/季"),
        CycleMeta("yearly", "每年", "/年"),
        CycleMeta("once", "一次性", "/次"),
    )

    fun cycleLabel(id: String): String = SUB_CYCLES.find { it.id == id }?.label ?: "每月"
    fun cycleShort(id: String): String = SUB_CYCLES.find { it.id == id }?.short ?: "/月"

    @Immutable
    data class CurrencyMeta(val id: String, val label: String, val symbol: String)
    val CURRENCIES = listOf(
        CurrencyMeta("CNY", "人民币", "¥"),
        CurrencyMeta("USD", "美元", "$"),
        CurrencyMeta("HKD", "港币", "HK$"),
        CurrencyMeta("JPY", "日元", "¥"),
    )

    fun currencySymbol(id: String): String = CURRENCIES.find { it.id == id }?.symbol ?: "¥"

    val SUB_PRESETS = listOf(
        AssetMeta("1", "视频会员", "🎬", "#4A8FF9"),
        AssetMeta("2", "音乐会员", "🎵", "#F7C8E0"),
        AssetMeta("3", "云存储", "☁️", "#B8ECF2"),
        AssetMeta("4", "网盘会员", "🗂️", "#D9C8FF"),
        AssetMeta("5", "AI 助手", "🤖", "#C9F0B8"),
        AssetMeta("6", "健身会员", "🏋️", "#FFD5A6"),
        AssetMeta("7", "效率工具", "⚡", "#FDF3A8"),
        AssetMeta("8", "其他订阅", "✨", "#E3E1DA"),
    )

    val CATEGORY_COLORS = listOf(
        "#F97316", "#3B82F6", "#EC4899", "#F59E0B", "#8B5CF6", "#14B8A6",
        "#22C55E", "#64748B", "#EF4444", "#0EA5E9", "#A855F7", "#94A3B8",
    )

    val CATEGORY_EMOJIS = listOf(
        "🍜", "🚇", "🛍️", "🏠", "🎬", "💊", "📚", "📱", "🎁", "🧾",
        "☕", "🍺", "✈️", "🐱", "👕", "💡", "💼", "💰", "📈", "🧧",
        "🎉", "🧑‍💻", "🎮", "🎵", "🏋️", "🚗", "🏥", "🎓", "⚡", "🛒",
    )

    val SUBSCRIPTION_COLORS = listOf(
        "#4A8FF9", "#A9D6FF", "#D9C8FF", "#FFC2B8", "#FFD5A6", "#C9F0B8", "#B8ECF2", "#F3BFE6", "#E3E1DA",
    )

    val SUBSCRIPTION_ICONS = listOf("🎬", "🎵", "☁️", "⚡", "🛠️", "🎮", "📺", "📱", "📰", "🤖", "🏋️", "✨")
}
