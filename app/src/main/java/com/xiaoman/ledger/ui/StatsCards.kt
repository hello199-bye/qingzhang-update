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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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

// 统计页卡片：收支统计、活跃度、趋势卡、年度结余、支出构成排行

@Composable
internal fun SumHeroCard(
    totals: LedgerMath.Totals,
    balanceDelta: Long,
    points: List<Float>,
    transactionCount: Int,
    month: String,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val statGray = sumHeroStatGray(c.dark)
    val statGreenDeep = sumHeroStatGreenDeep(c.dark)
    val statGreen = if (c.dark) Color(0xFF86D492) else Color(0xFF7DD08A)
    val statBlue = if (c.dark) Color(0xFF5B9BF7) else Color(0xFF4A8FF9)
    val surface3 = if (c.dark) Color(0xFF2C2C2E) else Color(0xFFE8E3D5)
    val lineStrong = if (c.dark) Color(0xFF3A3A3C) else Color(0xFFD9D3C4)
    val useGlass = !c.dark && LocalGlassEnabled.current && LocalGlassBackdrop.current != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (useGlass) Modifier.qzLiquidGlass(shape = shape, container = qzGlassContainer(), rim = qzGlassRim())
                else Modifier.clip(shape).background(c.surface)
                    .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, shape)),
            ),
    ) {
        // 右上迷你装饰图（虚线 + 色块柱）
        Canvas(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 40.dp, end = 16.dp)
                .size(96.dp, 56.dp),
        ) {
            val u = 1.dp.toPx()
            val dashed = PathEffect.dashPathEffect(floatArrayOf(3f * u, 2.5f * u), 0f)
            drawLine(
                color = lineStrong,
                start = Offset(0f, 18f * u),
                end = Offset(size.width, 18f * u),
                strokeWidth = 1.5f * u,
                pathEffect = dashed,
            )
            fun bar(color: Color, left: Float, top: Float, w: Float, h: Float, r: Float) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left * u, top * u),
                    size = Size(w * u, h * u),
                    cornerRadius = CornerRadius(r * u, r * u),
                )
            }
            bar(surface3, 0f, 11f, 24f, 7f, 4f)
            bar(statGreen, 48f, 6f, 11f, 12f, 5.5f)
            bar(statGreen, 63f, 13f, 7f, 5f, 2.5f)
            bar(statGreen, 74f, 2f, 12f, 16f, 6f)
            bar(statBlue, 33f, 18f, 13f, 38f, 6.5f)
        }
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DonutLarge, contentDescription = null, tint = statGray, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("收支统计", color = statGray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
            }
            HeroMoney(
                cents = totals.net,
                modifier = Modifier.padding(top = 10.dp),
                color = c.ink,
                fontSize = if (LocalWideLayout.current) 28 else 32,
            )
            Text(
                "结余 · 比上月 ${if (balanceDelta >= 0) "↑" else "↓"}¥${Money.formatCents(abs(balanceDelta))}",
                color = c.ink3,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            ComboNetChart(points = points, month = month, modifier = Modifier.padding(top = 10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SumHeroCol(label = "支出", modifier = Modifier.weight(1.2f)) {
                    Text(
                        "¥${Money.formatCents(totals.expense)}",
                        color = c.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.17).sp,
                        lineHeight = 23.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SumHeroCol(label = "收入", modifier = Modifier.weight(1.2f)) {
                    Text(
                        "¥${Money.formatCents(totals.income)}",
                        color = statGreenDeep,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.17).sp,
                        lineHeight = 23.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SumHeroCol(label = "笔数", modifier = Modifier.weight(0.9f)) {
                    Row {
                        Text(
                            "$transactionCount",
                            color = c.ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.17).sp,
                            lineHeight = 23.sp,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "笔",
                            color = c.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SumHeroCol(
    label: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit,
) {
    val statGray = sumHeroStatGray(Qz.colors.dark)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        value()
        Text(label, color = statGray, fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp)
    }
}

@Composable
internal fun ActivityCard(
    activity: MonthActivity,
    transactionCount: Int,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val statGray = sumHeroStatGray(c.dark)
    val statDot = if (c.dark) Color(0xFF333336) else Color(0xFFC6C9D2)
    val useGlass = !c.dark && LocalGlassEnabled.current && LocalGlassBackdrop.current != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (useGlass) Modifier.qzLiquidGlass(shape = shape, container = qzGlassContainer(), rim = qzGlassRim())
                else Modifier.clip(shape).background(c.surface)
                    .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, shape)),
            ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(
                start = QzSpacing.CardPadding,
                end = QzSpacing.CardPadding,
                top = 14.dp,
                bottom = 12.dp,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = statGray, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("记账活跃", color = statGray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                activity.cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            Box(Modifier.weight(1f).height(13.dp), contentAlignment = Alignment.Center) {
                                if (day != null) {
                                    val count = activity.counts[day] ?: 0
                                    if (count > 0) {
                                        val intensity = count.toFloat() / activity.maxCount
                                        val dotSize = (7f + 7f * sqrt(intensity)).dp
                                        Box(
                                            Modifier.size(dotSize).clip(CircleShape)
                                                .background(Color(47f / 255f, 123f / 255f, 240f / 255f, 0.36f + 0.64f * intensity)),
                                        )
                                    } else {
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(statDot))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("日", "一", "二", "三", "四", "五", "六").forEach { label ->
                    Text(
                        label,
                        color = statGray,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "已记账 ${activity.activeDays} 天 · $transactionCount 笔",
                color = statGray,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
internal fun ComboTrendCard(
    month: String,
    isCurrentMonth: Boolean,
    daysInMonth: Int,
    today: String,
    totals: LedgerMath.Totals,
    prevTotals: LedgerMath.Totals,
    expenseCount: Int,
    incomeCount: Int,
    budget: LedgerMath.BudgetOverview,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val muted = if (c.dark) c.ink3 else c.ink3
    val sub = if (c.dark) c.ink3 else Color(0xCC68655C)
    val accent = if (c.dark) c.lime else c.limeDeep
    val chipBg = if (c.dark) Color(0x24DDFF72) else c.limeSoft
    val rule = if (c.dark) c.line else c.line
    val track = if (c.dark) c.line else Color(0x1420211F)
    val incomeColor = if (c.dark) c.lime else c.income
    val ink = if (c.dark) c.ink else c.ink
    val baseBrush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF6F8FA)))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (c.dark) Modifier.background(c.surface)
                else Modifier
                    .background(baseBrush)
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(0f to Color(0x29C8F04A), 0.55f to Color.Transparent),
                                center = Offset(w, 0f),
                                radius = maxOf(w * 1.2f, h * 0.9f),
                            ),
                        )
                    }
                    .border(1.dp, c.line, shape),
            ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(
                start = QzSpacing.CardPadding,
                end = QzSpacing.CardPadding,
                top = QzSpacing.CardPadding,
                bottom = 14.dp,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "收支趋势",
                    color = muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                val asOf = if (isCurrentMonth) today else Dates.monthEndISO(month)
                val asOfLabel = "截至 ${asOf.substring(5, 7).toInt()}/${asOf.substring(8, 10).toInt()}"
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(chipBg).padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(asOfLabel, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroMoney(cents = totals.net, color = ink, fontSize = if (LocalWideLayout.current) 28 else 34)
                val netChange = changePercent(totals.net, prevTotals.net)
                if (netChange != null) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(chipBg).padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(netChange, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            Spacer(Modifier.height(10.dp))
            val periodLabel = if (isCurrentMonth) "本月" else Dates.monthShortLabel(month)
            val expenseChange = changePercent(totals.expense, prevTotals.expense)
            val incomeChange = changePercent(totals.income, prevTotals.income)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(
                    Modifier.weight(1f).hapticClick { onOpenDetail("expense") }.padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("${periodLabel}支出", color = muted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)
                    Text(
                        "¥${Money.formatCents(totals.expense)}",
                        color = ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "$expenseCount 笔" + (expenseChange?.let { " · 较上月 $it" } ?: ""),
                        color = sub,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                    )
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(rule))
                Column(
                    Modifier.weight(1f).hapticClick { onOpenDetail("income") }.padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("${periodLabel}收入", color = muted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)
                    Text(
                        "¥${Money.formatCents(totals.income)}",
                        color = incomeColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "$incomeCount 笔" + (incomeChange?.let { " · 较上月 $it" } ?: ""),
                        color = sub,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                    )
                }
            }
            if (budget.hasTotal) {
                val budgetGrow = rememberGrowFraction(budget.ratio.coerceIn(0f, 1f), key = month)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "本月预算",
                        color = muted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "¥${Money.formatCents(budget.totalBudget).removeSuffix(".00")}",
                        color = ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "已用 ${(budget.ratio * 100).roundToInt()}%",
                        color = muted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)).background(track)
                        .semantics { contentDescription = "预算进度，已用 ${(budget.ratio * 100).roundToInt()}%" },
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(7.dp)
                            .graphicsLayer {
                                // 预算条生长：只改图层 scaleX，动画期间不重组不重排
                                scaleX = budgetGrow.value
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(c.limeStrong, c.lime))),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    val dayOfMonth = today.takeLast(2).toIntOrNull() ?: 1
                    val daysSoFar = maxOf(1, dayOfMonth)
                    val daysLeft = maxOf(0, daysInMonth - dayOfMonth)
                    val paceProjected = (budget.spentTotal.toDouble() / daysSoFar * daysInMonth).roundToLong()
                    val paceDiff = paceProjected - budget.totalBudget
                    if (isCurrentMonth) {
                        val paceText = buildAnnotatedString {
                            if (paceDiff > 0) {
                                append("按当前节奏，月底约超支 ")
                                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                                    append("¥${Money.formatCents(paceDiff).removeSuffix(".00")}")
                                }
                            } else {
                                append("按当前节奏，月底约结余 ")
                                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                                    append("¥${Money.formatCents(-paceDiff).removeSuffix(".00")}")
                                }
                            }
                        }
                        Text(
                            paceText,
                            color = sub,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("剩 $daysLeft 天", color = sub, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp)
                    } else {
                        Spacer(Modifier.weight(1f))
                        Text("共 $daysInMonth 天", color = sub, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatTile(
    type: String,
    cents: Long,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val isExpense = type == "expense"
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val labelColor = when {
        c.dark -> c.ink3
        isExpense -> Color(0xFFC6C9BA)
        else -> Color(0xFF4B5B14)
    }
    val amountColor = when {
        c.dark -> if (isExpense) Color.White else c.income
        isExpense -> Color.White
        else -> QzFixed.LimeInk
    }
    val subColor = when {
        c.dark -> c.ink3
        isExpense -> QzFixed.HeroMuted
        else -> Color(0xFF41500F)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (c.dark) Modifier.background(c.surface)
                else Modifier.background(
                    if (isExpense) {
                        Brush.linearGradient(listOf(Color(0xFF2B2C23), Color(0xFF15160F)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFFE4FF86), Color(0xFFC6F044)))
                    },
                ),
            )
            .hapticClick(onClick = onClick),
    ) {
        if (isExpense && !c.dark) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 22.dp, y = (-26).dp).size(104.dp)
                    .border(1.dp, Color(0x22DDFF72), CircleShape),
            )
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-14).dp).size(60.dp)
                    .clip(CircleShape).background(Brush.radialGradient(listOf(Color(0x33C8F04A), Color.Transparent))),
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                if (isExpense) "支出" else "收入",
                color = labelColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            HeroMoney(
                cents = cents,
                color = amountColor,
                fontSize = if (LocalWideLayout.current) 22 else 24,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$count 笔 · 明细",
                    color = subColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = subColor,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
internal fun AnnualSummaryCard(report: AnnualReport) {
    val c = Qz.colors
    QzCard(contentPadding = PaddingValues(if (LocalWideLayout.current) QzSpacing.CardPadding else 18.dp)) {
        Text("年度结余", color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        HeroMoney(
            cents = report.totals.net,
            color = c.ink,
            fontSize = if (LocalWideLayout.current) 28 else 32,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            AnnualCell("收入", "¥" + Money.compactCents(report.totals.income), c.income, Modifier.weight(1f))
            AnnualCell("支出", "¥" + Money.compactCents(report.totals.expense), c.ink, Modifier.weight(1f))
            AnnualCell("月均支出", "¥" + Money.compactCents(report.totals.expense / 12), c.ink, Modifier.weight(1f))
            AnnualCell(
                "储蓄率",
                report.savingsRate?.let { Money.percent(it) } ?: "—",
                c.ink,
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("全年记下 ${report.transactionCount} 笔账单 · 记账 ${report.recordDays} 天", color = c.ink3, fontSize = 11.sp)
    }
}

@Composable
internal fun AnnualCell(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Qz.colors.ink3, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TitledCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = Qz.colors
    QzCard(modifier = modifier, contentPadding = PaddingValues(QzSpacing.CardPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = c.ink,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
internal fun RankRow(slice: LedgerMath.CategorySlice) {
    val c = Qz.colors
    val barGrow = rememberGrowFraction(slice.share.coerceIn(0f, 1f))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QzSpacing.SmallCardRadius))
            .background(c.surface2)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonogramBadge(label = slice.name, size = 30.dp, fontSize = 13)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    slice.name,
                    color = c.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AnimatedMoney(
                    cents = slice.amount,
                    style = TextStyle(color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(c.line),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .graphicsLayer {
                                // 排行占比条生长：图层级缩放，动画期间不重组不重排
                                scaleX = barGrow.value
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .clip(RoundedCornerShape(50))
                            .background(adaptiveSliceColor(slice.color, c.dark, c.limeStrong)),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    Money.percent(slice.share),
                    color = c.ink3,
                    fontSize = 12.sp,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

