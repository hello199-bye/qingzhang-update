package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Subscription
import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** 对应旧版 billWeek.ts / subscriptionOccurrence.ts：把订阅按周期展开成一周账单日历 */

enum class BillGlyph { Note, Play, Cloud, Block }

data class DueBill(
    val subscriptionId: String,
    val name: String,
    val amount: Long,
    val currency: String,
    /** 品牌强调色，用作圆点与账单图标底色 */
    val tone: String,
    val glyph: BillGlyph,
    val iconKind: String,
    val icon: String,
    /** 无图标时的回退 emoji（自定义 emoji 或分类 emoji） */
    val emoji: String,
    val kind: String,
    val cycleLabel: String,
    val reminderTime: String,
)

data class BillDay(
    val iso: String,
    val dayOfMonth: Int,
    /** 「一」..「日」 */
    val weekday: String,
    val isToday: Boolean,
    /** 按提醒时间、创建时间、名称排序 */
    val bills: List<DueBill>,
)

data class BillWeek(
    val weekStart: String,
    val weekEnd: String,
    /** 恰好 7 天，周一开头 */
    val days: List<BillDay>,
    val defaultIso: String,
    val hasBills: Boolean,
)

private const val MAX_OCCURRENCES = 6000

private val WEEKDAY_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")

fun readableInkHex(hex: String): String {
    val value = hex.removePrefix("#")
    if (!Regex("^[0-9a-fA-F]{6}$").matches(value)) return "#20211f"
    val r = value.substring(0, 2).toInt(16)
    val g = value.substring(2, 4).toInt(16)
    val b = value.substring(4, 6).toInt(16)
    val luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    return if (luminance > 0.58) "#20211f" else "#ffffff"
}

/** 所在周的周一 */
fun startOfWeek(iso: String): String {
    return try {
        val (y, m, d) = iso.split("-").map { it.toInt() }
        val cal = Calendar.getInstance()
        cal.set(y, m - 1, d)
        val offset = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        Dates.addDaysISO(iso, -offset)
    } catch (_: Throwable) {
        iso
    }
}

/** 按订阅周期展开 [from, to] 内的实际扣费日期（含起止日） */
fun subscriptionOccurrenceDates(
    subscription: Subscription,
    from: String,
    to: String,
    limit: Int = MAX_OCCURRENCES,
): List<String> {
    val start = if (Dates.isValidISO(subscription.startDate)) subscription.startDate else from
    var end = to
    val rawEnd = subscription.endDate.orEmpty()
    if (Dates.isValidISO(rawEnd) && rawEnd < end) end = rawEnd
    if (start > end || from > end) return emptyList()

    if (subscription.cycle == "once") {
        return if (start >= from && start <= end) listOf(start) else emptyList()
    }

    if (subscription.cycle == "weekly") {
        var step = 0
        if (from > start) {
            step = max(0, ceil((Dates.dayNumber(from) - Dates.dayNumber(start)) / 7.0).toInt())
        }
        var date = Dates.addDaysISO(start, step * 7)
        while (date < from) {
            step += 1
            date = Dates.addDaysISO(start, step * 7)
        }
        val dates = ArrayList<String>()
        while (date <= end && dates.size < limit) {
            dates.add(date)
            step += 1
            date = Dates.addDaysISO(start, step * 7)
        }
        return dates
    }

    val monthsPerCycle = when (subscription.cycle) {
        "monthly" -> 1
        "quarterly" -> 3
        else -> 12
    }
    val startYear = start.substring(0, 4).toInt()
    val startMonth = start.substring(5, 7).toInt()
    val fromYear = from.substring(0, 4).toInt()
    val fromMonth = from.substring(5, 7).toInt()
    var step = max(
        0,
        floor(((fromYear - startYear) * 12 + (fromMonth - startMonth)) / monthsPerCycle.toDouble()).toInt(),
    )
    var date = Dates.addMonthsAnchored(start, step * monthsPerCycle)
    while (date < from) {
        step += 1
        date = Dates.addMonthsAnchored(start, step * monthsPerCycle)
    }
    val dates = ArrayList<String>()
    while (date <= end && dates.size < limit) {
        dates.add(date)
        step += 1
        date = Dates.addMonthsAnchored(start, step * monthsPerCycle)
    }
    return dates
}

private fun glyphFor(categoryId: String): BillGlyph = when (categoryId) {
    "music" -> BillGlyph.Note
    "media" -> BillGlyph.Play
    "cloud" -> BillGlyph.Cloud
    else -> BillGlyph.Block
}

private fun dueBill(subscription: Subscription): DueBill {
    val palette = SubsBrand.palette(subscription.name, subscription.colorKey, subscription.color)
    val tone = if (readableInkHex(palette.accent) == "#20211f") palette.to else palette.accent
    val meta = Meta.subCategory(subscription.categoryId)
    return DueBill(
        subscriptionId = subscription.id,
        name = subscription.name,
        amount = subscription.amount,
        currency = subscription.currency,
        tone = tone,
        glyph = glyphFor(subscription.categoryId),
        iconKind = subscription.iconKind,
        icon = subscription.icon,
        emoji = if (subscription.iconKind == "emoji" && subscription.icon.isNotBlank()) subscription.icon else meta.emoji,
        kind = "订阅",
        cycleLabel = Meta.cycleLabel(subscription.cycle),
        reminderTime = subscription.reminderTime,
    )
}

fun buildBillWeek(
    subscriptions: List<Subscription>,
    anchorISO: String = Dates.todayISO(),
): BillWeek {
    val weekStart = startOfWeek(anchorISO)
    val weekEnd = Dates.addDaysISO(weekStart, 6)
    val dayIsos = (0..6).map { Dates.addDaysISO(weekStart, it) }
    val billsByIso = dayIsos.associateWith { ArrayList<DueBill>() }

    val active = subscriptions
        .filter { it.status == "auto" }
        .sortedWith(
            compareBy<Subscription> { it.reminderTime }
                .thenBy { it.createdAt }
                .thenBy { it.name },
        )

    for (subscription in active) {
        val dates = subscriptionOccurrenceDates(subscription, weekStart, weekEnd)
        if (dates.isEmpty()) continue
        val bill = dueBill(subscription)
        for (date in dates) {
            billsByIso[date]?.add(bill)
        }
    }

    val days = dayIsos.mapIndexed { index, iso ->
        BillDay(
            iso = iso,
            dayOfMonth = iso.substring(8, 10).toInt(),
            weekday = WEEKDAY_LABELS[index],
            isToday = iso == anchorISO,
            bills = billsByIso[iso].orEmpty(),
        )
    }
    val today = days.firstOrNull { it.isToday }
    val firstBillDay = days.firstOrNull { it.bills.isNotEmpty() }
    val defaultIso = when {
        today != null && today.bills.isNotEmpty() -> today.iso
        firstBillDay != null -> firstBillDay.iso
        today != null -> today.iso
        else -> weekStart
    }
    return BillWeek(
        weekStart = weekStart,
        weekEnd = weekEnd,
        days = days,
        defaultIso = defaultIso,
        hasBills = days.any { it.bills.isNotEmpty() },
    )
}

fun formatBillAmount(cents: Long, currency: String = "CNY"): String {
    val sign = if (cents < 0) "−" else ""
    return "$sign${Meta.currencySymbol(currency)}${Money.formatCents(cents)}"
}

/** 「12月3日 周三，网易云音乐 ¥5.00 等 2 笔到期」 */
fun billDayLabel(day: BillDay): String {
    val month = day.iso.substring(5, 7).toIntOrNull() ?: 0
    val head = "${month}月${day.dayOfMonth}日 周${day.weekday}"
    val first = day.bills.firstOrNull() ?: return "$head，没有账单"
    val amount = formatBillAmount(first.amount, first.currency)
    val more = if (day.bills.size > 1) " 等 ${day.bills.size} 笔" else ""
    return "$head，${first.name} $amount$more 到期"
}
