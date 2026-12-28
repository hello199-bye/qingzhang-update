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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money

data class TxFilter(
    val type: String = "all",
    val accountId: String = "all",
    val categoryId: String = "all",
    val keyword: String = "",
    /** 搜索范围：true = 跨全部月份找账（默认只在当前月份里筛） */
    val allMonths: Boolean = false,
) {
    val advancedCount: Int
        get() = (if (accountId != "all") 1 else 0) + (if (categoryId != "all") 1 else 0) + (if (allMonths) 1 else 0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    data: LedgerData,
    initial: TxFilter,
    onClose: () -> Unit,
    onApply: (TxFilter) -> Unit,
) {
    val c = Qz.colors
    var draft by remember { mutableStateOf(initial) }
    val categories = remember(data.categories, draft.type) {
        when (draft.type) {
            "all" -> data.categories
            "transfer" -> emptyList()
            else -> data.categories.filter { it.type == draft.type }
        }
    }
    QzBottomSheet(onDismiss = onClose) {
        SheetHeader(title = "筛选账单", subtitle = "按类型、账户或分类缩小范围", onClose = onClose)
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Text("关键词", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            QzTextField(
                value = draft.keyword,
                onValueChange = { draft = draft.copy(keyword = it.take(30)) },
                placeholder = "搜索分类、账户、备注或金额",
                containerColor = AppleStyle.field(c.dark),
                containerShape = RoundedCornerShape(12.dp),
                cursorColor = AppleStyle.highlight(c.dark),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Text("搜索范围", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("当前月份", selected = !draft.allMonths, onClick = { draft = draft.copy(allMonths = false) })
                SelectChip("全部月份", selected = draft.allMonths, onClick = { draft = draft.copy(allMonths = true) })
            }
            Spacer(Modifier.height(14.dp))
            Text("类型", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "全部", "expense" to "支出", "income" to "收入", "transfer" to "转账").forEach { (id, label) ->
                    SelectChip(label, selected = draft.type == id, onClick = {
                        var categoryId = draft.categoryId
                        if (categoryId != "all") {
                            val cat = data.categories.find { it.id == categoryId }
                            if (id == "transfer" || (id != "all" && cat?.type != id)) categoryId = "all"
                        }
                        draft = draft.copy(type = id, categoryId = categoryId)
                    })
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("账户", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("全部账户", selected = draft.accountId == "all", onClick = { draft = draft.copy(accountId = "all") })
                data.accounts.forEach { account ->
                    SelectChip(account.name, selected = draft.accountId == account.id, onClick = { draft = draft.copy(accountId = account.id) })
                }
            }
            if (categories.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("分类", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip("全部分类", selected = draft.categoryId == "all", onClick = { draft = draft.copy(categoryId = "all") })
                    categories.forEach { category ->
                        SelectChip("${category.emoji} ${category.name}", selected = draft.categoryId == category.id, onClick = {
                            draft = draft.copy(categoryId = category.id)
                        })
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (c.dark) c.inset else c.surface2)
                    .hapticClick { draft = TxFilter(keyword = draft.keyword) },
                contentAlignment = Alignment.Center,
            ) { Text("重置", color = c.ink2, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.width(10.dp))
            LimePillButton(text = "应用筛选", onClick = { onApply(draft) }, modifier = Modifier.weight(1.4f), height = 48.dp)
        }
    }
}

@Composable
fun TypeTransactionsSheet(
    title: String,
    subtitle: String,
    transactions: List<Transaction>,
    data: LedgerData,
    onEdit: (Transaction) -> Unit,
    onDismiss: () -> Unit,
    adjustmentsByTx: Map<String, List<Adjustment>> = emptyMap(),
) {
    val c = Qz.colors
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
    QzBottomSheet(onDismiss = onDismiss) {
        SheetHeader(title = title, subtitle = subtitle, onClose = onDismiss)
        if (transactions.isEmpty()) {
            EmptyHint(emoji = "📭", title = "这里还没有账单", hint = "换个筛选条件或月份看看。")
        } else {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(transactions, key = { it.id }) { tx ->
                    val primaryCategoryId = tx.splits?.firstOrNull()?.categoryId ?: tx.categoryId
                    Box(Modifier.animateItem()) {
                        TransactionRow(
                            tx = tx,
                            category = primaryCategoryId?.let { categories[it] },
                            accountsById = accounts,
                            adjustments = adjustmentsByTx[tx.id].orEmpty(),
                            onClick = { onEdit(tx) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun BillCalendar(
    month: String,
    groups: List<LedgerMath.DayGroup>,
    selectedDate: String?,
    today: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onMonthChange: ((String) -> Unit)? = null,
    cellHeight: Dp = 64.dp,
    compact: Boolean = false,
    fillHeight: Boolean = false,
) {
    val c = Qz.colors
    val year = month.substring(0, 4).toInt()
    val monthNumber = month.substring(5, 7).toInt()
    val daysInMonth = Dates.daysInMonth(year, monthNumber)
    val firstWeekday = run {
        val cal = java.util.Calendar.getInstance()
        cal.set(year, monthNumber - 1, 1)
        (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 // 周一为 0
    }
    val groupByDate = remember(groups) { groups.associateBy { it.date } }
    val cellCount = ((firstWeekday + daysInMonth + 6) / 7) * 7

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onMonthChange != null) Modifier.swipeMonth(
                    onPrev = { onMonthChange(Dates.addMonths(month, -1)) },
                    onNext = { onMonthChange(Dates.addMonths(month, 1)) },
                ) else Modifier,
            )
            .clip(RoundedCornerShape(24.dp))
            .background(c.surface)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 8.dp else 12.dp),
    ) {
        Row(
            modifier = if (compact) Modifier.fillMaxWidth().height(14.dp) else Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    color = c.ink3,
                    fontSize = if (compact) 10.5.sp else 11.sp,
                    lineHeight = if (compact) 13.sp else TextUnit.Unspecified,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (!fillHeight) {
            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        }
        val rowsContent: @Composable () -> Unit = {
            for (row in 0 until cellCount / 7) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0 until 7) {
                        val dayIndex = row * 7 + col
                        val day = dayIndex - firstWeekday + 1
                        if (day < 1 || day > daysInMonth) {
                            Spacer(Modifier.weight(1f).height(cellHeight))
                        } else {
                            val iso = Dates.fromParts(year, monthNumber, day)
                            CalendarDayCell(
                                day = day,
                                iso = iso,
                                group = groupByDate[iso],
                                selected = selectedDate == iso,
                                isToday = iso == today,
                                onSelect = onSelectDate,
                                modifier = Modifier.weight(1f),
                                cellHeight = cellHeight,
                                compact = compact,
                            )
                        }
                    }
                }
            }
        }
        if (fillHeight) {
            // 撑满模式（平板左栏）：卡片占到栏底，行高仍封顶 cellHeight，剩余高度由行间距均分
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(top = if (compact) 4.dp else 6.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
            ) { rowsContent() }
        } else {
            rowsContent()
        }
    }
}

/**
 * 日历单格：拆成独立可跳过 composable，平板上点选某天时只重组旧/新两格，
 * 其余格子（group 实例未变）在强跳过模式下直接跳过，不再整月 42 格一起重组。
 * compact 为平板紧凑模式：显式收紧行高与内边距，配合外部按可用高度算出的 cellHeight。
 */
@Composable
private fun CalendarDayCell(
    day: Int,
    iso: String,
    group: LedgerMath.DayGroup?,
    selected: Boolean,
    isToday: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    cellHeight: Dp = 64.dp,
    compact: Boolean = false,
) {
    val c = Qz.colors
    val txCount = group?.transactions?.size ?: 0
    val selInk = if (c.dark) c.limeInk else Color.White
    val dayColor = when {
        selected -> selInk
        isToday -> c.limeDeep
        else -> c.ink
    }
    Box(
        modifier = modifier
            .height(cellHeight)
            .clip(RoundedCornerShape(if (compact) 10.dp else 12.dp))
            .background(if (selected) c.lime else Color.Transparent)
            .hapticClick { onSelect(iso) },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = if (compact) 0.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (compact) Arrangement.Center else Arrangement.Top,
        ) {
            val dayText: @Composable () -> Unit = {
                Text(
                    "$day",
                    color = dayColor,
                    fontSize = if (compact) 12.5.sp else 13.sp,
                    lineHeight = if (compact) 15.sp else TextUnit.Unspecified,
                    fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                )
            }
            if (compact && txCount > 1) {
                // 紧凑模式格子窄（约 32dp），角标改为紧跟日期右上方的上标气泡，避免盖住两位数的日期
                Row(verticalAlignment = Alignment.Top) {
                    dayText()
                    Spacer(Modifier.width(1.dp))
                    Box(
                        Modifier
                            .padding(top = 1.dp)
                            .height(11.dp)
                            .widthIn(min = 11.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) selInk.copy(alpha = 0.16f) else c.insetDeep)
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (txCount > 9) "9+" else "$txCount",
                            color = if (selected) selInk else c.ink2,
                            fontSize = 7.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 8.sp,
                        )
                    }
                }
            } else {
                dayText()
            }
            if (group != null) {
                val ink = if (selected) selInk else c.ink
                val inkSoft = if (selected) selInk.copy(alpha = 0.75f) else c.ink3
                val amountLine = if (compact) 11.sp else TextUnit.Unspecified
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (compact) 0.dp else 1.dp)) {
                    if (group.expense > 0) {
                        Text(Money.compactCents(group.expense), color = ink, fontSize = 9.sp, lineHeight = amountLine, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    if (group.income > 0) {
                        Text("+" + Money.compactCents(group.income), color = if (selected) selInk else c.income, fontSize = 9.sp, lineHeight = amountLine, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    if (group.expense <= 0 && group.income <= 0) {
                        Box(Modifier.padding(top = if (compact) 1.dp else 5.dp).size(if (compact) 3.5.dp else 4.dp).clip(CircleShape).background(inkSoft))
                    }
                }
            }
        }
        // 手机版当日多笔时右上角显示笔数角标
        if (!compact && txCount > 1) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 3.dp)
                    .height(14.dp)
                    .widthIn(min = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) selInk.copy(alpha = 0.16f) else c.insetDeep)
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$txCount",
                    color = if (selected) selInk else c.ink2,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                )
            }
        }
    }
}
