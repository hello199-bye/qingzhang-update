package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.data.ReconciliationRecord
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money

private data class AccountRecon(
    val id: String,
    val name: String,
    val opening: Long,
    val income: Long,
    val expense: Long,
    val transferNet: Long,
    val refundReceived: Long,
    val closing: Long,
    val expected: Long,
)

/** 月度对账：收支摘要 + 每个账户的期初/流入/流出/期末核对 */
@Composable
fun MonthlyReviewScreen(
    vm: LedgerViewModel,
    data: LedgerData,
    month: String,
    onMonthChange: (String) -> Unit,
    onBack: () -> Unit,
    onViewReport: () -> Unit,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    val currentMonthKey = Dates.currentMonth()
    val monthTx = remember(data.transactions, month) { LedgerMath.monthTransactions(data.transactions, month) }
    val totals = remember(monthTx, data.adjustments) { LedgerMath.sumTotals(monthTx, data.adjustments) }
    val budget = remember(data, month) { LedgerMath.budgetOverview(data, month) }
    val adjMap = remember(data.adjustments) { LedgerMath.groupAdjustments(data.adjustments) }
    val receivables = remember(monthTx, data.adjustments) {
        monthTx.filter { it.type == "expense" }.sumOf { tx ->
            val received = tx.amount - LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty())
            received
        }
    }
    val pending = remember(data.adjustments) { data.adjustments.sumOf { maxOf(0L, it.amount - it.receivedAmount) } }
    val elapsedDays = if (month == currentMonthKey) Dates.todayISO().substring(8, 10).toInt().coerceAtLeast(1)
    else Dates.daysInMonth(month.substring(0, 4).toInt(), month.substring(5, 7).toInt())

    val recon = remember(data, month) {
        val startISO = "$month-01"
        val prevEnd = Dates.addDaysISO(startISO, -1)
        val endISO = Dates.monthEndISO(month)
        val openingBalances = LedgerMath.balancesUntil(data, prevEnd)
        val closingBalances = LedgerMath.balancesUntil(data, endISO)
        data.accounts.map { account ->
            var income = 0L
            var expense = 0L
            var transferNet = 0L
            for (tx in monthTx) {
                when (tx.type) {
                    "income" -> if (tx.accountId == account.id) income += tx.amount
                    "expense" -> if (tx.accountId == account.id) expense += LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty())
                    "transfer" -> {
                        if (tx.accountId == account.id) transferNet -= tx.amount
                        if (tx.toAccountId == account.id) transferNet += tx.amount
                    }
                }
            }
            val refundReceived = data.adjustments.filter { adj ->
                adj.accountId == account.id && adj.receivedAmount > 0 && (adj.receivedDate ?: adj.date) in startISO..endISO
            }.sumOf { it.receivedAmount }
            val opening = openingBalances[account.id] ?: account.initialBalance
            val closing = closingBalances[account.id] ?: account.initialBalance
            val expected = opening + income - expense + transferNet + refundReceived
            AccountRecon(
                id = account.id,
                name = account.name,
                opening = opening, income = income, expense = expense, transferNet = transferNet,
                refundReceived = refundReceived, closing = closing, expected = expected,
            )
        }
    }
    val savingsRate = if (totals.income > 0) totals.net.toFloat() / totals.income else null

    val reconVersion by vm.reconciliationVersion.collectAsStateWithLifecycle()
    var record by remember(month, reconVersion) { mutableStateOf(vm.loadReconciliation(month)) }
    val checkedSet = remember(record) { record.checked.toSet() }
    val checkedCount = recon.count { checkedSet.contains(it.id) }
    val allChecked = recon.isNotEmpty() && checkedCount == recon.size
    val completed = record.completedAt != null

    fun persist(next: ReconciliationRecord) {
        record = next
        vm.saveReconciliation(month, next)
    }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        BackHeader("月度对账", onBack, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "上个月",
                    onClick = { onMonthChange(Dates.addMonths(month, -1)) },
                    size = 34.dp,
                    iconSize = 17.dp,
                    bg = c.surface,
                )
                Text(Dates.monthLabel(month), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
                CircleIconButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "下个月",
                    onClick = { if (month < currentMonthKey) onMonthChange(Dates.addMonths(month, 1)) },
                    size = 34.dp,
                    iconSize = 17.dp,
                    bg = c.surface,
                    tint = if (month < currentMonthKey) c.ink else c.ink3.copy(alpha = 0.35f),
                )
            }
        })
        Column(
            Modifier
                .weight(1f)
                .then(if (!wide) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = QzSpacing.pageHorizontal),
        ) {
            val leftBlock: @Composable () -> Unit = {
            if (completed) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 20.dp))
                        .background(if (c.dark) c.surface else c.inset)
                        .padding(if (wide) QzSpacing.CardPadding else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(50)).background(c.lime),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = c.limeInk, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("本月已对账", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            record.completedAt?.let {
                                val d = java.util.Date(it)
                                val fmt = java.text.SimpleDateFormat("yyyy年M月d日 HH:mm", java.util.Locale.CHINA)
                                "完成于 ${fmt.format(d)}"
                            } ?: "账户余额已核对",
                            color = c.ink3, fontSize = 11.sp,
                        )
                    }
                    CircleIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除记录",
                        onClick = {
                            vm.clearReconciliation(month)
                            record = ReconciliationRecord()
                        },
                        modifier = Modifier.size(if (wide) 40.dp else 28.dp),
                        size = if (wide) 32.dp else 28.dp,
                        minTouchSize = if (wide) QzSpacing.MinTouch else 0.dp,
                        iconSize = 16.dp,
                        bg = Color.Transparent,
                        tint = c.ink3,
                        hapticType = HapticFeedbackType.Reject,
                    )
                }
            }

            // 收支摘要
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 26.dp))
                    .then(
                        if (c.dark) Modifier.background(c.surface)
                        else Modifier.background(Brush.linearGradient(listOf(Color(0xFF2A2B22), Color(0xFF15160F)))),
                    )
                    .padding(if (wide) QzSpacing.CardPadding else 20.dp),
            ) {
                Text("${Dates.monthLabel(month)} · 收支摘要", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 12.sp, lineHeight = if (wide) 17.sp else TextUnit.Unspecified)
                Spacer(Modifier.height(if (wide) 6.dp else 8.dp))
                // 月报数字 count-up（保持 ¥、千分位与两位小数）
                AnimatedMoney(
                    cents = totals.net,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = if (wide) 28.sp else 30.sp,
                        lineHeight = if (wide) 34.sp else TextUnit.Unspecified,
                        fontWeight = FontWeight.Bold,
                    ),
                    symbol = true,
                )
                Text("本月结余", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    ReviewStatMoney("收入", totals.income, QzFixed.Lime, Modifier.weight(1f))
                    ReviewStatMoney("支出", totals.expense, Color.White, Modifier.weight(1f))
                    ReviewStat("结余率", savingsRate?.let { Money.percent(it) } ?: "—", Color.White, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    ReviewStat("笔数", "${monthTx.size} 笔", Color.White, Modifier.weight(1f))
                    ReviewStatMoney("日均支出", totals.expense / elapsedDays.coerceAtLeast(1), Color.White, Modifier.weight(1f))
                    ReviewStatMoney("退款/报销到账", receivables, Color.White, Modifier.weight(1f))
                }
            }
            if (budget.hasTotal && budget.totalBudget > 0) {
                Spacer(Modifier.height(12.dp))
                QzCard(contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("本月预算", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            "已用 ¥${Money.formatCents(budget.spentTotal)} / ¥${Money.formatCents(budget.totalBudget)}",
                            color = if (budget.ratio > 1f) c.danger else c.ink2,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    BudgetProgress(ratio = budget.ratio, over = budget.ratio > 1f)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (budget.ratio > 1f) "已超 ¥${Money.formatCents(budget.spentTotal - budget.totalBudget)}"
                        else "还剩 ¥${Money.formatCents(budget.remaining)}",
                        color = if (budget.ratio > 1f) c.danger else c.ink3,
                        fontSize = 11.sp,
                    )
                }
            }
            }

            val rightBlock: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("账户余额核对", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    "$checkedCount / ${recon.size}",
                    color = if (allChecked) c.limeDeep else c.ink3,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                "对比银行或支付 App 的月末余额，勾选后保存在本机。",
                color = c.ink3, fontSize = 11.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "期初余额 + 本月收入 − 本月支出 + 转账净额 + 退款/报销到账 = 期末应有余额，与账本期末余额逐户核对。",
                color = c.ink3,
                fontSize = 11.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(10.dp))
            recon.forEach { row ->
                val matched = row.closing == row.expected
                val isChecked = checkedSet.contains(row.id)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = if (wide) 6.dp else 5.dp)
                        .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 20.dp))
                        .background(if (isChecked) c.limeSoft else c.surface)
                        .then(
                            if (isChecked) Modifier.border(1.dp, c.limeDeep, RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 20.dp)) else Modifier
                        )
                        .then(
                            if (!completed) Modifier.hapticClick {
                                val next = if (isChecked) record.checked - row.id else record.checked + row.id
                                persist(record.copy(checked = next))
                            } else Modifier,
                        )
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonogramBadge(label = row.name, size = 38.dp, fontSize = 15)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (isChecked) "已核对" else "点击标记已核对",
                                color = if (isChecked) c.limeDeep else c.ink3,
                                fontSize = 10.sp,
                            )
                        }
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (isChecked) c.lime else c.insetDeep)
                                .border(1.dp, if (isChecked) c.limeDeep else c.line, RoundedCornerShape(50)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isChecked) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.limeInk, modifier = Modifier.size(14.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (matched) "余额一致" else "差额 ¥${Money.formatCents(row.closing - row.expected)}",
                            color = if (matched) c.limeDeep else c.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ReconCell("期初", row.opening)
                        ReconCell("收入", row.income)
                        ReconCell("支出", -row.expense)
                        ReconCell("转账净额", row.transferNet)
                        ReconCell("退款到账", row.refundReceived)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("期末余额", color = c.ink3, fontSize = 11.sp)
                        Text(
                            (if (row.closing < 0) "−¥" else "¥") + Money.formatCents(row.closing),
                            color = if (row.closing < 0) c.danger else c.ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            if (pending > 0) {
                Spacer(Modifier.height(6.dp))
                Text("另有待收退款/报销 ¥${Money.formatCents(pending)}，尚未到账，未计入任何账户余额。", color = c.ink3, fontSize = 12.sp, lineHeight = 18.sp)
            }
            }

            // 手机端保持原竖排；平板宽屏：左侧摘要/预算固定，右侧账户核对独立滚动
            if (!wide) {
                leftBlock()
                Spacer(Modifier.height(6.dp))
                rightBlock()
                Spacer(Modifier.height(24.dp))
            } else {
                Row(
                    Modifier.fillMaxWidth().fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(QzSpacing.CardGap),
                ) {
                    Column(Modifier.weight(0.85f)) { leftBlock() }
                    Column(
                        Modifier
                            .weight(1.15f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        rightBlock()
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }

        // 底部操作栏：查看月报 + 完成对账
        Row(
            Modifier
                .fillMaxWidth()
                .background(c.inset)
                .padding(horizontal = QzSpacing.pageHorizontal, vertical = if (wide) 10.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (wide) QzSpacing.Tight else 10.dp),
        ) {
            InkPillButton(
                text = "查看月报",
                onClick = onViewReport,
                modifier = Modifier.weight(1f),
                height = if (wide) QzSpacing.ControlHeight else 46.dp,
            )
            LimePillButton(
                text = when {
                    completed -> "本月已完成对账"
                    allChecked -> "完成对账"
                    else -> "还有 ${recon.size - checkedCount} 个账户未核对"
                },
                onClick = {
                    if (!completed && allChecked) {
                        persist(record.copy(checked = recon.map { it.id }, completedAt = System.currentTimeMillis()))
                    }
                },
                enabled = !completed && allChecked,
                modifier = Modifier.weight(1f),
                height = if (wide) QzSpacing.ControlHeight else 46.dp,
                fontSize = 14,
            )
        }
    }
}

@Composable
private fun ReviewStat(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val wide = LocalWideLayout.current
    val c = Qz.colors
    Column(modifier) {
        Text(label, color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 11.sp, lineHeight = if (wide) 16.sp else TextUnit.Unspecified)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = if (wide) 14.sp else 15.sp, lineHeight = if (wide) 20.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ReviewStatMoney(label: String, cents: Long, valueColor: Color, modifier: Modifier = Modifier) {
    val wide = LocalWideLayout.current
    val c = Qz.colors
    Column(modifier) {
        Text(label, color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 11.sp, lineHeight = if (wide) 16.sp else TextUnit.Unspecified)
        Spacer(Modifier.height(2.dp))
        AnimatedMoney(
            cents = cents,
            style = TextStyle(
                color = valueColor,
                fontSize = if (wide) 14.sp else 15.sp,
                lineHeight = if (wide) 20.sp else TextUnit.Unspecified,
                fontWeight = FontWeight.Bold,
            ),
            symbol = true,
        )
    }
}

@Composable
private fun ReconCell(label: String, cents: Long) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = c.ink3, fontSize = 10.sp, lineHeight = if (wide) 14.sp else TextUnit.Unspecified)
        Spacer(Modifier.height(2.dp))
        Text(
            (if (cents < 0) "−" else "") + Money.compactCents(cents),
            color = when {
                cents < 0 -> c.danger
                cents > 0 -> c.ink
                else -> c.ink3
            },
            fontSize = if (wide) 11.sp else 12.sp,
            lineHeight = if (wide) 16.sp else TextUnit.Unspecified,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
