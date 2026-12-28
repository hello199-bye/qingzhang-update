package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.BillImport
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge
import kotlin.math.abs

/**
 * 选择一笔或多笔收入作为某笔支出的退款（只列出金额不超过剩余可关联额度的收入，按日期接近程度排序）。
 * 采用现有 FormDialog 与苹果风圆角卡片样式，界面其余部分不变。
 */
@Composable
fun RefundPickerDialog(
    expense: Transaction,
    data: LedgerData,
    onDismiss: () -> Unit,
    onPick: (List<Transaction>) -> Unit,
) {
    val c = Qz.colors
    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val expenseDay = remember(expense.date) { Dates.dayNumber(expense.date) }
    val myAdjustments = remember(data.adjustments, expense.id) {
        data.adjustments.filter { it.transactionId == expense.id }
    }
    val alreadyLinked = remember(myAdjustments) { RefundMerge.linkedRefunds(myAdjustments) }
    val remaining = remember(expense.amount, myAdjustments) {
        RefundMerge.refundableRemaining(expense, myAdjustments)
    }
    val incomes = remember(data.transactions, expense.id, remaining, expenseDay) {
        if (remaining <= 0) emptyList()
        else data.transactions
            .filter { it.type == "income" && it.amount in 1..remaining }
            .sortedWith(
                compareBy<Transaction> { abs(Dates.dayNumber(it.date) - expenseDay) }
                    .thenByDescending { it.date }
                    .thenByDescending { it.createdAt },
            )
    }
    var selectedIds by remember(expense.id) { mutableStateOf<Set<String>>(emptySet()) }
    val selected = incomes.filter { it.id in selectedIds }
    val selectedTotal = selected.sumOf { it.amount }
    val overLimit = selectedTotal > remaining
    val canConfirm = selected.isNotEmpty() && !overLimit

    FormDialog(
        title = "关联退款",
        onDismiss = onDismiss,
        onConfirm = { if (canConfirm) onPick(selected) },
        confirmText = if (selected.isEmpty()) "确认关联" else "确认关联 ${selected.size} 笔",
        confirmEnabled = canConfirm,
    ) {
        val targetTitle = expense.note.trim().ifBlank {
            categoriesById[expense.categoryId]?.name ?: "这笔支出"
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.inset)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text("关联到这笔支出", color = c.ink3, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(
                "$targetTitle · ${Dates.shortDate(expense.date)} · ¥${Money.formatCents(expense.amount)}",
                color = c.ink,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        val alreadyText = if (alreadyLinked.isNotEmpty()) {
            "已关联 ${alreadyLinked.size} 笔退款（¥${Money.formatCents(RefundMerge.linkedRefundAmount(myAdjustments).coerceAtMost(expense.amount))}）。"
        } else ""
        Text(
            "${alreadyText}可选择一笔或多笔收入作为这笔支出的退款，合计不超过剩余可关联 ¥${Money.formatCents(remaining)}。" +
                "合并后按净额显示（支出 ¥${Money.formatCents(expense.amount)} 减全部退款），分类、账户、日期以原支出为准。",
            color = c.ink3,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (remaining <= 0) "这笔支出已全额退款"
            else "已选 ${selected.size} 笔 · 合计 ¥${Money.formatCents(selectedTotal)} / 剩余可关联 ¥${Money.formatCents(remaining)}",
            color = if (overLimit) c.danger else c.ink2,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(8.dp))
        if (remaining <= 0) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.inset)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
            ) {
                Text("已全额退款", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(
                    "这笔支出已关联的退款合计达到原支出金额，无需再关联；如需调整可先取消某笔关联。",
                    color = c.ink3,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }
        } else if (incomes.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.inset)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
            ) {
                Text("没有可关联的收入", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(
                    "需要金额不超过 ¥${Money.formatCents(remaining)} 的收入流水；可先补记这笔退款收入再回来关联。",
                    color = c.ink3,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                incomes.forEach { income ->
                    val selectedRow = income.id in selectedIds
                    val category = income.categoryId?.let { categoriesById[it] }
                    val detail = buildString {
                        append(Dates.shortDate(income.date))
                        accountsById[income.accountId]?.name?.let { append(" · ").append(it) }
                        if (income.note.isNotBlank()) append(" · ").append(income.note)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selectedRow) c.sheet else c.inset)
                            .qzRowSelectableBorder(selectedRow, c)
                            .hapticClick {
                                selectedIds = if (selectedRow) selectedIds - income.id else selectedIds + income.id
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonogramBadge(label = category?.name ?: "收", size = 30.dp, fontSize = 12)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                category?.name ?: "收入",
                                color = c.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                detail,
                                color = c.ink3,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "¥" + Money.formatCents(income.amount),
                                color = c.income,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                if (selectedRow) "已选" else "选择",
                                color = if (selectedRow) c.limeDeep else c.ink3,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.qzRowSelectableBorder(selected: Boolean, c: QzColors): Modifier =
    if (selected) this.then(Modifier.background(c.limeSoft.copy(alpha = 0.55f))) else this

/** 已关联退款的详情卡片：展示原支出、所有退款收入与合并净额，可单独或全部取消关联 */
@Composable
fun LinkedRefundCard(
    expense: Transaction,
    adjustments: List<Adjustment>,
    accountsById: Map<String, Account>,
    onUnlink: (Adjustment) -> Unit,
    onUnlinkAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val linked = adjustments.filter { it.linkedTransaction != null }
    if (linked.isEmpty()) return
    val hl = AppleStyle.highlight(c.dark)
    val refund = RefundMerge.linkedRefundAmount(linked).coerceAtMost(expense.amount)
    val net = (expense.amount - refund).coerceAtLeast(0L)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.inset)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("关联退款", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (linked.size > 1) {
                Spacer(Modifier.width(6.dp))
                Text("${linked.size} 笔", color = c.ink3, fontSize = 10.5.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(
                "已退款 ¥${Money.formatCents(refund)}",
                color = hl,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.limeSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(9.dp))
        RefundRecordLine(
            label = "原支出",
            amountText = "-¥" + Money.formatCents(expense.amount),
            amountColor = c.ink,
            date = expense.date,
            note = expense.note,
            accountName = accountsById[expense.accountId]?.name,
        )
        linked.forEachIndexed { index, adjustment ->
            val income = adjustment.linkedTransaction ?: return@forEachIndexed
            Spacer(Modifier.height(7.dp))
            RefundRecordLine(
                label = if (linked.size > 1) "退款收入 ${index + 1}" else "退款收入",
                amountText = "+¥" + Money.formatCents(income.amount),
                amountColor = c.income,
                date = income.date,
                note = income.note,
                accountName = accountsById[income.accountId]?.name,
                onRemove = { onUnlink(adjustment) },
            )
        }
        Spacer(Modifier.height(9.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("合并后支出", color = c.ink3, fontSize = 10.5.sp)
                Text(
                    "-¥" + Money.formatCents(net),
                    color = c.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                if (linked.size > 1) "全部取消" else "取消关联",
                color = c.danger,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.sheet)
                    .hapticClick(onClick = onUnlinkAll)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun RefundRecordLine(
    label: String,
    amountText: String,
    amountColor: Color,
    date: String,
    note: String,
    accountName: String?,
    onRemove: (() -> Unit)? = null,
) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = c.ink2, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(6.dp))
                Text(Dates.shortDate(date), color = c.ink3, fontSize = 10.5.sp)
                accountName?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, color = c.ink3, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                note.trim().ifEmpty { "无备注" },
                color = c.ink3,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(amountText, color = amountColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            if (onRemove != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "取消",
                    color = c.ink3,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.sheet)
                        .hapticClick(onClick = onRemove)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * 账单导入后的疑似退款提示：逐条让用户确认「合并」或「忽略」，不会自动合并；
 * 忽略后由调用方记住这一对，不再重复提示。
 */
@Composable
fun RefundSuggestionDialog(
    candidates: List<BillImport.RefundCandidate>,
    data: LedgerData,
    onMerge: (BillImport.RefundCandidate) -> Unit,
    onMergeAll: () -> Unit,
    onIgnore: (BillImport.RefundCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Qz.colors
    val byId = remember(data.transactions) { data.transactions.associateBy { it.id } }
    val visible = candidates.mapNotNull { cand ->
        val expense = byId[cand.expenseId]
        val income = byId[cand.incomeId]
        if (expense != null && income != null) cand to (expense to income) else null
    }
    if (visible.isEmpty()) return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleStyle.card(c.dark),
        shape = RoundedCornerShape(if (LocalWideLayout.current) QzSpacing.CardRadius else 26.dp),
        title = { Text("发现可能的退款", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "检测到同一商户、7 天内的支出与收入，可能是退款。确认后才会合并，不会自动处理。",
                    color = c.ink2,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                visible.forEach { (cand, pair) ->
                    val (expense, income) = pair
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.inset)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                (if (cand.merchant.isNotBlank()) cand.merchant else "同商户") +
                                    " · " + (if (cand.gapDays <= 0) "当天" else "相隔 ${cand.gapDays} 天"),
                                color = c.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "支出 ¥${Money.formatCents(expense.amount)} · ${Dates.shortDate(expense.date)}" +
                                    expense.note.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
                                color = c.ink2,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "退款收入 ¥${Money.formatCents(income.amount)} · ${Dates.shortDate(income.date)}" +
                                    income.note.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
                                color = c.income,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "合并",
                                color = AppleStyle.pillFg(c.dark),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(AppleStyle.pillBg(c.dark))
                                    .hapticClick { onMerge(cand) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "忽略",
                                color = c.ink3,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .hapticClick { onIgnore(cand) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onDismiss) { Text("稍后再说", color = c.ink2, fontSize = 14.sp) }
                if (visible.size > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppleStyle.pillBg(c.dark))
                            .hapticClick(onClick = onMergeAll)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            "全部合并",
                            color = AppleStyle.pillFg(c.dark),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
    )
}

/** 供导入检测使用：生成配对 key，避免重复提示被忽略过的同一对 */
@Suppress("unused")
internal fun refundPairKey(expenseId: String, incomeId: String): String = "$expenseId|$incomeId"
