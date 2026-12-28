package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.xiaoman.ledger.R
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Money

/** 退款与报销：待收 / 全部历史，可在列表里登记到账 */
@Composable
fun AdjustmentsScreen(
    data: LedgerData,
    onBack: () -> Unit,
    onSaveAdjustment: (Adjustment) -> Unit,
    onDeleteAdjustment: (String) -> Unit,
) {
    val c = Qz.colors
    var tab by rememberSaveable { mutableStateOf("pending") }
    var receiving by remember { mutableStateOf<Adjustment?>(null) }

    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val txById = remember(data.transactions) { data.transactions.associateBy { it.id } }
    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val pendingItems = data.adjustments.filter { it.receivedAmount < it.amount }
    val allItems = data.adjustments
    val list = (if (tab == "pending") pendingItems else allItems)
        .sortedWith(compareByDescending<Adjustment> { it.date }.thenByDescending { it.createdAt })

    val pendingRemaining = pendingItems.sumOf { it.amount - it.receivedAmount }
    val pendingApplied = pendingItems.sumOf { it.amount }
    val pendingReceived = pendingItems.sumOf { it.receivedAmount }
    val refundReceived = allItems.filter { it.kind == "refund" }.sumOf { it.receivedAmount }
    val reimbursementReceived = allItems.filter { it.kind != "refund" }.sumOf { it.receivedAmount }
    val allPending = allItems.sumOf { (it.amount - it.receivedAmount).coerceAtLeast(0) }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        SheetCloseHeader(
            title = "退款与报销",
            subtitle = "到账后冲减原支出，不计收入",
            onClose = onBack,
        )

        WideFixedScrollPane(
            modifier = Modifier.weight(1f).padding(horizontal = QzSpacing.pageHorizontal),
            fixed = {
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.Tight else 6.dp))
                Segmented(
                    options = listOf("pending" to "待报销${if (pendingItems.isNotEmpty()) " ${pendingItems.size}" else ""}", "all" to "全部记录${if (allItems.isNotEmpty()) " ${allItems.size}" else ""}"),
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.CardGap else 14.dp))
                // 三列汇总
                Row(Modifier.fillMaxWidth()) {
                    if (tab == "pending") {
                        SummaryCell("待收", pendingRemaining, Modifier.weight(1f), highlight = true)
                        SummaryCell("申请总额", pendingApplied, Modifier.weight(1f))
                        SummaryCell("已到账", pendingReceived, Modifier.weight(1f))
                    } else {
                        SummaryCell("退款到账", refundReceived, Modifier.weight(1f))
                        SummaryCell("报销到账", reimbursementReceived, Modifier.weight(1f))
                        SummaryCell("仍在待收", allPending, Modifier.weight(1f), highlight = allPending > 0)
                    }
                }
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.CardGap else 10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.8f)))
            },
            scroll = {
                Spacer(Modifier.height(QzSpacing.Tight))
                if (list.isEmpty()) {
                    Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.SectionGap else 20.dp))
                    if (tab == "pending") {
                        EmptyHint(
                            emoji = "🧾",
                            title = "没有待报销或待退款",
                            hint = "在支出账单的编辑页点「登记退款 / 报销」，到账前会出现在这里。",
                        )
                    } else {
                        EmptyHint(
                            emoji = "🗂️",
                            title = "还没有退款或报销",
                            hint = "在支出账单的编辑页可以登记退款或待报销，历史会保存在这里。",
                        )
                    }
                } else {
                    list.forEach { adjustment ->
                        AdjustmentHistoryRow(
                            adjustment = adjustment,
                            tx = txById[adjustment.transactionId],
                            categoryName = txById[adjustment.transactionId]?.categoryId?.let { categoriesById[it]?.name },
                            accountsById = accountsById,
                            onReceive = { receiving = adjustment },
                            onDelete = { onDeleteAdjustment(adjustment.id) },
                        )
                        Box(Modifier.fillMaxWidth().padding(start = 44.dp).height(1.dp).background(c.line.copy(alpha = 0.65f)))
                    }
                }
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.CardGap else 18.dp))
                Text(
                    "退款/报销到账后，原支出的统计金额会按到账金额等额冲减；尚未到账的部分仍按原支出计入。",
                    color = c.ink3,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.SectionGap else 24.dp))
            },
        )
    }

    val target = receiving
    if (target != null) {
        AdjustmentReceiveDialog(
            adjustment = target,
            accounts = data.accounts,
            onDismiss = { receiving = null },
            onSave = { updated ->
                receiving = null
                onSaveAdjustment(updated)
            },
        )
    }
}

@Composable
private fun SummaryCell(label: String, cents: Long, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val c = Qz.colors
    Column(modifier) {
        Text(label, color = c.ink3, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            "¥" + Money.formatCents(cents),
            color = if (highlight) (if (c.dark) c.lime else c.limeDeep) else c.ink,
            fontSize = if (LocalWideLayout.current) 16.sp else 17.sp,
            lineHeight = if (LocalWideLayout.current) 22.sp else 24.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AdjustmentHistoryRow(
    adjustment: Adjustment,
    tx: com.xiaoman.ledger.data.Transaction?,
    categoryName: String?,
    accountsById: Map<String, Account>,
    onReceive: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = Qz.colors
    val isRefund = adjustment.kind == "refund"
    val remaining = (adjustment.amount - adjustment.receivedAmount).coerceAtLeast(0)
    val statusLabel = when {
        remaining <= 0 -> if (isRefund) "已退" else "已报"
        adjustment.receivedAmount > 0 -> "部分"
        else -> if (isRefund) "待退" else "待报"
    }
    val title = tx?.note?.takeIf { it.isNotBlank() }
        ?: categoryName
        ?: if (isRefund) "退款记录" else "报销记录"
    val accountName = adjustment.accountId?.let { accountsById[it]?.name }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = if (LocalWideLayout.current) 9.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                .background(if (isRefund) (c.insetDeep) else c.limeSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ImageVector.vectorResource(if (isRefund) R.drawable.ic_ui_undo else R.drawable.ic_cat_receipt_text),
                contentDescription = null,
                tint = if (isRefund) c.ink2 else (if (c.dark) c.lime else c.limeDeep),
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = c.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (remaining > 0) c.limeSoft else (c.inset))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        statusLabel,
                        color = if (remaining > 0) (if (c.dark) c.lime else c.limeDeep) else c.ink3,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "${if (isRefund) "退款" else "报销"} ¥${Money.formatCents(adjustment.amount)}",
                color = c.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            val line2 = buildString {
                if (adjustment.receivedAmount > 0) {
                    append(if (isRefund) "已退 " else "已到账 ")
                    append("¥${Money.formatCents(adjustment.receivedAmount)}")
                    val d = adjustment.receivedDate ?: adjustment.date
                    if (d.isNotBlank()) append(" · ${Dates.shortDate(d)}")
                    if (!accountName.isNullOrBlank()) append(" · $accountName")
                } else {
                    append("申请于 ${Dates.shortDate(adjustment.date)}")
                }
            }
            Text(line2, color = c.ink3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (adjustment.note.isNotBlank() && adjustment.note != title) {
                Text(adjustment.note, color = c.ink3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (remaining > 0) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.lime)
                    .hapticClick(onClick = onReceive)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text("到账", color = if (c.dark) c.limeInk else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(4.dp))
        }
        CircleIconButton(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "删除这条退款/报销",
            onClick = onDelete,
            size = 32.dp,
            iconSize = 16.dp,
            bg = c.insetDeep,
            tint = c.ink3,
        )
    }
}
