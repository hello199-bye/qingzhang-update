package com.xiaoman.ledger.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.xiaoman.ledger.R
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.xiaoman.ledger.data.AppPrefs
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Split
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge
import kotlinx.coroutines.launch

private data class SplitRow(val categoryId: String, val amountText: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorScreen(
    data: LedgerData,
    existing: Transaction?,
    presetType: String,
    onDismiss: () -> Unit,
    onSave: (Transaction) -> Unit,
    onDelete: (String) -> Unit,
    onSaveAdjustment: (Adjustment) -> Unit = {},
    onDeleteAdjustment: (String) -> Unit = {},
    onLinkRefund: (expenseId: String, incomeId: String) -> Boolean = { _, _ -> false },
    onUnlinkRefund: (expenseId: String) -> Unit = {},
    visible: Boolean = true,
) {
    val c = Qz.colors
    // 共享元素：从流水行的名称 / 金额位置过渡到编辑弹层对应位置，关闭时反向返回
    val hero = LocalSharedHero.current
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    val wide = LocalWideLayout.current
    val initialType = existing?.type ?: presetType
    var type by rememberSaveable { mutableStateOf(initialType) }
    var amountText by rememberSaveable { mutableStateOf(existing?.let { Money.centsToInput(it.amount) } ?: "") }
    // 金额输入反馈：小数点切换与删除各给一次轻刻度震动；文字保持静止，不做位移动画
    val hapticFx = rememberQzHaptic()
    // 新记一笔：默认选中上次用过的分类（按类型）与账户，没有则回退到第一个
    val initialCategory = existing?.categoryId
        ?: prefs.lastCategoryId(initialType).takeIf { id -> data.categories.any { it.id == id && it.type == initialType } }
        ?: data.categories.firstOrNull { it.type == initialType }?.id
    var categoryId by rememberSaveable { mutableStateOf(initialCategory ?: "") }
    var accountId by rememberSaveable {
        mutableStateOf(
            existing?.accountId
                ?: prefs.lastAccountId.takeIf { id -> data.accounts.any { it.id == id } }
                ?: data.accounts.firstOrNull()?.id
                ?: "",
        )
    }
    val defaultToAccountId = data.accounts.firstOrNull { it.id != accountId }?.id ?: data.accounts.firstOrNull()?.id ?: ""
    var toAccountId by rememberSaveable {
        mutableStateOf(existing?.toAccountId ?: defaultToAccountId)
    }
    var date by rememberSaveable { mutableStateOf(existing?.date ?: Dates.todayISO()) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    var splitMode by remember { mutableStateOf((existing?.splits?.size ?: 0) > 1) }
    var splitRows by remember {
        mutableStateOf<List<SplitRow>>(
            existing?.splits?.map { SplitRow(it.categoryId, Money.centsToInput(it.amount)) } ?: emptyList(),
        )
    }
    var pickingSplitIndex by remember { mutableStateOf<Int?>(null) }
    var creatingAdjustment by remember { mutableStateOf(false) }
    var receivingAdjustment by remember { mutableStateOf<Adjustment?>(null) }
    var showRefundPicker by remember { mutableStateOf(false) }

    val cents = Money.parseAmountToCents(amountText) ?: 0L
    val categories = remember(data.categories, type) { data.categories.filter { it.type == type } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val txAdjustments = remember(data.adjustments, existing?.id) {
        data.adjustments.filter { it.transactionId == existing?.id }
    }
    val linkedRefundAdjustments = remember(txAdjustments) { RefundMerge.linkedRefunds(txAdjustments) }
    val linkedRefundTotal = remember(linkedRefundAdjustments) { RefundMerge.linkedRefundAmount(linkedRefundAdjustments) }
    val normalAdjustments = remember(txAdjustments) { txAdjustments.filter { it.linkedTransaction == null } }
    val splitTotal = splitRows.sumOf { Money.parseAmountToCents(it.amountText) ?: 0L }
    val splitValid = splitRows.size >= 2 && splitRows.all { it.categoryId.isNotBlank() && (Money.parseAmountToCents(it.amountText) ?: 0L) > 0 } &&
        splitTotal == cents && cents > 0
    val belowLinkedRefund = type == "expense" && linkedRefundTotal > 0 && cents in 1..<linkedRefundTotal
    val canSave = cents > 0 && !belowLinkedRefund && when {
        type == "transfer" -> accountId != toAccountId && accountId.isNotBlank() && toAccountId.isNotBlank()
        splitMode -> splitValid
        else -> categoryId.isNotBlank() || categories.isEmpty()
    }

    fun switchType(next: String) {
        type = next
        splitMode = false
        if (next != "transfer") {
            val current = data.categories.find { it.id == categoryId }
            if (current == null || current.type != next) {
                categoryId = prefs.lastCategoryId(next)
                    .takeIf { id -> data.categories.any { it.id == id && it.type == next } }
                    ?: data.categories.firstOrNull { it.type == next }?.id
                    ?: ""
            }
        }
    }

    fun enableSplits() {
        val first = categoryId.ifBlank { categories.firstOrNull()?.id ?: "" }
        val second = categories.firstOrNull { it.id != first }?.id ?: first
        splitRows = listOf(
            SplitRow(first, if (cents > 0) Money.centsToInput(cents) else ""),
            SplitRow(second, ""),
        )
        splitMode = true
    }

    val submit: () -> Unit = {
        val tx = Transaction(
            id = existing?.id ?: Ids.new("tx"),
            type = type,
            amount = cents,
            date = date,
            categoryId = when {
                type == "transfer" -> null
                splitMode -> splitRows.first().categoryId
                else -> categoryId.ifBlank { null }
            },
            accountId = accountId,
            toAccountId = if (type == "transfer") toAccountId else null,
            note = note.trim(),
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            recurringId = existing?.recurringId,
            externalId = existing?.externalId,
            splits = if (type != "transfer" && splitMode) {
                splitRows.map { Split(it.categoryId, Money.parseAmountToCents(it.amountText) ?: 0L) }
            } else null,
        )
        // 记住这次用的分类（按类型）与账户，下次记一笔默认带上
        prefs.setLastCategoryId(type, tx.categoryId ?: tx.splits?.firstOrNull()?.categoryId ?: "")
        prefs.lastAccountId = accountId
        onSave(tx)
    }

    // ---- 共用区块（手机单栏 / 平板左右双栏复用同一套状态） ----
    val amountPanel: @Composable () -> Unit = {
        val amountShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (wide) 2.dp else 16.dp)
                .clip(amountShape)
                .background(if (c.dark) c.surface else Color(0xCCFFFFFF))
                .then(if (c.dark) Modifier else Modifier.border(1.dp, c.limeStrong.copy(alpha = 0.55f), amountShape))
                .padding(horizontal = QzSpacing.CardPadding, vertical = if (wide) 8.dp else 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (type == "transfer") "转账金额" else "金额",
                    color = c.ink2,
                    fontSize = 12.sp,
                    lineHeight = if (wide) 16.sp else TextUnit.Unspecified,
                    fontWeight = FontWeight.Medium,
                )
                Text(" *", color = if (c.dark) c.lime else c.limeDeep, fontSize = 12.sp, lineHeight = if (wide) 16.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(if (wide) 2.dp else 4.dp))
            Row(
                modifier = Modifier.sharedHeroEnter(hero, visible) { it.amount },
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    "¥",
                    color = c.ink,
                    fontSize = if (wide) 20.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = if (wide) 4.dp else 5.dp, end = 6.dp),
                )
                val amountSize = if (wide) 30.sp else 36.sp
                val amountLine = if (wide) 38.sp else 44.sp
                // 固定输入区高度 + 占位符与输入文字同样式：空/非空切换时卡片高度不变，下方内容不跳动
                val amountHeight = with(LocalDensity.current) { amountLine.toDp() }
                Box(
                    Modifier.weight(1f).height(amountHeight),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (amountText.isEmpty()) {
                        Text(
                            "0.00",
                            color = c.ink3.copy(alpha = 0.55f),
                            fontSize = amountSize,
                            lineHeight = amountLine,
                            fontFamily = Manrope,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    BasicTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            val next = Money.normalizeAmountText(raw)
                            val prev = amountText
                            if (next != prev) {
                                val appended = next.length > prev.length
                                val decimalChange = ('.' in next) != ('.' in prev)
                                // 小数点 / 删除 → 轻刻度；普通新增数字不震动
                                if (decimalChange || !appended) hapticFx(QzHaptic.Tick)
                                amountText = next
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = Manrope,
                            fontSize = amountSize,
                            lineHeight = amountLine,
                            fontWeight = FontWeight.Bold,
                            color = c.ink,
                        ),
                        cursorBrush = SolidColor(c.limeStrong),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }
    }

    val categoryBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = if (wide) 10.dp else 20.dp, bottom = if (wide) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text("分类", color = c.ink, fontSize = if (wide) 14.sp else 16.sp, lineHeight = if (wide) 18.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold)
                Text(" *", color = if (c.dark) c.lime else c.limeDeep, fontSize = if (wide) 13.sp else 15.sp, lineHeight = if (wide) 18.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold)
            }
            if (!splitMode && categories.size >= 2) {
                Text(
                    "拆分为多个分类",
                    color = c.ink2,
                    fontSize = 12.sp,
                    lineHeight = if (wide) 17.sp else TextUnit.Unspecified,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .hapticClick { enableSplits() }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            } else if (splitMode) {
                Text(
                    "取消拆分",
                    color = c.ink3,
                    fontSize = 12.sp,
                    lineHeight = if (wide) 17.sp else TextUnit.Unspecified,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .hapticClick {
                            splitMode = false
                            splitRows = emptyList()
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
        if (!splitMode) {
            if (categories.isEmpty()) {
                Text(
                    "还没有${if (type == "expense") "支出" else "收入"}分类，请到「我的 · 分类管理」添加",
                    color = c.ink3,
                    fontSize = 13.sp,
                )
            } else {
                val cols = if (wide) 6 else 5
                Column(verticalArrangement = Arrangement.spacedBy(if (wide) 3.dp else 4.dp)) {
                    categories.chunked(cols).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            row.forEach { category ->
                                CategoryTile(
                                    category = category,
                                    selected = categoryId == category.id,
                                    onClick = { categoryId = category.id },
                                    modifier = Modifier.weight(1f),
                                    compact = wide,
                                )
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                splitRows.forEachIndexed { index, row ->
                    val cat = categories.find { it.id == row.categoryId }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (cat != null) c.lime else c.surface)
                                .border(1.dp, if (cat != null) c.lime else c.line, RoundedCornerShape(50))
                                .hapticClick { pickingSplitIndex = index }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val splitIcon = if (cat != null) CategoryIcons.iconFor(cat.emoji) else null
                            Icon(
                                splitIcon ?: ImageVector.vectorResource(R.drawable.ic_ui_tag),
                                contentDescription = null,
                                tint = if (cat != null) (if (c.dark) c.limeInk else Color.White) else c.ink2,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                cat?.name ?: "选择分类",
                                color = if (cat != null) (if (c.dark) c.limeInk else Color.White) else c.ink2,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        QzTextField(
                            value = row.amountText,
                            onValueChange = { raw ->
                                val normalized = Money.normalizeAmountText(raw)
                                splitRows = splitRows.toMutableList().also {
                                    it[index] = it[index].copy(amountText = normalized)
                                }
                            },
                            placeholder = "0.00",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f),
                            minHeight = 42.dp,
                            textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink),
                        )
                        Spacer(Modifier.width(6.dp))
                        CircleIconButton(
                            icon = Icons.Rounded.RemoveCircleOutline,
                            contentDescription = "删除这项分摊",
                            onClick = { splitRows = splitRows.toMutableList().also { it.removeAt(index) } },
                            size = 32.dp,
                            iconSize = 18.dp,
                            bg = Color.Transparent,
                            tint = c.ink3,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "已分配 ¥${Money.formatCents(splitTotal)} / 合计 ¥${Money.formatCents(cents)}",
                        color = if (splitTotal == cents && cents > 0) c.limeDeep else c.danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "＋ 添加一项",
                        color = c.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(c.surface)
                            .hapticClick {
                                val used = splitRows.map { it.categoryId }.toSet()
                                val next = categories.firstOrNull { it.id !in used }?.id ?: splitRows.firstOrNull()?.categoryId ?: ""
                                splitRows = splitRows + SplitRow(next, "")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }

    val transferBlock: @Composable () -> Unit = {
        if (wide) EditorSectionLabel("转出账户", compact = true) else SectionLabel("转出账户")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.accounts.forEach { account ->
                AccountChip(account, selected = accountId == account.id) { accountId = account.id }
            }
        }
        if (wide) EditorSectionLabel("转入账户", compact = true) else SectionLabel("转入账户")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.accounts.forEach { account ->
                AccountChip(account, selected = toAccountId == account.id) { toAccountId = account.id }
            }
        }
        if (accountId == toAccountId) {
            Spacer(Modifier.height(8.dp))
            Text("转出与转入账户不能相同", color = c.danger, fontSize = 12.sp)
        }
    }

    val payerAccountBlock: @Composable () -> Unit = {
        EditorSectionLabel(if (type == "expense") "付款账户" else "收款账户", compact = wide)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.accounts.forEach { account ->
                AccountChip(account, selected = accountId == account.id) { accountId = account.id }
            }
        }
    }

    val dateBlock: @Composable () -> Unit = {
        EditorSectionLabel("日期", compact = wide)
        val today = Dates.todayISO()
        val yesterday = Dates.addDaysISO(today, -1)
        val dayBefore = Dates.addDaysISO(today, -2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DateQuickChip(
                label = "今天 · ${Dates.shortDate(today)}",
                selected = date == today,
                withCalendar = date == today,
                compact = wide,
            ) { date = today }
            DateQuickChip("昨天", selected = date == yesterday, withCalendar = date == yesterday, compact = wide) { date = yesterday }
            DateQuickChip("前天", selected = date == dayBefore, withCalendar = date == dayBefore, compact = wide) { date = dayBefore }
            if (date != today && date != yesterday && date != dayBefore) {
                DateQuickChip("${Dates.shortDate(date)} · ${Dates.weekdayOf(date)}", selected = true, withCalendar = true, compact = wide) {}
            }
            Box(
                modifier = Modifier
                    .size(if (wide) 38.dp else 40.dp)
                    .clip(CircleShape)
                    .background(c.inset)
                    .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, CircleShape))
                    .hapticClick { showDatePicker = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = "选择日期", tint = c.ink2, modifier = Modifier.size(if (wide) 17.dp else 18.dp))
            }
        }
    }

    val noteBlock: @Composable () -> Unit = {
        EditorSectionLabel("备注", required = false, compact = wide)
        QzTextField(
            value = note,
            onValueChange = { note = it.take(60) },
            placeholder = "添加备注…（可选）",
            modifier = Modifier.fillMaxWidth(),
            minHeight = if (wide) 42.dp else 48.dp,
            trailingIcon = {
                Text("${note.length}/60", color = c.ink3, fontSize = 11.sp)
            },
        )
    }

    val adjustmentsBlock: @Composable () -> Unit = {
        if (existing != null && existing.type == "expense") {
            if (wide) EditorSectionLabel("退款与报销", compact = true) else SectionLabel("退款与报销")
            Text("到账后冲减原支出，不计收入。", color = c.ink3, fontSize = 12.sp, lineHeight = if (wide) 16.sp else TextUnit.Unspecified)
            Spacer(Modifier.height(if (wide) 6.dp else 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (linkedRefundAdjustments.isNotEmpty()) {
                    LinkedRefundCard(
                        expense = existing,
                        adjustments = linkedRefundAdjustments,
                        accountsById = accountsById,
                        onUnlink = { adjustment -> onDeleteAdjustment(adjustment.id) },
                        onUnlinkAll = { onUnlinkRefund(existing.id) },
                    )
                    if (belowLinkedRefund) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "金额不能低于已关联退款合计 ¥${Money.formatCents(linkedRefundTotal)}，请先取消部分退款或调高金额",
                            color = c.danger,
                            fontSize = 12.sp,
                        )
                    }
                }
                normalAdjustments.forEach { adjustment ->
                    AdjustmentItemRow(
                        adjustment = adjustment,
                        accountsById = accountsById,
                        onReceive = { receivingAdjustment = adjustment },
                        onDelete = { onDeleteAdjustment(adjustment.id) },
                    )
                }
                val remainingTotal = (existing.amount - txAdjustments.sumOf { it.amount }).coerceAtLeast(0)
                if (remainingTotal > 0) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (linkedRefundAdjustments.isEmpty()) "关联退款" else "再关联退款",
                            color = c.limeDeep,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(c.limeSoft)
                                .hapticClick { showRefundPicker = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                        Text(
                            "＋ 登记退款 / 报销",
                            color = c.limeDeep,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(c.limeSoft)
                                .hapticClick { creatingAdjustment = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }

    val splitErrorText: @Composable (Modifier) -> Unit = { mod ->
        if (splitMode && !splitValid && cents > 0) {
            Text(
                if (splitTotal != cents) "各分类金额之和需等于总金额 ¥${Money.formatCents(cents)}"
                else "每一笔分摊都需要选择分类并填写大于 0 的金额",
                color = c.danger,
                fontSize = 12.sp,
                modifier = mod,
            )
        }
    }

    if (!wide) {
        // 手机端：保持原来的单栏底部弹层结构不变
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = QzSpacing.Page, end = 16.dp, top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (existing == null) "记一笔" else "编辑账单",
                        color = c.ink,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.sharedHeroEnter(hero, visible) { it.name },
                    )
                    Text(
                        if (existing == null) "记录金额、分类和账户" else "修改后保存即可生效",
                        color = c.ink3,
                        fontSize = 12.sp,
                    )
                }
                if (existing != null) {
                    CircleIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除账单",
                        onClick = { confirmDelete = true },
                        size = 38.dp,
                        iconSize = 19.dp,
                        bg = c.insetDeep,
                        tint = c.danger,
                        hapticType = QzHaptic.Warning.type(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                CircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    onClick = onDismiss,
                    size = 38.dp,
                    iconSize = 19.dp,
                    bg = c.insetDeep,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = QzSpacing.Page),
            ) {
                Segmented(
                    options = listOf("expense" to "支出", "income" to "收入", "transfer" to "转账"),
                    selected = type,
                    onSelect = { switchType(it) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                amountPanel()
                Spacer(Modifier.height(4.dp))
                if (type == "transfer") {
                    transferBlock()
                } else {
                    categoryBlock()
                    payerAccountBlock()
                }
                dateBlock()
                noteBlock()
                adjustmentsBlock()
                Spacer(Modifier.height(28.dp))
            }

            splitErrorText(Modifier.padding(horizontal = QzSpacing.Page, vertical = 2.dp))
            LimePillButton(
                text = if (existing == null) "记下这一笔" else "保存修改",
                onClick = submit,
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = QzSpacing.Page, vertical = 10.dp),
                height = 48.dp,
                fontSize = 15,
            )
        }
    } else {
        // 平板端：左右结构（左：标题 + 类型导航 + 金额摘要；右：表单标题 + 表单 + 保存）
        // 紧凑纵向节奏：默认支出（2 行分类）也能在 720dp 高的弹层里一屏放下，不截断、不用滑动
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(208.dp).fillMaxHeight().background(c.surface2)) {
                Column(Modifier.fillMaxWidth().padding(start = QzSpacing.Page, end = QzSpacing.Page, top = 12.dp, bottom = 10.dp)) {
                    Text(
                        if (existing == null) "新记录" else "已有记录",
                        color = c.ink3,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (existing == null) "记一笔" else "编辑账单",
                        color = c.ink,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("数据只保存在本机", color = c.ink3, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page),
                    verticalArrangement = Arrangement.spacedBy(QzSpacing.Tight),
                ) {
                    EditorTypeItem("支出", "记录花出去的钱", Icons.Rounded.NorthEast, type == "expense") { switchType("expense") }
                    EditorTypeItem("收入", "记录收到的钱", Icons.Rounded.SouthWest, type == "income") { switchType("income") }
                    EditorTypeItem("转账", "账户之间互转", Icons.Rounded.SwapVert, type == "transfer") { switchType("transfer") }
                }
                Spacer(Modifier.weight(1f))
                val summaryShape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = QzSpacing.Page, end = QzSpacing.Page, bottom = 10.dp)
                        .clip(summaryShape)
                        .background(c.sheet)
                        .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, summaryShape))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(if (type == "transfer") "转账金额" else "本次金额", color = c.ink3, fontSize = 11.sp, lineHeight = 15.sp)
                    Spacer(Modifier.height(2.dp))
                    val signed = when {
                        cents <= 0 -> "¥0.00"
                        type == "income" -> "+¥" + Money.formatCents(cents)
                        type == "expense" -> "-¥" + Money.formatCents(cents)
                        else -> "¥" + Money.formatCents(cents)
                    }
                    Text(
                        signed,
                        color = if (type == "income") c.income else c.ink,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(3.dp))
                    val summary = if (type == "transfer") {
                        "${accountsById[accountId]?.name ?: "未选账户"} → ${accountsById[toAccountId]?.name ?: "未选账户"}"
                    } else {
                        val catLabel = if (splitMode) "拆分 ${splitRows.size} 项" else categories.find { it.id == categoryId }?.name ?: "未选分类"
                        "$catLabel · ${accountsById[accountId]?.name ?: "未选账户"} · ${Dates.shortDate(date)}"
                    }
                    Text(summary, color = c.ink3, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = QzSpacing.Page, end = QzSpacing.Page, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val headerText = when (type) {
                            "transfer" -> "账户转账"
                            "income" -> "收入记录"
                            else -> "支出记录"
                        }
                        Text(
                            headerText,
                            color = c.ink,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.sharedHeroEnter(hero, visible) {
                                if (existing != null) it.name else null
                            },
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            if (type == "transfer") "填写金额并选择转出与转入账户" else "选择分类、账户和日期，保存后立即生效",
                            color = c.ink3,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    if (existing != null) {
                        CircleIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除账单",
                            onClick = { confirmDelete = true },
                            size = 40.dp,
                            iconSize = 19.dp,
                            bg = c.insetDeep,
                            tint = c.danger,
                            hapticType = QzHaptic.Warning.type(),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    CircleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 40.dp,
                        iconSize = 19.dp,
                        bg = c.insetDeep,
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = QzSpacing.Page),
                ) {
                    amountPanel()
                    if (type == "transfer") {
                        transferBlock()
                    } else {
                        categoryBlock()
                        payerAccountBlock()
                    }
                    dateBlock()
                    noteBlock()
                    adjustmentsBlock()
                    Spacer(Modifier.height(10.dp))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
                splitErrorText(Modifier.padding(horizontal = QzSpacing.Page, vertical = 2.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (existing == null) "保存后将立即记入账本" else "修改后保存即可生效",
                        color = c.ink3,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    LimePillButton(
                        text = if (existing == null) "记下这一笔" else "保存修改",
                        onClick = submit,
                        enabled = canSave,
                        modifier = Modifier.width(180.dp),
                        height = QzSpacing.ControlHeight,
                        fontSize = 14,
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        QzDatePickerDialog(
            initialISO = date,
            onDismiss = { showDatePicker = false },
            onSelect = {
                date = it
                showDatePicker = false
            },
        )
    }

    val pickIndex = pickingSplitIndex
    if (pickIndex != null) {
        FormDialog(
            title = "选择分摊分类",
            onDismiss = { pickingSplitIndex = null },
            onConfirm = { pickingSplitIndex = null },
            confirmText = "完成",
            confirmEnabled = true,
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { category ->
                    val selected = splitRows.getOrNull(pickIndex)?.categoryId == category.id
                    SelectChip(
                        "${category.emoji} ${category.name}",
                        selected = selected,
                        onClick = {
                            splitRows = splitRows.toMutableList().also {
                                if (pickIndex in it.indices) it[pickIndex] = it[pickIndex].copy(categoryId = category.id)
                            }
                        },
                    )
                }
            }
        }
    }

    if (showRefundPicker && existing != null) {
        RefundPickerDialog(
            expense = existing,
            data = data,
            onDismiss = { showRefundPicker = false },
            onPick = { incomes ->
                showRefundPicker = false
                incomes.forEach { income -> onLinkRefund(existing.id, income.id) }
            },
        )
    }

    if (creatingAdjustment && existing != null) {
        AdjustmentCreateDialog(
            transaction = existing,
            existing = txAdjustments,
            onDismiss = { creatingAdjustment = false },
            onSave = { adjustment ->
                creatingAdjustment = false
                onSaveAdjustment(adjustment)
            },
        )
    }

    val receiving = receivingAdjustment
    if (receiving != null) {
        AdjustmentReceiveDialog(
            adjustment = receiving,
            accounts = data.accounts,
            onDismiss = { receivingAdjustment = null },
            onSave = { updated ->
                receivingAdjustment = null
                onSaveAdjustment(updated)
            },
        )
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "删除这笔账单？",
            message = "删除后无法恢复；已关联的退款会恢复为独立收入，退款/报销记录一并删除。",
            onConfirm = {
                confirmDelete = false
                onDelete(existing.id)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun EditorTypeItem(
    label: String,
    hint: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.sheet else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, c.limeStrong.copy(alpha = if (c.dark) 0.55f else 0.75f), shape)
                else Modifier,
            )
            .hapticClick(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (selected) c.lime else c.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) (if (c.dark) QzFixed.LimeInk else Color.White) else c.ink3,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = if (selected) c.ink else c.ink2, fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(hint, color = c.ink3, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CategoryTile(
    category: Category,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val c = Qz.colors
    val motionOn = LocalMotionEnabled.current
    val bg by animateColorAsState(
        targetValue = if (selected) c.limeSoft else Color.Transparent,
        animationSpec = tween<Color>(QzMotion.MicroMs, easing = QzMotion.EaseStandard).respectMotion(motionOn),
        label = "cat-tile-bg",
    )
    // 选中：图标小幅弹跳（1 → 1.14 → 1），选中圈描边从细到粗描出，不整格闪烁
    val bounce = remember { Animatable(1f) }
    val ring = remember { Animatable(if (selected) 1f else 0f) }
    var wasSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (motionOn) {
            if (selected && !wasSelected) {
                bounce.snapTo(1f)
                bounce.animateTo(1.14f, tween(110, easing = QzMotion.EaseStandard))
                bounce.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 380f))
            }
            ring.animateTo(if (selected) 1f else 0f, tween(220, easing = QzMotion.EaseEmphasized))
        } else {
            bounce.snapTo(1f)
            ring.snapTo(if (selected) 1f else 0f)
        }
        wasSelected = selected
    }
    Column(
        modifier = modifier
            .selectPop(selected, selectedScale = 1.035f)
            .clip(RoundedCornerShape(if (compact) 14.dp else 16.dp))
            .background(bg)
            .then(if (selected) Modifier.border(1.dp, c.limeStrong.copy(alpha = if (c.dark) 0.75f else 0.6f), RoundedCornerShape(if (compact) 14.dp else 16.dp)) else Modifier)
            .hapticClick(onClick = onClick)
            .padding(vertical = if (compact) 6.dp else 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                val b = bounce.value
                scaleX = b
                scaleY = b
            },
            contentAlignment = Alignment.Center,
        ) {
            val badgeSize = if (compact) 36.dp else 42.dp
            // 选中圈描边：半径/透明度随 ring 进度描出
            Box(
                Modifier
                    .size(badgeSize + 8.dp)
                    .drawBehind {
                        val p = ring.value
                        if (p > 0.01f) {
                            val sw = 2.dp.toPx() * p
                            drawCircle(
                                color = c.limeStrong.copy(alpha = 0.95f * p),
                                radius = size.minDimension / 2f - sw / 2f,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                MonogramBadge(label = category.name, size = badgeSize, fontSize = if (compact) 15 else 17, selected = selected)
            }
        }
        Spacer(Modifier.height(if (compact) 3.dp else 5.dp))
        Text(
            category.name,
            color = if (selected) (if (c.dark) c.lime else c.limeDeep) else c.ink3,
            fontSize = if (compact) 11.5.sp else 12.sp,
            lineHeight = if (compact) 16.sp else TextUnit.Unspecified,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EditorSectionLabel(text: String, required: Boolean = true, compact: Boolean = false) {
    val c = Qz.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (compact) 10.dp else 18.dp, bottom = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = c.ink, fontSize = if (compact) 14.sp else 15.sp, lineHeight = if (compact) 18.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold)
        if (required) {
            Text(" *", color = if (c.dark) c.lime else c.limeDeep, fontSize = if (compact) 13.sp else 14.sp, lineHeight = if (compact) 18.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DateQuickChip(label: String, selected: Boolean, withCalendar: Boolean, compact: Boolean = false, onClick: () -> Unit) {
    val c = Qz.colors
    val bg by animateColorAsState(
        targetValue = if (selected) (if (c.dark) c.limeSoft else Color(0xFFEAF3FF)) else c.inset,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "date-chip-bg",
    )
    Row(
        modifier = Modifier
            .selectPop(selected, selectedScale = 1.03f)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(
                if (selected) Modifier.border(1.5.dp, c.limeStrong, RoundedCornerShape(50))
                else Modifier.border(1.dp, Color.Transparent, RoundedCornerShape(50)),
            )
            .hapticClick(hapticType = QzHaptic.Tick.type(), onClick = onClick)
            .heightIn(min = QzSpacing.MinTouch)
            .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (withCalendar) {
            Icon(
                Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = if (selected) c.ink else c.ink2,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            label,
            color = if (selected) c.ink else c.ink2,
            fontSize = 13.sp,
            lineHeight = if (compact) 18.sp else TextUnit.Unspecified,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun AccountChip(account: Account, selected: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    val bg by animateColorAsState(
        targetValue = if (selected) c.limeSoft else (if (c.dark) c.inset else Color(0xCCFFFFFF)),
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "account-chip-bg",
    )
    Row(
        modifier = Modifier
            .selectPop(selected, selectedScale = 1.03f)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(
                if (selected) Modifier.border(1.dp, c.limeStrong, RoundedCornerShape(50))
                else Modifier.border(1.dp, c.line.copy(alpha = 0.8f), RoundedCornerShape(50)),
            )
            .hapticClick(onClick = onClick)
            .heightIn(min = QzSpacing.MinTouch)
            .padding(start = 6.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(QzFixed.LimeInk),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                UiIcons.accountKind(account.kind),
                contentDescription = null,
                tint = if (selected) QzFixed.Lime else Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(7.dp))
        Text(
            account.name,
            color = if (selected) (if (c.dark) c.lime else c.limeDeep) else c.ink,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
