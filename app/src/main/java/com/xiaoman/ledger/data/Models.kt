package com.xiaoman.ledger.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** 月度对账记录：已勾选核对的账户 + 完成时间（毫秒时间戳，null 表示未完成） */
@Serializable
@Immutable
data class ReconciliationRecord(
    val checked: List<String> = emptyList(),
    val completedAt: Long? = null,
)

@Serializable
@Immutable
data class Split(
    val categoryId: String = "",
    val amount: Long = 0,
)

@Serializable
@Immutable
data class Transaction(
    val id: String = "",
    /** expense | income | transfer */
    val type: String = "expense",
    /** 以分为单位，始终为正数 */
    val amount: Long = 0,
    /** YYYY-MM-DD */
    val date: String = "",
    val categoryId: String? = null,
    val accountId: String = "",
    val toAccountId: String? = null,
    val note: String = "",
    val createdAt: Long = 0,
    val recurringId: String? = null,
    val externalId: String? = null,
    val splits: List<Split>? = null,
)

@Serializable
@Immutable
data class Adjustment(
    val id: String = "",
    val transactionId: String = "",
    /** refund | reimbursement */
    val kind: String = "refund",
    val amount: Long = 0,
    val receivedAmount: Long = 0,
    /** pending | partial | received */
    val status: String = "pending",
    val date: String = "",
    val receivedDate: String? = null,
    val accountId: String? = null,
    val note: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /**
     * 「关联退款合并」的原始收入流水：非空表示这条 adjustment 来自关联退款，
     * 原收入已从 transactions 移到这里隐藏（统计与余额由这条 adjustment 冲减支出），
     * 取消关联 / 删除该 adjustment 时原收入会原样还原。
     */
    val linkedTransaction: Transaction? = null,
)

@Serializable
@Immutable
data class Account(
    val id: String = "",
    val name: String = "",
    /** cash | debit | credit | alipay | wechat | other */
    val kind: String = "cash",
    val initialBalance: Long = 0,
    val createdAt: Long = 0,
)

@Serializable
@Immutable
data class Category(
    val id: String = "",
    val name: String = "",
    val emoji: String = "🧾",
    /** expense | income */
    val type: String = "expense",
    val color: String = "#94A3B8",
    val createdAt: Long = 0,
)

@Serializable
@Immutable
data class Budget(
    val categoryId: String = "",
    val amount: Long = 0,
)

@Serializable
@Immutable
data class RecurringRule(
    val id: String = "",
    val name: String = "",
    val type: String = "expense",
    val amount: Long = 0,
    val categoryId: String = "",
    val accountId: String = "",
    /** daily | weekly | monthly | quarterly | yearly */
    val frequency: String = "monthly",
    val nextDate: String = "",
    val anchorDate: String = "",
    val note: String = "",
    val active: Boolean = true,
    val createdAt: Long = 0,
    val subscriptionId: String? = null,
    val endDate: String? = null,
)

@Serializable
@Immutable
data class Subscription(
    val id: String = "",
    val name: String = "",
    val amount: Long = 0,
    /** CNY | USD | HKD | JPY */
    val currency: String = "CNY",
    /** weekly | monthly | quarterly | yearly | once */
    val cycle: String = "monthly",
    val categoryId: String = "other",
    val color: String = "#4A8FF9",
    val colorKey: String? = null,
    /** emoji | app */
    val iconKind: String = "emoji",
    val icon: String = "✨",
    /** auto | paused | ended */
    val status: String = "auto",
    val planName: String = "",
    val reminderEnabled: Boolean = false,
    val remindDays: Int = 0,
    val reminderTime: String = "09:00",
    val startDate: String = "",
    val endDate: String? = null,
    val amortize: Boolean = true,
    val paymentMethod: String? = null,
    val note: String = "",
    val autoPost: Boolean = false,
    val accountId: String = "",
    val ledgerCategoryId: String = "",
    val createdAt: Long = 0,
)

@Serializable
@Immutable
data class LedgerData(
    val version: Int = 1,
    val transactions: List<Transaction> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val recurring: List<RecurringRule> = emptyList(),
    val adjustments: List<Adjustment> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
)

/** 删除流水后的撤销快照：流水本体 + 它关联的退款/报销记录 */
@Immutable
data class DeletedSnapshot(
    val transaction: Transaction,
    val adjustments: List<Adjustment> = emptyList(),
)

fun createDefaultData(): LedgerData = LedgerData(
    accounts = listOf(
        Account(id = "acc_wechat", name = "微信", kind = "wechat"),
        Account(id = "acc_alipay", name = "支付宝", kind = "alipay"),
        Account(id = "acc_cash", name = "现金", kind = "cash"),
    ),
    categories = DEFAULT_EXPENSE_CATEGORIES + DEFAULT_INCOME_CATEGORIES,
)

val DEFAULT_EXPENSE_CATEGORIES = listOf(
    Category("cat_food", "餐饮", "🍜", "expense", "#F97316"),
    Category("cat_transport", "交通", "🚇", "expense", "#3B82F6"),
    Category("cat_shopping", "购物", "🛍️", "expense", "#EC4899"),
    Category("cat_home", "居住", "🏠", "expense", "#F59E0B"),
    Category("cat_fun", "娱乐", "🎬", "expense", "#8B5CF6"),
    Category("cat_health", "医疗", "💊", "expense", "#14B8A6"),
    Category("cat_learn", "学习", "📚", "expense", "#22C55E"),
    Category("cat_phone", "通讯", "📱", "expense", "#64748B"),
    Category("cat_gift", "人情", "🎁", "expense", "#EF4444"),
    Category("cat_misc", "其他", "🧾", "expense", "#94A3B8"),
)

val DEFAULT_INCOME_CATEGORIES = listOf(
    Category("cat_salary", "工资", "💼", "income", "#0B8464"),
    Category("cat_bonus", "奖金", "🎉", "income", "#F59E0B"),
    Category("cat_invest", "理财", "📈", "income", "#3B82F6"),
    Category("cat_side", "兼职", "🧑‍💻", "income", "#8B5CF6"),
    Category("cat_redpacket", "红包", "🧧", "income", "#EF4444"),
    Category("cat_income_misc", "其他收入", "💰", "income", "#10B981"),
)
