package com.xiaoman.ledger.ui

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.tanh
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.domain.CardPalette
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.SubsBrand
import com.xiaoman.ledger.domain.buildBillWeek

@Composable
fun SubscriptionsScreen(
    data: LedgerData,
    onAdd: () -> Unit,
    onEdit: (Subscription) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val today = Dates.todayISO()
    val (monthly, yearly) = remember(data.subscriptions) { LedgerMath.subscriptionTotals(data.subscriptions) }
    val active = remember(data.subscriptions) { LedgerMath.activeSubscriptions(data.subscriptions, Dates.todayISO()) }
    val dueCount = remember(data.subscriptions, today) {
        data.subscriptions.count { sub ->
            if (sub.status != "auto" || LedgerMath.subscriptionEndedByDate(sub, today)) return@count false
            val remain = LedgerMath.daysUntil(LedgerMath.nextRenewalISO(sub, today), today)
            remain >= 0 && remain <= 7
        }
    }
    val week = remember(data.subscriptions, today) { buildBillWeek(data.subscriptions, today) }
    var pickedIso by remember { mutableStateOf<String?>(null) }
    var daySheetIso by remember { mutableStateOf<String?>(null) }
    val selectedIso = pickedIso?.takeIf { picked -> week.days.any { it.iso == picked } } ?: week.defaultIso
    val daySheetDay = week.days.find { it.iso == daySheetIso }
    val breakdown = remember(data.subscriptions) {
        val total = data.subscriptions.sumOf { LedgerMath.subscriptionMonthlyCNY(it) }.coerceAtLeast(1L)
        val grouped = data.subscriptions.groupBy { it.categoryId }.map { (catId, list) ->
            val amount = list.sumOf { LedgerMath.subscriptionMonthlyCNY(it) }
            Triple(catId, amount, amount.toFloat() / total)
        }.sortedByDescending { it.second }
        val palette = listOf("#DDFF72", "#DDEDB4", "#A8CC2E", "#7F9A22", "#556614", "#94A3B8", "#3B3C36")
        grouped.mapIndexed { index, (catId, amount, ratio) ->
            Triple(Meta.subCategory(catId), amount, ratio to palette[index % palette.size])
        }
    }
    var detail by remember { mutableStateOf<Subscription?>(null) }
    // 长按订阅卡弹出的操作菜单
    var menuSub by remember { mutableStateOf<Subscription?>(null) }
    // 共享元素：记录每张订阅卡片图标 / 名称 / 金额在窗口中的位置，打开编辑弹层时从卡片过渡
    val hero = LocalSharedHero.current
    val cardAnchors = remember { mutableMapOf<String, HeroAnchors>() }

    val wide = LocalWideLayout.current
    // 内容块：手机按顺序竖排成 LazyColumn；宽屏拆两栏（左：概览 + 本周账单；右：卡片轮播 + 订阅分布）
    val leadBlocks: List<@Composable () -> Unit> = buildList {
        add {
            Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else QzSpacing.CardRadius))
                        .then(
                            if (c.dark) Modifier.background(c.surface)
                            else Modifier
                                .background(Brush.linearGradient(listOf(Color(0xFF26271F), Color(0xFF15160F))))
                                .drawBehind {
                                    // 右上角青柠柔光：用 drawBehind 直接绘制，不占布局高度（卡片高度只由文字内容决定）
                                    drawRect(
                                        Brush.radialGradient(
                                            colors = listOf(Color(0x55C8F04A), Color(0x00C8F04A)),
                                            center = Offset(size.width - 72.dp.toPx(), 28.dp.toPx()),
                                            radius = 120.dp.toPx(),
                                        ),
                                    )
                                },
                        ),
                ) {
                    // 右上角续费提示胶囊
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (dueCount > 0) c.lime else Color(0x1FFFFFFF))
                            .border(1.dp, if (dueCount > 0) Color(0x66FFFFFF) else Color(0x1FFFFFFF), RoundedCornerShape(50))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (dueCount > 0) Icons.Rounded.NotificationsNone else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (dueCount > 0) c.limeInk else Color(0xFFD5D7CA),
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (dueCount > 0) "本周 $dueCount 个续费" else "近期无续费",
                            color = if (dueCount > 0) c.limeInk else Color(0xFFD5D7CA),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Text("每月订阅", color = if (c.dark) c.ink3 else Color(0xFFC6C9BA), fontSize = 11.5.sp)
                        Spacer(Modifier.height(1.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("¥", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 2.dp, end = 2.dp))
                            Text(Money.formatCents(monthly), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (active.isEmpty()) "还没有订阅 · 每年 ¥0.00" else "${active.size} 个订阅 · 每年 ¥${Money.formatCents(yearly)}",
                            color = if (c.dark) c.ink3 else QzFixed.HeroMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
                Spacer(Modifier.height(QzSpacing.CardGap))
            }
        }
        if (data.subscriptions.isEmpty()) {
            add {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                    QzCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 22.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("🎬" to Color(0xFFD9C8FF), "🎵" to Color(0xFFF7C8E0), "☁️" to Color(0xFFB8ECF2)).forEach { (emoji, bg) ->
                                Box(
                                    Modifier
                                        .padding(horizontal = 4.dp)
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(bg),
                                    contentAlignment = Alignment.Center,
                                ) { Text(emoji, fontSize = 19.sp) }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "还没有订阅",
                            color = c.ink,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "把视频、音乐、效率工具的会员记下来，\n续费和每月开销一目了然。",
                            color = c.ink3,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        LimePillButton(
                            text = "添加第一个订阅",
                            onClick = onAdd,
                            modifier = Modifier.align(Alignment.CenterHorizontally).width(180.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                        Text("🔒 所有订阅数据只保存在本机，不会上传到任何服务器。", color = c.ink3, fontSize = 11.sp)
                    }
                }
            }
        } else {
            add {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                    SubscriptionBillStrip(
                        week = week,
                        selected = selectedIso,
                        onSelect = { pickedIso = it },
                        onOpenDay = { daySheetIso = selectedIso },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
    val sideBlocks: List<@Composable () -> Unit> = buildList {
        if (data.subscriptions.isNotEmpty()) {
            add {
                SubscriptionSwapDeck(
                    subscriptions = data.subscriptions,
                    today = today,
                    onActivate = { detail = it },
                    onLongPress = { menuSub = it },
                    onAnchors = { id, anchors -> cardAnchors[id] = anchors },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }
            if (breakdown.isNotEmpty()) {
                add {
                    Column(Modifier.padding(horizontal = QzSpacing.Page, vertical = 4.dp)) {
                        SubscriptionBreakdownCard(breakdown)
                    }
                }
            }
        }
    }

    // 平板订阅分布（对照原版 subscriptionCategoryBreakdown：只算自动续费且未结束的订阅）
    val wideBreakdown = remember(active) {
        val sum = active.sumOf { LedgerMath.subscriptionMonthlyCNY(it) }.coerceAtLeast(1L)
        val palette = listOf("#DDFF72", "#DDEDB4", "#A8CC2E", "#7F9A22", "#556614", "#94A3B8", "#3B3C36")
        active.groupBy { it.categoryId }
            .map { (catId, list) ->
                val amount = list.sumOf { LedgerMath.subscriptionMonthlyCNY(it) }
                Triple(catId, amount, amount.toFloat() / sum)
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .mapIndexed { index, (catId, amount, ratio) ->
                Triple(Meta.subCategory(catId), amount, ratio to palette[index % palette.size])
            }
    }

    LazyColumn(state = rememberDockListState(), modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = QzSpacing.DockListBottom)) {
        item {
            QzTabTitle(
                "订阅",
                modifier = Modifier.padding(bottom = 10.dp),
                trailing = {
                    CircleIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "添加订阅",
                        onClick = onAdd,
                        size = 38.dp,
                        iconSize = 20.dp,
                        bg = c.surface,
                        border = true,
                    )
                },
            )
        }
        if (!wide) {
            // 手机端保持现状不动
            leadBlocks.forEachIndexed { idx, block -> item(key = "lead-$idx") { block() } }
            sideBlocks.forEachIndexed { idx, block -> item(key = "side-$idx") { block() } }
            if (data.subscriptions.isNotEmpty()) {
                item {
                    Text(
                        "所有订阅数据只保存在本机 · 金额按固定汇率折算为人民币",
                        color = c.ink3,
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page, vertical = 12.dp),
                    )
                }
            }
        } else {
            // 平板端：按原版 Tablet 订阅页还原——左宽右窄 2×2 网格（左：hero + 日期条；右：订阅分布 + 订阅卡轮播）
            if (data.subscriptions.isEmpty()) {
                // 平板端空态：沿用有数据时的两列骨架（左 hero、右空态卡），与填充态宽度一致，不再通栏拉长
                item(key = "wide-empty") {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = QzSpacing.CardGap
                        // 平板右栏收敛为 32%，避免空态 / 分布卡把左栏 Hero 拉出大块空白
                        val rightW = (maxWidth * 0.32f).coerceIn(280.dp, 360.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = QzSpacing.Page),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                            verticalAlignment = Alignment.Top,
                        ) {
                            TabletSubHero(
                                monthly = monthly,
                                yearly = yearly,
                                activeCount = active.size,
                                dueCount = dueCount,
                                totalCount = data.subscriptions.size,
                                modifier = Modifier.weight(1f),
                            )
                            TabletSubEmptyCard(
                                onAdd = onAdd,
                                modifier = Modifier.width(rightW),
                            )
                        }
                    }
                }
            } else {
                item(key = "wide-grid") {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = QzSpacing.CardGap
                        val rightW = (maxWidth * 0.32f).coerceIn(280.dp, 360.dp)
                        Column(Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalAlignment = Alignment.Top,
                            ) {
                                TabletSubHero(
                                    monthly = monthly,
                                    yearly = yearly,
                                    activeCount = active.size,
                                    dueCount = dueCount,
                                    totalCount = data.subscriptions.size,
                                    modifier = Modifier.weight(1f),
                                )
                                TabletSubBreakdown(
                                    breakdown = wideBreakdown,
                                    total = monthly,
                                    modifier = Modifier.width(rightW),
                                )
                            }
                            Spacer(Modifier.height(QzSpacing.CardGap))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalAlignment = Alignment.Top,
                            ) {
                                SubscriptionBillStrip(
                                    week = week,
                                    selected = selectedIso,
                                    onSelect = { pickedIso = it },
                                    onOpenDay = { daySheetIso = selectedIso },
                                    modifier = Modifier.weight(1f),
                                )
                                SubscriptionSwapDeck(
                                    subscriptions = data.subscriptions,
                                    today = today,
                                    onActivate = { detail = it },
                                    onLongPress = { menuSub = it },
                                    onAnchors = { id, anchors -> cardAnchors[id] = anchors },
                                    modifier = Modifier.width(rightW),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "wide-foot") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page, vertical = QzSpacing.CardGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "订阅只保存在本机；搜索图标时会向 App Store 发送关键词。",
                        color = c.ink3,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
    val currentDetail = detail
    if (currentDetail != null) {
        // 若订阅被删除/更新，以最新数据为准
        val live = data.subscriptions.find { it.id == currentDetail.id } ?: currentDetail
        SubscriptionDetailSheet(
            data = data,
            subscription = live,
            onClose = { detail = null },
            onEdit = { sub ->
                detail = null
                // 从卡片进入编辑：记下来源锚点，编辑弹层里图标 / 名称 / 金额从卡片位置过渡
                hero.capture(cardAnchors[sub.id]?.read())
                onEdit(sub)
            },
        )
    }
    val currentDaySheet = daySheetDay
    if (currentDaySheet != null) {
        BillDaySheet(
            day = currentDaySheet,
            onClose = { daySheetIso = null },
            onPick = { bill ->
                val live = data.subscriptions.find { it.id == bill.subscriptionId }
                if (live != null) {
                    daySheetIso = null
                    onEdit(live)
                }
            },
        )
    }
    // 长按卡片：轻微放大抬起（卡片自身绘制）+ 一次重击震动 + 底部操作菜单
    val menuTarget = menuSub?.let { sub -> data.subscriptions.find { it.id == sub.id } ?: sub }
    if (menuTarget != null) {
        Dialog(
            onDismissRequest = { menuSub = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            Box(
                Modifier.fillMaxSize().background(Color(0x55111827)).clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = { menuSub = null },
                ),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visible = shown,
                    enter = fadeIn(tween(QzMotion.MicroMs)) + scaleIn(QzMotion.SpringFollow, initialScale = 0.9f),
                ) {
                    Column(
                        Modifier
                            .width(260.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(c.sheet)
                            .border(1.dp, if (c.dark) Color(0x1FFFFFFF) else Color(0xE6FFFFFF), RoundedCornerShape(22.dp))
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            "${menuTarget.name} · ${Meta.currencySymbol(menuTarget.currency)}${Money.formatCents(menuTarget.amount)}",
                            color = c.ink3,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                        Row(
                            Modifier.fillMaxWidth().hapticClick {
                                menuSub = null
                                detail = null
                                hero.capture(cardAnchors[menuTarget.id]?.read())
                                onEdit(menuTarget)
                            }.padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("编辑订阅", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
                        Row(
                            Modifier.fillMaxWidth().hapticClick {
                                menuSub = null
                                detail = menuTarget
                            }.padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("查看详情", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
                        Box(
                            Modifier.fillMaxWidth().hapticClick { menuSub = null }.padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("取消", color = c.ink2, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionBreakdownCard(breakdown: List<Triple<com.xiaoman.ledger.domain.AssetMeta, Long, Pair<Float, String>>>) {
    val c = Qz.colors
    QzCard(contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("订阅分布", color = c.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text("按分类看每月支出", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "按月折算",
                color = c.ink2,
                fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(c.surface2).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            breakdown.forEach { (meta, amount, ratioPair) ->
                val (ratio, hex) = ratioPair
                val color = parseHexColor(hex, c.limeStrong)
                val barGrow = rememberGrowFraction(ratio.coerceIn(0f, 1f))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(8.dp))
                        Text(meta.label, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("¥" + Money.formatCents(amount), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                        Text(Money.percent(ratio), color = c.ink3, fontSize = 12.sp, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(c.line)) {
                        Box(
                            Modifier.fillMaxWidth().height(4.dp)
                                .graphicsLayer {
                                    // 占比条生长：在图层块读动画值，只更新 scaleX，不重建列表
                                    scaleX = barGrow.value
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(RoundedCornerShape(50))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

/* ---------------- 滑动订阅卡片（SubscriptionCardSwap 1:1 移植） ---------------- */

private const val SWAP_BENCH_W = 390f
private const val SWAP_BENCH_H = 292f
private const val SWAP_BAND = 140f
private const val SWAP_DIST = 64f
private const val SWAP_FLICK_DIST = 22f
private const val SWAP_FLICK_SPEED = 0.55f
private const val SWAP_SLOP = 6f
private const val SWAP_SUPPRESS_MS = 360L

private val SwapEase = CubicBezierEasing(0.22f, 0.77f, 0.23f, 1f)
private val DotEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** 单张卡的位置动画 + 拖拽位移（对应 SubscriptionCardSwap 的 DOM transition + 内联 transform） */
private class SwapCardHolder(initialPos: Int, private val scope: CoroutineScope) {
    val posAnim = Animatable(initialPos.toFloat())
    var targetPos by mutableIntStateOf(initialPos)
    var dragX by mutableFloatStateOf(0f)
    var dragY by mutableFloatStateOf(0f)
    var dragging by mutableStateOf(false)
    private var dragJob: Job? = null

    fun animatePosTo(target: Int) {
        targetPos = target
        scope.launch {
            // 切换使用弹簧吸附（统一规范：阻尼 0.88 / 刚度 420，无过冲）
            posAnim.animateTo(target.toFloat(), animationSpec = QzMotion.SpringFollow)
        }
    }

    fun startDrag() {
        dragJob?.cancel()
        dragging = true
    }

    fun setDrag(x: Float, y: Float) {
        dragX = x
        dragY = y
    }

    /** 松手 / 取消：位移用弹簧回弹到原位（统一规范，无过冲） */
    fun easeDragBack() {
        dragging = false
        val sx = dragX
        val sy = dragY
        dragJob?.cancel()
        if (sx == 0f && sy == 0f) return
        dragJob = scope.launch {
            coroutineScope {
                launch {
                    animate(sx, 0f, animationSpec = QzMotion.SpringGentle) { v, _ -> dragX = v }
                }
                launch {
                    animate(sy, 0f, animationSpec = QzMotion.SpringGentle) { v, _ -> dragY = v }
                }
            }
        }
    }

    fun endDragInstant() {
        dragJob?.cancel()
        dragging = false
        dragX = 0f
        dragY = 0f
    }
}

@Composable
private fun SubscriptionSwapDeck(
    subscriptions: List<Subscription>,
    today: String,
    onActivate: (Subscription) -> Unit,
    modifier: Modifier = Modifier,
    onAnchors: (String, HeroAnchors) -> Unit = { _, _ -> },
    onLongPress: (Subscription) -> Unit = {},
) {
    val c = Qz.colors
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var orderIds by remember { mutableStateOf(subscriptions.map { it.id }) }
    var cycle by remember { mutableIntStateOf(0) }
    var suppressUntil by remember { mutableLongStateOf(0L) }
    val holders = remember {
        mutableMapOf<String, SwapCardHolder>().apply {
            orderIds.forEachIndexed { index, id -> put(id, SwapCardHolder(index, scope)) }
        }
    }

    // 同步订阅列表：保留已有顺序，移除已删除，新订阅追加到末尾
    LaunchedEffect(subscriptions) {
        val ids = subscriptions.map { it.id }
        val idSet = ids.toSet()
        val kept = orderIds.filter { it in idSet }
        val next = kept + ids.filter { it !in kept }
        if (next != orderIds) orderIds = next
        holders.keys.retainAll(idSet)
        next.forEachIndexed { index, id ->
            if (holders[id] == null) holders[id] = SwapCardHolder(index, scope)
        }
    }
    // 顺序变化 → 各卡位置动画（540ms 缓动）
    LaunchedEffect(orderIds) {
        orderIds.forEachIndexed { index, id ->
            val holder = holders[id] ?: return@forEachIndexed
            if (holder.targetPos != index) holder.animatePosTo(index)
        }
    }

    val byId = remember(subscriptions) { subscriptions.associateBy { it.id } }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = (maxWidth.value / SWAP_BENCH_W).coerceAtMost(1f)
        val hostH = (SWAP_BENCH_H * scale).roundToInt().dp
        Box(Modifier.fillMaxWidth().height(hostH)) {
            // 390×292 设计稿舞台：整体从左到右按 scale 缩小，顶部居中。
            // 舞台尺寸固定为 390×292 不被宿主约束压缩（wrapContentSize unbounded），否则窄列下
            // 舞台高度被压到 hostH、底部「拖动切换 · 轻点详情」文字落在舞台外被裁掉。
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
                Box(
                    modifier = Modifier
                        .width(SWAP_BENCH_W.dp)
                        .height(SWAP_BENCH_H.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        },
                ) {
                // 青柠柔光圆
                Box(
                    modifier = Modifier
                        .offset(x = 45.dp, y = 2.dp)
                        .size(300.dp)
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0x24DDFF72), Color(0x00DDFF72)),
                                    center = center,
                                    radius = size.minDimension / 2f,
                                ),
                                radius = size.minDimension / 2f,
                                alpha = if (c.dark) 0.55f else 1f,
                            )
                        },
                )
                // 透视舞台：等效 perspective: 700px; perspective-origin: 165px 120px（矩阵内实现）
                Box(Modifier.offset(x = 30.dp, y = 38.dp).size(330.dp, 200.dp)) {
                    orderIds.forEachIndexed { position, id ->
                        val sub = byId[id]
                        val holder = holders[id]
                        if (sub != null && holder != null) {
                            key(id) {
                                // 锚点容器随卡片存在：只登记一次，滚动 / 拖动卡片都不触发重组
                                val cardAnchor = remember(id) { HeroAnchors() }
                                SideEffect { onAnchors(id, cardAnchor) }
                                SwapCardLayer(
                                    subscription = sub,
                                    position = position,
                                    holder = holder,
                                    anchors = cardAnchor,
                                    today = today,
                                    onActivate = { onActivate(sub) },
                                    onLongPress = { onLongPress(sub) },
                                    onSwap = {
                                        if (orderIds.size > 1) {
                                            orderIds = orderIds.drop(1) + orderIds.first()
                                            cycle += 1
                                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    markSuppressed = { suppressUntil = SystemClock.uptimeMillis() + SWAP_SUPPRESS_MS },
                                    canClick = { SystemClock.uptimeMillis() >= suppressUntil },
                                )
                            }
                        }
                    }
                }
                // 圆点指示（最多 4 个）：宽度随当前卡片滑动连续形变（弹簧跟随 cycle，而不是到点才跳格）
                val dotCount = minOf(4, orderIds.size)
                if (dotCount > 0) {
                    val cyclePos by animateFloatAsState(
                        targetValue = cycle.toFloat(),
                        animationSpec = QzMotion.SpringFollow.respectMotion(LocalMotionEnabled.current),
                        label = "swap-dot-cycle",
                    )
                    val activeColor = if (c.dark) Color(0xFFF7F4EC) else Color(0xFF343A35)
                    val idleColor = if (c.dark) Color(0x3DF7F4EC) else Color(0x47343A35)
                    Row(
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 250.dp).height(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (i in 0 until dotCount) {
                            // 到当前指示位置的循环距离（0 = 完全激活），宽 6dp ↔ 18dp 连续形变
                            var best = Float.MAX_VALUE
                            for (k in -1..1) {
                                val d = kotlin.math.abs(cyclePos - (i + k * dotCount))
                                if (d < best) best = d
                            }
                            val weight = (1f - best).coerceIn(0f, 1f)
                            val dotW = (6f + 12f * weight).dp
                            Box(
                                Modifier.width(dotW).height(6.dp).clip(RoundedCornerShape(50))
                                    .background(lerp(idleColor, activeColor, weight)),
                            )
                        }
                    }
                }
                Text(
                    if (orderIds.size > 1) "拖动切换 · 轻点详情" else "轻点查看详情",
                    color = c.ink3,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 266.dp),
                )
                }
            }
        }
    }
}

@Composable
private fun SwapCardLayer(
    subscription: Subscription,
    position: Int,
    holder: SwapCardHolder,
    anchors: HeroAnchors,
    today: String,
    onActivate: () -> Unit,
    onSwap: () -> Unit,
    markSuppressed: () -> Unit,
    canClick: () -> Boolean,
    onLongPress: () -> Unit = {},
) {
    val d = LocalDensity.current
    val scope = rememberCoroutineScope()
    val hapticFx = rememberQzHaptic()
    val curOnActivate by rememberUpdatedState(onActivate)
    val curOnLongPress by rememberUpdatedState(onLongPress)
    val curOnSwap by rememberUpdatedState(onSwap)
    val curMarkSuppressed by rememberUpdatedState(markSuppressed)
    val curCanClick by rememberUpdatedState(canClick)

    val hidden = position > 3
    val z = if (position == 0) (if (holder.dragging) 7f else 4f) else maxOf(1f, 4f - position)
    val palette = remember(subscription.name, subscription.colorKey, subscription.color, position) {
        SubsBrand.palette(subscription.name, subscription.colorKey, subscription.color, position)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(z)
            .graphicsLayer { alpha = if (hidden) 0f else 1f }
            .then(
                if (position == 0) {
                    Modifier.pointerInput(subscription.id) {
                        val dpScale = d.density
                        val bandPx = SWAP_BAND * dpScale
                        val slopPx = SWAP_SLOP * dpScale
                        val longTimeout = viewConfiguration.longPressTimeoutMillis
                        val timerScope = scope
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            val startY = down.position.y
                            val startedAt = down.uptimeMillis
                            holder.startDrag()
                            var dragX = 0f
                            var dragY = 0f
                            var moved = false
                            var upTime = 0L
                            var cancelled = false
                            var longPressed = false
                            // 长按计时器（手指按住不动时没有移动事件，用定时器触发）
                            val longJob = timerScope.launch {
                                delay(longTimeout)
                                if (!moved && !cancelled && upTime == 0L && !longPressed) {
                                    longPressed = true
                                    hapticFx(QzHaptic.Heavy)
                                    holder.endDragInstant()
                                    curMarkSuppressed()
                                    curOnLongPress()
                                }
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) {
                                    upTime = ch.uptimeMillis
                                    break
                                }
                                if (longPressed) {
                                    ch.consume()
                                    continue
                                }
                                if (ch.isConsumed) {
                                    cancelled = true
                                    break
                                }
                                val dx = ch.position.x - startX
                                val dy = ch.position.y - startY
                                if (!moved) {
                                    val ax = abs(dx)
                                    val ay = abs(dy)
                                    if (ax <= slopPx && ay <= slopPx) continue
                                    if (ay > ax) {
                                        cancelled = true
                                        break
                                    }
                                    moved = true
                                    longJob.cancel()
                                }
                                ch.consume()
                                dragX = bandPx * tanh(dx / bandPx)
                                dragY = bandPx * tanh(dy / bandPx)
                                holder.setDrag(dragX, dragY)
                            }
                            longJob.cancel()
                            if (longPressed) {
                                // 菜单已弹出，不触发轻点详情
                            } else if (cancelled) {
                                holder.easeDragBack()
                            } else if (moved) {
                                holder.easeDragBack()
                                curMarkSuppressed()
                                val horizontalDp = abs(dragX) / dpScale
                                val elapsed = maxOf(1L, upTime - startedAt)
                                val speed = horizontalDp / elapsed
                                if (horizontalDp >= SWAP_DIST || (horizontalDp > SWAP_FLICK_DIST && speed > SWAP_FLICK_SPEED)) {
                                    curOnSwap()
                                }
                            } else if (upTime > 0L) {
                                holder.endDragInstant()
                                if (curCanClick()) curOnActivate()
                            } else {
                                holder.endDragInstant()
                            }
                        }
                    }
                } else Modifier,
            ),
    ) {
        // 卡面：位置变换 + 拖拽位移通过 drawWithContent 的矩阵施加（390 设计稿空间）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val ds = density
                    val o = Offset(165f * ds, 100f * ds)
                    val po = Offset(165f * ds, 120f * ds)
                    val p = if (hidden) 4f else holder.posAnim.value
                    val dragX = if (hidden) 0f else holder.dragX
                    val dragY = if (hidden) 0f else holder.dragY
                    val theta = Math.toRadians((3.0 * minOf(p, 1f)).toDouble())
                    val s = 700f / (700f + 54f * p)
                    val m = android.graphics.Matrix()
                    m.postTranslate(-o.x, -o.y)
                    m.postSkew(0f, tan(theta).toFloat())
                    // 后层卡片轻微反向旋转，层叠更有纵深
                    m.postRotate(-1.1f * minOf(p, 1f), o.x, o.y)
                    m.postTranslate(o.x + 16f * p * ds, o.y - 13f * p * ds)
                    m.postScale(s, s, po.x, po.y)
                    if (dragX != 0f || dragY != 0f) {
                        m.postTranslate(-o.x, -o.y)
                        // 拖动时按位移方向倾斜（阻尼后的位移，越拖越斜但不夸张）
                        m.postRotate(0.06f * (dragX / ds), 0f, 0f)
                        m.postTranslate(o.x + dragX, o.y + dragY)
                    }
                    val canvas = drawContext.canvas.nativeCanvas
                    val saved = canvas.save()
                    canvas.concat(m)
                    drawContent()
                    canvas.restoreToCount(saved)
                },
        ) {
            SwapCardFace(subscription = subscription, palette = palette, today = today, holder = holder, anchors = anchors)
        }
    }
}

@Composable
private fun SwapCardFace(
    subscription: Subscription,
    palette: CardPalette,
    today: String,
    holder: SwapCardHolder? = null,
    anchors: HeroAnchors,
) {
    val c = Qz.colors
    // 共享元素锚点：只绑定节点坐标引用（普通字段），滚动 / 卡片拖动时不再每帧写 Rect 状态触发重组
    val from = parseHexColor(palette.from, Color(0xFF26271F))
    val to = parseHexColor(palette.to, Color(0xFF15160F))
    val shape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (LocalWideLayout.current) QzSpacing.CardRadius else 20.dp)
    val cycleLabel = Meta.cycleLabel(subscription.cycle)
    val endedByDate = LedgerMath.subscriptionEndedByDate(subscription, today)
    val nextRenewal = LedgerMath.nextRenewalISO(subscription, today)
    val renewal = if (endedByDate) (subscription.endDate?.takeIf { it.isNotBlank() } ?: nextRenewal) else nextRenewal
    val dateLine = "${Dates.shortDate(renewal)} ${Dates.weekdayOf(renewal)}"
    val amountText = Meta.currencySymbol(subscription.currency) + Money.formatCents(subscription.amount)
    val days = LedgerMath.daysUntil(nextRenewal, today)
    val due = when {
        subscription.status == "paused" -> "已暂停"
        subscription.status == "ended" -> "已结束"
        endedByDate -> "已到期"
        days < 0 -> "已到期"
        days == 0L -> "今天"
        days == 1L -> "明天"
        days == 2L -> "后天"
        else -> "${days}天后"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 视差：拖动时卡面内容相对卡片外框轻微反向偏移，增强层次
            .graphicsLayer {
                translationX = -(holder?.dragX ?: 0f) * 0.10f
                translationY = -(holder?.dragY ?: 0f) * 0.06f
            }
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(
                    elevation = 14.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color(0x0A20211F),
                    spotColor = Color(0x0F20211F),
                ),
            )
            .clip(shape)
            .drawBehind {
                // linear-gradient(163deg, var(--acc-to) 0%, var(--acc-from) 96%)
                val rad = Math.toRadians(163.0)
                val dx = sin(rad).toFloat()
                val dy = -cos(rad).toFloat()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
                drawRect(
                    Brush.linearGradient(
                        0f to to,
                        0.96f to from,
                        1f to from,
                        start = Offset(cx - dx * half, cy - dy * half),
                        end = Offset(cx + dx * half, cy + dy * half),
                    ),
                )
                // radial-gradient(120% 95% at 16% -14%, rgba(255,255,255,.16), transparent 56%)
                drawRect(ellipticalRadial(Color(0x29FFFFFF), 0.16f, -0.14f, 1.20f, 0.95f, 0.56f))
                // inset 0 1px 0 rgba(255,255,255,.1)
                drawRect(Color(0x1AFFFFFF), Offset.Zero, Size(size.width, 1.dp.toPx()))
            },
    ) {
        // 头部：图标 / 名称 + 周期 / 到期提示
        Row(
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val showImage = subscription.iconKind == "app" && subscription.icon.isNotBlank()
            val bitmap by rememberRemoteBitmap(if (showImage) subscription.icon else null)
            val emoji = if (subscription.iconKind == "emoji" && subscription.icon.isNotBlank()) {
                subscription.icon
            } else {
                Meta.subCategory(subscription.categoryId).emoji
            }
            val iconShape = RoundedCornerShape(13.dp)
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .heroAnchor(anchors.icon)
                    .shadow(
                        elevation = 4.dp,
                        shape = iconShape,
                        clip = false,
                        ambientColor = Color(0x38000000),
                        spotColor = Color(0x38000000),
                    )
                    .clip(iconShape)
                    .drawBehind {
                        // linear-gradient(150deg, var(--acc-from), var(--acc-to))
                        val rad = Math.toRadians(150.0)
                        val dx = sin(rad).toFloat()
                        val dy = -cos(rad).toFloat()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
                        drawRect(
                            Brush.linearGradient(
                                listOf(from, to),
                                start = Offset(cx - dx * half, cy - dy * half),
                                end = Offset(cx + dx * half, cy + dy * half),
                            ),
                        )
                    }
                    .border(2.dp, Color.White.copy(alpha = 0.92f), iconShape),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = subscription.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Text(emoji.ifBlank { subscription.name.trim().take(1).ifEmpty { "✨" } }, fontSize = 24.sp, lineHeight = 24.sp)
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f).padding(top = 2.dp)) {
                Text(
                    subscription.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight(650),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heroAnchor(anchors.name),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    cycleLabel,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(11.dp))
            // 临近扣费：倒计时胶囊颜色随剩余天数渐变（灰白 → 暖黄 → 提醒亮黄），最后一天克制脉冲一次
            val soon = subscription.status == "auto" && !endedByDate && days in 0..7
            val dueBg by animateColorAsState(
                targetValue = when {
                    !soon -> Color.Transparent
                    days <= 1 -> Color(0xFFFFE08A)
                    days <= 3 -> Color(0xFFFFF0C2)
                    else -> Color(0x33FFFFFF)
                },
                animationSpec = tween(360, easing = QzMotion.EaseStandard),
                label = "sub-due-bg",
            )
            val dueInk = if (soon && days <= 3) Color(0xFF3A2E0A) else Color.White
            val remindPulse = remember { Animatable(0f) }
            var pulsedOnce by remember(subscription.id) { mutableStateOf(false) }
            LaunchedEffect(soon, days) {
                if (soon && days <= 1 && !pulsedOnce) {
                    pulsedOnce = true
                    remindPulse.snapTo(1f)
                    remindPulse.animateTo(0f, tween(720, easing = QzMotion.EaseEmphasized))
                }
            }
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .graphicsLayer {
                        val p = remindPulse.value
                        val s = 1f + 0.08f * p
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(50))
                    .background(dueBg)
                    .padding(horizontal = if (soon) 8.dp else 0.dp, vertical = if (soon) 2.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    due,
                    color = dueInk,
                    fontSize = 24.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight(800),
                    letterSpacing = (-0.24).sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        // 底部：金额 / 续费日期
        Row(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                amountText,
                color = Color.White,
                fontSize = 33.sp,
                lineHeight = 34.65.sp,
                fontWeight = FontWeight(750),
                letterSpacing = (-0.66).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).alignByBaseline().heroAnchor(anchors.amount),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                dateLine,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 14.sp,
                lineHeight = 16.8.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}


/* ---------------- 平板订阅页（对照原版 Tablet Subscriptions 2×2 还原，仅 wide 使用） ---------------- */

@Composable
private fun TabletSubHero(
    monthly: Long,
    yearly: Long,
    activeCount: Int,
    dueCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val dark = c.dark
    val shape = RoundedCornerShape(QzSpacing.cardRadius)
    val due = dueCount > 0
    Box(
        modifier = modifier
            .then(
                if (dark) Modifier
                else Modifier.shadow(
                    elevation = 6.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color(0x0D20211F),
                    spotColor = Color(0x1620211F),
                ),
            )
            .clip(shape)
            .background(c.sheet)
            .then(
                if (dark) Modifier
                else Modifier.border(1.dp, c.line, shape).drawBehind {
                    val w = size.width
                    val h = size.height
                    // 浅色 hero 两团荧光：右上强光 + 左下弱光（深色保持 #1C1C1E 纯色）
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color(0x6BC8F04A), Color.Transparent),
                            center = Offset(w, -h * 0.30f),
                            radius = maxOf(w * 1.2f, h * 1.7f),
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color(0x1FC8F04A), Color.Transparent),
                            center = Offset(0f, h * 1.2f),
                            radius = maxOf(w * 0.7f, h),
                        )
                    )
                    // 右上角细弧装饰（.sub-hero-glow：220dp 圆，top -96dp、right -64dp；卡片 overflow hidden 裁掉外溢）
                    val r = 110.dp.toPx()
                    val cx = w + 64.dp.toPx() - r
                    val cy = -96.dp.toPx() + r
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x24C8F04A), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = r,
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                    )
                    drawCircle(
                        color = Color(0x33A8CC2E),
                        radius = r - 0.5.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(QzSpacing.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(c.limeSoft)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        "每月订阅",
                        color = c.limeDeep,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "¥",
                        color = c.ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp, end = 2.dp),
                    )
                    AnimatedMoney(
                        cents = monthly,
                        style = TextStyle(
                            color = c.ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        ),
                        symbol = false,
                    )
                }
            }
            // 右侧：年度折算 + 续费提示胶囊（贴右对齐，把宽卡片的横向空间用起来）
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    when {
                        activeCount > 0 -> "$activeCount 个订阅 · 每年 ¥${Money.formatCents(yearly)}"
                        totalCount > 0 -> "暂无自动续费 · 每年 ¥${Money.formatCents(yearly)}"
                        else -> "还没有订阅 · 每年 ¥0.00"
                    },
                    color = c.ink3,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                if (activeCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (due) c.limeStrong else c.limeSoft)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (due) Icons.Rounded.NotificationsNone else Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = if (due) QzFixed.LimeInk else c.limeDeep,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (due) "本周 $dueCount 个续费" else "近期无续费",
                            color = if (due) QzFixed.LimeInk else c.limeDeep,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletSubBreakdown(
    breakdown: List<Triple<com.xiaoman.ledger.domain.AssetMeta, Long, Pair<Float, String>>>,
    total: Long,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    QzCard(modifier = modifier, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("订阅分布", color = c.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text("按分类看每月支出", color = c.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.surface2)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text("按月折算", color = c.ink2, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SubDonut(slices = breakdown, total = total, modifier = Modifier.size(96.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                breakdown.forEach { (meta, amount, ratioPair) ->
                    val (ratio, hex) = ratioPair
                    val color = parseHexColor(hex, c.limeStrong)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            meta.label,
                            color = c.ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("¥${Money.formatCents(amount)}", color = c.ink2, fontSize = 11.5.sp, maxLines = 1)
                        Text(
                            Money.percent(ratio),
                            color = c.ink3,
                            fontSize = 10.5.sp,
                            modifier = Modifier.width(30.dp),
                            textAlign = TextAlign.End,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 原版 SubscriptionDonut：140 视框圆环 r56 线宽 15，1.1% 间隙分段，中心「¥总额 / 每月」 */
@Composable
private fun SubDonut(
    slices: List<Triple<com.xiaoman.ledger.domain.AssetMeta, Long, Pair<Float, String>>>,
    total: Long,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(QzMotion.ChartMs, easing = QzMotion.EaseEmphasized))
    }
    // 扇区比例：数据变化时平滑增减（在 Canvas 的绘制块里读，动画每帧只重绘）
    val shareState = rememberAnimatedSharesState(slices.map { it.first.id to it.third.first }, keyPrefix = "subdonut")
    // 扇区颜色只在切片 / 主题色变化时解析一次，揭示动画每帧不再重复 parseHexColor
    val segColors = remember(slices, c.limeStrong) {
        slices.map { parseHexColor(it.third.second, c.limeStrong) }
    }
    val desc = "订阅分类分布，每月共 ${Money.compactCents(total)} 元"
    Box(
        modifier = modifier.semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = size.minDimension * 15f / 140f
            val radius = size.minDimension * 56f / 140f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color = c.line, radius = radius, center = center, style = Stroke(width = stroke))
            val progress = reveal.value
            val shares = shareState.value
            val gapDeg = if (slices.size > 1) 360f * 1.1f / 100f else 0f
            var startAngle = -90f
            slices.forEachIndexed { index, (meta, _, ratioPair) ->
                val ratio = (shares[meta.id] ?: ratioPair.first).coerceAtLeast(0f)
                val sweep = (ratio * 360f * progress - gapDeg)
                    .coerceAtLeast(if (progress > 0.01f) 0.4f else 0f)
                drawArc(
                    color = segColors[index],
                    startAngle = startAngle + gapDeg / 2f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke),
                )
                startAngle += ratio * 360f * progress
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "¥${Money.compactCents(total)}",
                color = c.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
            )
            Spacer(Modifier.height(1.dp))
            Text("每月", color = c.ink3, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TabletSubEmptyCard(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val c = Qz.colors
    // 空态卡按内容自然高度，不再为了与 Hero 等高而拉伸留白
    QzCard(modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp)) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("🎬" to Color(0xFFD9C8FF), "🎵" to Color(0xFFF7C8E0), "☁️" to Color(0xFFB8ECF2)).forEach { (emoji, bg) ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(bg),
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 19.sp) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "还没有订阅",
                color = c.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "把视频、音乐、效率工具的会员记下来，\n续费和每月开销一目了然。",
                color = c.ink3,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            LimePillButton(
                text = "添加第一个订阅",
                onClick = onAdd,
                modifier = Modifier.width(180.dp),
            )
        }
    }
}
