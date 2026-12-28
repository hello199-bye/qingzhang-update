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
 * 选择一笔收入作为某笔支出的退款（只列出金额不超过支出、尚未被关联的收入，按日期接近程度排序）。
 * 采用现有 FormDialog 与苹果风圆角卡片样式，界面其余部分不变。
 */
@Composable
fun RefundPickerDialog(
    expense: Transaction,
    data: LedgerData,
    onDismiss: () -> Unit,
    onPick: (Transaction) -> Unit,
) {
    val c = Qz.colors
    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val expenseDay = remember(expense.date) { Dates.dayNumber(expense.date) }
    val incomes = remember(data.transactions, expense.id, expense.amount, expenseDay) {
        data.transactions
            .filter { it.type == "income" && it.amount in 1..expense.amount }
            .sortedWith(
                compareBy<Transaction> { abs(Dates.dayNumber(it.date) - expenseDay) }
                    .thenByDescending { it.date }
                    .thenByDescending { it.createdAt },
            )
    }
    var selectedId by remember(expense.id) { mutableStateOf<String?>(null) }
    val selected = incomes.firstOrNull { it.id == selectedId }

    FormDialog(
        title = "关联退款",
        onDismiss = onDismiss,
        onConfirm = { selected?.let(onPick) },
        confirmText = "确认关联",
        confirmEnabled = selected != null,
    ) {
        Text(
            "选择一笔收入作为这笔支出的退款，合并后按净额显示（支出 ¥${Money.formatCents(expense.amount)} 减退款）。" +
                "分类、账户、日期以原支出为准。",
            color = c.ink3,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(10.dp))
        if (incomes.isEmpty()) {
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
                    "需要一笔金额不超过 ¥${Money.formatCents(expense.amount)} 的收入流水；可先补记这笔退款收入再回来关联。",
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
                    val selectedRow = income.id == selectedId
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
                            .hapticClick { selectedId = income.id }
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
                        Text(
                            "¥" + Money.formatCents(income.amount),
                            color = c.income,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.qzRowSelectableBorder(selected: Boolean, c: QzColors): Modifier =
    if (selected) this.then(Modifier.background(c.limeSoft.copy(alpha = 0.55f))) else this

/** 已关联退款的详情卡片：展示原始两笔记录与净额，可取消关联恢复为两笔 */
@Composable
fun LinkedRefundCard(
    expense: Transaction,
    adjustment: Adjustment,
    accountsById: Map<String, Account>,
    onUnlink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val income = adjustment.linkedTransaction ?: return
    val hl = AppleStyle.highlight(c.dark)
    val refund = adjustment.receivedAmount.coerceAtMost(adjustment.amount).coerceAtLeast(0L)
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
        Spacer(Modifier.height(7.dp))
        RefundRecordLine(
            label = "退款收入",
            amountText = "+¥" + Money.formatCents(income.amount),
            amountColor = c.income,
            date = income.date,
            note = income.note,
            accountName = accountsById[income.accountId]?.name,
        )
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
                "取消关联",
                color = c.danger,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.sheet)
                    .hapticClick(onClick = onUnlink)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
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
        Text(amountText, color = amountColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
                                if (cand.merchant.isNotBlank()) cand.merchant else "同商户",
                                color = c.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "支出 ¥${Money.formatCents(expense.amount)} · ${Dates.shortDate(expense.date)}",
                                color = c.ink2,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "退款收入 ¥${Money.formatCents(income.amount)} · ${Dates.shortDate(income.date)}",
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
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("稍后再说", color = c.ink2, fontSize = 14.sp) }
        },
    )
}

/** 供导入检测使用：生成配对 key，避免重复提示被忽略过的同一对 */
@Suppress("unused")
internal fun refundPairKey(expenseId: String, incomeId: String): String = "$expenseId|$incomeId"
