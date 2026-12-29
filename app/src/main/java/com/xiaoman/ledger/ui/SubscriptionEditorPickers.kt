package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.SubsBrand
import java.net.URLEncoder
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// 订阅编辑页的日期 / 时间选择器

/** 开始时间 / 结束日期行：标签 + 胶囊触发器，展开时在行下方就地展开应用内日历面板（对应原版 DateField） */
@Composable
internal fun SeDateRow(
    label: String,
    valueISO: String,
    today: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        SeRow {
            SeLabel(label)
            Spacer(Modifier.weight(1f))
            SeDateTrigger(valueISO = valueISO, expanded = expanded, onClick = onToggle)
        }
        if (expanded) {
            SeDateCalendar(
                valueISO = valueISO,
                today = today,
                onPick = onPick,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
internal fun SeDateTrigger(valueISO: String, expanded: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    Row(
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .background(if (c.dark) c.surface2 else c.inset)
            .hapticClick(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(Dates.shortDate(valueISO), color = c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        Text(Dates.weekdayOf(valueISO), color = c.ink3, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(3.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = c.ink3,
            modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f },
        )
    }
}

@Composable
internal fun SeCalNavBtn(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    val c = Qz.colors
    Box(
        modifier = Modifier.size(48.dp).hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = c.ink2, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun RowScope.SeCalDay(day: Int, selected: Boolean, isToday: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .then(
                if (selected && !c.dark) {
                    Modifier.shadow(6.dp, shape, clip = false, ambientColor = Color(0x1A000000), spotColor = Color(0x1F000000))
                } else Modifier,
            )
            .clip(shape)
            .background(if (selected) c.lime else Color.Transparent)
            .then(if (isToday && !selected) Modifier.border(1.dp, c.limeStrong, shape) else Modifier)
            .hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.toString(),
            color = when {
                selected -> if (c.dark) c.limeInk else Color.White
                isToday -> c.ink
                else -> c.ink2
            },
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/** 应用内日历面板（对应原版 DateField 的 .date-calendar）：点击日期即选中并收起，点「回到今天」选今天 */
@Composable
internal fun SeDateCalendar(
    valueISO: String,
    today: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    var viewMonth by remember { mutableStateOf(valueISO.take(7)) }
    var direction by remember { mutableIntStateOf(0) }
    var move by remember { mutableIntStateOf(0) }
    val appear = remember { Animatable(0f) }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(200, easing = SeEase))
        delay(40)
        bring.bringIntoView()
    }
    val shape = RoundedCornerShape(18.dp)
    val year = viewMonth.take(4).toIntOrNull() ?: 2026
    val monthNumber = viewMonth.substring(5, 7).toIntOrNull() ?: 1
    val rows: List<List<Int?>> = remember(viewMonth) {
        val cal = java.util.Calendar.getInstance().apply {
            clear()
            set(year, monthNumber - 1, 1)
        }
        val leading = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        val total = Dates.daysInMonth(year, monthNumber)
        val cells = ArrayList<Int?>(42)
        repeat(leading) { cells.add(null) }
        for (d in 1..total) cells.add(d)
        while (cells.size % 7 != 0) cells.add(null)
        cells.chunked(7)
    }
    Column(
        modifier = modifier.fillMaxWidth()
            .graphicsLayer {
                val t = appear.value.coerceIn(0f, 1f)
                alpha = t
                scaleX = 0.992f + 0.008f * t
                scaleY = 0.992f + 0.008f * t
                translationY = -4.dp.toPx() * (1f - t)
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .bringIntoViewRequester(bring)
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(12.dp, shape, clip = false, ambientColor = Color(0x1420211F), spotColor = Color(0x1A20211F)),
            )
            .clip(shape)
            .background(sePanelBg())
            .border(1.dp, c.line, shape)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SeCalNavBtn(Icons.Rounded.ChevronLeft, "上个月") {
                direction = -1
                viewMonth = Dates.addMonths(viewMonth, -1)
                move++
            }
            key(viewMonth) {
                val bump = remember { Animatable(0f) }
                LaunchedEffect(Unit) { bump.animateTo(1f, tween(220, easing = SeEase)) }
                Text(
                    "${year}年${monthNumber}月",
                    color = c.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.graphicsLayer {
                        val t = bump.value.coerceIn(0f, 1f)
                        alpha = t
                        translationY = 3.dp.toPx() * (1f - t)
                    },
                )
            }
            SeCalNavBtn(Icons.Rounded.ChevronRight, "下个月") {
                direction = 1
                viewMonth = Dates.addMonths(viewMonth, 1)
                move++
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                Box(Modifier.weight(1f).height(26.dp), contentAlignment = Alignment.Center) {
                    Text(wd, color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        key(move) {
            val gridIn = remember { Animatable(0f) }
            LaunchedEffect(Unit) { gridIn.animateTo(1f, tween(220, easing = SeEase)) }
            Column(
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    val t = gridIn.value.coerceIn(0f, 1f)
                    alpha = t
                    translationX = when (direction) {
                        1 -> 14.dp.toPx()
                        -1 -> -14.dp.toPx()
                        else -> 0f
                    } * (1f - t)
                },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEach { day ->
                            if (day == null) {
                                Box(Modifier.weight(1f).height(38.dp))
                            } else {
                                val iso = "$viewMonth-${Dates.pad2(day)}"
                                SeCalDay(
                                    day = day,
                                    selected = iso == valueISO,
                                    isToday = iso == today,
                                    onClick = { onPick(iso) },
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(c.line))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "回到今天",
                color = c.ink2,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).hapticClick { onPick(today) }.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Text(
                "当前选择 ${Dates.shortDate(valueISO)} · ${Dates.weekdayOf(valueISO)}",
                color = c.ink3,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun StepperBtn(icon: ImageVector, enabled: Boolean, contentDescription: String, onClick: () -> Unit) {
    val c = Qz.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .then(if (enabled) Modifier.hapticClick(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(27.dp).clip(CircleShape)
                .background(if (c.dark) c.surface else Color.White)
                .graphicsLayer { alpha = if (enabled) 1f else 0.35f },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = c.ink2, modifier = Modifier.size(14.dp))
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
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(10.dp, shape, clip = false, ambientColor = Color(0x1420211F), spotColor = Color(0x1A20211F)),
            )
            .clip(shape)
            .background(sePanelBg())
            .border(1.dp, c.line, shape)
            .padding(5.dp),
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
    val c = Qz.colors
    Column(Modifier.width(62.dp).height(224.dp).verticalScroll(scroll)) {
        options.forEach { value ->
            val active = value == selected
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (active) c.lime.copy(alpha = 0.22f) else Color.Transparent)
                    .hapticClick { onPick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(value, color = c.ink, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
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
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(base.copy(alpha = alpha)))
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
