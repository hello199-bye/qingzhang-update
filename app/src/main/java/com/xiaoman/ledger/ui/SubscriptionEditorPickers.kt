package com.xiaoman.ledger.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.domain.Dates
import java.util.Calendar

// 订阅编辑页的日期 / 时间选择器（苹果风：浅灰小胶囊触发，纯白圆角浮层）

internal data class SeCalCell(val iso: String, val day: Int, val inMonth: Boolean)

/** 生成以周一为一周起点的 6×7 月历格子（含前后月的灰色补位日期） */
internal fun buildSeCalendarRows(month: String): List<List<SeCalCell>> {
    val y = month.take(4).toIntOrNull() ?: 2026
    val m = month.substring(5, 7).toIntOrNull() ?: 1
    val first = Calendar.getInstance().apply {
        clear()
        set(y, m - 1, 1)
    }.timeInMillis
    val leading = (Calendar.getInstance().apply { timeInMillis = first }.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val probe = Calendar.getInstance()
    val cells = ArrayList<SeCalCell>(42)
    for (i in 0 until 42) {
        probe.timeInMillis = first
        probe.add(Calendar.DAY_OF_MONTH, i - leading)
        val cy = probe.get(Calendar.YEAR)
        val cm = probe.get(Calendar.MONTH) + 1
        val cd = probe.get(Calendar.DAY_OF_MONTH)
        cells.add(
            SeCalCell(
                iso = "%04d-%02d-%02d".format(cy, cm, cd),
                day = cd,
                inMonth = cy == y && cm == m,
            ),
        )
    }
    return cells.chunked(7)
}

/** 日期行：左侧标签，右侧浅灰小胶囊；点胶囊在下方弹出紧凑小月历浮层（空间不够自动上翻） */
@Composable
internal fun SeDateRow(
    label: String,
    valueISO: String,
    today: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    calendarWidth: Dp,
) {
    SeRow {
        SeLabel(label)
        Spacer(Modifier.weight(1f))
        Box {
            SeDateTrigger(valueISO = valueISO, expanded = expanded, onClick = onToggle)
            if (expanded) {
                SePopup(align = SePopupAlign.End, onDismiss = onDismiss) {
                    SeCalendarPopup(
                        valueISO = valueISO,
                        today = today,
                        onPick = onPick,
                        width = calendarWidth,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SeDateTrigger(valueISO: String, expanded: Boolean, onClick: () -> Unit) {
    SePillSurface(open = expanded, onClick = onClick) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = seSubInk(), modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(Dates.shortDate(valueISO), color = seInk(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        Text(Dates.weekdayOf(valueISO), color = seSubInk(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = seSubInk(),
            modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f },
        )
    }
}

@Composable
internal fun SeTimeTrigger(time: String, open: Boolean, onClick: () -> Unit) {
    SePillSurface(open = open, onClick = onClick) {
        Text(time, color = seInk(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(3.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = seSubInk(),
            modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
        )
    }
}

/** 紧凑小月历浮层：纯白圆角、轻阴影；选中日黑底白字，今天加小圆点，非本月灰色，底部「回到今天」 */
@Composable
internal fun SeCalendarPopup(
    valueISO: String,
    today: String,
    onPick: (String) -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val ink = seInk()
    val sub = seSubInk()
    val hairline = seHairline()
    val dark = Qz.colors.dark
    var viewMonth by remember {
        mutableStateOf(if (Dates.isValidISO(valueISO)) valueISO.take(7) else today.take(7))
    }
    val rows = remember(viewMonth) { buildSeCalendarRows(viewMonth) }
    val yearLabel = viewMonth.take(4)
    val monthNumber = viewMonth.substring(5, 7).toIntOrNull() ?: 1
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .then(
                if (dark) Modifier
                else Modifier.shadow(14.dp, shape, clip = false, ambientColor = Color(0x12000000), spotColor = Color(0x26000000)),
            )
            .width(width)
            .clip(shape)
            .background(sePanelBg())
            .border(0.5.dp, hairline, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(30.dp).clip(CircleShape).hapticClick { viewMonth = Dates.addMonths(viewMonth, -1) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月", tint = ink, modifier = Modifier.size(18.dp))
            }
            Text(
                "${yearLabel}年${monthNumber}月",
                color = ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(94.dp),
            )
            Box(
                Modifier.size(30.dp).clip(CircleShape).hapticClick { viewMonth = Dates.addMonths(viewMonth, 1) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月", tint = ink, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                Box(Modifier.weight(1f).height(22.dp), contentAlignment = Alignment.Center) {
                    Text(wd, color = sub, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { cell ->
                    val selected = cell.iso == valueISO
                    val isToday = cell.iso == today
                    Box(
                        modifier = Modifier.weight(1f).height(34.dp).padding(1.dp)
                            .clip(CircleShape)
                            .background(if (selected) ink else Color.Transparent)
                            .hapticClick { onPick(cell.iso) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            cell.day.toString(),
                            color = when {
                                selected -> if (dark) Color(0xFF1C1C1E) else Color.White
                                !cell.inMonth -> if (dark) Color(0xFF48484A) else Color(0xFFC7C7CC)
                                else -> ink
                            },
                            fontSize = 12.5.sp,
                            fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                        )
                        if (isToday && !selected) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(3.5.dp)
                                    .clip(CircleShape).background(SeSystemRed),
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(0.5.dp).background(hairline))
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .hapticClick { onPick(today) },
            contentAlignment = Alignment.Center,
        ) {
            Text("回到今天", color = ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun SeTimeMenu(
    reminderTime: String,
    onPickHour: (String) -> Unit,
    onPickMinute: (String) -> Unit,
) {
    val c = Qz.colors
    val density = LocalDensity.current
    val rowPx = with(density) { 38.dp.toPx() }
    val visiblePx = with(density) { (224 - 38).dp.toPx() }
    val selectedHour = reminderTime.take(2).ifEmpty { "09" }
    val selectedMinute = reminderTime.takeLast(2).ifEmpty { "00" }
    val hourIndex = (selectedHour.toIntOrNull() ?: 9).coerceIn(0, 23)
    val minuteIndex = (selectedMinute.toIntOrNull() ?: 0).coerceIn(0, 59)
    val hourScroll = rememberScrollState(initial = (hourIndex * rowPx - visiblePx / 2f).toInt().coerceAtLeast(0))
    val minuteScroll = rememberScrollState(initial = (minuteIndex * rowPx - visiblePx / 2f).toInt().coerceAtLeast(0))
    val hours = remember { (0..23).map { it.toString().padStart(2, '0') } }
    val minutes = remember { (0..59).map { it.toString().padStart(2, '0') } }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(12.dp, shape, clip = false, ambientColor = Color(0x12000000), spotColor = Color(0x26000000)),
            )
            .clip(shape)
            .background(sePanelBg())
            .border(0.5.dp, seHairline(), shape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TimeColumn(options = hours, selected = selectedHour, scroll = hourScroll, onPick = onPickHour)
        TimeColumn(options = minutes, selected = selectedMinute, scroll = minuteScroll, onPick = onPickMinute)
    }
}

@Composable
internal fun TimeColumn(
    options: List<String>,
    selected: String,
    scroll: androidx.compose.foundation.ScrollState,
    onPick: (String) -> Unit,
) {
    Column(Modifier.width(60.dp).height(224.dp).verticalScroll(scroll)) {
        options.forEach { value ->
            val active = value == selected
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (active) seFillBg() else Color.Transparent)
                    .hapticClick { onPick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    value,
                    color = if (active) seInk() else seSubInk(),
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun AppRowSkeleton() {
    val c = Qz.colors
    val transition = rememberInfiniteTransition(label = "se-skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "se-skeleton-alpha",
    )
    val base = if (c.dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(base.copy(alpha = alpha)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth(0.62f).height(10.dp).clip(RoundedCornerShape(8.dp)).background(base.copy(alpha = alpha)))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth(0.42f).height(8.dp).clip(RoundedCornerShape(8.dp)).background(base.copy(alpha = alpha * 0.7f)))
        }
    }
}

@Composable
fun StepButton(label: String, onClick: () -> Unit) {
    val c = Qz.colors
    Box(
        Modifier
            .size(48.dp)
            .hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (c.dark) c.insetDeep else c.surface2),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }
}
