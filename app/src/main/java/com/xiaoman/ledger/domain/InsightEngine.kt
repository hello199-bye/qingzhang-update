package com.xiaoman.ledger.domain

import androidx.compose.runtime.Immutable
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/** 本地洞察与月报 / 年报（对应旧版 insights.ts + annualReport.ts 的核心算法） */
@Immutable
data class Insight(
    val id: String,
    val title: String,
    val detail: String,
    val tone: String, // positive | warning | neutral
    val metric: String?,
    val priority: Int,
)

@Immutable
data class TopCategory(
    val categoryId: String,
    val name: String,
    val emoji: String,
    val amount: Long,
    val share: Float,
    val previousAmount: Long,
    val change: Float?,
)

@Immutable
data class MonthlyReport(
    val month: String,
    val monthLabel: String,
    val isCurrent: Boolean,
    val hasData: Boolean,
    val totals: LedgerMath.Totals,
    val previousTotals: LedgerMath.Totals,
    val comparisonTotals: LedgerMath.Totals,
    val comparisonLabel: String,
    val elapsedDays: Int,
    val totalDays: Int,
    val isPartial: Boolean,
    val savingsRate: Float?,
    val transactionCount: Int,
    val monthlySubscriptions: Long,
    val pendingAdjustments: Long,
    val budget: LedgerMath.BudgetOverview,
    val topCategories: List<TopCategory>,
    val keyword: String,
    val headline: String,
    val insights: List<Insight>,
)

@Immutable
data class AnnualReport(
    val year: Int,
    val isCurrent: Boolean,
    val hasData: Boolean,
    val totals: LedgerMath.Totals,
    val previousTotals: LedgerMath.Totals,
    val elapsedMonths: Int,
    val savingsRate: Float?,
    val transactionCount: Int,
    val activeMonths: Int,
    val recordDays: Int,
    val longestStreak: Int,
    val months: List<Triple<String, Long, Long>>,
    val busiestMonth: Pair<String, Long>?,
    val peakDay: Pair<String, Long>?,
    val busiestWeekday: Pair<String, Long>?,
    val topCategories: List<TopCategory>,
    val topIncome: List<LedgerMath.CategorySlice>,
    val largestExpense: Transaction?,
    val largestExpenseCategory: String?,
    val largestIncome: Transaction?,
    val monthlySubscriptions: Long,
    val yearlySubscriptions: Long,
    val pendingAdjustments: Long,
    val keyword: String,
    val headline: String,
    val insights: List<Insight>,
)

object InsightEngine {
    private fun pct(value: Float): String {
        val v = value * 100f
        if (!v.isFinite()) return "0%"
        if (v > 0f && v < 1f) return "<1%"
        return "${v.roundToLong()}%"
    }

    private fun changeRatio(current: Long, previous: Long): Float? {
        if (previous <= 0L) return null
        return (current - previous).toFloat() / previous
    }

    private fun signedPercent(ratio: Float): String = (if (ratio >= 0f) "+" else "−") + pct(abs(ratio))

    private fun formatMultiple(value: Float): String =
        if (value >= 10f) ((value + 0.5f).toInt()).toString() else String.format(java.util.Locale.US, "%.1f", value)

    private fun changeMetric(ratio: Float?): String? {
        if (ratio == null) return null
        return if (ratio >= 3f) "×" + formatMultiple(1f + ratio) else signedPercent(ratio)
    }

    private fun categoryInsights(
        out: MutableList<Insight>,
        current: List<LedgerMath.CategorySlice>,
        previous: List<LedgerMath.CategorySlice>,
        periodWord: String,
        minIncrease: Long,
        minAmount: Long,
        zeroText: String,
    ) {
        val prev = previous.associate { it.categoryId to it.amount }
        val jump = current.map { slice ->
            val p = prev[slice.categoryId] ?: 0L
            Triple(slice, p, slice.amount - p)
        }.filter { (slice, p, increase) ->
            increase >= minIncrease && slice.amount >= minAmount && slice.share >= 0.05f &&
                (p == 0L || increase.toFloat() / p >= 0.2f)
        }.sortedByDescending { it.third }.firstOrNull() ?: return
        val (slice, p, increase) = jump
        val ratio = changeRatio(slice.amount, p)
        out.add(
            Insight(
                id = "category-jump-${slice.categoryId}",
                title = "${slice.name}比${periodWord}多花 ¥${Money.formatCents(increase)}",
                detail = if (p > 0) "从 ¥${Money.formatCents(p)} 增至 ¥${Money.formatCents(slice.amount)}（${signedPercent(ratio ?: 0f)}）"
                else "${zeroText}没有这项支出，共花了 ¥${Money.formatCents(slice.amount)}",
                tone = "warning",
                metric = changeMetric(ratio),
                priority = 120,
            ),
        )
    }

    fun monthly(data: LedgerData, month: String, today: String = Dates.todayISO()): MonthlyReport {
        val monthTx = LedgerMath.monthTransactions(data.transactions, month)
        val totals = LedgerMath.sumTotals(monthTx, data.adjustments)
        val year = month.substring(0, 4).toInt()
        val monthNumber = month.substring(5, 7).toInt()
        val totalDays = Dates.daysInMonth(year, monthNumber)
        val isCurrent = month == today.take(7)
        val elapsedDays = if (isCurrent) minOf(totalDays, max(1, today.substring(8, 10).toIntOrNull() ?: 1)) else totalDays
        val periodWord = if (isCurrent) "上月同期" else "上月"
        val previousMonth = Dates.addMonths(month, -1)
        val previousTx = LedgerMath.monthTransactions(data.transactions, previousMonth)
        val previousTotals = LedgerMath.sumTotals(previousTx, data.adjustments)
        val comparisonDay = minOf(elapsedDays, Dates.daysInMonth(previousMonth.substring(0, 4).toInt(), previousMonth.substring(5, 7).toInt()))
        val comparisonTx = if (isCurrent) previousTx.filter { (it.date.substring(8, 10).toIntOrNull() ?: 99) <= comparisonDay } else previousTx
        val comparisonTotals = LedgerMath.sumTotals(comparisonTx, data.adjustments)
        val comparisonLabel = if (isCurrent) "上月同期（${Dates.monthShortLabel(previousMonth)} 1–$comparisonDay 日）" else "上月全月"
        val expenseSlices = LedgerMath.categoryBreakdown(monthTx, data.categories, "expense", data.adjustments)
        val previousSlices = LedgerMath.categoryBreakdown(comparisonTx, data.categories, "expense", data.adjustments)
        val incomeSlices = LedgerMath.categoryBreakdown(monthTx, data.categories, "income", data.adjustments)
        val budget = LedgerMath.budgetOverview(data, month)
        val savingsRate = if (totals.income > 0) totals.net.toFloat() / totals.income else null
        val hasData = monthTx.isNotEmpty()
        val top = expenseSlices.firstOrNull()
        val (monthlySubs, _) = LedgerMath.subscriptionTotals(data.subscriptions)
        val pending = data.adjustments.sumOf { max(0L, it.amount - it.receivedAmount) }
        val insights = ArrayList<Insight>()

        if (!hasData) {
            insights.add(Insight("empty", "这个月还没有流水", "记下第一笔，洞察和月报就会自动生成。", "neutral", null, 999))
        } else {
            if (top != null) {
                insights.add(
                    Insight(
                        "top-category-${top.categoryId}", "${top.name}是本月最大开销",
                        "共 ¥${Money.formatCents(top.amount)}，占支出 ${pct(top.share)}", "neutral", pct(top.share), 132,
                    ),
                )
            }
            val change = changeRatio(totals.expense, comparisonTotals.expense)
            if (comparisonTotals.count > 0 && comparisonTotals.expense > 0) {
                categoryInsights(insights, expenseSlices, previousSlices, periodWord, 3000, 5000, periodWord)
            }
            if (comparisonTotals.count > 0 && comparisonTotals.expense > 0 && change != null && abs(change) >= 0.05f) {
                val title = if (change > 3f) "本月支出是${periodWord}的 ${formatMultiple(1f + change)} 倍"
                else "本月支出比$periodWord${if (change > 0) "多" else "少"} ${pct(abs(change))}"
                insights.add(
                    Insight(
                        "expense-change", title,
                        "$periodWord ¥${Money.formatCents(comparisonTotals.expense)}，${if (isCurrent) "本月截至今日" else "本月"} ¥${Money.formatCents(totals.expense)}",
                        if (change > 0.15f) "warning" else if (change < 0) "positive" else "neutral",
                        changeMetric(change), 110,
                    ),
                )
            }
            // 储蓄率
            if (totals.expense > 0) {
                if (totals.income <= 0) {
                    insights.add(Insight("no-income", "本月没有收入记录", "支出 ¥${Money.formatCents(totals.expense)} 全部来自账户余额", "neutral", null, 75))
                } else {
                    val rate = savingsRate ?: 0f
                    if (rate < 0f) {
                        insights.add(
                            Insight("savings-negative", "本月支出超过收入 ¥${Money.formatCents(totals.expense - totals.income)}",
                                "收入 ¥${Money.formatCents(totals.income)}，支出 ¥${Money.formatCents(totals.expense)}", "warning", "−${pct(abs(rate))}", 135),
                        )
                    } else {
                        insights.add(
                            Insight("savings-rate", "结余率 ${pct(rate)}",
                                if (rate >= 0.2f) "收入 ¥${Money.formatCents(totals.income)}，稳稳留下了 ¥${Money.formatCents(totals.net)}"
                                else "收入 ¥${Money.formatCents(totals.income)}，下月可以再收一收",
                                if (rate >= 0.2f) "positive" else "neutral", "+${pct(rate)}", if (rate >= 0.2f) 60 else 55),
                        )
                    }
                }
            }
            // 预算
            if (budget.hasTotal && budget.totalBudget > 0) {
                if (budget.ratio > 1f) {
                    insights.add(
                        Insight("budget-over", "总预算超了 ¥${Money.formatCents(budget.spentTotal - budget.totalBudget)}",
                            "已花 ¥${Money.formatCents(budget.spentTotal)}，预算 ¥${Money.formatCents(budget.totalBudget)}",
                            "warning", pct(budget.ratio), 140),
                    )
                } else if (budget.ratio >= 0.8f) {
                    insights.add(
                        Insight("budget-near", "预算已用 ${pct(budget.ratio)}", "还剩 ¥${Money.formatCents(budget.remaining)}，后半程收着点", "warning", pct(budget.ratio), 105),
                    )
                } else if (budget.spentTotal > 0) {
                    insights.add(
                        Insight("budget-safe", "预算还剩 ¥${Money.formatCents(budget.remaining)}", "已用 ${pct(budget.ratio)}，节奏正常", "positive", pct(budget.ratio), 28),
                    )
                }
            }
            // 单日尖峰
            if (totals.expense > 0) {
                val avg = totals.expense.toDouble() / elapsedDays
                val groups = LedgerMath.groupByDay(monthTx, data.adjustments).filter { it.expense > 0 }
                if (groups.size >= 3) {
                    val peak = groups.maxByOrNull { it.expense }!!
                    if (peak.expense >= 20000 && peak.expense >= avg * 2.8) {
                        insights.add(
                            Insight("daily-spike-${peak.date}", "${Dates.shortDate(peak.date)}支出 ¥${Money.formatCents(peak.expense)}",
                                "约为当月日均的 ${String.format(java.util.Locale.US, "%.1f", peak.expense / avg)} 倍", "warning",
                                "×" + String.format(java.util.Locale.US, "%.1f", peak.expense / avg), 100),
                        )
                    }
                }
            }
            // 订阅
            if (isCurrent) {
                val active = LedgerMath.activeSubscriptions(data.subscriptions)
                if (active.isNotEmpty()) {
                    val soonLimit = Dates.addDaysISO(today, 7)
                    val soon = active.filter { sub ->
                        val renewal = LedgerMath.nextRenewalISO(sub, today)
                        renewal in today..soonLimit
                    }
                    if (soon.isNotEmpty()) {
                        val total = soon.sumOf { LedgerMath.convertToCNY(it.amount, it.currency) }
                        insights.add(
                            Insight("subscriptions-soon", "未来 7 天有 ${soon.size} 项订阅续费", "共约 ¥${Money.formatCents(total)}，留意自动扣款", "neutral", "¥${Money.formatCents(total)}", 116),
                        )
                    } else if (monthlySubs > 0 && totals.expense > 0) {
                        insights.add(
                            Insight("subscriptions-monthly", "每月订阅固定支出 ¥${Money.formatCents(monthlySubs)}",
                                "占本月支出的 ${pct(monthlySubs.toFloat() / totals.expense)}", "neutral", null, 22),
                        )
                    }
                }
            }
            // 待收
            if (pending > 0) {
                val pendingList = data.adjustments.filter { it.receivedAmount < it.amount }
                val kinds = pendingList.map { it.kind }.toSet()
                val label = if (kinds.size > 1) "待报销/退款" else if (kinds.contains("reimbursement")) "待报销" else "待退款"
                insights.add(Insight("pending-adjustments", "$label ¥${Money.formatCents(pending)}", "${pendingList.size} 笔还没有到账", "neutral", "¥${Money.formatCents(pending)}", 118))
            }
            // 收入来源
            val incomeTop = incomeSlices.firstOrNull()
            if (incomeTop != null && incomeTop.share >= 0.3f) {
                insights.add(
                    Insight("income-source-${incomeTop.categoryId}", "主要收入来自${incomeTop.name}",
                        "共 ¥${Money.formatCents(incomeTop.amount)}，占收入 ${pct(incomeTop.share)}", "positive", pct(incomeTop.share), 18),
                )
            }
        }
        val limited = insights.sortedByDescending { it.priority }.take(5)

        // 文案
        val keyword: String
        val headline: String
        when {
            !hasData -> {
                keyword = "新开始"
                headline = "这个月还没有流水，记下第一笔，月底就能看见自己的生活。"
            }
            budget.hasTotal && budget.totalBudget > 0 && budget.ratio > 1f -> {
                keyword = "花超了"
                headline = "预算已经被花穿，下个月把节奏放慢一点。"
            }
            savingsRate != null && savingsRate < 0f -> {
                keyword = "先稳住"
                headline = "这个月支出超过了收入，先看清大头，再慢慢收回来。"
            }
            savingsRate != null && savingsRate >= 0.3f -> {
                keyword = "稳稳存钱"
                headline = "结余率 ${pct(savingsRate)}，这个月把生活过得很有余量。"
            }
            top != null && top.share >= 0.4f -> {
                keyword = "${top.name}月"
                headline = "${top.name}占了支出的大头，其他方面保持得不错。"
            }
            else -> {
                val change = changeRatio(totals.expense, comparisonTotals.expense)
                if (change != null && change <= -0.1f) {
                    keyword = "收得住"
                    headline = "支出比${periodWord}少了 ${pct(abs(change))}，节奏越来越稳。"
                } else {
                    keyword = "认真生活"
                    headline = "每一笔都记下来了，日子就有了清楚的轮廓。"
                }
            }
        }

        val prevAmounts = previousSlices.associate { it.categoryId to it.amount }
        val categoryColors = data.categories.associate { it.id to it.color }
        val topCats = expenseSlices.take(3).map { slice ->
            val previousAmount = prevAmounts[slice.categoryId] ?: 0L
            TopCategory(
                categoryId = slice.categoryId, name = slice.name, emoji = slice.emoji, amount = slice.amount,
                share = slice.share, previousAmount = previousAmount,
                change = if (previousAmount > 0) (slice.amount - previousAmount).toFloat() / previousAmount else null,
            )
        }
        return MonthlyReport(
            month = month, monthLabel = Dates.monthLabel(month), isCurrent = isCurrent, hasData = hasData,
            totals = totals, previousTotals = previousTotals, comparisonTotals = comparisonTotals,
            comparisonLabel = comparisonLabel, elapsedDays = elapsedDays, totalDays = totalDays,
            isPartial = isCurrent && elapsedDays < totalDays, savingsRate = savingsRate,
            transactionCount = monthTx.size, monthlySubscriptions = monthlySubs, pendingAdjustments = pending,
            budget = budget, topCategories = topCats, keyword = keyword, headline = headline, insights = limited,
        )
    }

    fun annual(data: LedgerData, year: Int, today: String = Dates.todayISO()): AnnualReport {
        val yearTx = data.transactions.filter { Dates.yearOf(it.date) == year }
        val totals = LedgerMath.sumTotals(yearTx, data.adjustments)
        val prevTx = data.transactions.filter { Dates.yearOf(it.date) == year - 1 }
        val previousTotals = LedgerMath.sumTotals(prevTx, data.adjustments)
        val isCurrent = year == today.substring(0, 4).toInt()
        val elapsedMonths = if (isCurrent) today.substring(5, 7).toInt() else if (year < today.substring(0, 4).toInt()) 12 else 1
        val hasData = yearTx.isNotEmpty()
        val savingsRate = if (totals.income > 0) totals.net.toFloat() / totals.income else null
        val months = LedgerMath.yearSeries(data, year)
        val expenseSlices = LedgerMath.categoryBreakdown(yearTx, data.categories, "expense", data.adjustments)
        val incomeSlices = LedgerMath.categoryBreakdown(yearTx, data.categories, "income", data.adjustments)
        val prevSlices = LedgerMath.categoryBreakdown(prevTx, data.categories, "expense", data.adjustments)

        val dates = yearTx.map { it.date }.toSortedSet()
        val activeMonths = yearTx.map { Dates.monthOf(it.date) }.toSet().size
        var longest = 0
        var streak = 0
        var prevDate: String? = null
        for (date in dates) {
            streak = if (prevDate != null && Dates.addDaysISO(prevDate, 1) == date) streak + 1 else 1
            if (streak > longest) longest = streak
            prevDate = date
        }
        val netByDay = LinkedHashMap<String, Long>()
        val adjMap = LedgerMath.groupAdjustments(data.adjustments)
        for (tx in yearTx) {
            if (tx.type != "expense") continue
            netByDay[tx.date] = (netByDay[tx.date] ?: 0L) + LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty())
        }
        val peakDay = netByDay.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { it.key to it.value }
        val busiestMonth = months.maxByOrNull { it.third }?.takeIf { it.third > 0 }?.let { it.first to it.third }
        val expenseByWeekday = IntArray(7)
        for (tx in yearTx) {
            if (tx.type != "expense") continue
            val c = Calendar.getInstance()
            val (y, m, d) = tx.date.split("-").map { it.toInt() }
            c.set(y, m - 1, d)
            expenseByWeekday[c.get(Calendar.DAY_OF_WEEK) - 1] += LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty()).toInt()
        }
        val weekdayNames = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        val busiestWeekday = expenseByWeekday.indices.maxByOrNull { expenseByWeekday[it] }
            ?.takeIf { expenseByWeekday[it] > 0 }?.let { weekdayNames[it] to expenseByWeekday[it].toLong() }
        val validExpenses = yearTx.filter { it.type == "expense" }
        val largestExpense = validExpenses.maxByOrNull { LedgerMath.netAmount(it, adjMap[it.id].orEmpty()) }
        val largestIncome = yearTx.filter { it.type == "income" }.maxByOrNull { it.amount }
        val categories = data.categories.associateBy { it.id }
        val largestExpenseCategory = largestExpense?.categoryId?.let { categories[it]?.name }
        val (monthlySubs, yearlySubs) = LedgerMath.subscriptionTotals(data.subscriptions)
        val pending = data.adjustments.sumOf { max(0L, it.amount - it.receivedAmount) }

        val insights = ArrayList<Insight>()
        if (!hasData) {
            insights.add(Insight("empty", "$year 年还没有流水", "从记下第一笔开始，年底就能看见一年的轮廓。", "neutral", null, 999))
        } else {
            val top = expenseSlices.firstOrNull()
            if (top != null) {
                insights.add(
                    Insight("top-category-${top.categoryId}", "${top.name}是全年最大开销",
                        "共 ¥${Money.formatCents(top.amount)}，占支出 ${pct(top.share)}", "neutral", pct(top.share), 132),
                )
            }
            val change = changeRatio(totals.expense, previousTotals.expense)
            if (previousTotals.count > 0 && previousTotals.expense > 0) {
                categoryInsights(insights, expenseSlices, prevSlices, "去年", 30000, 50000, "去年")
                if (change != null && abs(change) >= 0.05f) {
                    insights.add(
                        Insight("expense-change", "今年支出比去年${if (change > 0) "多" else "少"} ${pct(abs(change))}",
                            "去年 ¥${Money.formatCents(previousTotals.expense)}，今年 ¥${Money.formatCents(totals.expense)}",
                            if (change > 0.15f) "warning" else if (change < 0) "positive" else "neutral", changeMetric(change), 110),
                    )
                }
            }
            if (totals.income > 0) {
                val rate = savingsRate ?: 0f
                insights.add(
                    Insight("savings-rate", if (rate < 0f) "今年支出超过收入 ¥${Money.formatCents(totals.expense - totals.income)}" else "全年结余率 ${pct(rate)}",
                        if (rate < 0f) "收入 ¥${Money.formatCents(totals.income)}，支出 ¥${Money.formatCents(totals.expense)}"
                        else if (rate >= 0.2f) "收入 ¥${Money.formatCents(totals.income)}，一年留下了 ¥${Money.formatCents(totals.net)}"
                        else "收入 ¥${Money.formatCents(totals.income)}，明年可以再收一收",
                        if (rate < 0f) "warning" else if (rate >= 0.2f) "positive" else "neutral",
                        if (rate < 0f) "−${pct(abs(rate))}" else "+${pct(rate)}", if (rate < 0f) 135 else 60),
                )
            }
            if (busiestMonth != null) {
                insights.add(
                    Insight("busiest-month-${busiestMonth.first}", "${Dates.monthShortLabel(busiestMonth.first)}支出最多 ¥${Money.formatCents(busiestMonth.second)}",
                        "占全年支出的 ${pct(busiestMonth.second.toFloat() / max(1L, totals.expense))}", "neutral", null, 116),
                )
            }
            if (largestExpense != null) {
                val net = LedgerMath.netAmount(largestExpense, adjMap[largestExpense.id].orEmpty())
                insights.add(
                    Insight("largest-expense-${largestExpense.id}", "全年最大单笔 ¥${Money.formatCents(net)}",
                        "${Dates.shortDate(largestExpense.date)} · ${largestExpenseCategory ?: "未分类"}${if (largestExpense.note.isNotBlank()) " · ${largestExpense.note}" else ""}",
                        "neutral", null, 100),
                )
            }
            if (yearlySubs > 0) {
                insights.add(
                    Insight("subscriptions-yearly", "订阅一年约 ¥${Money.formatCents(yearlySubs)}", "折合每月 ¥${Money.formatCents(monthlySubs)}", "neutral", null, 24),
                )
            }
            if (pending > 0) {
                insights.add(Insight("pending-adjustments", "待报销/退款 ¥${Money.formatCents(pending)}", "${data.adjustments.count { it.receivedAmount < it.amount }} 笔还没有到账", "neutral", "¥${Money.formatCents(pending)}", 118))
            }
            val incomeTop = incomeSlices.firstOrNull()
            if (incomeTop != null && incomeTop.share >= 0.3f) {
                insights.add(
                    Insight("income-source-${incomeTop.categoryId}", "主要收入来自${incomeTop.name}", "共 ¥${Money.formatCents(incomeTop.amount)}，占收入 ${pct(incomeTop.share)}", "positive", pct(incomeTop.share), 18),
                )
            }
            insights.add(Insight("active-months", "全年有 $activeMonths 个月在记账", "共记下 ${yearTx.size} 笔，最长连续 $longest 天", "positive", null, 26))
        }
        val limited = insights.sortedByDescending { it.priority }.take(5)

        val keyword: String
        val headline: String
        val top = expenseSlices.firstOrNull()
        when {
            !hasData -> { keyword = "新开始"; headline = "今年还没有流水，从记下第一笔开始，年底就能看见一年的轮廓。" }
            savingsRate != null && savingsRate < 0f -> { keyword = "先稳住"; headline = "今年支出超过了收入，先看清大头，明年慢慢把节奏收回来。" }
            savingsRate != null && savingsRate >= 0.3f -> { keyword = "稳稳存钱"; headline = "结余率 ${pct(savingsRate)}，这一年把生活过得很有余量。" }
            top != null && top.share >= 0.4f -> { keyword = "${top.name}年"; headline = "${top.name}占了全年支出的 ${pct(top.share)}，其余方面保持得不错。" }
            else -> { keyword = "一年有数"; headline = "这一年记下 ${yearTx.size} 笔账单，$year 的日子有了清楚的轮廓。" }
        }

        val prevAmounts = prevSlices.associate { it.categoryId to it.amount }
        val topCats = expenseSlices.take(3).map { slice ->
            val previousAmount = prevAmounts[slice.categoryId] ?: 0L
            TopCategory(
                categoryId = slice.categoryId, name = slice.name, emoji = slice.emoji, amount = slice.amount,
                share = slice.share, previousAmount = previousAmount,
                change = if (previousAmount > 0) (slice.amount - previousAmount).toFloat() / previousAmount else null,
            )
        }
        return AnnualReport(
            year = year, isCurrent = isCurrent, hasData = hasData, totals = totals, previousTotals = previousTotals,
            elapsedMonths = elapsedMonths, savingsRate = savingsRate, transactionCount = yearTx.size,
            activeMonths = activeMonths, recordDays = dates.size, longestStreak = longest, months = months,
            busiestMonth = busiestMonth, peakDay = peakDay, busiestWeekday = busiestWeekday,
            topCategories = topCats, topIncome = incomeSlices.take(3), largestExpense = largestExpense,
            largestExpenseCategory = largestExpenseCategory, largestIncome = largestIncome,
            monthlySubscriptions = monthlySubs, yearlySubscriptions = yearlySubs, pendingAdjustments = pending,
            keyword = keyword, headline = headline, insights = limited,
        )
    }
}
