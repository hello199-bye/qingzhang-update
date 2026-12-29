package com.xiaoman.ledger.ui

import android.os.SystemClock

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
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.text.TextLayoutResult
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

// 统计页图表：趋势折线、累计净额折线、月度柱状图、构成圆环

@Composable
internal fun ComboNetChart(points: List<Float>, month: String, modifier: Modifier = Modifier) {
    if (points.isEmpty()) return
    val c = Qz.colors
    val haptic = LocalHapticFeedback.current
    val hapticsOn = LocalHapticsEnabled.current
    val scrubHaptic = remember(haptic, hapticsOn) { ScrubHaptic(haptic, hapticsOn) }
    val lineColor = c.limeDeep
    val gridColor = if (c.dark) c.line else c.line
    val ringColor = c.surface
    val motionOn = LocalMotionEnabled.current
    // 累计曲线描边入场：只播一次（重组 / 新增流水不重播）
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (motionOn) grow.animateTo(1f, tween(QzMotion.ChartMs, easing = QzMotion.EaseEmphasized)) else grow.snapTo(1f)
    }
    // 按住左右拖动查看某天的累计结余：指示线跟随手指，松手淡出
    var scrubIdx by remember(points) { mutableIntStateOf(-1) }
    var scrubX by remember(points) { mutableFloatStateOf(0f) }
    val scrubAlpha = remember { Animatable(0f) }
    val scrubScope = rememberCoroutineScope()
    fun fadeScrub() {
        val fadingIdx = scrubIdx
        scrubScope.launch {
            scrubAlpha.animateTo(0f, tween(180, easing = QzMotion.EaseStandard))
            if (scrubIdx == fadingIdx) scrubIdx = -1
        }
    }
    fun labelAt(i: Int): String = "${month.substring(5, 7).toIntOrNull() ?: 1}月${i + 1}日"
    val netDesc = "本月累计结余折线图，最新累计 ${Money.formatMoney((points.last() * 100f).roundToLong())}。可左右拖动查看每日累计"
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val chartWidth = maxWidth
        val chartHeight = 76.dp
        var minV = 0f
        var maxV = 0f
        for (v in points) {
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val span = max(1f, maxV - minV)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .semantics { contentDescription = netDesc }
                .pointerInput(points) {
                    val padPx = 2.dp.toPx()
                    fun idxAt(x: Float): Int {
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
                        return (frac * (points.size - 1)).roundToInt().coerceIn(0, points.size - 1)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { off ->
                            MonthSwipeGate.active = true
                            val next = idxAt(off.x)
                            scrubIdx = next
                            scrubX = off.x
                            scrubScope.launch { scrubAlpha.snapTo(1f) }
                            scrubHaptic.start()
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            scrubX = change.position.x
                            val next = idxAt(change.position.x)
                            if (next != scrubIdx) scrubHaptic.onStep()
                            scrubIdx = next
                        },
                        onDragEnd = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                        onDragCancel = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                    )
                },
        ) {
            val u = 1.dp.toPx()
            val top = 10f * u
            val bottom = 6f * u
            val pad = 2f * u
            // points 已经是「截至当天的累计净额」（monthCumulativeNet），直接作为累计曲线使用
            val cumulative = points
            val w = size.width
            val h = size.height
            val baseY = h - bottom
            fun xAt(i: Int): Float = if (cumulative.size <= 1) w / 2f else pad + i.toFloat() / (cumulative.size - 1) * (w - pad * 2f)
            fun yAt(v: Float): Float = top + (1f - (v - minV) / span) * (h - top - bottom)

            val gridDash = PathEffect.dashPathEffect(floatArrayOf(2f * u, 5f * u), 0f)
            for (f in floatArrayOf(0.25f, 0.5f, 0.75f)) {
                val gx = pad + f * (w - pad * 2f)
                drawLine(gridColor, Offset(gx, top), Offset(gx, baseY), strokeWidth = 1f * u, pathEffect = gridDash)
            }
            val linePath = Path()
            for (i in cumulative.indices) {
                val px = xAt(i)
                val py = yAt(cumulative[i])
                if (i == 0) linePath.moveTo(px, py) else linePath.lineTo(px, py)
            }
            val lastX = xAt(cumulative.size - 1)
            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(lastX, baseY)
                lineTo(xAt(0), baseY)
                close()
            }
            // 描边入场：从左到右揭示（只改裁剪区域，不改变布局与测量）
            clipRect(right = w * grow.value.coerceIn(0f, 1f)) {
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = if (c.dark) 0.16f else 0.3f), lineColor.copy(alpha = 0.02f)),
                        startY = top,
                        endY = baseY,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor.copy(alpha = if (c.dark) 0.2f else 0.14f),
                    style = Stroke(width = 7f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                val lastY = yAt(cumulative.last())
                drawCircle(ringColor, radius = 4.5f * u, center = Offset(lastX, lastY))
                drawCircle(lineColor, radius = 3f * u, center = Offset(lastX, lastY))
            }
            // 拖动查看：指示线跟随手指、圆点落在最近数据点上、松手淡出
            val si = scrubIdx
            val sa = scrubAlpha.value
            if (si in 0 until cumulative.size && sa > 0.01f) {
                val sx = scrubX.coerceIn(pad, w - pad)
                drawLine(c.ink.copy(alpha = 0.26f * sa), Offset(sx, top), Offset(sx, baseY), strokeWidth = 1f * u, pathEffect = gridDash)
                val dx = xAt(si)
                drawCircle(ringColor, radius = 5f * u, center = Offset(dx, yAt(cumulative[si])), alpha = sa)
                drawCircle(lineColor, radius = 3.2f * u, center = Offset(dx, yAt(cumulative[si])), alpha = sa)
            }
        }
        val tipIdx = scrubIdx
        if (tipIdx in 0 until points.size) {
            val frac = if (points.size <= 1) 0.5f else tipIdx.toFloat() / (points.size - 1)
            val tipW = 150.dp
            val tipX = (2.dp + (chartWidth - 4.dp) * frac - tipW / 2)
                .coerceIn(0.dp, (chartWidth - tipW).coerceAtLeast(0.dp))
            val cents = (points[tipIdx] * 100f).roundToLong()
            // 浮层贴着数据点上方定位，随折线高度移动；点接近顶部时改放下方，始终不压住折线
            val density = LocalDensity.current
            val topPx = with(density) { 10.dp.toPx() }
            val bottomPx = with(density) { 6.dp.toPx() }
            val hPx = with(density) { chartHeight.toPx() }
            val pointYPx = topPx + (1f - (points[tipIdx] - minV) / span) * (hPx - topPx - bottomPx)
            val tipHPx = with(density) { 46.dp.toPx() }
            val above = pointYPx - tipHPx - with(density) { 8.dp.toPx() }
            val tipYPx = if (above >= 0f) above else pointYPx + with(density) { 10.dp.toPx() }
            Column(
                Modifier
                    .offset {
                        IntOffset(
                            with(density) { tipX.toPx() }.roundToInt(),
                            tipYPx.roundToInt(),
                        )
                    }
                    // 松手后数值浮层随手势淡出
                    .graphicsLayer { alpha = scrubAlpha.value }
                    .width(tipW)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.sheet)
                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(labelAt(tipIdx), color = c.ink3, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(1.dp))
                Text(
                    "累计 ${Money.formatMoney(cents)}",
                    color = c.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

private data class TrendSeries(
    val income: List<Float>,
    val expense: List<Float>,
    val labels: List<String>,
)

@Composable
internal fun TrendLineChart(
    data: LedgerData,
    period: String,
    month: String,
    today: String,
    weekStart: String,
) {
    val c = Qz.colors
    val haptic = LocalHapticFeedback.current
    val hapticsOn = LocalHapticsEnabled.current
    val scrubHaptic = remember(haptic, hapticsOn) { ScrubHaptic(haptic, hapticsOn) }
    // 收支序列按账本 / 周期缓存：拖动查看（scrubIdx 变化）触发重组时不再逐笔重扫全量流水
    val series = remember(data.transactions, period, month, today, weekStart) {
        val labels: List<String>
        val incomePoints = ArrayList<Float>()
        val expensePoints = ArrayList<Float>()
        if (period == "month") {
            val yearNum = month.substring(0, 4).toIntOrNull() ?: 2026
            val monthNum = month.substring(5, 7).toIntOrNull() ?: 1
            val daysInMonth = Dates.daysInMonth(yearNum, monthNum)
            val monthTx = LedgerMath.monthTransactions(data.transactions, month)
            val inc = FloatArray(daysInMonth)
            val exp = FloatArray(daysInMonth)
            for (tx in monthTx) {
                val day = tx.date.takeLast(2).toIntOrNull() ?: continue
                if (day in 1..daysInMonth) {
                    if (tx.type == "income") inc[day - 1] += tx.amount / 100f
                    else if (tx.type == "expense") exp[day - 1] += tx.amount / 100f
                }
            }
            incomePoints.addAll(inc.toList())
            expensePoints.addAll(exp.toList())
            labels = listOf(1, 6, 11, 16, 21, 26, 31).filter { it <= daysInMonth }.map { "$it" }
        } else if (period == "week") {
            val inc = FloatArray(7)
            val exp = FloatArray(7)
            // 单次遍历全量流水：日期 → 星期槽位查表，不再按 7 天重复全表扫描
            val slotByDate = HashMap<String, Int>(8)
            for (offset in 0..6) slotByDate[Dates.addDaysISO(weekStart, offset)] = offset
            for (tx in data.transactions) {
                val slot = slotByDate[tx.date] ?: continue
                if (tx.type == "income") inc[slot] += tx.amount / 100f
                else if (tx.type == "expense") exp[slot] += tx.amount / 100f
            }
            incomePoints.addAll(inc.toList())
            expensePoints.addAll(exp.toList())
            labels = listOf("一", "二", "三", "四", "五", "六", "日")
        } else {
            val inc = FloatArray(6)
            val exp = FloatArray(6)
            for (tx in data.transactions) {
                if (tx.date != today) continue
                val hour = Calendar.getInstance().apply { timeInMillis = tx.createdAt }.get(Calendar.HOUR_OF_DAY)
                val slot = (hour / 4).coerceIn(0, 5)
                if (tx.type == "income") inc[slot] += tx.amount / 100f
                else if (tx.type == "expense") exp[slot] += tx.amount / 100f
            }
            incomePoints.addAll(inc.toList())
            expensePoints.addAll(exp.toList())
            labels = listOf("0时", "4时", "8时", "12时", "16时", "20时")
        }
        TrendSeries(incomePoints, expensePoints, labels)
    }
    val incomePoints = series.income
    val expensePoints = series.expense
    val labels = series.labels

    val maxValue = maxOf(1f, (incomePoints.maxOrNull() ?: 0f), (expensePoints.maxOrNull() ?: 0f))
    val n = incomePoints.size.coerceAtLeast(2)
    val chartKey = "$period-$month-$today-$weekStart-${data.transactions.size}"
    val motionOn = LocalMotionEnabled.current
    // 折线生长入场：按 chartKey 只播一次（普通重组不重播）
    val drawProgress = remember(chartKey) { Animatable(0f) }
    LaunchedEffect(chartKey) {
        if (motionOn) drawProgress.animateTo(1f, tween(QzMotion.ChartMs, easing = QzMotion.EaseEmphasized)) else drawProgress.snapTo(1f)
    }
    // 按住左右拖动查看某个点：指示线跟随手指 + 浮层显示当日（当周 / 时段）收支，松手淡出
    var scrubIdx by remember(chartKey) { mutableIntStateOf(-1) }
    var scrubX by remember(chartKey) { mutableFloatStateOf(0f) }
    val scrubAlpha = remember { Animatable(0f) }
    val scrubScope = rememberCoroutineScope()
    fun fadeScrub() {
        val fadingIdx = scrubIdx
        scrubScope.launch {
            scrubAlpha.animateTo(0f, tween(180, easing = QzMotion.EaseStandard))
            if (scrubIdx == fadingIdx) scrubIdx = -1
        }
    }
    fun scrubLabel(i: Int): String = when (period) {
        "week" -> "周${labels.getOrElse(i) { "" }} · ${Dates.shortDate(Dates.addDaysISO(weekStart, i))}"
        "day" -> "${i * 4}–${i * 4 + 4} 时"
        else -> "${month.substring(5, 7).toIntOrNull() ?: 1}月${i + 1}日"
    }
    val trendDesc = "收支趋势折线图（" + when (period) {
        "day" -> "今日"
        "week" -> "本周"
        else -> "本月"
    } + "）：收入合计 ¥${Money.formatCents((incomePoints.sum() * 100f).roundToLong())}，支出合计 ¥${Money.formatCents((expensePoints.sum() * 100f).roundToLong())}。可左右拖动查看各点收入与支出"
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val chartWidth = maxWidth
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(100.dp)
                .semantics { contentDescription = trendDesc }
                .pointerInput(chartKey) {
                    val padPx = 2.dp.toPx()
                    fun idxAt(x: Float): Int {
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
                        return (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { off ->
                            MonthSwipeGate.active = true
                            val next = idxAt(off.x)
                            scrubIdx = next
                            scrubX = off.x
                            scrubScope.launch { scrubAlpha.snapTo(1f) }
                            scrubHaptic.start()
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            scrubX = change.position.x
                            val next = idxAt(change.position.x)
                            if (next != scrubIdx) scrubHaptic.onStep()
                            scrubIdx = next
                        },
                        onDragEnd = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                        onDragCancel = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            clipRect(right = w * drawProgress.value) {
            val padTop = 6.dp.toPx()
            val padBottom = 8.dp.toPx()
            fun yOf(v: Float): Float = padTop + (1f - v / maxValue) * (h - padTop - padBottom)
            fun xOf(i: Int): Float = if (n <= 1) w / 2 else i.toFloat() / (n - 1) * (w - 4.dp.toPx()) + 2.dp.toPx()

            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
            for (f in listOf(0f, 0.5f, 1f)) {
                val y = padTop + f * (h - padTop - padBottom)
                drawLine(c.line.copy(alpha = 0.9f), Offset(0f, y), Offset(w, y), strokeWidth = 1f, pathEffect = dash)
            }
            val incomePath = Path()
            val expensePath = Path()
            for (i in 0 until n) {
                val x = xOf(i)
                val yi = yOf(incomePoints.getOrElse(i) { 0f })
                val ye = yOf(expensePoints.getOrElse(i) { 0f })
                if (i == 0) {
                    incomePath.moveTo(x, yi)
                    expensePath.moveTo(x, ye)
                } else {
                    incomePath.lineTo(x, yi)
                    expensePath.lineTo(x, ye)
                }
            }
            val baseY = h - padBottom
            val incomeFill = Path().apply {
                addPath(incomePath)
                lineTo(xOf(n - 1), baseY)
                lineTo(xOf(0), baseY)
                close()
            }
            val expenseFill = Path().apply {
                addPath(expensePath)
                lineTo(xOf(n - 1), baseY)
                lineTo(xOf(0), baseY)
                close()
            }
            drawPath(
                expenseFill,
                brush = Brush.verticalGradient(listOf(c.ink.copy(alpha = 0.10f), Color.Transparent), startY = padTop, endY = baseY),
            )
            drawPath(
                incomeFill,
                brush = Brush.verticalGradient(listOf(c.income.copy(alpha = 0.20f), Color.Transparent), startY = padTop, endY = baseY),
            )
            drawPath(incomePath, color = c.income, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(expensePath, color = c.ink, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // 最新点高亮
            val lastX = xOf(n - 1)
            drawCircle(c.income, radius = 2.6.dp.toPx(), center = Offset(lastX, yOf(incomePoints.getOrElse(n - 1) { 0f })))
            drawCircle(c.ink, radius = 2.4.dp.toPx(), center = Offset(lastX, yOf(expensePoints.getOrElse(n - 1) { 0f })))
            // 拖动查看：指示线跟随手指、圆点落在最近数据点上、松手淡出
            val si = scrubIdx
            val sa = scrubAlpha.value
            if (si in 0 until n && sa > 0.01f) {
                val lineX = scrubX.coerceIn(0f, w)
                val dotX = xOf(si)
                drawLine(c.ink.copy(alpha = 0.30f * sa), Offset(lineX, padTop), Offset(lineX, h - padBottom), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                drawCircle(c.income, radius = 3.4.dp.toPx(), center = Offset(dotX, yOf(incomePoints.getOrElse(si) { 0f })), alpha = sa)
                drawCircle(c.ink, radius = 3.4.dp.toPx(), center = Offset(dotX, yOf(expensePoints.getOrElse(si) { 0f })), alpha = sa)
            }
            }
        }
        val tipIdx = scrubIdx
        if (tipIdx in 0 until n) {
            val frac = if (n <= 1) 0.5f else tipIdx.toFloat() / (n - 1)
            val tipW = 176.dp
            val tipX = (2.dp + (chartWidth - 4.dp) * frac - tipW / 2)
                .coerceIn(0.dp, (chartWidth - tipW).coerceAtLeast(0.dp))
            val inc = incomePoints.getOrElse(tipIdx) { 0f }
            val exp = expensePoints.getOrElse(tipIdx) { 0f }
            // 浮层跟随较高那条线的数据点高度，贴在其上方；靠近顶部则放下方
            val density = LocalDensity.current
            val padTopPx = with(density) { 6.dp.toPx() }
            val padBottomPx = with(density) { 8.dp.toPx() }
            val hPx = with(density) { 100.dp.toPx() }
            fun yPxOf(v: Float): Float = padTopPx + (1f - v / maxValue) * (hPx - padTopPx - padBottomPx)
            val refY = minOf(yPxOf(inc), yPxOf(exp))
            val tipHPx = with(density) { 46.dp.toPx() }
            val above = refY - tipHPx - with(density) { 8.dp.toPx() }
            val tipYPx = (if (above >= 0f) above else refY + with(density) { 10.dp.toPx() })
                .coerceAtMost(hPx - tipHPx).coerceAtLeast(0f)
            Column(
                Modifier
                    .offset {
                        IntOffset(
                            with(density) { tipX.toPx() }.roundToInt(),
                            tipYPx.roundToInt(),
                        )
                    }
                    .graphicsLayer { alpha = scrubAlpha.value }
                    .width(tipW)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.sheet)
                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(scrubLabel(tipIdx), color = c.ink3, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(1.dp))
                Text(
                    "收 ¥${Money.formatCents((inc * 100f).roundToLong()).removeSuffix(".00")} · 支 ¥${Money.formatCents((exp * 100f).roundToLong()).removeSuffix(".00")}",
                    color = c.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { label ->
                Text(label, color = c.ink3, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun MonthlyBars(data: LedgerData, year: Int, highlightMonth: String) {
    val c = Qz.colors
    val haptic = LocalHapticFeedback.current
    val hapticsOn = LocalHapticsEnabled.current
    val scrubHaptic = remember(haptic, hapticsOn) { ScrubHaptic(haptic, hapticsOn) }
    val series = remember(data, year) {
        // 单次遍历全年流水即得 12 个月收支，避免按月重复全量扫描
        LedgerMath.yearSeries(data, year).mapIndexed { index, (_, income, expense) -> Triple(index + 1, income, expense) }
    }
    val maxValue = maxOf(1L, series.maxOfOrNull { maxOf(it.second, it.third) } ?: 1L)
    val barsKey = "$year-$highlightMonth-${data.transactions.size}"
    val motionOn = LocalMotionEnabled.current
    // 柱状图生长入场：按 barsKey 只播一次（普通重组不重播）
    val grow = remember(barsKey) { Animatable(0f) }
    LaunchedEffect(barsKey) {
        if (motionOn) grow.animateTo(1f, tween(QzMotion.ChartMs, easing = QzMotion.EaseEmphasized)) else grow.snapTo(1f)
    }
    // 按住左右拖动查看某个月的收支；松手浮层淡出
    var scrubIdx by remember(barsKey) { mutableIntStateOf(-1) }
    val scrubAlpha = remember { Animatable(0f) }
    val scrubScope = rememberCoroutineScope()
    fun fadeScrub() {
        val fadingIdx = scrubIdx
        scrubScope.launch {
            scrubAlpha.animateTo(0f, tween(180, easing = QzMotion.EaseStandard))
            if (scrubIdx == fadingIdx) scrubIdx = -1
        }
    }
    // 柱区固定几何：柱子最高 44dp（60dp 柱区内），上方留出的空间刚好能放下 46dp 高的金额浮层
    val barMaxDp = 44f
    // Row 高 122dp、顶部内边距 4dp；列内底部依次是 4dp 内边距 + 16dp 月份标签 + 4dp 间距，柱底固定在 98dp
    val barsBottomDp = 98f
    val barsDesc = buildString {
        append("${year} 年月度收支柱状图，共 12 个月")
        series.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.let { append("；收入最高 ${it.first} 月 ¥${Money.formatCents(it.second)}") }
        series.maxByOrNull { it.third }?.takeIf { it.third > 0 }?.let { append("；支出最高 ${it.first} 月 ¥${Money.formatCents(it.third)}") }
        append("。可左右拖动查看每月收支")
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val chartWidth = maxWidth
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp)
                .padding(top = 4.dp)
                .semantics { contentDescription = barsDesc }
                .pointerInput(barsKey) {
                    fun idxAt(x: Float): Int {
                        val slot = (size.width + 2.dp.toPx()) / 12f
                        return (x / slot).toInt().coerceIn(0, 11)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { off ->
                            MonthSwipeGate.active = true
                            val next = idxAt(off.x)
                            scrubIdx = next
                            scrubScope.launch { scrubAlpha.snapTo(1f) }
                            scrubHaptic.start()
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val next = idxAt(change.position.x)
                            if (next != scrubIdx) scrubHaptic.onStep()
                            scrubIdx = next
                        },
                        onDragEnd = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                        onDragCancel = {
                            MonthSwipeGate.active = false
                            fadeScrub()
                        },
                    )
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            series.forEachIndexed { index, (m, income, expense) ->
                val key = "$year-${m.toString().padStart(2, '0')}"
                val current = key == highlightMonth
                val scrubbed = index == scrubIdx
                val incomeH = if (income > 0) (income.toFloat() / maxValue * barMaxDp).coerceAtLeast(4f) else 0f
                val expenseH = if (expense > 0) (expense.toFloat() / maxValue * barMaxDp).coerceAtLeast(4f) else 0f
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            when {
                                current -> Modifier.clip(RoundedCornerShape(12.dp)).background(c.limeSoft)
                                scrubbed -> Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface2)
                                else -> Modifier
                            },
                        )
                        .padding(vertical = 4.dp, horizontal = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Row(
                        modifier = Modifier
                            .height(60.dp)
                            .graphicsLayer {
                                // 柱体生长：从底部纵向缩放，图层块里读动画值，520ms 动画期间不再逐帧重组 12 列
                                scaleY = grow.value
                                transformOrigin = TransformOrigin(0.5f, 1f)
                            },
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier.width(4.dp).height(incomeH.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(c.income),
                        )
                        Box(
                            Modifier.width(4.dp).height(expenseH.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(c.ink),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    // 固定 16dp 高的标签区，让柱底位置不随字体缩放漂移（用于浮层定位）
                    Box(Modifier.height(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "$m",
                            color = if (current || scrubbed) c.ink else c.ink3,
                            fontSize = 9.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (current || scrubbed) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
        val tipIdx = scrubIdx
        if (tipIdx in series.indices) {
            val (m, income, expense) = series[tipIdx]
            val frac = (tipIdx + 0.5f) / 12f
            val tipW = 176.dp
            val tipX = (chartWidth * frac - tipW / 2).coerceIn(0.dp, (chartWidth - tipW).coerceAtLeast(0.dp))
            // 柱状图浮层贴在该月较高柱子顶端的正上方（按真实柱底 123dp 与柱高推算），始终不压住柱体
            val density = LocalDensity.current
            val tallest = maxOf(income, expense)
            val barHDp = if (tallest > 0) (tallest.toFloat() / maxValue * barMaxDp).coerceAtLeast(4f) * grow.value else 0f
            val barTopDp = barsBottomDp - barHDp
            val tipYDp = (barTopDp - 46f - 6f).coerceAtLeast(1f)
            val tipYPx = with(density) { tipYDp.dp.toPx() }
            Column(
                Modifier
                    .offset {
                        IntOffset(
                            with(density) { tipX.toPx() }.roundToInt(),
                            tipYPx.roundToInt(),
                        )
                    }
                    .graphicsLayer { alpha = scrubAlpha.value }
                    .width(tipW)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.sheet)
                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("$year 年 $m 月", color = c.ink3, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(1.dp))
                Text(
                    "收 ¥${Money.formatCents(income).removeSuffix(".00")} · 支 ¥${Money.formatCents(expense).removeSuffix(".00")}",
                    color = c.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun groupDonutSlices(
    slices: List<LedgerMath.CategorySlice>,
    maxLabels: Int = 5,
): List<LedgerMath.CategorySlice> {
    if (slices.size <= maxLabels) return slices
    val head = slices.take(maxLabels - 1)
    val rest = slices.drop(maxLabels - 1)
    return head + LedgerMath.CategorySlice(
        categoryId = "__rest__",
        name = "其余",
        emoji = "·",
        color = "#8A877E",
        amount = rest.fold(0L) { acc, slice -> acc + slice.amount },
        share = rest.fold(0f) { acc, slice -> acc + slice.share },
    )
}

internal fun shortCatName(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.length > 4) trimmed.take(3) + "…" else trimmed
}

internal fun distributeLabelYs(desired: List<Float>, minY: Float, maxY: Float, gap: Float): List<Float> {
    if (desired.isEmpty()) return emptyList()
    val ys = desired.map { it.coerceIn(minY, maxY) }.toMutableList()
    for (index in 1 until ys.size) ys[index] = maxOf(ys[index], ys[index - 1] + gap)
    if (ys.last() > maxY) {
        ys[ys.size - 1] = maxY
        for (index in ys.size - 2 downTo 0) ys[index] = minOf(ys[index], ys[index + 1] - gap)
    }
    return ys.map { it.coerceIn(minY, maxY) }
}

private data class DonutLabel(
    val slice: LedgerMath.CategorySlice,
    val right: Boolean,
    val anchorX: Float,
    val anchorY: Float,
    val desiredY: Float,
)

/** 预先量好的圆环标签排布：位置 + 文本布局 + 颜色，绘制阶段直接复用 */
private class DonutLabelPaint(
    val item: DonutLabel,
    val y: Float,
    val dotX: Float,
    val startX: Float,
    val gapPx: Float,
    val nameLayout: TextLayoutResult,
    val pctLayout: TextLayoutResult,
    val color: Color,
)

@Composable
internal fun LabeledDonut(
    slices: List<LedgerMath.CategorySlice>,
    total: Long,
    label: String,
    caption: String,
    animKey: String,
    onOpen: () -> Unit,
    maxWidth: Dp = 380.dp,
) {
    val c = Qz.colors
    // 先记下调用方给的宽度上限：进入 BoxWithConstraints 后 maxWidth 会指向圆环的实测宽度
    // 手机端（上限 380dp）中心文字保持原样不动；只有显式传了更小上限（平板双栏）才按比例缩放
    val limitWidth = maxWidth
    val visible = remember(slices) { groupDonutSlices(slices) }
    val measurer = rememberTextMeasurer()
    val motionOn = LocalMotionEnabled.current
    // 首次进入（或切换维度 / 月份）扫入，数据变化时扇区按比例平滑增减
    val reveal = remember(animKey) { Animatable(0f) }
    LaunchedEffect(animKey) {
        if (motionOn) reveal.animateTo(1f, tween(QzMotion.ChartMs, easing = QzMotion.EaseEmphasized)) else reveal.snapTo(1f)
    }
    val shareState = rememberAnimatedSharesState(visible.map { it.categoryId to it.share }, keyPrefix = "donut")
    val donutDesc = "分类构成圆环图，${label} ¥${Money.formatCents(total)}，共 ${slices.size} 个分类：" +
        visible.joinToString("，") { "${it.name} ${Money.percent(it.share)}" }
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)
            .semantics { contentDescription = donutDesc },
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.widthIn(max = maxWidth).fillMaxWidth().aspectRatio(340f / 222f),
            contentAlignment = Alignment.Center,
        ) {
            // 圆环随宽度上限等比缩放（平板双栏传入更小的上限）；此时中心文字与间距同步按比例缩放，
            // 让文字与圆环的相对留白始终和 380dp 原设计一致，任何宽度下都不会压到圆环
            // 注意：这里的 maxWidth 是函数参数（宽度上限），圆环实测宽度要取 this.maxWidth
            val centerScale = if (limitWidth < 380.dp) (this.maxWidth.value / 380f).coerceIn(0.6f, 1f) else 1f
            // 标签锚点 / 避让排序 / 文本测量只在尺寸或切片变化时算一次（drawWithCache 缓存），
            // 揭示动画每帧只重画圆弧与已测好的文字排布，不再每帧做 2N 次文本测量
            Spacer(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val scale = size.width / 340f
                        val cx = 170f * scale
                        val cy = 111f * scale
                        val outer = 62f * scale
                        val radius = 53f * scale
                        val stroke = 18f * scale
                        val gapDeg = if (visible.size > 1) 2.8f else 0f

                        val arcStarts = ArrayList<Float>(visible.size)
                        var startShare = 0f
                        val items = visible.map { slice ->
                            arcStarts.add(startShare)
                            val mid = (startShare + slice.share / 2f) * 360f - 90f
                            startShare += slice.share
                            val rad = Math.toRadians(mid.toDouble())
                            val cosV = cos(rad).toFloat()
                            val sinV = sin(rad).toFloat()
                            DonutLabel(
                                slice = slice,
                                right = cosV >= 0f,
                                anchorX = cx + cosV * (outer + 4f * scale),
                                anchorY = cy + sinV * (outer + 4f * scale),
                                desiredY = cy + sinV * (outer + 24f * scale),
                            )
                        }
                        // 顶部 / 底部至少留出半个标签高度的安全边距，避免被画布裁切
                        val minY = 22f * scale
                        val maxY = 198f * scale
                        val gap = 34f * scale
                        val leftItems = items.filter { !it.right }.sortedBy { it.desiredY }
                        val rightItems = items.filter { it.right }.sortedBy { it.desiredY }
                        val leftYs = distributeLabelYs(leftItems.map { it.desiredY }, minY, maxY, gap)
                        val rightYs = distributeLabelYs(rightItems.map { it.desiredY }, minY, maxY, gap)
                        val labelY = HashMap<String, Float>()
                        leftItems.forEachIndexed { index, item -> labelY[item.slice.categoryId] = leftYs[index] }
                        rightItems.forEachIndexed { index, item -> labelY[item.slice.categoryId] = rightYs[index] }

                        val scaledSp = { design: Float -> (design * scale / (density * fontScale)).sp }
                        val nameStyle = TextStyle(fontSize = scaledSp(12.5f), fontWeight = FontWeight.SemiBold)
                        val shareStyle = TextStyle(fontSize = scaledSp(11f), fontWeight = FontWeight.Medium)
                        val paints = items.map { item ->
                            val y = labelY[item.slice.categoryId] ?: item.desiredY
                            val dotX = if (item.right) 240f * scale else 100f * scale
                            val nameLayout = measurer.measure(shortCatName(item.slice.name), nameStyle)
                            val pctLayout = measurer.measure(Money.percent(item.slice.share), shareStyle)
                            val gapPx = 4f * scale
                            val totalW = nameLayout.size.width + gapPx + pctLayout.size.width
                            val edgeX = if (item.right) 248f * scale else 92f * scale
                            val startX = if (item.right) edgeX else edgeX - totalW
                            DonutLabelPaint(
                                item = item,
                                y = y,
                                dotX = dotX,
                                startX = startX,
                                gapPx = gapPx,
                                nameLayout = nameLayout,
                                pctLayout = pctLayout,
                                color = adaptiveSliceColor(item.slice.color, c.dark, c.limeStrong),
                            )
                        }
                        onDrawBehind {
                            val revealFraction = reveal.value
                            val shares = shareState.value
                            drawCircle(
                                color = c.line.copy(alpha = 0.9f),
                                radius = radius,
                                center = Offset(cx, cy),
                                style = Stroke(width = stroke),
                            )
                            var runShare = 0f
                            visible.forEachIndexed { _, slice ->
                                val share = (shares[slice.categoryId] ?: slice.share).coerceAtLeast(0f)
                                val sweep = (share * 360f * revealFraction - gapDeg * revealFraction)
                                    .coerceAtLeast(if (revealFraction > 0.01f) 0.8f else 0.01f)
                                drawArc(
                                    color = adaptiveSliceColor(slice.color, c.dark, c.limeStrong),
                                    startAngle = -90f + runShare * 360f * revealFraction + gapDeg * revealFraction / 2f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = Offset(cx - radius, cy - radius),
                                    size = Size(radius * 2f, radius * 2f),
                                    style = Stroke(width = stroke),
                                )
                                runShare += share
                            }
                            val labelAlpha = ((revealFraction - 0.45f) / 0.55f).coerceIn(0f, 1f)
                            paints.forEach { p ->
                                drawLine(
                                    color = p.color.copy(alpha = 0.55f * labelAlpha),
                                    start = Offset(p.item.anchorX, p.item.anchorY),
                                    end = Offset(p.dotX, p.y),
                                    strokeWidth = 1f * scale,
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(color = p.color.copy(alpha = labelAlpha), radius = 2.6f * scale, center = Offset(p.dotX, p.y))
                                drawText(
                                    p.nameLayout,
                                    color = c.ink,
                                    alpha = labelAlpha,
                                    topLeft = Offset(p.startX, p.y - p.nameLayout.size.height / 2f),
                                )
                                drawText(
                                    p.pctLayout,
                                    color = c.ink3,
                                    alpha = labelAlpha,
                                    topLeft = Offset(
                                        p.startX + p.nameLayout.size.width + p.gapPx,
                                        p.y - p.pctLayout.size.height / 2f + 1f * scale,
                                    ),
                                )
                            }
                        }
                    },
            )
            val totalText = "¥" + Money.formatCents(total)
            // 金额过长时按长度收一档字号，避免压到圆环
            val amountScale = when {
                totalText.length <= 8 -> 18f
                totalText.length <= 10 -> 16f
                totalText.length <= 12 -> 14f
                else -> 12.5f
            }
            Column(
                modifier = Modifier.clip(CircleShape).hapticClick { onOpen() }
                    .padding((26f * centerScale).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    color = c.ink3,
                    fontSize = (12f * centerScale).sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height((2f * centerScale).dp))
                Text(
                    totalText,
                    color = c.ink,
                    fontSize = (amountScale * centerScale).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.height((2f * centerScale).dp))
                Text(
                    "$caption · 明细",
                    color = c.ink3,
                    fontSize = (11f * centerScale).sp,
                )
            }
        }
    }
}

@Composable
internal fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, color = Qz.colors.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
/** 图表拖动取数的触感节流：跨过数据点才触发，且两次至少间隔 45ms，快速横扫不会连发振动 */
private class ScrubHaptic(
    private val haptic: HapticFeedback,
    private val enabled: Boolean,
) {
    private var lastAt = 0L

    /** 按下开始取数：立即给一次触感 */
    fun start() {
        lastAt = 0L
        fire()
    }

    /** 跨到下一个数据点 */
    fun onStep() = fire()

    private fun fire() {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        if (now - lastAt >= 45L) {
            lastAt = now
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}
