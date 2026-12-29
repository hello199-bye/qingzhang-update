package com.xiaoman.ledger.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.xiaoman.ledger.R
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge
import kotlinx.coroutines.delay

private data class DetailTarget(
    val title: String,
    val subtitle: String,
    val transactions: List<Transaction>,
)

/** 平板账单日历紧凑骨架高度（上下内边距 8×2 + 星期行 14 + 间距 4） */
private val WideCalendarChrome = 34.dp
private val WideCalendarCellMax = 46.dp
private val WideCalendarCellMin = 28.dp
private val WideCalendarBottomGap = 12.dp

/** 某年某月账单日历需要几行（周一开头） */
private fun calendarWeeks(month: String): Int {
    val year = month.substring(0, 4).toInt()
    val monthNumber = month.substring(5, 7).toInt()
    val cal = java.util.Calendar.getInstance()
    cal.set(year, monthNumber - 1, 1)
    val leading = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
    return (leading + Dates.daysInMonth(year, monthNumber) + 6) / 7
}

@Composable
fun HomeScreen(
    data: LedgerData,
    profileName: String,
    profileAvatar: String = "",
    month: String,
    onMonthChange: (String) -> Unit,
    onEditProfile: () -> Unit,
    onAdd: (String) -> Unit,
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit = {},
    onLinkRefund: (expenseId: String, incomeId: String) -> Boolean = { _, _ -> false },
    onUnlinkRefund: (expenseId: String) -> Unit = {},
    onOpenBudget: () -> Unit,
    recentSearches: List<String> = emptyList(),
    onRecordSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val wide = LocalWideLayout.current
    val listPad = if (wide) 0.dp else QzSpacing.Page
    var filter by remember { mutableStateOf(TxFilter()) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var calendarView by rememberSaveable { mutableStateOf(false) }
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    var filterOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<DetailTarget?>(null) }
    var refundPickerFor by remember { mutableStateOf<Transaction?>(null) }
    val scope = rememberCoroutineScope()
    val swipeActions = remember { SwipeActionsState() }
    // 换月 / 改筛选 / 搜索或日历视图切换时，收起仍展开的滑动操作行
    LaunchedEffect(month, filter, searchOpen, calendarView) { swipeActions.close() }
    val monthSwipe = rememberMonthSwipeState(month, month < Dates.currentMonth(), onMonthChange)

    // 新增 / 撤销恢复的流水：滑入并短暂高亮（约 1.5s 淡出）
    var recentTxIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val knownTxIds = remember { mutableSetOf<String>() }
    LaunchedEffect(data.transactions) {
        val ids = data.transactions.map { it.id }
        val prev = knownTxIds.toSet()
        val added = if (prev.isEmpty()) emptySet() else (ids.toSet() - prev)
        knownTxIds.clear()
        knownTxIds.addAll(ids)
        if (added.isNotEmpty()) {
            recentTxIds = recentTxIds + added
            scope.launch {
                delay(1500)
                recentTxIds = recentTxIds - added
            }
        }
    }
    // 删除直接提交给账本：行内退场动画（淡出 + 左滑 + 高度收起）平滑消失，5 秒内可撤销恢复
    fun deleteWithMotion(tx: Transaction) { onDelete(tx) }

    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val adjustmentsByTx = remember(data.adjustments) { data.adjustments.groupBy { it.transactionId } }
    val monthTx = remember(data.transactions, month) { LedgerMath.monthTransactions(data.transactions, month) }
    val totals = remember(monthTx, data.adjustments) { LedgerMath.sumTotals(monthTx, data.adjustments) }
    // 只依赖各自真正读取的账本切片：改订阅 / 设置等无关字段时不跟着重算
    val net = remember(data.transactions, data.accounts, data.adjustments, month) {
        LedgerMath.netWorthUntil(data, Dates.monthEndISO(month))
    }
    val budget = remember(data.transactions, data.budgets, data.categories, data.adjustments, month) {
        LedgerMath.budgetOverview(data, month)
    }
    // 实时搜索：每敲一个字立即出结果，不等点确认；稳定的关键词记入最近搜索（最多 5 条）
    val debouncedKeyword = filter.keyword
    val keywordActive = debouncedKeyword.isNotBlank()
    LaunchedEffect(filter.keyword) {
        val stable = filter.keyword.trim()
        if (stable.isEmpty()) return@LaunchedEffect
        delay(600)
        onRecordSearch(stable)
    }
    // 搜索串按流水 id 缓存：账本不变就一直是同一份，输入关键词时不再逐笔重拼字符串；
    // 只在关键词非空时才构建，平时的记账 / 删除不再为整本账重算一遍搜索串
    val haystacks = remember(data.transactions, data.categories, data.accounts, keywordActive) {
        if (keywordActive) LedgerMath.buildHaystacks(data) else null
    }
    // 搜索范围：默认只在当前月份里筛；打开「全部月份」后跨整本账本找
    val searchAllMonths = filter.allMonths
    val sourceTx = if (searchAllMonths) data.transactions else monthTx
    // 过滤只读 sourceTx + 搜索缓存；key 逐字段取用到的筛选条件（不含 keyword 原串——输入法每敲一下
    // 都会改 filter.keyword，但真正生效的是防抖后的 debouncedKeyword，否则平板常驻顶栏搜索打字时每键全量重过滤+重分组）
    val filtered = remember(sourceTx, filter.type, filter.accountId, filter.categoryId, debouncedKeyword, haystacks) {
        val base = LedgerMath.filterTransactions(data, sourceTx, filter.type, debouncedKeyword, haystacks)
        base.filter { tx ->
            (filter.accountId == "all" || tx.accountId == filter.accountId || tx.toAccountId == filter.accountId) &&
                (filter.categoryId == "all" || tx.categoryId == filter.categoryId ||
                    tx.splits?.any { it.categoryId == filter.categoryId } == true)
        }
    }
    val groups = remember(filtered, data.adjustments) { LedgerMath.groupByDay(filtered, data.adjustments) }
    val searchSections = remember(keywordActive, filtered, debouncedKeyword, categoriesById, accountsById) {
        if (keywordActive) groupSearchResults(filtered, debouncedKeyword, categoriesById, accountsById) else emptyList()
    }
    // 日历只关心所选月份；跨月搜索时日历仍然只看当月
    val calendarGroups = remember(groups, month, searchAllMonths) {
        if (searchAllMonths) groups.filter { it.date.startsWith(month) } else groups
    }
    val currentMonthKey = Dates.currentMonth()
    val isCurrentMonth = month == currentMonthKey
    val monthPrefix = if (isCurrentMonth) "本月" else Dates.monthShortLabel(month)
    val overBudget = budget.hasTotal && budget.ratio > 1f
    val hasAdvanced = filter.advancedCount > 0 || filter.keyword.isNotBlank()
    val today = Dates.todayISO()

    // 明细合计与统计口径一致：支出按冲减退款/报销后的净额
    fun detailSum(list: List<Transaction>): Long {
        if (list.isEmpty()) return 0L
        val adjMap = LedgerMath.groupAdjustments(data.adjustments)
        return list.sumOf { tx ->
            if (tx.type == "expense") LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty()) else tx.amount
        }
    }

    fun openMonthDetail(type: String) {
        val list = monthTx.filter { it.type == type }
        detail = DetailTarget(
            title = "${monthPrefix}${if (type == "expense") "支出" else "收入"}明细",
            subtitle = "${Dates.monthLabel(month)} · 共 ${list.size} 笔 · 合计 ¥${Money.formatCents(detailSum(list))}",
            transactions = list,
        )
    }

    fun openDayDetail(type: String, date: String) {
        val list = data.transactions.filter { it.date == date && it.type == type }
        detail = DetailTarget(
            title = "${Dates.shortDate(date)}${if (type == "expense") "支出" else "收入"}明细",
            subtitle = "${Dates.weekdayOf(date)} · 共 ${list.size} 笔 · 合计 ¥${Money.formatCents(detailSum(list))}",
            transactions = list,
        )
    }

    // showCalendarButton：日历按钮只在手机端显示（平板左栏常驻账单日历）；平板端不再提供「表格 / 卡片」切换
    // dayLabel：平板点选日历某天后右栏切到「当日流水」，标题显示今天/昨天/日期并提供「返回本月」
    val tabletDay = selectedDate?.takeIf { it.startsWith(month) }
    val listHead: @Composable (Boolean, Boolean, String?) -> Unit = { showMonthNav, showCalendarButton, dayLabel ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = listPad,
                    end = listPad,
                    top = if (showMonthNav) (if (wide) 12.dp else 16.dp) else 4.dp,
                    bottom = QzSpacing.CardGap,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        dayLabel != null -> "${dayLabel}流水"
                        calendarView -> "账单日历"
                        else -> "最近流水"
                    },
                    color = Qz.colors.ink,
                    fontSize = if (wide) 18.sp else 20.sp,
                    lineHeight = if (wide) 24.sp else 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        dayLabel != null -> "共 ${filtered.count { it.date == tabletDay }} 笔"
                        hasAdvanced && filter.allMonths -> "全部月份 · 筛出 ${filtered.size} 笔"
                        hasAdvanced -> "筛出 ${filtered.size} 笔"
                        calendarView -> "$monthPrefix · ${filtered.size} 笔"
                        else -> "共 ${filtered.size} 笔"
                    },
                    color = Qz.colors.ink3,
                    fontSize = 12.sp,
                )
            }
            if (dayLabel != null) {
                Text(
                    "返回本月",
                    color = Qz.colors.ink2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Qz.colors.surface)
                        .hapticClick { selectedDate = null }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            if (showMonthNav) {
                MonthNavigator(
                    month = month,
                    canGoNext = month < currentMonthKey,
                    onPrev = { onMonthChange(Dates.addMonths(month, -1)) },
                    onNext = { if (month < currentMonthKey) onMonthChange(Dates.addMonths(month, 1)) },
                )
                Spacer(Modifier.width(6.dp))
            }
            if (showCalendarButton) {
                CircleIconButton(
                    icon = Icons.Rounded.CalendarMonth,
                    contentDescription = if (calendarView) "切换到流水列表" else "切换到日历账单视图",
                    onClick = { calendarView = !calendarView },
                    size = 38.dp,
                    iconSize = 19.dp,
                    bg = if (calendarView) Qz.colors.lime else Qz.colors.surface,
                    tint = if (calendarView) Qz.colors.limeInk else Qz.colors.ink,
                )
            }
        }
    }

    // compact：平板宽屏用紧凑胶囊（按文字宽度，不拉伸铺满），筛选按钮仍靠右对齐；手机端保持等宽铺满
    val chips: @Composable (Boolean) -> Unit = { compact ->
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = listPad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "全部", "expense" to "支出", "income" to "收入", "transfer" to "转账").forEach { (id, label) ->
                        SelectChip(
                            text = label,
                            selected = filter.type == id,
                            selectedBg = AppleStyle.pillBg(Qz.colors.dark),
                            selectedFg = AppleStyle.pillFg(Qz.colors.dark),
                            onClick = {
                                var categoryId = filter.categoryId
                                if (categoryId != "all") {
                                    val cat = categoriesById[categoryId]
                                    if (id == "transfer" || (id != "all" && cat?.type != id)) categoryId = "all"
                                }
                                filter = filter.copy(type = id, categoryId = categoryId)
                            },
                            modifier = if (compact) Modifier else Modifier.weight(1f),
                        )
                    }
                    if (compact) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    CircleIconButton(
                        icon = Icons.Rounded.FilterList,
                        contentDescription = "筛选账单",
                        onClick = { filterOpen = true },
                        size = 38.dp,
                        iconSize = 18.dp,
                        bg = if (hasAdvanced) AppleStyle.pillBg(Qz.colors.dark) else AppleStyle.card(Qz.colors.dark),
                        tint = if (hasAdvanced) AppleStyle.pillFg(Qz.colors.dark) else AppleStyle.ink(Qz.colors.dark),
                    )
                    if (filter.advancedCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 3.dp, y = (-3).dp)
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(Qz.colors.ink),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${filter.advancedCount}", color = Qz.colors.bg, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (hasAdvanced) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = listPad, end = listPad, top = QzSpacing.Tight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val account = if (filter.accountId != "all") accountsById[filter.accountId] else null
                    val category = if (filter.categoryId != "all") categoriesById[filter.categoryId] else null
                    if (account != null) {
                        FilterSummaryChip(account.name) { filter = filter.copy(accountId = "all") }
                    }
                    if (category != null) {
                        FilterSummaryChip(category.name) { filter = filter.copy(categoryId = "all") }
                    }
                    if (filter.keyword.isNotBlank()) {
                        FilterSummaryChip("“${filter.keyword.trim()}”") { filter = filter.copy(keyword = "") }
                    }
                    if (filter.allMonths) {
                        FilterSummaryChip("全部月份") { filter = filter.copy(allMonths = false) }
                    }
                    Text(
                        "清除",
                        color = Qz.colors.ink2,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .hapticClick {
                                filter = TxFilter()
                                searchOpen = false
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            if (searchOpen || filter.allMonths) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = listPad, end = listPad, top = QzSpacing.Tight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SelectChip(
                        text = "搜索全部月份",
                        selected = filter.allMonths,
                        selectedBg = AppleStyle.pillBg(Qz.colors.dark),
                        selectedFg = AppleStyle.pillFg(Qz.colors.dark),
                        onClick = { filter = filter.copy(allMonths = !filter.allMonths) },
                    )
                    Text(
                        if (filter.allMonths) "正在跨所有月份找账" else "默认只在当前月份里找",
                        color = Qz.colors.ink3,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    val activeDate = selectedDate?.takeIf { it.startsWith(month) }
        ?: calendarGroups.firstOrNull()?.date
        ?: if (isCurrentMonth) today else "$month-01"
    // 平板账单日历默认高亮今天；点选过某天后跟随选中日
    val tabletActiveDate = selectedDate?.takeIf { it.startsWith(month) }
        ?: if (isCurrentMonth) today else calendarGroups.firstOrNull()?.date ?: "$month-01"

    val emptyItem: @Composable () -> Unit = {
        val monthEmpty = !searchAllMonths && monthTx.isEmpty()
        EmptyHint(
            icon = if (keywordActive) Icons.Rounded.Search else null,
            emoji = if (keywordActive) "🔍" else "🧾",
            tintIndex = if (keywordActive) 0 else 1,
            title = when {
                keywordActive -> "没找到相关账目，换个关键词试试"
                monthEmpty -> "还没有流水，记一笔试试"
                else -> "没有匹配的账单"
            },
            hint = when {
                keywordActive -> "可以搜分类名、账户名、备注或金额数字。"
                monthEmpty -> "记下第一笔，首页就会出现本月收支。"
                else -> "换个筛选条件，或清除筛选再看看。"
            },
            actionLabel = when {
                keywordActive -> "清空搜索"
                monthEmpty -> "记一笔"
                else -> "清除筛选"
            },
            onAction = {
                if (monthEmpty && !keywordActive) onAdd("expense") else {
                    filter = TxFilter()
                    searchOpen = false
                }
            },
        )
    }

    if (wide) {
        Column(modifier = modifier.fillMaxSize()) {
            TabletHomeTopBar(
                profileName = profileName,
                profileAvatar = profileAvatar,
                month = month,
                canGoNext = month < currentMonthKey,
                onPrev = { onMonthChange(Dates.addMonths(month, -1)) },
                onNext = { if (month < currentMonthKey) onMonthChange(Dates.addMonths(month, 1)) },
                keyword = filter.keyword,
                onKeywordChange = { filter = filter.copy(keyword = it.take(30)) },
                onEditProfile = onEditProfile,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = QzSpacing.Page),
                horizontalArrangement = Arrangement.spacedBy(QzSpacing.CardGap),
            ) {
            BoxWithConstraints(Modifier.weight(0.88f).fillMaxHeight()) {
                // 账单日历自适应高度：按左栏剩余可用高度算格子高度（28–46dp 紧凑档）。
                // 空间再多也只到 46dp 封顶，不再像手机版 64dp 那样把日历撑高；
                // 短屏（横屏 / 分屏、含 6 行月份）自动再缩小，整页不用滑动就能看全；极端矮屏才退回滚动兜底
                val density = LocalDensity.current
                var abovePx by remember { mutableIntStateOf(0) }
                val rows = remember(month) { calendarWeeks(month) }
                val maxPx = constraints.maxHeight
                val gapChromePx = with(density) { (WideCalendarBottomGap + WideCalendarChrome).roundToPx() }
                val cellPx = ((maxPx - abovePx - gapChromePx) / rows).coerceIn(
                    with(density) { WideCalendarCellMin.roundToPx() },
                    with(density) { WideCalendarCellMax.roundToPx() },
                )
                val cellH = with(density) { cellPx.toDp() }
                val fits = abovePx + gapChromePx + cellPx * rows <= maxPx
                val scrollState = rememberScrollState()
                // 左栏头部（标题 + 总资产 + 预算 + 快捷入口 + 日历标题）
                val leftHeader: @Composable () -> Unit = {
                    Column(Modifier.fillMaxWidth().onSizeChanged { abovePx = it.height }) {
                        TabletOverviewTitle(month = month, txCount = monthTx.size)
                        Spacer(Modifier.height(10.dp))
                        BalanceCard(
                            netCents = net.net,
                            monthPrefix = monthPrefix,
                            isCurrentMonth = isCurrentMonth,
                            month = month,
                            expense = totals.expense,
                            income = totals.income,
                            onExpenseClick = { openMonthDetail("expense") },
                            onIncomeClick = { openMonthDetail("income") },
                        )
                        Spacer(Modifier.height(QzSpacing.CardGap))
                        BudgetRemainingCard(budget = budget, overBudget = overBudget, onClick = onOpenBudget)
                        Spacer(Modifier.height(QzSpacing.CardGap))
                        QuickActions(onAdd = onAdd, onOpenBudget = onOpenBudget)
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("账单日历", color = Qz.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                "返回今日",
                                color = Qz.colors.ink2,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Qz.colors.surface)
                                    .hapticClick {
                                        if (!isCurrentMonth) onMonthChange(currentMonthKey)
                                        selectedDate = today
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                val calendarHandlers: @Composable (Modifier, Dp, Boolean) -> Unit = { mod, heightDp, stretch ->
                    BillCalendar(
                        month = month,
                        groups = calendarGroups,
                        selectedDate = tabletActiveDate,
                        today = today,
                        // 点同一天再次点击 = 取消选中，右栏回到整月流水
                        onSelectDate = { selectedDate = if (selectedDate == it) null else it },
                        onMonthChange = { next ->
                            if (next <= currentMonthKey) {
                                onMonthChange(next)
                                selectedDate = null
                            }
                        },
                        modifier = mod,
                        cellHeight = heightDp,
                        compact = true,
                        fillHeight = stretch,
                    )
                }
                if (fits) {
                    // 撑满模式：日历卡吃掉左栏剩余高度并贴到栏底（不留空），格子高度仍封顶 46dp，余高均分为行距
                    Column(Modifier.fillMaxWidth().fillMaxHeight()) {
                        leftHeader()
                        calendarHandlers(Modifier.weight(1f), cellH, true)
                        Spacer(Modifier.height(WideCalendarBottomGap))
                    }
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(scrollState)) {
                        leftHeader()
                        calendarHandlers(Modifier, cellH, false)
                        Spacer(Modifier.height(WideCalendarBottomGap))
                    }
                }
            }
            Column(Modifier.weight(1.22f).fillMaxHeight()) {
                // 平板流水表格首次出现时按行做 stagger 入场，月份/筛选变化后重新播放（与手机端卡片一致）
                val seenTableRows = remember(month, filter) { mutableSetOf<String>() }
                // 点选日历某天：右栏只看当天的流水；未选日期时保持整月列表。
                // 按 (filtered, tabletDay) 缓存：避免每次重组都新建列表、让表格重新排序与比较
                val rightTx = remember(filtered, tabletDay) {
                    if (tabletDay != null) filtered.filter { it.date == tabletDay } else filtered
                }
                listHead(false, false, tabletDay?.let { Dates.relativeDayLabel(it) })
                chips(true)
                Spacer(Modifier.height(QzSpacing.CardGap))
                if (!keywordActive && searchOpen && recentSearches.isNotEmpty()) {
                    RecentSearchesCard(
                        terms = recentSearches,
                        onPick = { filter = filter.copy(keyword = it) },
                        onClearAll = onClearRecentSearches,
                        modifier = Modifier.padding(bottom = QzSpacing.CardGap),
                    )
                }
                if (keywordActive) {
                    if (searchSections.isEmpty()) {
                        emptyItem()
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            searchResultItems(
                                sections = searchSections,
                                keyword = debouncedKeyword,
                                categoriesById = categoriesById,
                                accountsById = accountsById,
                                onEdit = onEdit,
                                adjustmentsByTx = adjustmentsByTx,
                                horizontalPadding = 0.dp,
                                keyPrefix = "tablet-search",
                            )
                        }
                    }
                } else {
                    TabletTransactionTable(
                        transactions = rightTx,
                        categoriesById = categoriesById,
                        accountsById = accountsById,
                        adjustmentsByTx = adjustmentsByTx,
                        onEdit = onEdit,
                        onDelete = { tx -> deleteWithMotion(tx) },
                        modifier = Modifier.weight(1f),
                        keyword = debouncedKeyword,
                        seen = seenTableRows,
                        highlightIds = recentTxIds,
                        emptyText = if (tabletDay != null) "这天没有账单" else "没有符合条件的流水",
                    )
                }
            }
            }
        }
    } else {
        val listState = rememberDockListState()
        val density = LocalDensity.current
        val overscroll = rememberOverscrollStretch()
        // 列表滚动时收起已展开的滑动操作行
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) swipeActions.close()
            }
        }
        // 列表上滑 0-96dp：核心总资产卡平滑收缩淡出，与顶部栏头像/标题收缩衔接，不硬切
        val heroCollapse = remember(listState, density) {
            derivedStateOf {
                val raw = if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / with(density) { 96.dp.toPx() }).coerceIn(0f, 1f)
                raw * raw * (3f - 2f * raw)
            }
        }
        // 顶部头像/搜索框改为覆盖在列表上方吸顶：列表初始从 headerHeight 处开始，上滑时内容从头部底色下穿过
        var headerHeight by remember { mutableStateOf(66.dp) }
        // 流水卡片首次出现时做 stagger 入场；月份/筛选变化后重新播放
        val seenDayCards = remember(month, filter) { mutableSetOf<String>() }
        Column(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            MonthSwipePeek(monthSwipe, Modifier.matchParentSize())
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(overscroll.modifier())
                    .monthSwipe(monthSwipe)
                    .graphicsLayer {
                        val f = monthSwipe.offset
                        translationX = f * size.width * 0.55f
                        alpha = 1f - abs(f) * 0.30f
                        val s = 1f - 0.03f * abs(f)
                        scaleX = s
                        scaleY = s
                    }
                    .overscrollVisual(overscroll),
                contentPadding = PaddingValues(top = headerHeight, bottom = QzSpacing.DockListBottom),
            ) {
                item(key = "hero") {
                    Column(
                        Modifier
                            .graphicsLayer {
                                val p = heroCollapse.value
                                scaleX = 1f - 0.035f * p
                                scaleY = 1f - 0.035f * p
                                alpha = 1f - 0.35f * p
                                translationY = -8.dp.toPx() * p
                                transformOrigin = TransformOrigin(0.5f, 0f)
                            }
                            .padding(horizontal = QzSpacing.Page),
                    ) {
                        Spacer(Modifier.height(4.dp))
                        BalanceCard(
                            netCents = net.net,
                            monthPrefix = monthPrefix,
                            isCurrentMonth = isCurrentMonth,
                            month = month,
                            expense = totals.expense,
                            income = totals.income,
                            onExpenseClick = { openMonthDetail("expense") },
                            onIncomeClick = { openMonthDetail("income") },
                        )
                        Spacer(Modifier.height(QzSpacing.CardGap))
                        BudgetRemainingCard(budget = budget, overBudget = overBudget, onClick = onOpenBudget)
                        Spacer(Modifier.height(QzSpacing.CardGap))
                        QuickActions(onAdd = onAdd, onOpenBudget = onOpenBudget)
                    }
                }
                item(key = "listHead") { listHead(true, true, null) }
                item(key = "chips") { chips(false) }
                if (searchOpen && !keywordActive && recentSearches.isNotEmpty()) {
                    item(key = "recent") {
                        RecentSearchesCard(
                            terms = recentSearches,
                            onPick = { filter = filter.copy(keyword = it) },
                            onClearAll = onClearRecentSearches,
                            modifier = Modifier.padding(horizontal = QzSpacing.Page).padding(top = 8.dp),
                        )
                    }
                }
                if (keywordActive) {
                    if (searchSections.isEmpty()) {
                        item(key = "empty-search") { emptyItem() }
                    } else {
                        searchResultItems(
                            sections = searchSections,
                            keyword = debouncedKeyword,
                            categoriesById = categoriesById,
                            accountsById = accountsById,
                            onEdit = onEdit,
                            adjustmentsByTx = adjustmentsByTx,
                            horizontalPadding = QzSpacing.Page,
                            keyPrefix = "search",
                        )
                    }
                } else if (groups.isEmpty()) {
                    item(key = "empty") { emptyItem() }
                } else if (calendarView && !searchAllMonths) {
                    item(key = "calendar") {
                        Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                            BillCalendar(
                                month = month,
                                groups = calendarGroups,
                                selectedDate = activeDate,
                                today = today,
                                onSelectDate = { selectedDate = it },
                                onMonthChange = { next ->
                                    if (next <= currentMonthKey) {
                                        onMonthChange(next)
                                        selectedDate = null
                                    }
                                },
                            )
                            Spacer(Modifier.height(8.dp))
                            // 选日期时当日流水卡片淡入 + 轻上移切换
                            AnimatedContent(
                                targetState = activeDate,
                                transitionSpec = {
                                    (fadeIn(tween(220, easing = QzEasing.ExpoOut)) +
                                        slideInVertically(tween(260, easing = QzEasing.ExpoOut)) { it / 16 }) togetherWith fadeOut(tween(120))
                                },
                                label = "calendar-day-card",
                            ) { dayIso ->
                                val activeGroup = calendarGroups.firstOrNull { it.date == dayIso }
                                if (activeGroup != null) {
                                    DayCard(
                                        group = activeGroup,
                                        categoriesById = categoriesById,
                                        accountsById = accountsById,
                                        onEdit = onEdit,
                                        onDelete = { tx -> deleteWithMotion(tx) },
                                        onShowDetail = { type, d -> openDayDetail(type, d) },
                                        keyword = debouncedKeyword,
                                        highlightTxIds = recentTxIds,
                                        swipeState = swipeActions,
                                        adjustmentsByTx = adjustmentsByTx,
                                        onLinkRefund = { refundPickerFor = it },
                                        onUnlinkRefund = { tx -> onUnlinkRefund(tx.id) },
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                } else {
                                    EmptyHint(emoji = "🍃", title = "这天没有账单", hint = "点其他日期看看，或切换回列表。")
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(groups, key = { _, group -> group.date }) { idx, group ->
                        StaggerIn(
                            index = idx,
                            seen = seenDayCards,
                            itemKey = group.date,
                            modifier = Modifier.animateItem(
                                fadeInSpec = ItemFadeSpec,
                                placementSpec = ItemPlacementSpec,
                                fadeOutSpec = ItemFadeSpec,
                            ),
                        ) {
                            DayCard(
                                group = group,
                                categoriesById = categoriesById,
                                accountsById = accountsById,
                                onEdit = onEdit,
                                onDelete = { tx -> deleteWithMotion(tx) },
                                onShowDetail = { type, date -> openDayDetail(type, date) },
                                keyword = debouncedKeyword,
                                highlightTxIds = recentTxIds,
                                swipeState = swipeActions,
                                adjustmentsByTx = adjustmentsByTx,
                                onLinkRefund = { refundPickerFor = it },
                                onUnlinkRefund = { tx -> onUnlinkRefund(tx.id) },
                                modifier = Modifier.padding(horizontal = QzSpacing.Page, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            HomeHeader(
                profileName = profileName,
                profileAvatar = profileAvatar,
                searchOpen = searchOpen,
                keyword = filter.keyword,
                onKeywordChange = { filter = filter.copy(keyword = it.take(30)) },
                onEditProfile = onEditProfile,
                onToggleSearch = {
                    if (searchOpen) filter = filter.copy(keyword = "")
                    searchOpen = !searchOpen
                },
                scrollState = listState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
            )
            }
        }
    }

    if (filterOpen) {
        FilterSheet(
            data = data,
            initial = filter,
            onClose = { filterOpen = false },
            onApply = { next ->
                filter = next
                if (next.keyword.isNotBlank()) searchOpen = true
                filterOpen = false
            },
        )
    }

    val currentDetail = detail
    if (currentDetail != null) {
        TypeTransactionsSheet(
            title = currentDetail.title,
            subtitle = currentDetail.subtitle,
            transactions = currentDetail.transactions,
            data = data,
            onEdit = { tx ->
                detail = null
                onEdit(tx)
            },
            onDismiss = { detail = null },
            adjustmentsByTx = adjustmentsByTx,
        )
    }
    refundPickerFor?.let { expense ->
        RefundPickerDialog(
            expense = expense,
            data = data,
            onDismiss = { refundPickerFor = null },
            onPick = { incomes ->
                incomes.forEach { income -> onLinkRefund(expense.id, income.id) }
                refundPickerFor = null
            },
        )
    }
}

/** 平板首页贯穿全宽的顶栏：钱包 logo + 常驻搜索 + 月份导航 + 头像（对齐原版 Tablet 顶栏） */
@Composable
private fun TabletHomeTopBar(
    profileName: String,
    profileAvatar: String,
    month: String,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onEditProfile: () -> Unit,
) {
    val c = Qz.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QzSpacing.Page, vertical = 6.dp)
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 应用图标（原版平板顶栏品牌位：直接显示 App 启动图标，圆角与桌面图标一致）
        Image(
            painter = painterResource(R.mipmap.ic_launcher_background),
            contentDescription = "青账",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text("青账", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(20.dp))
        // 常驻搜索框：平板超宽屏下限制最大宽度（520dp），避免搜索条被拉得过长，月份与头像仍靠右对齐
        Box(Modifier.weight(1f)) {
            AppleSearchField(
                value = keyword,
                onValueChange = onKeywordChange,
                onClear = { onKeywordChange("") },
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                height = 40.dp,
            )
        }
        Spacer(Modifier.width(14.dp))
        MonthNavigator(
            month = month,
            canGoNext = canGoNext,
            onPrev = onPrev,
            onNext = onNext,
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.hapticClick(onClick = onEditProfile)) {
            ProfileAvatar(
                name = profileName,
                avatarPath = profileAvatar.ifBlank { null },
                size = 40.dp,
                bg = if (c.dark) c.surface else Color(0xFF1C1C1E),
                fontSize = 15,
            )
        }
    }
}

/** 平板左栏顶部"财务概览 / 经营总览"标题区（对齐原版 Tablet 首页） */
@Composable
private fun TabletOverviewTitle(month: String, txCount: Int) {
    val c = Qz.colors
    Column {
        Text("财务概览", color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text("经营总览", color = c.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            "${Dates.monthLabel(month)} · 共 $txCount 笔流水",
            color = c.ink3,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun FilterSummaryChip(text: String, onRemove: () -> Unit) {
    val c = Qz.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(AppleStyle.field(c.dark))
            .hapticClick(onClick = onRemove)
            .heightIn(min = QzSpacing.MinTouch - 2.dp)
            .padding(start = 12.dp, end = 9.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = AppleStyle.ink(c.dark), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.width(3.dp))
        Icon(Icons.Rounded.Close, contentDescription = "移除筛选", tint = c.ink2, modifier = Modifier.size(12.dp))
    }
}

/** 顶栏滚动渐变刷缓存：滚动每帧只更新 alpha，geometry/颜色不变时复用同一个 Brush，避免每帧新建渐变与色标数组 */
private class HeaderGradientCache {
    private var color: Color? = null
    private var top = Float.NaN
    private var height = Float.NaN
    private var cached: Brush? = null
    fun get(color: Color, top: Float, height: Float): Brush {
        val b = cached
        if (b != null && color == this.color && top == this.top && height == this.height) return b
        val created = Brush.verticalGradient(
            colorStops = arrayOf(0f to color, 0.88f to color, 1f to Color.Transparent),
            startY = -top,
            endY = height,
        )
        this.color = color
        this.top = top
        this.height = height
        cached = created
        return created
    }
}

@Composable
private fun HomeHeader(
    profileName: String,
    profileAvatar: String,
    searchOpen: Boolean,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onEditProfile: () -> Unit,
    onToggleSearch: () -> Unit,
    scrollState: LazyListState?,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val pageBg = Qz.pageBg
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.getTop(density).toFloat()
    val headerGradient = remember { HeaderGradientCache() }
    // 与 WebView v233 的 --nav-progress 对齐：列表上滑 72dp 内平滑过渡，吸顶头部收紧并淡入底色
    val progress = remember(scrollState, density) {
        derivedStateOf {
            val state = scrollState ?: return@derivedStateOf 0f
            val raw = if (state.firstVisibleItemIndex > 0) 1f
            else (state.firstVisibleItemScrollOffset / with(density) { 72.dp.toPx() }).coerceIn(0f, 1f)
            raw * raw * (3f - 2f * raw)
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val p = progress.value
                if (p > 0f) {
                    val tail = 20.dp.toPx()
                    val top = statusBarTop
                    val end = size.height + tail
                    // 底色向上盖住状态栏区域，避免滚动后状态栏下出现环境光与平色的接缝
                    drawRect(
                        brush = headerGradient.get(pageBg, top, end),
                        topLeft = Offset(0f, -top),
                        size = Size(size.width, end + top),
                        alpha = p,
                    )
                    // 顶部栏底部细分隔线随滚动淡入
                    if (p > 0.02f) {
                        drawRect(
                            color = c.line.copy(alpha = 0.8f * p),
                            topLeft = Offset(0f, size.height - 1f),
                            size = Size(size.width, 1.dp.toPx()),
                        )
                    }
                }
            }
            .pointerInput(scrollState) {
                // 头部覆盖在列表上：吞掉落在文字区的点击避免误触底下流水，纵向拖动则转交列表滚动
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    scrollState?.dispatchRawDelta(-dragAmount)
                }
            }
            .padding(start = 20.dp, end = 20.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.hapticClick(onClick = onEditProfile)) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val s = 1f - 0.14f * progress.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                },
            ) {
                Box(
                    modifier = Modifier
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = Color(0x2620211F),
                            spotColor = Color(0x3320211F),
                        ),
                ) {
                    ProfileAvatar(
                        name = profileName,
                        avatarPath = profileAvatar.ifBlank { null },
                        size = 52.dp,
                        bg = if (c.dark) c.surface else Color(0xFF1C1C1E),
                        fontSize = 19,
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34C759))
                        .border(2.dp, pageBg, CircleShape),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (searchOpen) {
            AppleSearchField(
                value = keyword,
                onValueChange = onKeywordChange,
                onClear = { if (keyword.isBlank()) onToggleSearch() else onKeywordChange("") },
                modifier = Modifier.weight(1f),
                height = 40.dp,
            )
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    profileName,
                    color = c.ink,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        val p = progress.value
                        translationY = -7.dp.toPx() * p
                        val s = 1f - 0.23f * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
                )
                Text(
                    Dates.timeGreeting(),
                    color = c.ink3,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.graphicsLayer {
                        val p = progress.value
                        alpha = (1f - 1.35f * p).coerceIn(0f, 1f)
                        translationY = -3.dp.toPx() * p
                    },
                )
            }
            CircleIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "搜索账单",
                onClick = onToggleSearch,
                size = 42.dp,
                iconSize = 20.dp,
            )
        }
    }
}

@Composable
private fun BalanceCard(
    netCents: Long,
    monthPrefix: String,
    isCurrentMonth: Boolean,
    month: String,
    expense: Long,
    income: Long,
    onExpenseClick: () -> Unit,
    onIncomeClick: () -> Unit,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val expenseInk = if (c.dark) Color(0xFFE9974E) else Color(0xFFD97428)
    // 苹果风纯白大圆角卡（浅色 / 深色同一结构，无光晕、无装饰环）
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface),
    ) {
        Column(
            Modifier.padding(
                horizontal = QzSpacing.CardPadding,
                vertical = if (LocalWideLayout.current) 14.dp else 12.dp,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isCurrentMonth) "本月总资产" else "总资产", color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (isCurrentMonth) "截至今日" else "截至 ${Dates.shortDate(Dates.monthEndISO(month))}",
                    color = c.ink3,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(2.dp))
            HeroMoney(
                cents = netCents,
                modifier = Modifier.fillMaxWidth(),
                color = c.ink,
                fontSize = if (LocalWideLayout.current) 26 else 28,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .hapticClick(onClick = onExpenseClick),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${monthPrefix}支出", color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = c.ink.copy(alpha = 0.35f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "¥ " + Money.formatCents(expense),
                        color = expenseInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(Modifier.width(1.dp).height(22.dp).background(if (c.dark) c.line else Color(0xFFE5E5EA)))
                Spacer(Modifier.width(14.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .hapticClick(onClick = onIncomeClick),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${monthPrefix}收入", color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = c.ink.copy(alpha = 0.35f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "¥ " + Money.formatCents(income),
                        color = c.income,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** 预算剩余卡片：独立于总资产卡片，放在其下方，浅/深色均用表面色卡片呈现 */
private val BudgetCardLine = TextStyle(
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
private fun BudgetRemainingCard(budget: LedgerMath.BudgetOverview, overBudget: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    val shape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (LocalWideLayout.current) QzSpacing.CardRadius else 20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, shape))
            .hapticClick(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (budget.hasTotal) {
            Column {
                Text(
                    if (overBudget) "预算已超" else "预算剩余",
                    color = c.ink3,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    style = BudgetCardLine,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    "¥" + Money.formatCents(if (overBudget) budget.spentTotal - budget.totalBudget else budget.remaining).removeSuffix(".00"),
                    color = if (overBudget) c.danger else c.ink,
                    fontSize = 17.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    style = BudgetCardLine,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BudgetProgress(ratio = budget.ratio, over = overBudget, height = 4.dp)
                Spacer(Modifier.height(3.dp))
                Text(
                    "已用 ¥${Money.formatCents(budget.spentTotal).removeSuffix(".00")} / 预算 ¥${Money.formatCents(budget.totalBudget).removeSuffix(".00")}",
                    color = c.ink3,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = BudgetCardLine,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(17.dp))
        } else {
            Text(
                "设置本月预算",
                color = c.ink,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                style = BudgetCardLine,
            )
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
fun BudgetProgress(ratio: Float, over: Boolean, height: androidx.compose.ui.unit.Dp = 6.dp, track: Color = Qz.colors.line) {
    val c = Qz.colors
    val motion = LocalMotionEnabled.current
    val clamped = ratio.coerceIn(0f, 1f)
    val grown = rememberGrowFraction(clamped)
    // 正常 → 接近上限（>=80%）→ 超支：绿 → 黄 → 红平滑过渡
    val targetColor = when {
        ratio > 1f -> c.danger
        ratio >= 0.8f -> if (c.dark) Color(0xFFF2C14E) else Color(0xFFE9A23B)
        else -> c.limeStrong
    }
    val barColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween<Color>(360, easing = QzMotion.EaseStandard).respectMotion(motion),
        label = "budget-bar-color",
    )
    // 超支瞬间只脉冲提醒一次（轻微放大 + 闪一下），不持续闪烁
    val pulse = remember { Animatable(0f) }
    val overHaptic = rememberQzHaptic()
    var wasOver by remember { mutableStateOf(over) }
    LaunchedEffect(over) {
        if (over && !wasOver) {
            overHaptic(QzHaptic.Warning)
            if (motion) {
                pulse.snapTo(1f)
                pulse.animateTo(0f, tween(640, easing = QzMotion.EaseEmphasized))
            }
        }
        wasOver = over
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                val p = pulse.value
                scaleX = 1f + 0.015f * p
                scaleY = 1f + 0.55f * p
            }
            .clip(RoundedCornerShape(50))
            .background(track)
            .semantics { contentDescription = "预算进度，已用 ${(clamped * 100).roundToInt()}%" },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .graphicsLayer {
                    // 生长动画只改图层 scaleX，不重组、不逐帧重新布局
                    scaleX = grown.value
                    alpha = 1f - 0.35f * pulse.value
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .clip(RoundedCornerShape(50))
                .background(barColor),
        )
    }
}

@Composable
private fun QuickActions(onAdd: (String) -> Unit, onOpenBudget: () -> Unit) {
    val c = Qz.colors
    val items: List<Triple<String, String, ImageVector>> = listOf(
        Triple("expense", "记支出", Icons.Rounded.NorthEast),
        Triple("income", "记收入", Icons.Rounded.SouthWest),
        Triple("transfer", "转账", Icons.Rounded.SwapVert),
        Triple("budget", "预算", Icons.Rounded.TrackChanges),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        items.forEachIndexed { index, (id, label, icon) ->
            val primary = index == 0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .hapticClick { if (id == "budget") onOpenBudget() else onAdd(id) }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .then(
                            if (c.dark) Modifier
                            else Modifier.shadow(
                                elevation = if (primary) 4.dp else 1.dp,
                                shape = CircleShape,
                                ambientColor = Color(0x1420211F),
                                spotColor = Color(0x1F20211F),
                            ),
                        )
                        .clip(CircleShape)
                        .background(if (primary) (if (c.dark) c.lime else QzFixed.LimeInk) else c.surface)
                        .then(if (primary || c.dark) Modifier else Modifier.border(1.dp, c.line, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = label,
                        tint = if (primary) (if (c.dark) QzFixed.LimeInk else QzFixed.Lime) else c.ink,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(label, color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun MonthNavigator(month: String, canGoNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircleIconButton(
            icon = Icons.Rounded.ChevronLeft,
            contentDescription = "上个月",
            onClick = onPrev,
            size = 34.dp,
            iconSize = 17.dp,
            minTouchSize = 48.dp,
            bg = if (c.dark) c.surface else Color.Transparent,
            tint = c.ink,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${month.substring(5, 7).toInt()}月", color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text(month.substring(0, 4), color = c.ink3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 1.dp))
            }
        }
        CircleIconButton(
            icon = Icons.Rounded.ChevronRight,
            contentDescription = "下个月",
            onClick = onNext,
            enabled = canGoNext,
            size = 34.dp,
            iconSize = 17.dp,
            minTouchSize = 48.dp,
            bg = if (c.dark) c.surface else Color.Transparent,
            tint = if (canGoNext) c.ink else c.ink3.copy(alpha = 0.35f),
        )
    }
}

@Composable
fun DayCard(
    group: LedgerMath.DayGroup,
    categoriesById: Map<String, Category>,
    accountsById: Map<String, Account>,
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit = {},
    onShowDetail: (String, String) -> Unit = { _, _ -> },
    keyword: String = "",
    highlightTxIds: Set<String> = emptySet(),
    swipeState: SwipeActionsState? = null,
    adjustmentsByTx: Map<String, List<Adjustment>> = emptyMap(),
    onLinkRefund: ((Transaction) -> Unit)? = null,
    onUnlinkRefund: ((Transaction) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onMenuLifted: (Boolean) -> Unit = {},
) {
    val c = Qz.colors
    val relative = Dates.relativeDayLabel(group.date)
    val isRelative = relative != Dates.shortDate(group.date)
    val cardRadius = QzSpacing.cardRadius
    val shape = remember(cardRadius) { RoundedCornerShape(cardRadius) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 背景直接按圆角形状绘制即可（子项都在圆角内），省掉外层 clip 图层
            .background(c.surface, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(relative, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isRelative) "${Dates.shortDate(group.date)} · ${Dates.weekdayOf(group.date)}" else Dates.weekdayOf(group.date),
                    color = c.ink3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 1.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (group.expense > 0) {
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).hapticClick { onShowDetail("expense", group.date) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("支", color = c.ink3, fontSize = 10.sp, modifier = Modifier.padding(end = 3.dp))
                    AnimatedMoney(
                        cents = group.expense,
                        style = TextStyle(color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(vertical = 3.dp),
                        symbol = false,
                    )
                }
            }
            if (group.income > 0) {
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).hapticClick { onShowDetail("income", group.date) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("收", color = c.ink3, fontSize = 10.sp, modifier = Modifier.padding(end = 3.dp))
                    AnimatedMoney(
                        cents = group.income,
                        style = TextStyle(color = c.income, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(vertical = 3.dp),
                        symbol = false,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.75f)))
        Spacer(Modifier.height(2.dp))
        // 退场动画：已删除的流水短暂保留，原位播放「淡出 + 左滑 + 高度收起」，再从列表移除
        val displayTxs = remember {
            mutableStateListOf<Transaction>().apply { addAll(group.transactions) }
        }
        val incomingIds = remember(group.transactions) {
            HashSet<String>(group.transactions.size * 2).apply {
                for (t in group.transactions) add(t.id)
            }
        }
        LaunchedEffect(group.transactions) {
            val incoming = group.transactions
            // 保持原有顺序：被删的行留在原位置播放退场，不跳到卡片末尾
            val gone = displayTxs.filter { it.id !in incomingIds }
            if (gone.isNotEmpty() || incoming.size != displayTxs.size) {
                val ordered = ArrayList<Transaction>(incoming.size + gone.size)
                ordered.addAll(incoming)
                for (g in gone) {
                    val oldIdx = displayTxs.indexOfFirst { it.id == g.id }
                    var insertAt = 0
                    for (j in 0 until oldIdx) if (displayTxs[j].id in incomingIds) insertAt++
                    ordered.add(insertAt.coerceIn(0, ordered.size), g)
                }
                var same = ordered.size == displayTxs.size
                if (same) {
                    for (i in ordered.indices) if (ordered[i] != displayTxs[i]) { same = false; break }
                }
                if (!same) {
                    displayTxs.clear()
                    displayTxs.addAll(ordered)
                }
            }
            if (gone.isNotEmpty()) {
                delay(260)
                displayTxs.removeAll { it.id !in incomingIds }
            }
        }
        displayTxs.forEachIndexed { index, tx ->
            val present = tx.id in incomingIds
            val primaryCategoryId = tx.splits?.firstOrNull()?.categoryId ?: tx.categoryId
            val category = primaryCategoryId?.let { categoriesById[it] }
            key(tx.id) {
                AnimatedVisibility(
                    visible = present,
                    enter = fadeIn(tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard)) +
                        slideInHorizontally(tween(240, easing = QzMotion.EaseEmphasized)) { it / 5 },
                    exit = fadeOut(tween(120)) +
                        slideOutHorizontally(tween(190, easing = QzMotion.EaseStandard)) { -it / 4 } +
                        shrinkVertically(tween(240, easing = QzMotion.EaseStandard), shrinkTowards = Alignment.Top),
                ) {
                    TransactionRow(
                        tx = tx,
                        category = category,
                        accountsById = accountsById,
                        onClick = { onEdit(tx) },
                        onDelete = { onDelete(tx) },
                        keyword = keyword,
                        highlight = tx.id in highlightTxIds,
                        swipeState = swipeState,
                        onMenuLifted = onMenuLifted,
                        adjustments = adjustmentsByTx[tx.id].orEmpty(),
                        onLinkRefund = onLinkRefund?.let { cb -> { cb(tx) } },
                        onUnlinkRefund = onUnlinkRefund?.let { cb -> { cb(tx) } },
                    )
                }
            }
            if (index != displayTxs.lastIndex && present) {
                Box(Modifier.fillMaxWidth().padding(start = 54.dp).height(1.dp).background(c.line.copy(alpha = 0.75f)))
            }
        }
    }
}

/** 把搜索命中的片段高亮：命中词换成荧光色并加粗，其余保持原文 */
internal fun highlightMatches(text: String, keyword: String, hl: Color): AnnotatedString {
    val kw = keyword.trim()
    if (kw.isEmpty()) return AnnotatedString(text)
    val lower = text.lowercase()
    val k = kw.lowercase()
    return buildAnnotatedString {
        var start = 0
        while (true) {
            val i = lower.indexOf(k, start)
            if (i < 0) {
                append(text.substring(start))
                break
            }
            append(text.substring(start, i))
            withStyle(SpanStyle(color = hl, fontWeight = FontWeight.Bold)) {
                append(text.substring(i, i + k.length))
            }
            start = i + k.length
        }
    }
}

@Composable
fun TransactionRow(
    tx: Transaction,
    category: Category?,
    accountsById: Map<String, Account>,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    keyword: String = "",
    highlight: Boolean = false,
    swipeState: SwipeActionsState? = null,
    onMenuLifted: (Boolean) -> Unit = {},
    adjustments: List<Adjustment> = emptyList(),
    onLinkRefund: (() -> Unit)? = null,
    onUnlinkRefund: (() -> Unit)? = null,
) {
    val c = Qz.colors
    val isTransfer = tx.type == "transfer"
    val linkedRefunds = remember(adjustments) { RefundMerge.linkedRefunds(adjustments) }
    val adjustBadge = remember(adjustments) { RefundMerge.adjustBadge(adjustments) }
    val adjustSummary = remember(tx, adjustments) { RefundMerge.adjustSummaryText(tx, adjustments) }
    val title = if (isTransfer) "转账" else category?.name ?: "未分类"
    val from = accountsById[tx.accountId]?.name
    val to = tx.toAccountId?.let { accountsById[it]?.name }
    val subtitle = buildString {
        if (isTransfer) append(from ?: "").append(" → ").append(to ?: "") else append(from ?: "")
        if (tx.note.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(tx.note)
        }
        if (adjustSummary.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(adjustSummary)
        }
        if (tx.splits != null && tx.splits.size > 1) {
            if (isNotEmpty()) append(" · ")
            append("分 ${tx.splits.size} 类")
        }
    }
    // 搜索命中高亮串按（文本, 关键词, 主题）缓存：滚动重组时不重复构建 AnnotatedString
    val hl = AppleStyle.highlight(c.dark)
    val titleText = remember(title, keyword, hl) { highlightMatches(title, keyword, hl) }
    val subtitleText = remember(subtitle, keyword, hl) { highlightMatches(subtitle, keyword, hl) }
    // 退款/报销冲减后按净额展示（已到账部分等额冲减，未到账保持原额）
    val displayAmount = if (tx.type == "expense") LedgerMath.netAmount(tx, adjustments) else tx.amount
    val (rawAmount, amountColor) = when (tx.type) {
        "income" -> Money.signedIncome(displayAmount) to c.income
        "expense" -> Money.signedExpense(displayAmount) to c.ink
        else -> "¥" + Money.formatCents(displayAmount) to c.ink2
    }
    val amountText = remember(rawAmount, keyword, hl) { highlightMatches(rawAmount, keyword, hl) }
    // 新保存 / 撤销恢复：滑入 + 短暂高亮（约 1.5s 淡出）
    val enter = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(highlight) {
        if (highlight) {
            enter.snapTo(1f)
            enter.animateTo(0f, tween(300, easing = QzMotion.EaseEmphasized))
            glow.snapTo(1f)
            glow.animateTo(0f, tween(1100, delayMillis = 350, easing = QzMotion.EaseStandard))
        } else {
            // 常态不写快照（值本就为 0 时也跳过 snapTo）
            if (enter.value != 0f) enter.snapTo(0f)
            if (glow.value != 0f) glow.snapTo(0f)
        }
    }
    // 共享元素来源：图标 / 名称 / 金额在窗口中的位置，打开编辑弹层时从卡片位置过渡。
    // 只缓存节点坐标引用（普通字段），滚动时不分配矩形、不写快照，真正取矩形延后到点击那一刻
    val hero = LocalSharedHero.current
    val anchors = remember { HeroAnchors() }
    var menu by remember { mutableStateOf(false) }
    // 按压回弹 / 长按抬起：只在真正按下、打开菜单时才用行级 scope 启动弹簧，静止时零常驻动画协程
    val scope = rememberCoroutineScope()
    val motion = LocalMotionEnabled.current
    val press = rememberRowPressState(scope)
    val lift = remember { Animatable(0f) }
    // 只有真正弹出长按菜单时才通知父级（此前每行都常驻一个 LaunchedEffect，即便默认空实现）
    if (menu) {
        DisposableEffect(Unit) {
            onMenuLifted(true)
            onDispose { onMenuLifted(false) }
        }
    }
    fun openMenu() {
        menu = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motion) lift.animateTo(1f, QzMotion.SpringMicro) else lift.snapTo(1f)
        }
    }
    fun closeMenu() {
        if (!menu) return
        menu = false
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motion) lift.animateTo(0f, QzMotion.SpringMicro) else lift.snapTo(0f)
        }
    }
    fun captureHero() {
        hero.capture(anchors.read())
    }
    val body: @Composable () -> Unit = {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (menu) 5f else 0f)
                    .graphicsLayer {
                        // 同一图层合并「按压缩放 + 长按抬起 + 入场滑入」：只重绘不重排
                        val l = lift.value
                        val p = press.progress.value
                        val sc = (1f - (1f - QzMotion.PressScale) * p) * (1f + 0.03f * l)
                        scaleX = sc
                        scaleY = sc
                        val e = enter.value
                        translationX = e * 26.dp.toPx()
                        translationY = -2.dp.toPx() * l
                        alpha = 1f - 0.45f * e
                        shadowElevation = 14.dp.toPx() * l
                        shape = RoundedCornerShape(16.dp)
                        clip = false
                    }
                    .drawBehind {
                        val a = glow.value
                        if (a > 0.01f) {
                            drawRoundRect(
                                color = c.limeSoft.copy(alpha = 0.95f * a),
                                cornerRadius = CornerRadius(14.dp.toPx()),
                            )
                        }
                        // 长按菜单打开时轻微加深背景，衬托抬起的卡片
                        if (menu) {
                            drawRoundRect(
                                color = c.surface,
                                cornerRadius = CornerRadius(14.dp.toPx()),
                            )
                        }
                    }
                    .qzRowPress(
                        state = press,
                        onClick = {
                            // 有行处于滑动展开状态时，点任意行只收起，不进入编辑
                            if (swipeState?.openId != null) {
                                swipeState?.close()
                            } else {
                                captureHero()
                                onClick()
                            }
                        },
                        onLongClick = if (onDelete != null) {
                            { if (swipeState?.openId != null) swipeState?.close() else openMenu() }
                        } else null,
                    )
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isTransfer) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(c.surface2)
                            .heroAnchor(anchors.icon),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp)) }
                } else {
                    MonogramBadge(
                        label = category?.name ?: "未",
                        modifier = Modifier.heroAnchor(anchors.icon),
                        size = 36.dp,
                        fontSize = 15,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            titleText,
                            color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).heroAnchor(anchors.name),
                        )
                        if (adjustBadge.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                adjustBadge,
                                color = hl,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(c.limeSoft)
                                    .padding(horizontal = 3.5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitleText,
                            color = c.ink3, fontSize = 11.5.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        amountText,
                        color = amountColor, fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.heroAnchor(anchors.amount),
                    )
                }
            }
            // 长按操作菜单：编辑 / 删除（震动在 qzRowPress 内触发一次）
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { closeMenu() },
                containerColor = c.sheet,
            ) {
                DropdownMenuItem(
                    text = { Text("编辑", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        closeMenu()
                        captureHero()
                        onClick()
                    },
                )
                if (onLinkRefund != null && tx.type == "expense" && RefundMerge.refundableRemaining(tx, adjustments) > 0) {
                    DropdownMenuItem(
                        text = { Text(if (linkedRefunds.isEmpty()) "关联退款" else "再关联退款", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_undo),
                                contentDescription = null,
                                tint = c.ink2,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            closeMenu()
                            onLinkRefund()
                        },
                    )
                }
                if (onUnlinkRefund != null && linkedRefunds.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text("取消关联退款", color = c.danger, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_undo),
                                contentDescription = null,
                                tint = c.danger,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            closeMenu()
                            onUnlinkRefund()
                        },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text("删除", color = c.danger, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            closeMenu()
                            onDelete()
                        },
                    )
                }
            }
        }
    }
    if (swipeState != null && onDelete != null) {
        SwipeActionRow(
            id = tx.id,
            state = swipeState,
            onEdit = {
                captureHero()
                onClick()
            },
            onDelete = onDelete,
        ) {
            body()
        }
    } else {
        body()
    }
}
