package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.LedgerData
import kotlinx.serialization.Serializable
import java.util.Calendar

@Serializable
data class NotifyPrefs(
    val enabled: Boolean = false,
    val bills: Boolean = true,
    val monthly: Boolean = true,
    val daily: Boolean = true,
    val billLeadDays: Int = 1,
    val billTime: String = "09:00",
    val monthlyTime: String = "09:30",
    val dailyTime: String = "21:00",
) {
    fun normalized(): NotifyPrefs = copy(
        billLeadDays = billLeadDays.coerceIn(0, 30),
        billTime = timeOr(billTime, "09:00"),
        monthlyTime = timeOr(monthlyTime, "09:30"),
        dailyTime = timeOr(dailyTime, "21:00"),
    )

    companion object {
        private val TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
        fun timeOr(value: String, fallback: String): String = if (TIME.matches(value)) value else fallback
    }
}

data class PlannedNotification(
    val id: Int,
    val key: String,
    val title: String,
    val body: String,
    val atMillis: Long,
    val kind: String, // daily | subscription | recurring | monthly
)

/** 本地通知计划（对应旧版 notificationPlan.ts）：只规划未来 120 天内最近的一批提醒 */
object NotifyPlan {
    private const val HORIZON_DAYS = 120
    private const val DAILY_REMINDER_DAYS = 30
    private const val MAX_NOTIFICATIONS = 64

    fun hashId(key: String): Int {
        var hash = 2166136261u
        for (ch in key) {
            hash = hash xor ch.code.toUInt()
            hash *= 16777619u
        }
        val value = (hash.toLong() and 0x7fffffffL).toInt()
        return if (value == 0) 1 else value
    }

    private fun parseTime(value: String): Pair<Int, Int> {
        val parts = value.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return hour to minute
    }

    fun dateAtMillis(iso: String, time: String): Long {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val (hour, minute) = parseTime(time)
        val cal = Calendar.getInstance()
        cal.set(y, m - 1, d, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun amountLabel(amount: Long, currency: String): String =
        if (currency == "CNY") "¥${Money.formatCents(amount)}"
        else "$currency ${String.format(java.util.Locale.US, "%.2f", amount / 100.0)}"

    fun build(data: LedgerData, prefs: NotifyPrefs, nowMillis: Long = System.currentTimeMillis()): List<PlannedNotification> {
        val p = prefs.normalized()
        if (!p.enabled) return emptyList()
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val today = "%04d-%02d-%02d".format(nowCal.get(Calendar.YEAR), nowCal.get(Calendar.MONTH) + 1, nowCal.get(Calendar.DAY_OF_MONTH))
        val todayMonth = today.take(7)
        val out = ArrayList<PlannedNotification>()

        // 每日记账提醒
        if (p.daily) {
            val booked = data.transactions.map { it.date }.toSet()
            for (offset in 0 until DAILY_REMINDER_DAYS) {
                val date = Dates.addDaysISO(today, offset)
                if (date in booked) continue
                val at = dateAtMillis(date, p.dailyTime)
                if (at <= nowMillis) continue
                val key = "daily:$date"
                out.add(PlannedNotification(hashId(key), key, "今天还没记账", "花一分钟，把今天的收支记下来。", at, "daily"))
            }
        }

        if (p.bills) {
            // 订阅续费提醒（订阅自身开启提醒后生效）
            for (sub in data.subscriptions) {
                if (sub.status != "auto" || !sub.reminderEnabled) continue
                if (LedgerMath.subscriptionEndedByDate(sub, today)) continue
                val dueDate = LedgerMath.nextRenewalISO(sub, today)
                if (dueDate > Dates.addDaysISO(today, HORIZON_DAYS)) continue
                val lead = sub.remindDays.coerceIn(0, 30)
                val reminderISO = Dates.addDaysISO(dueDate, -lead)
                val at = dateAtMillis(reminderISO, sub.reminderTime.ifBlank { "09:00" })
                if (at <= nowMillis) continue
                val whenText = if (dueDate == today) "今天扣费" else "即将扣费"
                val amount = amountLabel(sub.amount, sub.currency)
                val autoPostNote = if (sub.autoPost) " · 自动记账" else ""
                val key = "subscription:${sub.id}:$dueDate"
                out.add(PlannedNotification(hashId(key), key, "${sub.name} $whenText", "${Dates.shortDate(dueDate)} · $amount$autoPostNote", at, "subscription"))
            }
            // 定期账单到期提醒（不含订阅联动的规则）
            for (rule in data.recurring) {
                if (!rule.active || rule.subscriptionId != null) continue
                val horizon = Dates.addDaysISO(today, HORIZON_DAYS)
                var cursor = rule.nextDate
                var guard = 0
                while (cursor < today && guard < 60) {
                    cursor = Dates.nextOccurrence(cursor, rule.frequency, rule.anchorDate)
                    guard += 1
                }
                while (cursor <= horizon && guard < 120) {
                    val reminderISO = Dates.addDaysISO(cursor, -p.billLeadDays)
                    val at = dateAtMillis(reminderISO, p.billTime)
                    if (at > nowMillis) {
                        val key = "recurring:${rule.id}:$cursor"
                        val typeLabel = if (rule.type == "income") "收入" else "支出"
                        out.add(
                            PlannedNotification(
                                hashId(key), key, "${rule.name} ${if (cursor == today) "今天到期" else "即将到期"}",
                                "${Dates.shortDate(cursor)} · $typeLabel ${amountLabel(rule.amount, "CNY")}", at, "recurring",
                            ),
                        )
                    }
                    cursor = Dates.nextOccurrence(cursor, rule.frequency, rule.anchorDate)
                    guard += 1
                }
            }
        }

        if (p.monthly) {
            for (offset in 1..3) {
                val notifyMonth = Dates.addMonths(todayMonth, offset)
                val reviewMonth = Dates.addMonths(notifyMonth, -1)
                val at = dateAtMillis("$notifyMonth-01", p.monthlyTime)
                if (at <= nowMillis) continue
                val key = "monthly:$reviewMonth"
                out.add(
                    PlannedNotification(
                        hashId(key), key, "月度摘要与对账",
                        "${Dates.monthLabel(reviewMonth)}的账已整理好，看看摘要并核对账户。", at, "monthly",
                    ),
                )
            }
        }

        return out.sortedBy { it.atMillis }.take(MAX_NOTIFICATIONS)
    }
}
