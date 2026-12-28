package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.LedgerData
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** 同步异常里一条记录的可读摘要：标题（名称/金额）+ 若干「字段 -> 值」行 */
data class SyncRecordView(
    val title: String,
    val rows: List<Pair<String, String>>,
)

/**
 * 把同步冲突里本地 / 云端的记录 JSON 转成用户看得懂的具体内容，
 * 避免界面只显示「订阅 · 编号 sub_xxx」让用户没法判断该保留哪边。
 */
object SyncIssueDigest {

    fun summarize(kind: String, obj: JsonObject?, data: LedgerData?): SyncRecordView? {
        if (obj == null) return null
        val view = when (kind) {
            "transaction" -> transactionView(obj, data)
            "account" -> accountView(obj)
            "category" -> categoryView(obj)
            "budget" -> budgetView(obj, data)
            "recurring" -> recurringView(obj, data)
            "adjustment" -> adjustmentView(obj, data)
            "subscription" -> subscriptionView(obj)
            else -> null
        }
        if (view == null) return null
        // 标题（名称/金额）为空说明不是完整可读的记录，交给界面显示「无法解析」而不是空壳卡片
        if (view.title.isBlank()) return null
        return view
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.num(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun row(label: String, value: String): Pair<String, String>? =
        value.takeIf { it.isNotBlank() }?.let { label to it }

    private fun money(currency: String, amount: Long): String =
        Meta.currencySymbol(currency.ifBlank { "CNY" }) + Money.formatCents(amount)

    private fun categoryName(id: String, data: LedgerData?): String =
        data?.categories?.firstOrNull { it.id == id }?.name ?: id

    private fun accountName(id: String, data: LedgerData?): String =
        data?.accounts?.firstOrNull { it.id == id }?.name ?: id

    private fun cycleLabel(cycle: String): String = when (cycle) {
        "weekly" -> "每周"
        "monthly" -> "每月"
        "quarterly" -> "每季"
        "yearly" -> "每年"
        "once" -> "一次性"
        else -> cycle
    }

    private fun transactionView(o: JsonObject, data: LedgerData?): SyncRecordView {
        val type = o.str("type")
        val amount = o.num("amount") ?: 0L
        val typeLabel = when (type) {
            "income" -> "收入"
            "transfer" -> "转账"
            else -> "支出"
        }
        val rows = buildList {
            row("日期", o.str("date"))?.let(::add)
            if (type == "transfer") {
                row("转出账户", accountName(o.str("accountId"), data))?.let(::add)
                row("转入账户", accountName(o.str("toAccountId"), data))?.let(::add)
            } else {
                row("分类", categoryName(o.str("categoryId"), data))?.let(::add)
                row("账户", accountName(o.str("accountId"), data))?.let(::add)
            }
            row("备注", o.str("note"))?.let(::add)
        }
        return SyncRecordView("$typeLabel ${money("CNY", amount)}", rows)
    }

    private fun accountView(o: JsonObject): SyncRecordView {
        val kind = o.str("kind")
        val kindLabel = when (kind) {
            "cash" -> "现金"
            "debit" -> "储蓄卡"
            "credit" -> "信用卡"
            "alipay" -> "支付宝"
            "wechat" -> "微信"
            else -> "其他"
        }
        val rows = buildList {
            row("类型", kindLabel)?.let(::add)
            o.num("initialBalance")?.let { row("初始余额", money("CNY", it)) }?.let(::add)
        }
        return SyncRecordView(o.str("name"), rows)
    }

    private fun categoryView(o: JsonObject): SyncRecordView {
        val type = when (o.str("type")) {
            "income" -> "收入分类"
            "expense" -> "支出分类"
            else -> ""
        }
        return SyncRecordView(o.str("name"), listOfNotNull(row("类型", type)))
    }

    private fun budgetView(o: JsonObject, data: LedgerData?): SyncRecordView {
        val amount = o.num("amount") ?: 0L
        val rows = listOfNotNull(row("预算金额", money("CNY", amount)))
        return SyncRecordView(categoryName(o.str("categoryId"), data).ifBlank { "预算" }, rows)
    }

    private fun recurringView(o: JsonObject, data: LedgerData?): SyncRecordView {
        val currency = o.str("currency").ifBlank { "CNY" }
        val amount = o.num("amount") ?: 0L
        val rows = buildList {
            row("金额", "${money(currency, amount)} / ${cycleLabel(o.str("frequency"))}")?.let(::add)
            row("下一次", o.str("nextDate"))?.let(::add)
            row("分类", categoryName(o.str("categoryId"), data))?.let(::add)
            row("账户", accountName(o.str("accountId"), data))?.let(::add)
            o.bool("active")?.let { add("状态" to if (it) "启用" else "已暂停") }
            row("备注", o.str("note"))?.let(::add)
        }
        return SyncRecordView(o.str("name"), rows)
    }

    private fun adjustmentView(o: JsonObject, data: LedgerData?): SyncRecordView {
        val kind = o.str("kind")
        val kindLabel = if (kind == "reimbursement") "报销" else "退款"
        val amount = o.num("amount") ?: 0L
        val received = o.num("receivedAmount") ?: 0L
        val status = when (o.str("status")) {
            "pending" -> "待处理"
            "partial" -> "部分到账"
            "received" -> "已到账"
            else -> o.str("status")
        }
        val rows = buildList {
            row("状态", status)?.let(::add)
            if (received > 0) row("已到账", money("CNY", received))?.let(::add)
            row("日期", o.str("date"))?.let(::add)
            row("关联流水", o.str("transactionId"))?.let(::add)
            row("备注", o.str("note"))?.let(::add)
            if (o["linkedTransaction"] is JsonObject) add("关联退款" to "已合并一笔退款收入")
        }
        return SyncRecordView("$kindLabel ${money("CNY", amount)}", rows)
    }

    private fun subscriptionView(o: JsonObject): SyncRecordView {
        val name = o.str("name")
        val currency = o.str("currency").ifBlank { "CNY" }
        val amount = o.num("amount") ?: 0L
        val cycle = o.str("cycle")
        val cycleText = cycleLabel(cycle)
        val status = when (o.str("status")) {
            "paused" -> "已暂停"
            "ended" -> "已结束"
            "auto" -> "自动续费"
            else -> o.str("status")
        }
        val rows = buildList {
            row("金额", if (cycle == "once") "${money(currency, amount)} · 一次性" else "${money(currency, amount)} / $cycleText")?.let(::add)
            row("周期", cycleText)?.let(::add)
            row("状态", status)?.let(::add)
            row("开始日期", o.str("startDate"))?.let(::add)
            row("备注", o.str("note"))?.let(::add)
        }
        return SyncRecordView(name, rows)
    }
}
