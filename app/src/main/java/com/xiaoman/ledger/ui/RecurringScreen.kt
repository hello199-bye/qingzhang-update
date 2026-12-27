package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.xiaoman.ledger.R
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.RecurringRule
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.Money

@Composable
fun RecurringScreen(
    data: LedgerData,
    onBack: () -> Unit,
    onSave: (RecurringRule) -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    inSheet: Boolean = false,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf<RecurringRule?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }

    Column(
        if (inSheet) Modifier.fillMaxWidth().navigationBarsPadding()
        else Modifier.fillMaxSize().qzAmbient().statusBarsPadding().navigationBarsPadding(),
    ) {
        val addButton: @Composable () -> Unit = {
            CircleIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "新建定期账单",
                onClick = { creating = true },
                size = 40.dp,
                iconSize = 22.dp,
                bg = AppleStyle.pillBg(c.dark),
                tint = AppleStyle.pillFg(c.dark),
            )
        }
        if (inSheet) {
            SheetCloseHeader(
                title = "定期账单",
                subtitle = "到期的周期收支自动生成流水",
                onClose = onBack,
                trailing = { addButton() },
            )
        } else {
            BackHeader("定期账单", onBack, trailing = { addButton() })
        }
        WideFixedScrollPane(
            modifier = Modifier
                .then(if (inSheet) Modifier.weight(1f, fill = false) else Modifier.weight(1f))
                .padding(horizontal = QzSpacing.pageHorizontal),
            fixedWeight = 0.72f,
            scrollWeight = 1.28f,
            fitHeight = inSheet,
            fixed = {
                Text(
                    "到期的定期账单会自动生成流水，可在下方暂停或修改；订阅开启自动记账后也会在这里生成一条规则。",
                    color = c.ink3, fontSize = 12.sp, lineHeight = 18.sp,
                )
            },
            scroll = {
                Spacer(Modifier.height(12.dp))
                if (data.recurring.isEmpty()) {
                    EmptyHint(
                        emoji = "🔁",
                        title = "暂无定期账单",
                        hint = "房租、会员费、固定工资这类周期性收支，可以新建一条定期规则，到期自动记账。",
                        actionLabel = "新建定期账单",
                        onAction = { creating = true },
                    )
                }
                data.recurring.forEach { rule ->
                    val category = categories[rule.categoryId]
                    val account = accounts[rule.accountId]
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (wide) 6.dp else 5.dp)
                            .clip(RoundedCornerShape(if (wide) QzSpacing.CardRadius else 22.dp))
                            .background(c.surface)
                            .hapticClick { editing = rule }
                            .padding(
                                horizontal = QzSpacing.CardPadding,
                                vertical = if (wide) QzSpacing.CardPadding else 13.dp,
                            ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (category != null) {
                                MonogramBadge(label = category.name, size = 40.dp, fontSize = 16)
                            } else {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(c.surface2), contentAlignment = Alignment.Center) {
                                    Icon(
                                        ImageVector.vectorResource(R.drawable.ic_empty_repeat),
                                        contentDescription = null,
                                        tint = c.ink2,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rule.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${frequencyLabel(rule.frequency)} · 下次 ${Dates.shortDate(rule.nextDate)} · ${account?.name ?: "未知账户"}",
                                    color = c.ink3, fontSize = 12.sp,
                                )
                            }
                            Text(
                                (if (rule.type == "income") "+" else "") + Money.formatMoney(rule.amount),
                                color = if (rule.type == "income") c.income else c.ink,
                                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PillTag(
                                text = if (rule.active) "自动记账中" else "已暂停",
                                bg = if (rule.active) c.limeSoft else c.surface2,
                                fg = if (rule.active) (if (c.dark) c.lime else c.limeDeep) else c.ink3,
                            )
                            if (rule.subscriptionId != null) {
                                Spacer(Modifier.width(6.dp))
                                PillTag(text = "来自订阅", bg = c.surface2, fg = c.ink2)
                            }
                            if (rule.note.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text(rule.note, color = c.ink3, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            Text(
                                if (rule.active) "暂停" else "启用",
                                color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .hapticClick { onToggle(rule.id) }
                                    .then(if (wide) Modifier.heightIn(min = QzSpacing.MinTouch) else Modifier)
                                    .padding(
                                        horizontal = if (wide) 12.dp else 10.dp,
                                        vertical = if (wide) 10.dp else 5.dp,
                                    ),
                            )
                            Spacer(Modifier.width(if (wide) 8.dp else 6.dp))
                            CircleIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除规则",
                                onClick = { deleteTarget = rule.id },
                                size = if (wide) 36.dp else 32.dp,
                                minTouchSize = if (wide) QzSpacing.MinTouch else 0.dp,
                                iconSize = if (wide) 18.dp else 16.dp,
                                bg = c.surface2,
                                tint = c.danger,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (wide) QzSpacing.SectionGap else 24.dp))
            },
        )
    }

    val target = editing
    if (creating || target != null) {
        RecurringEditorDialog(
            existing = target,
            data = data,
            onDismiss = { creating = false; editing = null },
            onSave = { rule ->
                onSave(rule)
                creating = false
                editing = null
                toast(context, "定期账单已保存")
            },
            onDelete = {
                if (target != null) {
                    onDelete(target.id)
                    editing = null
                    toast(context, "已删除")
                }
            },
        )
    }

    val delId = deleteTarget
    if (delId != null) {
        ConfirmDialog(
            title = "删除这条定期账单？",
            message = "删除后将不再自动生成流水，已生成的账单会保留。",
            onConfirm = {
                onDelete(delId)
                deleteTarget = null
                toast(context, "已删除")
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecurringEditorDialog(
    existing: RecurringRule?,
    data: LedgerData,
    onDismiss: () -> Unit,
    onSave: (RecurringRule) -> Unit,
    onDelete: () -> Unit,
) {
    val c = Qz.colors
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: "expense") }
    var amountText by remember { mutableStateOf(existing?.let { Money.centsToInput(it.amount) } ?: "") }
    var categoryId by remember {
        mutableStateOf(
            existing?.categoryId?.takeIf { id -> data.categories.any { it.id == id } }
                ?: data.categories.firstOrNull { it.type == (existing?.type ?: "expense") }?.id
                ?: "",
        )
    }
    var accountId by remember {
        mutableStateOf(existing?.accountId?.takeIf { id -> data.accounts.any { it.id == id } } ?: data.accounts.firstOrNull()?.id ?: "")
    }
    var frequency by remember { mutableStateOf(existing?.frequency ?: "monthly") }
    var nextDate by remember { mutableStateOf(existing?.nextDate ?: Dates.todayISO()) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    var showDatePicker by remember { mutableStateOf(false) }
    val categories = data.categories.filter { it.type == type }
    val cents = Money.parseAmountToCents(amountText) ?: 0L
    val canSave = name.trim().isNotEmpty() && cents > 0 && categoryId.isNotBlank() && accountId.isNotBlank()

    FormDialog(
        title = if (existing == null) "新建定期账单" else "编辑定期账单",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = canSave,
        onConfirm = {
            onSave(
                RecurringRule(
                    id = existing?.id ?: Ids.new("rec"),
                    name = name.trim().take(20),
                    type = type,
                    amount = cents,
                    categoryId = categoryId,
                    accountId = accountId,
                    frequency = frequency,
                    nextDate = nextDate,
                    anchorDate = existing?.anchorDate?.takeIf { it.length == 10 } ?: nextDate,
                    note = note.trim().take(40),
                    active = active,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    subscriptionId = existing?.subscriptionId,
                    endDate = existing?.endDate,
                ),
            )
        },
    ) {
        QzTextField(
            value = name,
            onValueChange = { name = it.take(20) },
            placeholder = "名称，如 房租 / 会员费",
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("支出", selected = type == "expense", onClick = {
                type = "expense"
                if (data.categories.none { it.id == categoryId && it.type == "expense" }) {
                    categoryId = data.categories.firstOrNull { it.type == "expense" }?.id ?: ""
                }
            })
            SelectChip("收入", selected = type == "income", onClick = {
                type = "income"
                if (data.categories.none { it.id == categoryId && it.type == "income" }) {
                    categoryId = data.categories.firstOrNull { it.type == "income" }?.id ?: ""
                }
            })
            SelectChip(if (active) "自动记账中" else "已暂停", selected = active, onClick = { active = !active })
        }
        Spacer(Modifier.height(10.dp))
        Text("金额（元）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        QzTextField(
            value = amountText,
            onValueChange = { amountText = Money.normalizeAmountText(it) },
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink),
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(10.dp))
        Text("分类", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { category ->
                SelectChip("${category.emoji} ${category.name}", selected = categoryId == category.id, onClick = { categoryId = category.id })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("账户", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.accounts.forEach { account ->
                SelectChip(account.name, selected = accountId == account.id, onClick = { accountId = account.id })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("周期", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("daily" to "每天", "weekly" to "每周", "monthly" to "每月", "quarterly" to "每季", "yearly" to "每年").forEach { (id, label) ->
                SelectChip(label, selected = frequency == id, onClick = { frequency = id })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("下次到期日", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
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
            Text("${Dates.longDate(nextDate)} · ${Dates.weekdayOf(nextDate)}", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        QzTextField(
            value = note,
            onValueChange = { note = it.take(40) },
            placeholder = "备注（可选），为空时用名称记账",
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        if (existing != null) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDelete, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("删除这条定期账单", color = c.danger, fontSize = 13.sp)
            }
        }
    }

    if (showDatePicker) {
        QzDatePickerDialog(
            initialISO = nextDate,
            onDismiss = { showDatePicker = false },
            onSelect = {
                nextDate = it
                showDatePicker = false
            },
        )
    }
}

private fun frequencyLabel(frequency: String): String = when (frequency) {
    "daily" -> "每天"
    "weekly" -> "每周"
    "monthly" -> "每月"
    "quarterly" -> "每季"
    "yearly" -> "每年"
    else -> "每月"
}
