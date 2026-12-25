package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money

enum class ProfileStatKind { Transactions, Accounts, Net }

/** 个人统计详情：从「我的」资料卡上的流水数 / 账户数 / 净资产点开 */
@Composable
fun ProfileStatsSheet(
    data: LedgerData,
    kind: ProfileStatKind,
    onClose: () -> Unit,
    onEdit: (Transaction) -> Unit = {},
    onOpenAccounts: () -> Unit = {},
) {
    val c = Qz.colors
    val transactions = data.transactions
    val balances = remember(data) { LedgerMath.accountBalances(data) }
    val net = remember(data) { LedgerMath.netWorth(data) }
    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }

    val title = when (kind) {
        ProfileStatKind.Transactions -> "全部流水"
        ProfileStatKind.Accounts -> "账户"
        ProfileStatKind.Net -> "净资产"
    }
    val subtitle = when (kind) {
        ProfileStatKind.Transactions -> "共 ${transactions.size} 笔 · 所有时间"
        ProfileStatKind.Accounts -> "共 ${data.accounts.size} 个账户 · 余额实时计算"
        ProfileStatKind.Net -> "资产减去负债 · ${data.accounts.size} 个账户"
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = QzSpacing.pageHorizontal)) {
        SheetHeader(title = title, subtitle = subtitle, onClose = onClose, showGrabber = false)
        when (kind) {
            ProfileStatKind.Transactions -> TransactionsStatContent(
                modifier = Modifier.weight(1f),
                data = data,
                transactions = transactions,
                categoriesById = categoriesById,
                accountsById = accountsById,
                onEdit = onEdit,
            )
            ProfileStatKind.Accounts -> AccountsStatContent(
                modifier = Modifier.weight(1f),
                data = data,
                balances = balances,
                onOpenAccounts = onOpenAccounts,
            )
            ProfileStatKind.Net -> NetStatContent(
                modifier = Modifier.weight(1f),
                data = data,
                net = net,
                balances = balances,
                onOpenAccounts = onOpenAccounts,
            )
        }
    }
}

@Composable
private fun TransactionsStatContent(
    modifier: Modifier = Modifier,
    data: LedgerData,
    transactions: List<Transaction>,
    categoriesById: Map<String, com.xiaoman.ledger.data.Category>,
    accountsById: Map<String, Account>,
    onEdit: (Transaction) -> Unit,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    var flow by rememberSaveable { mutableStateOf("all") }
    var visibleCount by rememberSaveable { mutableIntStateOf(150) }
    val totals = remember(data.transactions, data.adjustments) { LedgerMath.sumTotals(data.transactions, data.adjustments) }
    val filtered = remember(transactions, flow) {
        when (flow) {
            "expense" -> transactions.filter { it.type == "expense" }
            "income" -> transactions.filter { it.type == "income" }
            else -> transactions
        }
    }
    val groups = remember(filtered, data.adjustments) { LedgerMath.groupByDay(filtered, data.adjustments) }
    val visibleGroups = remember(groups, visibleCount) {
        if (groups.isEmpty()) groups
        else {
            val out = ArrayList<LedgerMath.DayGroup>()
            var count = 0
            for (g in groups) {
                out.add(g)
                count += g.transactions.size
                if (count >= visibleCount) break
            }
            out
        }
    }
    val hiddenCount = if (visibleGroups.size < groups.size) groups.drop(visibleGroups.size).sumOf { it.transactions.size } else 0

    if (transactions.isEmpty()) {
        QzCard(
            shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 22.dp),
            contentPadding = PaddingValues(if (wide) QzSpacing.CardPadding else 24.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有流水", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("记下第一笔后，这里会显示全部记录。", color = c.ink3, fontSize = 12.sp)
            }
        }
        return
    }

    WideFixedScrollPane(
        modifier = modifier,
        fixedWeight = 1.12f,
        scrollWeight = 0.88f,
        fixed = {
    // 汇总三格（点收入 / 支出可筛选）
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (wide) QzSpacing.Tight else 10.dp)) {
        SummaryTile(
            label = "收入",
            value = Money.formatMoney(totals.income),
            color = c.ink,
            active = flow == "income",
            onClick = { flow = if (flow == "income") "all" else "income"; visibleCount = 150 },
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            label = "支出",
            value = Money.formatMoney(totals.expense),
            color = c.ink,
            active = flow == "expense",
            onClick = { flow = if (flow == "expense") "all" else "expense"; visibleCount = 150 },
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            label = "结余",
            value = Money.formatMoney(totals.net),
            color = if (totals.net < 0) c.danger else c.ink,
            active = false,
            onClick = null,
            modifier = Modifier.weight(1f),
        )
    }
    if (flow != "all") {
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "仅看${if (flow == "expense") "支出" else "收入"} · ${filtered.size} 笔",
                color = c.ink3,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "显示全部",
                color = c.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick {
                    flow = "all"
                    visibleCount = 150
                }.padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
        },
        scroll = {
    if (filtered.isEmpty()) {
        Spacer(Modifier.height(14.dp))
        QzCard(
            shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 22.dp),
            contentPadding = PaddingValues(if (wide) QzSpacing.CardPadding else 22.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有${if (flow == "expense") "支出" else "收入"}记录", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("切换到其他类型，或先记一笔。", color = c.ink3, fontSize = 12.sp)
            }
        }
    } else {
    Spacer(Modifier.height(if (wide) 0.dp else 12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(if (wide) QzSpacing.CardGap else 10.dp)) {
        visibleGroups.forEach { group ->
            QzCard(
                shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 22.dp),
                contentPadding = PaddingValues(
                    horizontal = if (wide) QzSpacing.CardPadding else 14.dp,
                    vertical = if (wide) 12.dp else 10.dp,
                ),
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Dates.relativeDayLabel(group.date),
                        color = c.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (group.expense > 0) {
                        Text("支 ${Money.formatCents(group.expense)}", color = c.ink2, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                    if (group.expense > 0 && group.income > 0) Spacer(Modifier.width(8.dp))
                    if (group.income > 0) {
                        Text("收 ${Money.formatCents(group.income)}", color = c.income, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
                group.transactions.forEach { tx ->
                    val categoryId = tx.splits?.firstOrNull()?.categoryId ?: tx.categoryId
                    TransactionRow(
                        tx = tx,
                        category = categoryId?.let { categoriesById[it] },
                        accountsById = accountsById,
                        onClick = { onEdit(tx) },
                    )
                }
            }
        }
        if (hiddenCount > 0) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (wide) QzSpacing.ControlHeight else 46.dp)
                    .clip(RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
                    .border(1.dp, c.line, RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
                    .hapticClick { visibleCount += 300 },
                contentAlignment = Alignment.Center,
            ) {
                Text("显示更早的 $hiddenCount 笔", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    }
        },
    )
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    color: Color,
    active: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    val tileShape = RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 18.dp)
    Column(
        modifier = modifier
            .clip(tileShape)
            .background(if (active) c.limeSoft else c.surface)
            .then(if (active) Modifier.border(1.dp, c.limeStrong, tileShape) else Modifier)
            .then(if (onClick != null) Modifier.hapticClick(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = if (wide) 10.dp else 12.dp),
    ) {
        Text(label, color = c.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AccountsStatContent(
    modifier: Modifier = Modifier,
    data: LedgerData,
    balances: List<LedgerMath.AccountBalance>,
    onOpenAccounts: () -> Unit,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    if (balances.isEmpty()) {
        QzCard(
            shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 22.dp),
            contentPadding = PaddingValues(if (wide) QzSpacing.CardPadding else 24.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有账户", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("添加账户后，这里会显示每个账户的余额。", color = c.ink3, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                LimePillButton(text = "添加账户", onClick = onOpenAccounts, height = 44.dp, fontSize = 13)
            }
        }
        return
    }
    val usage = remember(data.transactions) {
        val map = HashMap<String, Int>()
        for (tx in data.transactions) {
            map[tx.accountId] = (map[tx.accountId] ?: 0) + 1
            tx.toAccountId?.let { map[it] = (map[it] ?: 0) + 1 }
        }
        map
    }
    WideFixedScrollPane(
        modifier = modifier,
        fixedWeight = 0.8f,
        scrollWeight = 1.2f,
        fixed = {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("账户余额", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${balances.size} 个账户", color = c.ink3, fontSize = 11.5.sp)
            }
        },
        scroll = {
            Column(verticalArrangement = Arrangement.spacedBy(if (wide) QzSpacing.CardGap else 8.dp)) {
                balances.sortedByDescending { it.balance }.forEach { item ->
                    val meta = Meta.ACCOUNT_KINDS.find { it.id == item.account.kind }
                    QzCard(
                        shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 20.dp),
                        onClick = onOpenAccounts,
                        contentPadding = PaddingValues(
                            horizontal = if (wide) QzSpacing.CardPadding else 14.dp,
                            vertical = 12.dp,
                        ),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MonogramBadge(label = item.account.name, size = 40.dp, fontSize = 16)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.account.name, color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${meta?.label ?: "其他"} · ${usage[item.account.id] ?: 0} 笔流水",
                                    color = c.ink3,
                                    fontSize = 11.5.sp,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Money.formatMoney(item.balance),
                                    color = if (item.balance < 0) c.danger else c.ink,
                                    fontSize = if (wide) 16.sp else 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text("余额", color = c.ink3, fontSize = 10.5.sp)
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (wide) QzSpacing.ControlHeight else 46.dp)
                        .clip(RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
                        .border(1.dp, c.line, RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
                        .hapticClick(onClick = onOpenAccounts),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("＋ 添加 / 管理账户", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "余额 = 期初余额 + 收入 − 支出 ± 转账。点击账户可修改。",
                    color = c.ink3,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
        },
    )
}

@Composable
private fun NetStatContent(
    modifier: Modifier = Modifier,
    data: LedgerData,
    net: LedgerMath.NetWorth,
    balances: List<LedgerMath.AccountBalance>,
    onOpenAccounts: () -> Unit,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    val total = net.assets + net.liabilities
    val assetShare = if (total > 0) net.assets.toFloat() / total else 0f
    val liabilityShare = if (total > 0) net.liabilities.toFloat() / total else 0f

    WideFixedScrollPane(
        modifier = modifier,
        fixedWeight = 0.95f,
        scrollWeight = 1.05f,
        fixed = {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 26.dp))
            .then(
                if (c.dark) Modifier.background(c.surface)
                else Modifier.background(Brush.linearGradient(listOf(Color(0xFF2A2B22), Color(0xFF15160F)))),
            ),
    ) {
        if (!c.dark) HeroDecor()
        Column(Modifier.padding(if (wide) QzSpacing.CardPadding else 20.dp)) {
            Text("净资产", color = if (c.dark) c.ink3 else Color(0xFFC6C9BA), fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            HeroMoney(cents = net.net, color = Color.White, fontSize = if (wide) 28 else 32)
            Spacer(Modifier.height(if (wide) 12.dp else 14.dp))
            Row(Modifier.fillMaxWidth()) {
                val muted = if (c.dark) c.ink3 else QzFixed.HeroMuted
                Column(Modifier.weight(1f)) {
                    Text("总资产", color = muted, fontSize = 11.5.sp)
                    Text("¥" + Money.formatCents(net.assets), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text("总负债", color = muted, fontSize = 11.5.sp)
                    Text("¥" + Money.formatCents(net.liabilities), color = Color(0xFFFF9B8C), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (total > 0) {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF))) {
                    if (assetShare > 0f) {
                        Box(Modifier.weight(assetShare.coerceAtLeast(0.01f)).fillMaxWidth().height(6.dp).background(c.limeStrong))
                    }
                    if (liabilityShare > 0f) {
                        Box(Modifier.weight(liabilityShare.coerceAtLeast(0.01f)).fillMaxWidth().height(6.dp).background(Color(0xFFFF8A7A)))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("资产 ${Money.percent(assetShare)}", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("负债 ${Money.percent(liabilityShare)}", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 11.sp)
                }
            }
        }
    }
        },
        scroll = {
    Spacer(Modifier.height(if (wide) 0.dp else 14.dp))
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("账户构成", color = c.ink, fontSize = if (wide) 15.sp else 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("${balances.size} 个账户", color = c.ink3, fontSize = 11.5.sp)
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (wide) QzSpacing.CardGap else 7.dp)) {
        balances.sortedByDescending { it.balance }.forEach { item ->
            val meta = Meta.ACCOUNT_KINDS.find { it.id == item.account.kind }
            QzCard(
                shape = RoundedCornerShape(if (wide) QzSpacing.CardRadius else 18.dp),
                onClick = onOpenAccounts,
                contentPadding = PaddingValues(
                    horizontal = if (wide) QzSpacing.CardPadding else 14.dp,
                    vertical = 10.dp,
                ),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MonogramBadge(label = item.account.name, size = 34.dp, fontSize = 14)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.account.name, color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(meta?.label ?: "其他", color = c.ink3, fontSize = 11.sp)
                    }
                    Text(
                        Money.formatMoney(item.balance),
                        color = if (item.balance < 0) c.danger else c.ink,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
            .border(1.dp, c.line, RoundedCornerShape(if (wide) QzSpacing.SmallCardRadius else 16.dp))
            .hapticClick(onClick = onOpenAccounts),
        contentAlignment = Alignment.Center,
    ) {
        Text("管理账户", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(8.dp))
    Text(
        "净资产 = 所有账户余额之和；负余额自动计入负债。",
        color = c.ink3,
        fontSize = 11.sp,
        lineHeight = 17.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
        },
    )
}
