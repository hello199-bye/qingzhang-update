package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import kotlin.math.abs

/**
 * 桌面快捷方式「今日支出」的轻量弹窗：今日支出 / 收入 / 结余 + 今日流水，
 * 不进入完整统计页，一眼看清今天的开销。
 */
@Composable
fun TodayBriefDialog(
    data: LedgerData,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Transaction) -> Unit = {},
) {
    val c = Qz.colors
    val today = Dates.todayISO()
    val todays = remember(data.transactions, today) {
        data.transactions.filter { it.date == today }.sortedByDescending { it.createdAt }
    }
    val totals = remember(todays, data.adjustments) { LedgerMath.sumTotals(todays, data.adjustments) }
    val adjustmentsByTx = remember(data.adjustments) { data.adjustments.groupBy { it.transactionId } }
    val catsById = remember(data.categories) { data.categories.associateBy(Category::id) }
    val accsById = remember(data.accounts) { data.accounts.associateBy(Account::id) }

    RegisterSheetBackdrop()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).wrapContentHeight()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Qz.sheetBg)
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(c.tileBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Today, contentDescription = null, tint = c.tileInk, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("今日支出", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${Dates.longDate(today)} · ${Dates.weekdayOf(today)}",
                            color = c.ink3,
                            fontSize = 11.5.sp,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    "¥" + Money.formatCents(totals.expense),
                    color = c.ink,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "收入 ¥${Money.formatCents(totals.income)}",
                        color = c.income,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "结余 ${if (totals.net < 0) "−" else ""}¥${Money.formatCents(abs(totals.net))}",
                        color = c.ink2,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("${totals.count} 笔", color = c.ink3, fontSize = 12.sp)
                }

                if (todays.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Spacer(Modifier.height(4.dp))
                    todays.take(5).forEach { tx ->
                        TransactionRow(
                            tx = tx,
                            category = catsById[tx.categoryId],
                            accountsById = accsById,
                            onClick = { onEdit(tx) },
                            adjustments = adjustmentsByTx[tx.id].orEmpty(),
                        )
                    }
                    if (todays.size > 5) {
                        Text(
                            "还有 ${todays.size - 5} 笔，去首页查看全部",
                            color = c.ink3,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                } else {
                    Spacer(Modifier.height(14.dp))
                    Text("今天还没有记账，记下第一笔吧。", color = c.ink3, fontSize = 12.5.sp)
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkPillButton(
                        text = "关闭",
                        onClick = onDismiss,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    LimePillButton(
                        text = "记一笔",
                        onClick = onAdd,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
