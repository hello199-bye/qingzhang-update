package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerFeatureTest {
    private val categories = listOf(
        Category("food", "餐饮", "🍜", "expense", "#F97316"),
        Category("salary", "工资", "💼", "income", "#0B8464"),
    )
    private val accounts = listOf(
        Account("a", "微信", "wechat", 10_000),
        Account("b", "银行卡", "debit", 0),
    )
    private val base = LedgerData(accounts = accounts, categories = categories)

    private fun tx(
        id: String, type: String, amount: Long, date: String, categoryId: String? = "food",
        accountId: String = "a", toAccountId: String? = null, note: String = "", createdAt: Long = 0, externalId: String? = null,
        splits: List<com.xiaoman.ledger.data.Split>? = null,
    ) = Transaction(id, type, amount, date, categoryId, accountId, toAccountId, note, createdAt, externalId = externalId, splits = splits)

    @Test
    fun csvRoundTrip() {
        val data = base.copy(
            transactions = listOf(
                tx("t1", "expense", 2_550, "2026-12-01", note = "午饭,加饮料"),
                tx("t2", "transfer", 5_000, "2026-12-02", categoryId = null, accountId = "a", toAccountId = "b", note = "转存"),
            ),
        )
        val csv = CsvIo.export(data)
        assertTrue(csv.contains("日期,类型,金额,分类,账户,转入账户,备注"))
        assertTrue(csv.contains("2026-12-01,支出,25.50,餐饮,微信,,\"午饭,加饮料\""))
        val result = CsvIo.import(csv, base)
        assertEquals(2, result.transactions.size)
        assertEquals(2_550L, result.transactions[0].amount)
        assertEquals("food", result.transactions[0].categoryId)
        assertEquals("午饭,加饮料", result.transactions[0].note)
        assertEquals(5_000L, result.transactions[1].amount)
        assertEquals("b", result.transactions[1].toAccountId)
        assertEquals(0, result.skipped)
    }

    @Test
    fun csvImportCreatesMissingAccountAndCategory() {
        val csv = "日期,类型,金额,分类,账户,备注\n2026/12/3,支出,12.50,咖啡,支付宝,拿铁\n坏日期,支出,10,餐饮,现金,\n2026-12-04,收入,8000,工资,新卡,发薪"
        val result = CsvIo.import(csv, base)
        assertEquals(2, result.transactions.size)
        assertEquals(1, result.skipped)
        // 支付宝已存在；现金与新卡各新增一个
        assertEquals(2, result.newAccounts.size)
        assertTrue(result.newCategories.any { it.name == "咖啡" && it.type == "expense" })
        assertTrue(result.errors.isNotEmpty())
    }

    @Test
    fun csvMergeKeepsExisting() {
        val current = base.copy(transactions = listOf(tx("t1", "expense", 100, "2026-12-01")))
        val incoming = base.copy(transactions = listOf(
            tx("t1", "expense", 999, "2026-12-01"),
            tx("t2", "expense", 200, "2026-12-02"),
        ))
        val merged = CsvIo.merge(current, incoming)
        assertEquals(2, merged.transactions.size)
        assertEquals(100L, merged.transactions.first { it.id == "t1" }.amount)
    }

    @Test
    fun billImportWechatCsv() {
        val csv = """
            微信支付账单明细
            微信昵称：[青账]
            ----------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-12-01 10:00:00,商户消费,美团外卖,午餐,支出,¥25.50,零钱,支付成功,4200001234567890,M1,/
            2026-12-01 11:00:00,商户消费,美团外卖,午餐,支出,¥25.50,零钱,支付成功,4200001234567890,M1,/
            2026-12-01 12:00:00,转账,张三,转账备注,支出,¥100.00,零钱,已全额退款,4200009999999999,M2,/
            2026-12-02 09:00:00,微信红包,李四,/,收入,¥8.88,零钱,已存入零钱,4200002222222222,M3,/
        """.trimIndent()
        val parsed = BillImport.parseCsv(csv)
        assertNotNull(parsed)
        assertEquals("wechat", parsed!!.source)
        // 微信账单的「收/支」列决定收支方向：两条美团 + 一条转账支出 + 一条红包收入
        assertEquals(4, parsed.rows.size)
        assertEquals(0, parsed.nonFlow)
        assertEquals(0, parsed.closed)
        val first = parsed.rows[0]
        assertEquals("2026-12-01", first.date)
        assertEquals(2_550L, first.amount)
        assertEquals("4200001234567890", first.externalId)
        val build = BillImport.build(parsed, base, BillImport.DEFAULT_RULES)
        // 同交易单号的两笔只保留一笔；红包计入收入
        assertEquals(3, build.transactions.size)
        assertEquals(1, build.duplicates)
        assertEquals("food", build.transactions[0].categoryId)
        assertEquals("a", build.transactions[0].accountId)
        assertTrue(build.newCategories.any { it.name == "其他收入" && it.type == "income" })
        // 再导一次：交易单号与指纹命中的都应判为重复
        val withData = base.copy(transactions = build.transactions, categories = base.categories + build.newCategories, accounts = base.accounts + build.newAccounts)
        val again = BillImport.build(parsed, withData, BillImport.DEFAULT_RULES)
        assertEquals(0, again.transactions.size)
        assertEquals(4, again.duplicates)
    }

    @Test
    fun duplicatesDetection() {
        val list = listOf(
            tx("t1", "expense", 1_000, "2026-12-01", createdAt = 1),
            tx("t2", "expense", 1_000, "2026-12-01", createdAt = 2),
            tx("t3", "expense", 500, "2026-12-02", accountId = "a", createdAt = 3),
            tx("t4", "expense", 500, "2026-12-02", accountId = "b", createdAt = 4),
            tx("t5", "income", 100, "2026-12-03", categoryId = "salary", createdAt = 5),
            tx("t6", "income", 100, "2026-12-03", categoryId = "salary", createdAt = 6, externalId = "X1"),
            tx("t7", "income", 100, "2026-12-03", categoryId = "salary", createdAt = 7, externalId = "X1"),
        )
        val groups = Duplicates.findGroups(list)
        val highAccount = groups.first { it.confidence == "high" && it.reason.contains("同账户") }
        assertEquals("t1", highAccount.keepId)
        assertTrue(groups.any { it.confidence == "medium" && it.transactions.map { m -> m.id }.toSet() == setOf("t3", "t4") })
        assertTrue(groups.any { it.transactions.map { m -> m.id }.toSet() == setOf("t6", "t7") })
    }

    @Test
    fun duplicatesDetection_respectsDifferentNotes() {
        val list = listOf(
            // 同天同账户同金额，但备注完全不同 → 不是重复
            tx("a1", "expense", 2_000, "2026-12-05", note = "早餐", createdAt = 1),
            tx("a2", "expense", 2_000, "2026-12-05", note = "晚餐", createdAt = 2),
            // 备注只有空白 / 大小写差异 → 仍视为同备注
            tx("b1", "expense", 3_000, "2026-12-06", note = "Coffee ", createdAt = 3),
            tx("b2", "expense", 3_000, "2026-12-06", note = " coffee", createdAt = 4),
            // 不同账户且备注不同 → 也不是重复
            tx("c1", "expense", 5_000, "2026-12-07", accountId = "a", note = "打车", createdAt = 5),
            tx("c2", "expense", 5_000, "2026-12-07", accountId = "b", note = "话费", createdAt = 6),
            // 不同账户但备注相同 → medium 提示
            tx("d1", "expense", 4_000, "2026-12-08", accountId = "a", note = "打车", createdAt = 7),
            tx("d2", "expense", 4_000, "2026-12-08", accountId = "b", note = "打车", createdAt = 8),
        )
        val groups = Duplicates.findGroups(list)
        assertTrue(groups.none { g -> g.transactions.any { it.id == "a1" || it.id == "a2" } })
        val b = groups.firstOrNull { g -> g.transactions.map { it.id }.toSet() == setOf("b1", "b2") }
        assertNotNull(b)
        assertTrue(b!!.reason.contains("同备注"))
        assertTrue(groups.none { g -> g.transactions.any { it.id == "c1" || it.id == "c2" } })
        val d = groups.firstOrNull { g -> g.transactions.map { it.id }.toSet() == setOf("d1", "d2") }
        assertNotNull(d)
        assertEquals("medium", d!!.confidence)
        assertTrue(d.reason.contains("同备注"))
    }

    @Test
    fun monthlyAndAnnualInsights() {
        val data = base.copy(
            budgets = listOf(com.xiaoman.ledger.data.Budget("total", 100_000)),
            transactions = listOf(
                tx("t1", "income", 800_000, "2026-11-05", categoryId = "salary", createdAt = 1),
                tx("t2", "expense", 30_000, "2026-11-06", createdAt = 2),
                tx("t3", "income", 800_000, "2026-12-05", categoryId = "salary", createdAt = 3),
                tx("t4", "expense", 50_000, "2026-12-06", createdAt = 4),
                tx("t5", "expense", 20_000, "2026-12-07", createdAt = 5, splits = listOf(
                    com.xiaoman.ledger.data.Split("food", 12_000),
                    com.xiaoman.ledger.data.Split("food", 8_000),
                )),
            ),
        )
        val report = InsightEngine.monthly(data, "2026-12", today = "2026-12-17")
        assertTrue(report.hasData)
        assertEquals(70_000L, report.totals.expense)
        assertEquals(30_000L, report.comparisonTotals.expense) // 上月同期 1–17 日
        assertTrue(report.topCategories.isNotEmpty())
        assertEquals("food", report.topCategories[0].categoryId)
        assertTrue(report.insights.isNotEmpty())
        assertTrue(report.keyword.isNotBlank() && report.headline.isNotBlank())

        val annual = InsightEngine.annual(data, 2026, today = "2026-12-17")
        assertTrue(annual.hasData)
        assertEquals(12, annual.months.size)
        assertEquals(100_000L, annual.totals.expense)
        assertEquals(1_600_000L, annual.totals.income)
        assertEquals(2, annual.activeMonths)
        assertEquals(5, annual.recordDays)
        assertEquals("food", annual.topCategories[0].categoryId)
        assertTrue(annual.insights.isNotEmpty())
    }

    @Test
    fun notifyPlanSchedulesReminders() {
        val now = NotifyPlan.dateAtMillis("2026-12-17", "10:00")
        val data = base.copy(
            transactions = listOf(tx("t1", "expense", 1_000, "2026-12-17")),
            subscriptions = listOf(
                Subscription(
                    id = "s1", name = "视频会员", amount = 2_500, cycle = "monthly",
                    startDate = "2026-01-20", status = "auto", reminderEnabled = true,
                    remindDays = 1, reminderTime = "09:00",
                ),
            ),
        )
        val prefs = NotifyPrefs(enabled = true, bills = true, monthly = true, daily = true, billLeadDays = 1, billTime = "09:00", monthlyTime = "09:30", dailyTime = "21:00")
        val plan = NotifyPlan.build(data, prefs, now)
        val sub = plan.firstOrNull { it.kind == "subscription" }
        assertNotNull(sub)
        assertEquals("视频会员 即将扣费", sub!!.title)
        assertEquals(NotifyPlan.dateAtMillis("2026-12-19", "09:00"), sub.atMillis)
        // 今天已记账 → 今天没有每日提醒，明天 21:00 有
        val daily = plan.filter { it.kind == "daily" }
        assertFalse(daily.any { it.key == "daily:2026-12-17" })
        assertEquals(NotifyPlan.dateAtMillis("2026-12-18", "21:00"), daily.first().atMillis)
        // 月度回顾：下个月 1 日
        val monthly = plan.first { it.kind == "monthly" }
        assertEquals("monthly:2026-12", monthly.key)
        assertEquals(NotifyPlan.dateAtMillis("2027-01-01", "09:30"), monthly.atMillis)
        // 关闭总开关后不再规划
        assertTrue(NotifyPlan.build(data, prefs.copy(enabled = false), now).isEmpty())
        // 订阅未开启提醒时不推送
        val quiet = data.copy(subscriptions = data.subscriptions.map { it.copy(reminderEnabled = false) })
        assertNull(NotifyPlan.build(quiet, prefs, now).firstOrNull { it.kind == "subscription" })
    }

    @Test
    fun brandPaletteAndAiParsing() {
        assertEquals("#26090F", SubsBrand.palette("网易云音乐", null, "#DDFF72").from)
        assertNull(SubsBrand.brandPalette("不存在的服务"))
        assertEquals("#DDFF72", SubsBrand.palette("不存在的服务", null, "#DDFF72").accent)

        val parsed = AiClient.parseAnalysis(
            "```json\n{\"summary\":\"本月花得稳\",\"observations\":[\"1. 餐饮略高\",\"交通正常\"],\"suggestions\":[\"控制外卖\"]}\n```",
            "2026-12", "deepseek-chat",
        )
        assertEquals("本月花得稳", parsed.summary)
        assertEquals(listOf("餐饮略高", "交通正常"), parsed.observations)
        assertEquals(listOf("控制外卖"), parsed.suggestions)
        val plain = AiClient.parseAnalysis("就是一段纯文本复盘", "2026-12", "m")
        assertEquals("就是一段纯文本复盘", plain.summary)
        assertEquals("https://api.deepseek.com/v1/chat/completions", AiClient.endpoint("https://api.deepseek.com/v1/"))
    }
    @Test
    fun filterTransactionsMatchesAmount() {
        val data = base.copy(
            transactions = listOf(
                tx("t1", "expense", 3_600, "2026-12-18", note = "午饭"),
                tx("t2", "expense", 113_650, "2026-12-18", note = "房租"),
            ),
        )
        // 金额可搜：小数 / 带千分位 / 不带千分位 / 子串（"36" 同时命中 36.00 与 1,136.50）
        assertEquals(listOf("t1"), LedgerMath.filterTransactions(data, data.transactions, "all", "36.00").map { it.id })
        assertEquals(listOf("t2"), LedgerMath.filterTransactions(data, data.transactions, "all", "1,136.50").map { it.id })
        assertEquals(listOf("t2"), LedgerMath.filterTransactions(data, data.transactions, "all", "1136.5").map { it.id })
        assertEquals(listOf("t1", "t2"), LedgerMath.filterTransactions(data, data.transactions, "all", "36").map { it.id })
        // 类型过滤仍生效
        assertEquals(listOf("t2"), LedgerMath.filterTransactions(data, data.transactions, "expense", "1136").map { it.id })
        assertTrue(LedgerMath.filterTransactions(data, data.transactions, "income", "36").isEmpty())
    }

    @Test
    fun detailedCsvAndMonthlySummaryIncludeRefundNet() {
        val data = base.copy(
            transactions = listOf(
                tx("exp", "expense", 2_000, "2026-12-01", note = "午餐"),
                tx("inc", "income", 1_250, "2026-12-02", categoryId = "salary", note = "退款"),
                tx("salary", "income", 800_000, "2026-12-10", categoryId = "salary", note = "工资"),
            ),
        )
        val merged = RefundMerge.link(data, "exp", "inc", now = 1_000L)!!
        val detailed = CsvIo.exportDetailed(merged)
        assertTrue(detailed.startsWith("\uFEFF日期,类型,金额,分类,账户,转入账户,备注,退款报销,已退报销金额,净额"))
        assertTrue(detailed.contains("2026-12-01,支出,20.00,餐饮,微信,,午餐,退,12.50,7.50"))
        assertTrue(detailed.contains("2026-12-02,收入,12.50,工资,微信,,退款,已关联退款,,12.50"))
        assertTrue(detailed.contains("2026-12-10,收入,8000.00,工资,微信,,工资,,,8000.00"))
        val monthly = CsvIo.exportMonthlySummary(merged)
        assertTrue(monthly.startsWith("\uFEFF月份,收入,支出,净结余,笔数,已退报销金额"))
        assertTrue(monthly.contains("2026-12,8000.00,7.50,7992.50,2,12.50"))
    }

    @Test
    fun accountInUseChecksLinkedRefundIncomeAccount() {
        val data = base.copy(
            transactions = listOf(
                tx("exp", "expense", 2_000, "2026-12-01", accountId = "a"),
                tx("inc", "income", 1_250, "2026-12-02", categoryId = "salary", accountId = "b", note = "退款"),
            ),
        )
        val merged = RefundMerge.link(data, "exp", "inc", now = 1_000L)!!
        assertTrue(isAccountInUse(merged, "a"))
        assertTrue(isAccountInUse(merged, "b"))
        assertFalse(isAccountInUse(merged, "missing"))
    }
}
