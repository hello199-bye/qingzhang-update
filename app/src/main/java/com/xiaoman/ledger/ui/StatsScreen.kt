package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.key
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.AnnualReport
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Insight
import com.xiaoman.ledger.domain.InsightEngine
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.MonthlyReport
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

internal data class StatsDetail(
    val title: String,
    val subtitle: String,
    val transactions: List<Transaction>,
)

internal val PERIODS = listOf("day" to "今日", "week" to "周", "month" to "月", "year" to "年")

@Composable
fun StatsScreen(
    data: LedgerData,
    month: String,
    onMonthChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (Transaction) -> Unit = {},
    onOpenInsights: (String) -> Unit = {},
    onOpenReport: (String) -> Unit = {},
    onOpenAnnual: (Int) -> Unit = {},
    onAdd: (String) -> Unit = {},
) {
    val c = Qz.colors
    val pageBg = Qz.pageBg
    var shareMonth by remember { mutableStateOf<String?>(null) }
    val today = Dates.todayISO()
    val currentMonthKey = Dates.currentMonth()
    val currentYear = Dates.yearOf(today)
    var period by rememberSaveable { mutableStateOf("month") }
    var flowType by rememberSaveable { mutableStateOf("expense") }
    var year by rememberSaveable { mutableStateOf(Dates.yearOf(month)) }
    var detail by remember { mutableStateOf<StatsDetail?>(null) }
    // 排行行首次出现做 stagger 入场；维度 / 月份 / 年份 / 收支切换后重播
    val seenRankRows = remember(period, month, year, flowType) { mutableSetOf<String>() }

    val weekStart = remember(today) { weekStartISO(today) }
    val weekEnd = remember(weekStart) { Dates.addDaysISO(weekStart, 6) }
    val periodTx = remember(data.transactions, period, month, year, today, weekStart) {
        when (period) {
            "day" -> data.transactions.filter { it.date == today }
            "week" -> data.transactions.filter { it.date >= weekStart && it.date <= weekEnd }
            "year" -> data.transactions.filter { Dates.yearOf(it.date) == year }
            else -> LedgerMath.monthTransactions(data.transactions, month)
        }
    }
    val totals = remember(periodTx, data.adjustments) { LedgerMath.sumTotals(periodTx, data.adjustments) }
    val expenseCount = remember(periodTx) { periodTx.count { it.type == "expense" } }
    val incomeCount = remember(periodTx) { periodTx.count { it.type == "income" } }
    val breakdown = remember(data, periodTx, flowType) {
        LedgerMath.categoryBreakdown(periodTx, data.categories, flowType, data.adjustments)
    }
    val monthlyReport: MonthlyReport? = remember(data, month, period) {
        if (period == "month") InsightEngine.monthly(data, month, today) else null
    }
    val annualReport: AnnualReport? = remember(data, year, period) {
        if (period == "year") InsightEngine.annual(data, year, today) else null
    }
    val periodTag = when (period) {
        "day" -> "今日"
        "week" -> "本周"
        "year" -> "${year}年"
        else -> Dates.monthLabel(month)
    }
    val detailTag = when (period) {
        "day" -> "今日"
        "week" -> "本周"
        "year" -> "${year}年"
        else -> Dates.monthShortLabel(month)
    }
    val isCurrentMonth = month == currentMonthKey
    val prevMonthTotals = remember(data, month) { LedgerMath.monthTotals(data, Dates.addMonths(month, -1)) }
    val monthNetPoints = remember(data, month) { monthCumulativeNet(data, month) }
    val monthActivity = remember(data, month) { buildMonthActivity(data, month) }
    val monthBudget = remember(data, month) { LedgerMath.budgetOverview(data, month) }
    val adjByTx = remember(data.adjustments) { LedgerMath.groupAdjustments(data.adjustments) }

    fun openDetail(type: String) {
        val list = periodTx.filter { it.type == type }.sortedByDescending { it.date + it.createdAt }
        // 与统计口径一致：支出按冲减退款/报销后的净额合计
        val netSum = list.sumOf { tx ->
            if (tx.type == "expense") LedgerMath.netAmount(tx, adjByTx[tx.id].orEmpty()) else tx.amount
        }
        detail = StatsDetail(
            title = "${detailTag}${if (type == "expense") "支出" else "收入"}明细",
            subtitle = "${periodTag} · 共 ${list.size} 笔 · 合计 ¥${Money.formatCents(netSum)}",
            transactions = list,
        )
    }

    val wide = LocalWideLayout.current

    // 各卡片内容（不含外层间距）：手机竖排与平板双栏共用同一份内容，只在容器层决定尺寸与间距
    val heroBlock: @Composable (Modifier) -> Unit = { m ->
        if (period == "month") {
            InsightHeroCard(
                eyebrow = "青账洞察 · 本地分析",
                keyword = monthlyReport?.keyword ?: "稳稳记账",
                headline = monthlyReport?.headline ?: "这个月继续记录每一笔，洞察会更懂你。",
                insights = monthlyReport?.insights ?: emptyList(),
                primaryLabel = "生成月报",
                secondaryLabel = "打开洞察",
                onSecondary = { onOpenInsights(month) },
                onPrimary = { shareMonth = month },
                modifier = m,
            )
        } else {
            InsightHeroCard(
                eyebrow = "青账年度报告 · 本地分析",
                keyword = annualReport?.keyword ?: "年度回顾",
                headline = annualReport?.headline ?: "这一年的账单都在这里，看看年度关键词。",
                insights = annualReport?.insights ?: emptyList(),
                primaryLabel = "生成年报",
                secondaryLabel = "打开年度洞察",
                onSecondary = { onOpenAnnual(year) },
                onPrimary = { onOpenAnnual(year) },
                modifier = m,
            )
        }
    }
    val sumHeroBlock: @Composable () -> Unit = {
        SumHeroCard(
            totals = totals,
            balanceDelta = totals.net - prevMonthTotals.net,
            points = monthNetPoints,
            transactionCount = periodTx.size,
            month = month,
        )
    }
    val activityBlock: @Composable () -> Unit = {
        ActivityCard(activity = monthActivity, transactionCount = periodTx.size)
    }
    val statTilesBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                type = "expense",
                cents = totals.expense,
                count = expenseCount,
                onClick = { openDetail("expense") },
                modifier = Modifier.weight(1f),
            )
            StatTile(
                type = "income",
                cents = totals.income,
                count = incomeCount,
                onClick = { openDetail("income") },
                modifier = Modifier.weight(1f),
            )
        }
    }
    val comboBlock: @Composable () -> Unit = {
        ComboTrendCard(
            month = month,
            isCurrentMonth = isCurrentMonth,
            daysInMonth = Dates.daysInMonth(Dates.yearOf(month), month.substring(5, 7).toIntOrNull() ?: 1),
            today = today,
            totals = totals,
            prevTotals = prevMonthTotals,
            expenseCount = expenseCount,
            incomeCount = incomeCount,
            budget = monthBudget,
            onOpenDetail = { openDetail(it) },
        )
    }
    val trendBlock: @Composable () -> Unit = {
        TitledCard(title = "收支趋势", trailing = {
            val pillLabel = when (period) {
                "day" -> "今日"
                "week" -> "本周"
                else -> "本月"
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.surface2)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(pillLabel, color = c.ink2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }) {
            TrendLineChart(
                data = data,
                period = period,
                month = month,
                today = today,
                weekStart = weekStart,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(c.income, "收入")
                Spacer(Modifier.width(12.dp))
                LegendDot(c.ink, "支出")
                Spacer(Modifier.weight(1f))
                Text(
                    "结余 ${if (totals.net < 0) "−" else ""}¥${Money.formatCents(kotlin.math.abs(totals.net)).removeSuffix(".00")}",
                    color = c.ink2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
    val barsBlock: @Composable () -> Unit = {
        TitledCard(title = "月度收支", trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(c.income, "收入")
                Spacer(Modifier.width(10.dp))
                LegendDot(c.ink, "支出")
            }
        }) {
            MonthlyBars(
                data = data,
                year = if (period == "year") year else Dates.yearOf(month),
                highlightMonth = when (period) {
                    "year" -> if (year == currentYear) currentMonthKey else ""
                    "month" -> month
                    else -> ""
                },
            )
        }
    }
    val annualBlock: @Composable () -> Unit = {
        annualReport?.let { AnnualSummaryCard(report = it) }
    }
    val donutBlock: @Composable () -> Unit = {
        TitledCard(title = "${if (flowType == "expense") "支出" else "收入"}构成", trailing = {
            Segmented(
                options = listOf("expense" to "支出", "income" to "收入"),
                selected = flowType,
                onSelect = { flowType = it },
                modifier = Modifier.width(132.dp),
            )
        }) {
            val totalOfType = breakdown.sumOf { it.amount }
            if (breakdown.isEmpty()) {
                EmptyHint(
                    emoji = if (flowType == "expense") "🍃" else "🌱",
                    tintIndex = 1,
                    title = "这一时段还没有${if (flowType == "expense") "支出" else "收入"}",
                    hint = "记一笔之后，这里会显示分类构成。",
                    actionLabel = "记一笔",
                    onAction = { onAdd(flowType) },
                )
            } else {
                LabeledDonut(
                    slices = breakdown,
                    total = totalOfType,
                    label = if (flowType == "expense") "总支出" else "总收入",
                    caption = "${breakdown.size} 个分类",
                    animKey = "$period-$month-$year-$flowType-${breakdown.size}-${breakdown.firstOrNull()?.amount ?: 0}",
                    onOpen = { openDetail(flowType) },
                    // 平板双栏里卡片更宽更矮：圆环收窄一档，避免构成卡比其它卡高出一大截
                    maxWidth = if (wide) 330.dp else 380.dp,
                )
                Spacer(Modifier.height(8.dp))
                val ranked = breakdown.take(6)
                if (wide) {
                    // 平板：卡片够宽时排行排成两列网格，分类多时也不会把右栏拉得过长
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= 360.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ranked.chunked(2).forEachIndexed { rowIdx, pair ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEachIndexed { colIdx, slice ->
                                            StaggerIn(
                                                index = rowIdx * 2 + colIdx,
                                                seen = seenRankRows,
                                                itemKey = "rank-${slice.name}",
                                                modifier = Modifier.weight(1f),
                                            ) { RankRow(slice) }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ranked.forEachIndexed { idx, slice ->
                                    StaggerIn(
                                        index = idx,
                                        seen = seenRankRows,
                                        itemKey = "rank-${slice.name}",
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { RankRow(slice) }
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ranked.forEachIndexed { idx, slice ->
                            StaggerIn(
                                index = idx,
                                seen = seenRankRows,
                                itemKey = "rank-${slice.name}",
                                modifier = Modifier.fillMaxWidth(),
                            ) { RankRow(slice) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (c.dark) Color(0xFF1A2A40) else Color(0x14007AFF))
                        .hapticClick { openDetail(flowType) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "查看${if (flowType == "expense") "支出" else "收入"}明细  ›",
                        color = c.limeDeep,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    // 手机端：每块自带左右 20dp 内边距，按顺序竖排成 LazyColumn
    val leadBlocks: List<@Composable () -> Unit> = buildList {
        if (period == "month") {
            add { heroBlock(Modifier.padding(horizontal = QzSpacing.Page)) }
            add {
                Column(
                    modifier = Modifier.padding(start = QzSpacing.Page, end = QzSpacing.Page, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sumHeroBlock()
                    activityBlock()
                }
            }
        } else if (period == "year") {
            add { heroBlock(Modifier.padding(horizontal = QzSpacing.Page)) }
        }
        if (period != "month") {
            add { Box(Modifier.padding(horizontal = QzSpacing.Page, vertical = 4.dp)) { statTilesBlock() } }
        }
        if (period == "day" || period == "week") {
            add { Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 8.dp)) { trendBlock() } }
        }
        if (period == "month") {
            add { Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 8.dp)) { comboBlock() } }
        }
    }
    val sideBlocks: List<@Composable () -> Unit> = buildList {
        add { Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 8.dp)) { barsBlock() } }
        if (period == "year" && annualReport != null) {
            add { Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 8.dp)) { annualBlock() } }
        }
        add { Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 8.dp)) { donutBlock() } }
    }

    // 平板端：宽屏容器统一给左右 20dp 外边距、栏间距 12dp、卡片间距 12dp；
    // 月/年把洞察卡提到顶部通栏，其余卡片按左右两栏高度重新分配，让两栏底部尽量齐平
    val wideLeadBlocks: List<@Composable () -> Unit> = when (period) {
        "month" -> buildList {
            // 平板月视图：收支趋势在最上，其下是收支统计与记账活跃（后两张贴栏底）
            add(comboBlock)
            add(sumHeroBlock)
            add(activityBlock)
        }
        "year" -> buildList {
            add(statTilesBlock)
            add(barsBlock)
            if (annualReport != null) add(annualBlock)
        }
        else -> buildList {
            add(statTilesBlock)
            add(trendBlock)
            add(barsBlock)
        }
    }
    val wideSideBlocks: List<@Composable () -> Unit> = when (period) {
        "month" -> buildList {
            add(barsBlock)
            add(donutBlock)
        }
        else -> buildList { add(donutBlock) }
    }

    // 切换时段：列表回到顶部，新内容淡入 + 轻上移
    key(period) {
        val enterAnim = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enterAnim.animateTo(1f, tween(320, easing = QzEasing.ExpoOut)) }
        val listState = rememberDockListState()
        val density = LocalDensity.current
        val overscroll = rememberOverscrollStretch()
        val monthSwipe = rememberMonthSwipeState(
            month = month,
            canGoNext = month < currentMonthKey,
            onMonthChange = onMonthChange,
        )
        // 滚动进度 0..1：标题收缩淡出、吸顶栏底色加深并淡入分隔线
        val collapse = remember(listState, density) {
            androidx.compose.runtime.derivedStateOf {
                val raw = if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / with(density) { 72.dp.toPx() }).coerceIn(0f, 1f)
                raw * raw * (3f - 2f * raw)
            }
        }
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) {
        MonthSwipePeek(monthSwipe, Modifier.matchParentSize())
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxWidth()
                .then(overscroll.modifier())
                .monthSwipe(monthSwipe, enabled = period == "month")
                .graphicsLayer {
                    val f = if (period == "month") monthSwipe.offset else 0f
                    alpha = enterAnim.value * (1f - abs(f) * 0.30f)
                    translationX = f * size.width * 0.55f
                    translationY = (1f - enterAnim.value) * 16.dp.toPx()
                    val s = 1f - 0.03f * abs(f)
                    scaleX = s
                    scaleY = s
                }
                .overscrollVisual(overscroll),
            contentPadding = PaddingValues(bottom = QzSpacing.DockListBottom),
        ) {
            // 标题：上滑时平滑收缩淡出，与吸顶栏衔接
            item(key = "title") {
                Box(
                    Modifier.graphicsLayer {
                        val p = collapse.value
                        val sc = 1f - 0.16f * p
                        scaleX = sc
                        scaleY = sc
                        alpha = 1f - 0.85f * p
                        translationY = -6.dp.toPx() * p
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
                ) { QzTabTitle("统计") }
            }
            // 时间维度 + 日期切换：滚动时吸顶（半透明底 + 轻模糊感 + 分隔线淡入）
            stickyHeader(key = "tabs") {
                val stickyLine = Qz.colors.line
                Column(
                    Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            // 折叠进度在 draw 里读：滚动时只重绘吸顶底，不重组整个时间维度 / 日期切换区
                            val cp = collapse.value
                            // 盖住滚到下面的内容，底部 16dp 渐隐过渡；撑开后底色更实，呈现磨砂玻璃层次
                            val tail = 16.dp.toPx()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(0f to pageBg.copy(alpha = 0.86f + 0.14f * cp), 0.86f to pageBg.copy(alpha = 0.86f + 0.14f * cp), 1f to Color.Transparent),
                                    startY = 0f,
                                    endY = size.height + tail,
                                ),
                                size = Size(size.width, size.height + tail),
                            )
                            if (cp > 0.01f) {
                                // 吸顶分隔线淡入
                                drawRect(
                                    color = stickyLine.copy(alpha = 0.85f * cp),
                                    topLeft = Offset(0f, size.height - 1f),
                                    size = Size(size.width, 1.dp.toPx()),
                                )
                            }
                        }
                        .padding(horizontal = QzSpacing.pageHorizontal)
                        .padding(
                            top = if (wide) QzSpacing.Tight else 6.dp,
                            bottom = if (wide) QzSpacing.Tight else 10.dp,
                        ),
                ) {
                    PeriodTabs(
                        selected = period,
                        onSelect = { next ->
                            period = next
                            if (next == "year") year = Dates.yearOf(month)
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    when (period) {
                        "month" -> MonthSwitcher(
                            month = month,
                            canGoNext = month < currentMonthKey,
                            onPrev = { onMonthChange(Dates.addMonths(month, -1)) },
                            onNext = { if (month < currentMonthKey) onMonthChange(Dates.addMonths(month, 1)) },
                        )
                        "year" -> YearSwitcher(
                            year = year,
                            canGoNext = year < currentYear,
                            onPrev = { year -= 1 },
                            onNext = { if (year < currentYear) year += 1 },
                            onThisYear = { year = currentYear },
                        )
                        "day" -> PeriodCaption("${Dates.longDate(today)} · ${Dates.weekdayOf(today)}")
                        "week" -> PeriodCaption("${Dates.shortDate(weekStart)} – ${Dates.shortDate(weekEnd)}")
                    }
                }
            }
            if (!wide) {
                leadBlocks.forEachIndexed { idx, block -> item(key = "lead-$idx") { block() } }
                sideBlocks.forEachIndexed { idx, block -> item(key = "side-$idx") { block() } }
            } else {
                // 平板：月/年洞察卡通栏铺在最上方，其余卡片进左右两栏
                if (period == "month" || period == "year") {
                    item(key = "wide-hero") {
                        Box(
                            Modifier.fillMaxWidth().padding(
                                start = QzSpacing.Page,
                                end = QzSpacing.Page,
                                bottom = QzSpacing.CardGap,
                            ),
                        ) {
                            heroBlock(Modifier)
                        }
                    }
                }
                item(key = "wide-cols") {
                    WideStatsColumns(
                        leftCount = wideLeadBlocks.size,
                        gap = 12.dp,
                        pinLeftTailToBottom = period == "month",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page),
                    ) {
                        wideLeadBlocks.forEach { it() }
                        wideSideBlocks.forEach { it() }
                    }
                }
            }
            item(key = "foot") {
                Text(
                    "所有金额均为人民币 · 统计不含账户间转账，退款/报销到账冲减支出",
                    color = c.ink3,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = if (wide) 24.dp else 32.dp,
                        vertical = if (wide) QzSpacing.Tight else 10.dp,
                    ),
                )
            }
        }
        }
    }
    val current = detail
    if (current != null) {
        TypeTransactionsSheet(
            title = current.title,
            subtitle = current.subtitle,
            transactions = current.transactions,
            data = data,
            onEdit = { tx ->
                detail = null
                onEdit(tx)
            },
            onDismiss = { detail = null },
            adjustmentsByTx = adjByTx,
        )
    }
    shareMonth?.let { m ->
        MonthlyShareSheet(data = data, month = m, onDismiss = { shareMonth = null })
    }
}

internal fun weekStartISO(today: String): String {
    return try {
        val cal = Calendar.getInstance()
        cal.set(today.substring(0, 4).toInt(), today.substring(5, 7).toInt() - 1, today.substring(8, 10).toInt())
        val offset = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        Dates.addDaysISO(today, -offset)
    } catch (_: Throwable) {
        Dates.addDaysISO(today, -6)
    }
}

/**
 * 平板统计页双栏：
 * - 默认：两栏卡片保持自然高度，多出来的一栏把富余高度均分到卡片间距，让两栏底部对齐。
 * - [pinLeftTailToBottom]：左栏第一张卡片贴顶，其余卡片作为一组贴底（组内仍保持 [gap] 间距），
 *   右栏保持自然间距不动；用于月视图「收支趋势」置顶、下面两张下移贴底的效果。
 */
@Composable
private fun WideStatsColumns(
    leftCount: Int,
    gap: Dp,
    modifier: Modifier = Modifier,
    pinLeftTailToBottom: Boolean = false,
    content: @Composable () -> Unit,
) {
    val gapPx = with(LocalDensity.current) { gap.roundToPx() }
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val colW = ((width - gapPx) / 2).coerceAtLeast(0)
        val childConstraints = Constraints(minWidth = colW, maxWidth = colW)
        val left = measurables.take(leftCount).map { it.measure(childConstraints) }
        val right = measurables.drop(leftCount).map { it.measure(childConstraints) }
        fun natural(ps: List<androidx.compose.ui.layout.Placeable>): Int =
            ps.sumOf { it.height } + gapPx * (ps.size - 1).coerceAtLeast(0)
        val rowH = maxOf(natural(left), natural(right))
        fun naturalYs(ps: List<androidx.compose.ui.layout.Placeable>): IntArray {
            val out = IntArray(ps.size)
            var y = 0
            for (i in ps.indices) {
                out[i] = y
                y += ps[i].height + gapPx
            }
            return out
        }
        fun spreadYs(ps: List<androidx.compose.ui.layout.Placeable>): IntArray {
            val out = IntArray(ps.size)
            if (ps.isEmpty()) return out
            if (ps.size == 1) {
                out[0] = (rowH - ps[0].height).coerceAtLeast(0)
                return out
            }
            val sumH = ps.sumOf { it.height }
            val free = (rowH - sumH).coerceAtLeast(0)
            var prefix = 0
            for (i in ps.indices) {
                out[i] = prefix + (free.toFloat() * i / (ps.size - 1)).roundToInt()
                prefix += ps[i].height
            }
            return out
        }
        fun leftYs(): IntArray {
            if (!pinLeftTailToBottom || left.size < 2) return spreadYs(left)
            val out = IntArray(left.size)
            val tailH = left.drop(1).sumOf { it.height } + gapPx * (left.size - 2)
            var y = (rowH - tailH).coerceAtLeast(left[0].height + gapPx)
            for (i in 1 until left.size) {
                out[i] = y
                y += left[i].height + gapPx
            }
            return out
        }
        val ry = if (pinLeftTailToBottom) naturalYs(right) else spreadYs(right)
        layout(width, rowH) {
            val ly = leftYs()
            left.forEachIndexed { i, p -> p.placeRelative(0, ly[i]) }
            val rightX = colW + gapPx
            right.forEachIndexed { i, p -> p.placeRelative(rightX, ry[i]) }
        }
    }
}

@Composable
internal fun PeriodTabs(selected: String, onSelect: (String) -> Unit) {
    val c = Qz.colors
    val n = PERIODS.size
    val selectedIndex = PERIODS.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    // 荧光胶囊在四个时段之间平滑滑动（而不是瞬间换色）
    val pos by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "period-pill",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(c.segBg)
            .drawBehind {
                val pad = 4.dp.toPx()
                val segW = (size.width - pad * 2f) / n
                if (segW > 0f) {
                    drawRoundRect(
                        color = c.lime,
                        topLeft = Offset(pad + segW * pos, pad),
                        size = Size(segW, size.height - pad * 2f),
                        cornerRadius = CornerRadius((size.height - pad * 2f) / 2f),
                    )
                }
            }
            .padding(4.dp),
    ) {
        PERIODS.forEach { (id, label) ->
            val active = id == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(50))
                    .hapticClick { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) (if (c.dark) c.limeInk else Color.White) else c.ink2,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun MonthSwitcher(
    month: String,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
            Text(
                "${month.substring(5, 7).toInt()}月",
                color = c.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                month.substring(0, 4),
                color = c.ink3,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        CircleIconButton(
            icon = Icons.Rounded.ChevronLeft,
            contentDescription = "上个月",
            onClick = onPrev,
            size = 38.dp,
            iconSize = 18.dp,
            minTouchSize = 44.dp,
            bg = c.solid,
            border = true,
            borderColor = c.ink3.copy(alpha = 0.22f),
        )
        Spacer(Modifier.width(10.dp))
        CircleIconButton(
            icon = Icons.Rounded.ChevronRight,
            contentDescription = "下个月",
            onClick = onNext,
            enabled = canGoNext,
            size = 38.dp,
            iconSize = 18.dp,
            minTouchSize = 44.dp,
            bg = c.solid,
            tint = if (canGoNext) c.ink else c.ink3.copy(alpha = 0.35f),
            border = true,
            borderColor = c.ink3.copy(alpha = 0.22f),
        )
    }
}

@Composable
internal fun YearSwitcher(
    year: Int,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onThisYear: () -> Unit,
) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
            Text("$year", color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Text("年", color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (year < Dates.yearOf(Dates.todayISO())) {
            Text(
                "今年",
                color = c.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.solid)
                    .border(1.dp, c.ink3.copy(alpha = 0.22f), RoundedCornerShape(50))
                    .hapticClick { onThisYear() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        CircleIconButton(
            icon = Icons.Rounded.ChevronLeft,
            contentDescription = "上一年",
            onClick = onPrev,
            size = 38.dp,
            iconSize = 18.dp,
            minTouchSize = 44.dp,
            bg = c.solid,
            border = true,
            borderColor = c.ink3.copy(alpha = 0.22f),
        )
        Spacer(Modifier.width(10.dp))
        CircleIconButton(
            icon = Icons.Rounded.ChevronRight,
            contentDescription = "下一年",
            onClick = onNext,
            enabled = canGoNext,
            size = 38.dp,
            iconSize = 18.dp,
            minTouchSize = 44.dp,
            bg = c.solid,
            tint = if (canGoNext) c.ink else c.ink3.copy(alpha = 0.35f),
            border = true,
            borderColor = c.ink3.copy(alpha = 0.22f),
        )
    }
}

@Composable
internal fun PeriodCaption(text: String) {
    val c = Qz.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.solid)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, c.ink3.copy(alpha = 0.22f), RoundedCornerShape(16.dp)))
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun InsightHeroCard(
    eyebrow: String,
    keyword: String,
    headline: String,
    insights: List<Insight>,
    primaryLabel: String,
    secondaryLabel: String,
    onSecondary: () -> Unit,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(QzSpacing.CardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (c.dark) Color(0xFF1A2A40) else Color(0x14007AFF))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.limeDeep, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(eyebrow, color = c.limeDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.22.sp)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .hapticClick(onClick = onSecondary)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("查看全部", color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                keyword,
                color = c.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 27.sp,
                letterSpacing = (-0.44).sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(headline, color = c.ink2, fontSize = 12.5.sp, lineHeight = 19.sp)
            if (insights.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                if (LocalWideLayout.current) {
                    // 平板：洞察卡通栏后两条洞察并排铺开，可把整卡高度压下来一截
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        insights.take(2).forEach { insight ->
                            Box(Modifier.weight(1f)) { InsightPreviewRow(insight) }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        insights.take(2).forEach { insight -> InsightPreviewRow(insight) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (c.dark) c.surface2 else c.surface)
                        .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(14.dp)))
                        .hapticClick(onClick = onSecondary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(secondaryLabel, color = c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (c.dark) c.lime else QzFixed.LimeInk)
                        .hapticClick(onClick = onPrimary),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val primaryFg = if (c.dark) c.limeInk else Color.White
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = primaryFg, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(primaryLabel, color = primaryFg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun InsightPreviewRow(insight: Insight) {
    val c = Qz.colors
    val toneBg = when (insight.tone) {
        "positive" -> if (c.dark) Color(0xFF173121) else Color(0xFFE7F6EC)
        "warning" -> if (c.dark) Color(0xFF2A2417) else Color(0xFFFBF4E2)
        else -> c.inset
    }
    val toneFg = when (insight.tone) {
        "positive" -> if (c.dark) Color(0xFF6BD098) else Color(0xFF248A3D)
        "warning" -> if (c.dark) Color(0xFFE8D2A0) else Color(0xFF8A6A2F)
        else -> c.ink2
    }
    val icon = when (insight.tone) {
        "positive" -> Icons.AutoMirrored.Rounded.TrendingUp
        "warning" -> Icons.Rounded.PriorityHigh
        else -> Icons.Rounded.Lightbulb
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface2)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(16.dp)))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(RoundedCornerShape(9.dp)).background(toneBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = toneFg, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                insight.title,
                color = c.ink,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                insight.detail,
                color = c.ink3,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!insight.metric.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.limeSoft).padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(insight.metric, color = c.limeDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

internal data class MonthActivity(
    val cells: List<Int?>,
    val counts: Map<Int, Int>,
    val maxCount: Int,
    val activeDays: Int,
)

internal fun buildMonthActivity(data: LedgerData, month: String): MonthActivity {
    val yearNum = month.substring(0, 4).toIntOrNull() ?: 2026
    val monthNum = month.substring(5, 7).toIntOrNull() ?: 1
    val dayTotal = Dates.daysInMonth(yearNum, monthNum)
    val counts = HashMap<Int, Int>()
    for (tx in LedgerMath.monthTransactions(data.transactions, month)) {
        val day = tx.date.takeLast(2).toIntOrNull() ?: continue
        if (day !in 1..dayTotal) continue
        counts[day] = (counts[day] ?: 0) + 1
    }
    val maxCount = maxOf(1, counts.values.maxOrNull() ?: 1)
    val firstWeekday = try {
        Calendar.getInstance().apply {
            clear()
            set(yearNum, monthNum - 1, 1)
        }.get(Calendar.DAY_OF_WEEK) - 1
    } catch (_: Throwable) {
        0
    }
    val cells = ArrayList<Int?>(42)
    repeat(firstWeekday) { cells.add(null) }
    for (day in 1..dayTotal) cells.add(day)
    while (cells.size % 7 != 0) cells.add(null)
    return MonthActivity(cells = cells, counts = counts, maxCount = maxCount, activeDays = counts.size)
}

internal fun monthCumulativeNet(data: LedgerData, month: String): List<Float> {
    val yearNum = month.substring(0, 4).toIntOrNull() ?: 2026
    val monthNum = month.substring(5, 7).toIntOrNull() ?: 1
    val dayTotal = Dates.daysInMonth(yearNum, monthNum)
    val adjMap = LedgerMath.groupAdjustments(data.adjustments)
    val daily = FloatArray(dayTotal)
    for (tx in LedgerMath.monthTransactions(data.transactions, month)) {
        val day = tx.date.takeLast(2).toIntOrNull() ?: continue
        if (day !in 1..dayTotal) continue
        when (tx.type) {
            "income" -> daily[day - 1] += tx.amount / 100f
            "expense" -> daily[day - 1] -= LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty()) / 100f
        }
    }
    var running = 0f
    val points = ArrayList<Float>(dayTotal)
    for (value in daily) {
        running += value
        points.add(running)
    }
    return points
}

internal fun changePercent(current: Long, previous: Long): String? {
    if (previous == 0L) return null
    val delta = (current - previous).toDouble() / abs(previous).toDouble() * 100.0
    return (if (delta >= 0) "+" else "−") + String.format(Locale.US, "%.1f", abs(delta)) + "%"
}

internal fun sumHeroStatGray(dark: Boolean): Color = if (dark) Color(0xFF98989F) else Color(0xFF8B8F98)

internal fun sumHeroStatGreenDeep(dark: Boolean): Color = if (dark) Color(0xFF8CCF74) else Color(0xFF58AD63)

