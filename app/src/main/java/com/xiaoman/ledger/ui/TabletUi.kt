package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koaidev.backdrop.backdrops.LayerBackdrop
import com.koaidev.backdrop.backdrops.emptyBackdrop
import com.koaidev.backdrop.components.LiquidBottomTabs
import com.koaidev.backdrop.drawBackdrop
import com.koaidev.backdrop.effects.blur
import com.koaidev.backdrop.effects.lens
import com.koaidev.backdrop.effects.vibrancy
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge
import kotlinx.coroutines.launch
import kotlin.math.abs

/* ---------------- 平板左侧竖向液态玻璃任务栏 ---------------- */

/** 栏厚 62dp（同手机底栏） */
private val RAIL_THICKNESS = 62.dp

/** 主胶囊长 232dp（4 个页面入口 × 56dp + 上下 4dp 内边距）；「记一笔」像手机一样单独一颗 56dp 圆形胶囊在下方 */
private val RAIL_LENGTH = 232.dp
private val RAIL_ADD_GAP = 12.dp
private val RAIL_ADD_SIZE = 56.dp

/**
 * 平板左侧竖向液态玻璃任务栏（竖排版 LiquidBottomTabs，见 LiquidRail.kt）：
 * - 主胶囊：栏厚 62dp、长 232dp，胶囊圆角，从上到下 4 个页面入口：首页 / 统计 / 订阅 / 我的（原图标），
 *   分类页由「我的」进入、归在「我的」；
 * - 「记一笔」像手机一样单独做一颗 56dp 圆形玻璃胶囊，排在主胶囊下方；
 * - 按住选中项 / 上下拖动时透镜胶囊升起并跟手移动，松手吸附到最近入口，跨入口松手直接切换页面；
 * - 页面层通过 [backdrop] 提供折射源；关闭「液态玻璃」开关时退回实色栏，不采样背景。
 */
@Composable
fun TabletRail(
    tab: QzTab,
    backdrop: LayerBackdrop,
    onTab: (QzTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    addExpanded: Boolean = false,
) {
    val c = Qz.colors
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val glassEnabled = LocalGlassEnabled.current
    val addRotation by animateFloatAsState(
        targetValue = if (addExpanded) 45f else 0f,
        animationSpec = QzMotion.SpringFollow.respectMotion(LocalMotionEnabled.current),
        label = "rail-add-rotate",
    )

    // 4 个页面入口：首页 / 统计 / 订阅 / 我的（原图标）
    val entries: List<RailEntry> = remember {
        listOf(
            RailEntry(QzTab.Home, QzTab.Home.icon, QzTab.Home.label),
            RailEntry(QzTab.Stats, QzTab.Stats.icon, QzTab.Stats.label),
            RailEntry(QzTab.Subs, QzTab.Subs.icon, QzTab.Subs.label),
            RailEntry(QzTab.More, QzTab.More.icon, QzTab.More.label),
        )
    }
    // 当前页对应的入口下标（分类页由「我的」进入，归在「我的」）
    val selectedIndex = when (tab) {
        QzTab.Home -> 0
        QzTab.Stats -> 1
        QzTab.Subs -> 2
        else -> 3
    }
    val selectedState = rememberUpdatedState(selectedIndex)
    val currentOnTab by rememberUpdatedState(onTab)
    val currentOnAdd by rememberUpdatedState(onAdd)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)

    // 平板任务栏选中图标/文字色：浅色用炭黑 QzFixed.LimeInk（原深绿 #15803D），深色保持青柠；
    // 选中胶囊仍是原来的 10% 黑白淡药丸，按压/拖动升起的透镜采样同一选中色（图标剪影 = accent）
    val accent = if (c.dark) c.lime else QzFixed.LimeInk
    val idleInk = c.ink2
    val container = if (glassEnabled) {
        if (c.dark) Color(0xFF1C1C1E).copy(alpha = 0.55f) else Color(0xFFFFFFFF).copy(alpha = 0.82f)
    } else {
        if (c.dark) c.surface else c.surface
    }
    val dockBackdrop = if (glassEnabled) backdrop else emptyBackdrop()

    Box(modifier.systemBarsPadding().padding(start = 19.dp)) {
        Column(
            modifier = Modifier.width(RAIL_THICKNESS),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RAIL_ADD_GAP),
        ) {
            VerticalLiquidTabs(
                selectedTabIndex = { selectedState.value },
                onTabSelected = { index -> entries.getOrNull(index)?.target?.let { currentOnTab(it) } },
                backdrop = dockBackdrop,
                tabsCount = entries.size,
                modifier = Modifier.width(RAIL_THICKNESS).height(RAIL_LENGTH),
                contentPadding = 4.dp,
                shape = CircleShape,
                indicatorShape = CircleShape,
                accentColor = accent,
                containerColor = container,
            ) {
                entries.forEachIndexed { index, entry ->
                    val selected = index == selectedIndex
                    VerticalLiquidBottomTab(onClick = {
                        if (currentHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnTab(entry.target)
                    }) {
                        val color = if (selected) accent else idleInk
                        Icon(
                            entry.icon,
                            contentDescription = entry.label,
                            tint = color,
                            modifier = Modifier.size(23.dp),
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            entry.label,
                            color = color,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            // 「记一笔」：像手机一样单独一颗 56dp 圆形玻璃胶囊（同一套折射）
            Box(
                modifier = Modifier
                    .size(RAIL_ADD_SIZE)
                    .clip(CircleShape)
                    .hapticClick { currentOnAdd() }
                    .drawBackdrop(
                        backdrop = dockBackdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(8.dp.toPx())
                            lens(24.dp.toPx(), 24.dp.toPx())
                        },
                        onDrawSurface = { drawRect(container) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = if (addExpanded) "关闭记一笔" else "记一笔",
                    tint = if (c.dark) Color.White else QzFixed.LimeInk,
                    modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = addRotation },
                )
            }
        }
    }
}

/** 平板侧栏入口：target 为页面，icon 与 label 沿用项目现有 */
private data class RailEntry(val target: QzTab, val icon: ImageVector, val label: String)

/** 平板流水表格：对齐原版 TabletTransactionTable（日期+星期 / 分类图标+标题 / 备注 / 账户圆点 / 右对齐金额），左滑删除 */
@Composable
fun TabletTransactionTable(
    transactions: List<Transaction>,
    categoriesById: Map<String, Category>,
    accountsById: Map<String, Account>,
    adjustmentsByTx: Map<String, List<Adjustment>> = emptyMap(),
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit,
    modifier: Modifier = Modifier,
    keyword: String = "",
    seen: MutableSet<String>? = null,
    highlightIds: Set<String> = emptySet(),
    emptyText: String = "没有符合条件的流水",
) {
    val c = Qz.colors
    val sorted = remember(transactions) {
        transactions.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdAt })
    }
    // 同时只滑开一行：点其他行、列表滚动或筛选/月份变化都会先收起当前滑开的行
    val swipeState = remember { SwipeActionsState() }
    var pendingDelete by remember { mutableStateOf<Transaction?>(null) }
    LaunchedEffect(sorted) { swipeState.close() }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        // 表格够宽时按原版拆出独立「备注」列（5 列），窄宽屏（785dp 附近）退回合并列保证可读
        val roomy = maxWidth >= 500.dp
        val dateW = if (roomy) 66.dp else 56.dp
        val catW = if (roomy) 120.dp else null
        val accountW = if (roomy) 86.dp else 64.dp
        val amountW = if (roomy) 86.dp else 78.dp
        Column(Modifier.fillMaxWidth().fillMaxHeight()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TableHeadCell("日期", dateW)
                if (roomy) {
                    TableHeadCell("分类", catW)
                    TableHeadCell("备注", modifier = Modifier.weight(1f))
                } else {
                    TableHeadCell("分类 / 备注", modifier = Modifier.weight(1f))
                }
                TableHeadCell("账户", accountW)
                TableHeadCell("金额", amountW, end = true)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.75f)))
            if (sorted.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    Text(emptyText, color = c.ink3, fontSize = 13.sp, modifier = Modifier.padding(top = 34.dp))
                }
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(listState) {
                    snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                        if (scrolling) swipeState.close()
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
                ) {
                    itemsIndexed(sorted, key = { _, tx -> tx.id }, contentType = { _, _ -> "table-tx" }) { idx, tx ->
                        // 新增淡入、移除淡出、筛选/排序变化按 placement 弹簧移动（统一参数）
                        Box(
                            Modifier.animateItem(
                                fadeInSpec = ItemFadeSpec,
                                placementSpec = ItemPlacementSpec,
                                fadeOutSpec = ItemFadeSpec,
                            ),
                        ) {
                            val row: @Composable () -> Unit = {
                                // 开关行由 SwipeActionsState 直接驱动对应行的 runtime，本行无需重组
                                TabletTableRow(
                                    tx = tx,
                                    category = (tx.splits?.firstOrNull()?.categoryId ?: tx.categoryId)?.let { categoriesById[it] },
                                    account = accountsById[tx.accountId],
                                    toAccount = tx.toAccountId?.let { accountsById[it] },
                                    adjustments = adjustmentsByTx[tx.id].orEmpty(),
                                    roomy = roomy,
                                    dateW = dateW,
                                    catW = catW,
                                    accountW = accountW,
                                    amountW = amountW,
                                    keyword = keyword,
                                    highlight = tx.id in highlightIds,
                                    swipeState = swipeState,
                                    onRowClick = { if (swipeState.openId != null) swipeState.close() else onEdit(tx) },
                                    onDeleteRequest = {
                                        swipeState.close()
                                        pendingDelete = tx
                                    },
                                )
                            }
                            if (seen != null) {
                                // 不传 modifier：非动画行由 StaggerIn 直接输出内容，省掉每行一个包装 Box 布局节点
                                StaggerIn(index = idx, seen = seen, itemKey = "table-${tx.id}") {
                                    row()
                                }
                            } else {
                                row()
                            }
                        }
                    }
                }
            }
        }
        pendingDelete?.let { target ->
            ConfirmDialog(
                title = "删除这笔流水？",
                message = "删除后，它会从流水、统计与账户余额中移除；5 秒内可在底部提示条点「撤销」恢复。",
                confirmText = "删除",
                onConfirm = {
                    pendingDelete = null
                    onDelete(target)
                },
                onDismiss = { pendingDelete = null },
            )
        }
    }
}

@Composable
private fun TableHeadCell(
    text: String,
    width: Dp? = null,
    modifier: Modifier = Modifier,
    end: Boolean = false,
) {
    val placed = if (width != null) modifier.width(width) else modifier
    Text(
        text,
        color = Qz.colors.ink3,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        textAlign = if (end) TextAlign.End else TextAlign.Start,
        modifier = placed,
    )
}

@Composable
private fun TabletTableRow(
    tx: Transaction,
    category: Category?,
    account: Account?,
    toAccount: Account?,
    adjustments: List<Adjustment>,
    roomy: Boolean,
    dateW: Dp,
    catW: Dp?,
    accountW: Dp,
    amountW: Dp,
    keyword: String,
    highlight: Boolean,
    swipeState: SwipeActionsState,
    onRowClick: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val c = Qz.colors
    // 新保存 / 撤销恢复：滑入 + 短暂高亮（约 1.5s 淡出）；常态不写快照
    val enter = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(highlight) {
        if (highlight) {
            enter.snapTo(1f)
            enter.animateTo(0f, tween(300, easing = QzMotion.EaseEmphasized))
            glow.snapTo(1f)
            glow.animateTo(0f, tween(1100, delayMillis = 350, easing = QzMotion.EaseStandard))
        } else {
            if (enter.value != 0f) enter.snapTo(0f)
            if (glow.value != 0f) glow.snapTo(0f)
        }
    }
    val hero = LocalSharedHero.current
    // 共享元素锚点：只存节点坐标引用，滚动时不再每帧写 Rect 状态触发整行重组
    val anchors = remember { HeroAnchors() }
    // 按压回弹：只用一根按需弹簧（替代 collectIsPressedAsState + animateFloatAsState + animateColorAsState
    // 三个常驻收集器/动画），缩放与背景色都随 press.progress 在绘制阶段计算，不触发重组
    val press = rememberRowPressState()
    val hl = AppleStyle.highlight(c.dark)
    val isTransfer = tx.type == "transfer"
    val splitCount = tx.splits?.size ?: 0
    val title = when {
        isTransfer -> "转账"
        splitCount > 1 -> "${category?.name ?: "拆分"} 等 $splitCount 类"
        else -> category?.name ?: "未分类"
    }
    val accountText = if (isTransfer) "${account?.name ?: "未知"} → ${toAccount?.name ?: "未知"}" else account?.name ?: "未知账户"
    val net = remember(tx.amount, adjustments) { LedgerMath.netAmount(tx, adjustments) }
    val linkedRefunds = remember(adjustments) { RefundMerge.linkedRefunds(adjustments) }
    val amountColor = when (tx.type) {
        "income" -> c.income
        "transfer" -> c.ink2
        else -> c.ink
    }
    val hasRefund = adjustments.any { it.kind == "refund" }
    val hasReimburse = adjustments.any { it.kind == "reimbursement" }
    val badge = when {
        linkedRefunds.isNotEmpty() -> "退"
        hasRefund && hasReimburse -> "退/报"
        hasRefund -> "退"
        hasReimburse -> "报"
        else -> ""
    }
    val adjustText = if (linkedRefunds.isNotEmpty()) {
        RefundMerge.refundTagText(RefundMerge.linkedRefundAmount(adjustments).coerceAtMost(tx.amount), linkedRefunds.size)
    } else if (badge.isEmpty()) {
        ""
    } else {
        val received = adjustments.sumOf { maxOf(0L, it.receivedAmount) }.coerceAtMost(tx.amount)
        if (received > 0) "退报 ¥${Money.compactCents(received)}" else "含退款报销"
    }
    val meta = buildString {
        if (splitCount > 1) append("分 $splitCount 类")
        if (adjustText.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append(adjustText)
        }
    }
    val noteText = tx.note.trim()
    val subtitle = if (roomy) {
        meta
    } else {
        buildString {
            if (noteText.isNotEmpty()) append(noteText)
            if (meta.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(meta)
            }
        }
    }
    // 搜索命中高亮串按（文本, 关键词, 主题）缓存：滚动重组时不重复构建 AnnotatedString
    val titleText = remember(title, keyword, hl) { highlightMatches(title, keyword, hl) }
    val subtitleText = remember(subtitle, keyword, hl) { highlightMatches(subtitle, keyword, hl) }
    val noteDisplay: AnnotatedString = remember(noteText, keyword, hl) {
        if (noteText.isEmpty()) AnnotatedString("—") else highlightMatches(noteText, keyword, hl)
    }
    SwipeToDeleteRow(
        id = tx.id,
        state = swipeState,
        onDelete = onDeleteRequest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = press.progress.value
                    val sc = 1f - (1f - QzMotion.PressScale) * p
                    scaleX = sc
                    scaleY = sc
                    val e = enter.value
                    translationX = e * 26.dp.toPx()
                    alpha = 1f - 0.45f * e
                }
                .drawBehind {
                    // 行底色随按压缩放同步混合（原来由 animateColorAsState 驱动整行重组），并让高亮光晕画在底色之上；
                    // 用圆角矩形绘制：滑开 / 回弹时行内容移出外层裁切区，右侧仍保持与未滑动时一致的圆角
                    drawRoundRect(
                        color = lerp(c.sheet, c.surface2, press.progress.value),
                        cornerRadius = CornerRadius(14.dp.toPx()),
                    )
                    val a = glow.value
                    if (a > 0.01f) {
                        drawRoundRect(
                            color = c.limeSoft.copy(alpha = 0.95f * a),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                        )
                    }
                }
                .qzRowPress(
                    state = press,
                    onClick = {
                        hero.capture(anchors.read())
                        onRowClick()
                    },
                    haptic = QzHaptic.Heavy,
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(dateW)) {
                Text(
                    Dates.shortDate(tx.date),
                    color = c.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
                Text(Dates.weekdayOf(tx.date), color = c.ink3, fontSize = 10.5.sp, maxLines = 1)
            }
            Row(
                modifier = if (catW != null) Modifier.width(catW) else Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isTransfer) {
                    Box(
                        Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(c.surface2)
                            .heroAnchor(anchors.icon),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                    }
                } else {
                    MonogramBadge(
                        label = category?.name ?: "未",
                        modifier = Modifier.heroAnchor(anchors.icon),
                        size = 28.dp,
                        fontSize = 12,
                    )
                }
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            titleText,
                            color = c.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).heroAnchor(anchors.name),
                        )
                        if (badge.isNotEmpty()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                badge,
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
                            color = c.ink3,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (roomy) {
                Box(
                    modifier = Modifier.weight(1f).padding(start = 10.dp, end = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        noteDisplay,
                        color = if (noteText.isEmpty()) c.ink3.copy(alpha = 0.55f) else c.ink2,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(Modifier.width(accountW), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(c.limeStrong))
                Spacer(Modifier.width(5.dp))
                Text(accountText, color = c.ink2, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TableAmount(
                type = tx.type,
                net = net,
                color = amountColor,
                modifier = Modifier.width(amountW).heroAnchor(anchors.amount),
            )
        }
    }
}

/** 右对齐金额：整数部分实色加粗，小数与货币符号略淡（对齐原版 .t-cell-amount） */
@Composable
private fun TableAmount(type: String, net: Long, color: Color, modifier: Modifier = Modifier) {
    val prefix = when (type) {
        "income" -> "+¥"
        "expense" -> "-¥"
        else -> "¥"
    }
    val formatted = Money.formatCents(net)
    val dot = formatted.lastIndexOf('.')
    val whole = if (dot >= 0) formatted.substring(0, dot) else formatted
    val frac = if (dot >= 0) formatted.substring(dot) else ""
    Row(modifier = modifier, horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text(
            prefix + whole,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        if (frac.isNotEmpty()) {
            Text(
                frac,
                color = color.copy(alpha = 0.55f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/**
 * 左滑露出右侧「删除」的列表行（平板表格，与手机端同一套苹果风交互与同一套运行时）：
 * - 拖动直接写 runtime.offset（仅绘制层读取，不触发重组）；越过系统 touchSlop 后锁定横向并接管事件；
 * - 松手按 42% 阈值或甩动速度判定开合，立即用带手指速度的弹簧吸附（UNDISPATCHED 同步启动，不丢首帧）；
 * - 红色删除胶囊常驻背后，透明度 / 缩放只由 offset 在绘制阶段驱动，拖动中不临时组合组件；
 * - 开合通过 [SwipeActionsState] 直接驱动本行 runtime，本行不订阅快照、不因开关而行重组。
 */
@Composable
fun SwipeToDeleteRow(
    id: String,
    state: SwipeActionsState,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val actionW = 92.dp
    val actionWPx = with(density) { actionW.toPx() }
    val motion = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val runtime = remember { SwipeRowRuntime() }
    val curDelete by rememberUpdatedState(onDelete)
    val spec = remember(motion) { if (motion) SwipeSettleSpring else snap<Float>() }
    // 删除胶囊延迟到该行首次被按住时再组合；State 隔离子挂载点，武装时不重组整行内容
    val armed = remember { mutableStateOf(false) }

    runtime.actionWPx = actionWPx
    runtime.scope = scope
    runtime.spec = spec
    DisposableEffect(state, id) {
        state.attach(id, runtime)
        onDispose {
            runtime.cancelSettle()
            if (runtime.dragging) MonthSwipeGate.active = false
            state.detach(id, runtime)
        }
    }

    // 行内容自带圆角底色（drawRoundRect 14dp），红色删除胶囊自带圆角，外层不再套 clip 图层
    Box(modifier) {
        // 先铺满整行高度，再在右侧放红色删除胶囊；matchParentSize 拿到行高后再 fillMaxHeight，
        // 避免列表无界高度约束下 fillMaxHeight 退化成内容高度（按钮只剩一条小条）
        TabletDeletePill(
            armed = armed,
            id = id,
            state = state,
            runtime = runtime,
            actionW = actionW,
            actionWPx = actionWPx,
            onDelete = { curDelete() },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = runtime.offset }
                .pointerInput(id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // 手指一落下就武装删除胶囊：滑过 touchSlop 前的几帧足够完成组合，滑开首帧不空白
                        armed.value = true
                        val tracker = VelocityTracker()
                        val wasOpen = state.openId == id
                        var startOff = 0f
                        var totalX = 0f
                        var totalY = 0f
                        var horizontal = false
                        var decided = false
                        var dragStarted = false
                        var completed = false
                        val slop = viewConfiguration.touchSlop
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                totalX += change.position.x - change.previousPosition.x
                                totalY += change.position.y - change.previousPosition.y
                                if (!decided) {
                                    // 页面横滑 / 列表滚动等其他手势已接管 → 本行让位，并立刻收起已展开的行
                                    if (change.isConsumed) {
                                        state.close()
                                        break
                                    }
                                    if (abs(totalX) > slop || abs(totalY) > slop) {
                                        decided = true
                                        horizontal = abs(totalX) >= abs(totalY) * 1.1f
                                        if (!horizontal) {
                                            state.close()
                                            break
                                        }
                                        dragStarted = true
                                        runtime.cancelSettle()
                                        // 扣掉判定前的 slop 位移：锁定横向的这一帧位移为 0，零跳变起手
                                        startOff = runtime.offset - totalX
                                        runtime.dragging = true
                                        MonthSwipeGate.active = true
                                        if (state.openId != id) state.close()
                                    }
                                }
                                if (horizontal) {
                                    change.consume()
                                    tracker.addPosition(change.uptimeMillis, Offset(totalX, 0f))
                                    var raw = startOff + totalX
                                    raw = when {
                                        // 只能向左滑开：向右拖只给很小的阻尼反馈
                                        raw > 0f -> raw * 0.12f
                                        raw < -actionWPx -> -actionWPx + (raw + actionWPx) * SWIPE_OVERDRAG
                                        else -> raw
                                    }
                                    runtime.offset = raw
                                }
                            }
                            if (horizontal) {
                                val vx = tracker.calculateVelocity().x
                                val cur = runtime.offset
                                val threshold = actionWPx * SWIPE_OPEN_FRACTION
                                val nextOpen = when {
                                    // 已展开：拖回阈值内或向右甩 → 收起
                                    wasOpen && (cur > -threshold || vx > SWIPE_FLING_PX) -> false
                                    cur < -threshold || (cur < 0f && vx < -SWIPE_FLING_PX) -> true
                                    wasOpen -> true
                                    else -> false
                                }
                                runtime.dragging = false
                                if (nextOpen) state.markOpen(id, -1, runtime) else state.markClosed(runtime)
                                val target = if (nextOpen) -actionWPx else 0f
                                val v0 = if (target * cur > 0f) vx.coerceIn(-SWIPE_MAX_VELOCITY, SWIPE_MAX_VELOCITY) else 0f
                                runtime.settle(target, v0, spec, scope)
                                completed = true
                            }
                        } finally {
                            if (dragStarted) {
                                MonthSwipeGate.active = false
                                runtime.dragging = false
                            }
                            if (horizontal && !completed) {
                                if (wasOpen) state.markOpen(id, -1, runtime) else state.markClosed(runtime)
                                runtime.settle(if (wasOpen) -actionWPx else 0f, 0f, spec, scope)
                            }
                        }
                    }
                },
        ) {
            content()
        }
    }
}

/** 平板端删除胶囊挂载点：首次按下（[armed]）后才组合，未触碰过的行零胶囊开销 */
@Composable
private fun BoxScope.TabletDeletePill(
    armed: State<Boolean>,
    id: String,
    state: SwipeActionsState,
    runtime: SwipeRowRuntime,
    actionW: Dp,
    actionWPx: Float,
    onDelete: () -> Unit,
) {
    if (!armed.value) return
    val scope = runtime.scope ?: return
    SwipeDeletePill(
        id = id,
        state = state,
        runtime = runtime,
        scope = scope,
        actionWPx = actionWPx,
        onDelete = onDelete,
        modifier = Modifier.align(Alignment.CenterEnd).width(actionW).fillMaxHeight(),
    )
}
