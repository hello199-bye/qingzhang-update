package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.xiaoman.ledger.R
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdjustmentCreateDialog(
    transaction: Transaction,
    existing: List<Adjustment>,
    onDismiss: () -> Unit,
    onSave: (Adjustment) -> Unit,
) {
    val c = Qz.colors
    val claimed = existing.sumOf { it.amount }
    val remaining = RefundMerge.claimableRemaining(transaction, existing)
    var kind by remember { mutableStateOf("refund") }
    var amountText by remember { mutableStateOf(Money.centsToInput(if (remaining > 0) remaining else transaction.amount)) }
    var date by remember { mutableStateOf(Dates.todayISO()) }
    var note by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    val cents = Money.parseAmountToCents(amountText) ?: 0L
    val overLimit = cents > remaining
    val canSave = cents > 0 && !overLimit

    FormDialog(
        title = "登记退款 / 报销",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = canSave,
        onConfirm = {
            val now = System.currentTimeMillis()
            onSave(
                Adjustment(
                    id = Ids.new("adj"),
                    transactionId = transaction.id,
                    kind = kind,
                    amount = cents,
                    receivedAmount = 0,
                    status = "pending",
                    date = date,
                    receivedDate = null,
                    accountId = null,
                    note = note.trim(),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        },
    ) {
        Text("类型", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("退款", selected = kind == "refund", onClick = { kind = "refund" })
            SelectChip("待报销", selected = kind == "reimbursement", onClick = { kind = "reimbursement" })
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "原支出 ¥${Money.formatCents(transaction.amount)}，已登记 ¥${Money.formatCents(claimed)}，剩余可登记 ¥${Money.formatCents(remaining)}",
            color = c.ink3,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text("金额（元）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        QzTextField(
            value = amountText,
            onValueChange = { amountText = Money.normalizeAmountText(it) },
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.ink),
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        if (overLimit) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (remaining > 0) "最多可登记 ¥${Money.formatCents(remaining)}，请调小金额"
                else "已登记金额已达原支出，没有剩余可登记额度",
                color = c.danger,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("发生日期", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.inset)
                .hapticClick { showDatePicker = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(Dates.longDate(date), color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(12.dp))
        QzTextField(
            value = note,
            onValueChange = { note = it.take(40) },
            placeholder = "备注（可选，如 退款原因 / 报销方）",
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
    }
    if (showDatePicker) {
        QzDatePickerDialog(
            initialISO = date,
            onDismiss = { showDatePicker = false },
            onSelect = { date = it; showDatePicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdjustmentReceiveDialog(
    adjustment: Adjustment,
    accounts: List<Account>,
    onDismiss: () -> Unit,
    onSave: (Adjustment) -> Unit,
) {
    val c = Qz.colors
    val remaining = (adjustment.amount - adjustment.receivedAmount).coerceAtLeast(0)
    var amountText by remember { mutableStateOf(Money.centsToInput(remaining)) }
    var date by remember { mutableStateOf(Dates.todayISO()) }
    var accountId by remember {
        mutableStateOf(adjustment.accountId ?: accounts.firstOrNull()?.id ?: "")
    }
    var showDatePicker by remember { mutableStateOf(false) }
    val cents = Money.parseAmountToCents(amountText) ?: 0L
    val overLimit = cents > remaining
    val canSave = cents > 0 && !overLimit && accountId.isNotBlank()

    FormDialog(
        title = if (adjustment.kind == "refund") "退款到账" else "报销到账",
        onDismiss = onDismiss,
        confirmText = "确认到账",
        confirmEnabled = canSave,
        onConfirm = {
            onSave(
                adjustment.copy(
                    receivedAmount = (adjustment.receivedAmount + cents).coerceAtMost(adjustment.amount),
                    receivedDate = date,
                    accountId = accountId,
                ),
            )
        },
    ) {
        Text(
            "应到 ¥${Money.formatCents(adjustment.amount)}，已到账 ¥${Money.formatCents(adjustment.receivedAmount)}，还剩 ¥${Money.formatCents(remaining)}",
            color = c.ink2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text("本次到账金额（元）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        QzTextField(
            value = amountText,
            onValueChange = { amountText = Money.normalizeAmountText(it) },
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.ink),
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        if (overLimit) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (remaining > 0) "本次最多可到账 ¥${Money.formatCents(remaining)}，请调小金额"
                else "这笔记录已全部到账，没有剩余可到账金额",
                color = c.danger,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("到账账户", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { account ->
                SelectChip(
                    text = account.name,
                    icon = UiIcons.accountKind(account.kind),
                    selected = accountId == account.id,
                    onClick = { accountId = account.id },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("到账日期", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.inset)
                .hapticClick { showDatePicker = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(Dates.longDate(date), color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
    if (showDatePicker) {
        QzDatePickerDialog(
            initialISO = date,
            onDismiss = { showDatePicker = false },
            onSelect = { date = it; showDatePicker = false },
        )
    }
}

fun adjustmentStatusText(adjustment: Adjustment, accountsById: Map<String, Account>): String {
    val receivedDate = Dates.shortDate(adjustment.receivedDate ?: adjustment.date)
    val accountName = adjustment.accountId?.let { accountsById[it]?.name }
    return when (adjustment.kind) {
        "refund" -> when {
            adjustment.receivedAmount > 0 && adjustment.receivedAmount >= adjustment.amount ->
                "已到账 ¥${Money.formatCents(adjustment.receivedAmount)} · $receivedDate"
            adjustment.receivedAmount > 0 ->
                "部分到账 ¥${Money.formatCents(adjustment.receivedAmount)} · 待退 ¥${Money.formatCents(adjustment.amount - adjustment.receivedAmount)}"
            else -> "待退款 ¥${Money.formatCents(adjustment.amount)}"
        }
        else -> when {
            adjustment.receivedAmount <= 0 -> "待报销 ¥${Money.formatCents(adjustment.amount)}"
            adjustment.receivedAmount >= adjustment.amount ->
                "已报销 · $receivedDate${accountName?.let { " · $it" } ?: ""}"
            else ->
                "已到账 ¥${Money.formatCents(adjustment.receivedAmount)} · 待收 ¥${Money.formatCents(adjustment.amount - adjustment.receivedAmount)}"
        }
    }
}

@Composable
fun AdjustmentItemRow(
    adjustment: Adjustment,
    accountsById: Map<String, Account>,
    onReceive: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val remaining = (adjustment.amount - adjustment.receivedAmount).coerceAtLeast(0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.inset)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (adjustment.kind == "refund") c.limeSoft else c.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ImageVector.vectorResource(
                    if (adjustment.kind == "refund") R.drawable.ic_ui_undo else R.drawable.ic_cat_receipt_text,
                ),
                contentDescription = null,
                tint = c.ink,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (adjustment.kind == "refund") "退款" else "报销") + " ¥" + Money.formatCents(adjustment.amount) +
                    if (adjustment.note.isNotBlank()) " · ${adjustment.note}" else "",
                color = c.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(adjustmentStatusText(adjustment, accountsById), color = c.ink3, fontSize = 11.sp)
        }
        if (remaining > 0) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.lime)
                    .hapticClick(onClick = onReceive)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Text("到账", color = if (c.dark) c.limeInk else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
        }
        CircleIconButton(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "删除这条退款/报销",
            onClick = onDelete,
            size = 30.dp,
            iconSize = 15.dp,
            bg = Color.Transparent,
            tint = c.ink3,
        )
    }
}
