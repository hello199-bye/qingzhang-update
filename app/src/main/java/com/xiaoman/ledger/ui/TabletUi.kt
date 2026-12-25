package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlinx.coroutines.launch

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
    val idleInk = if (c.dark) c.ink2 else Color(0xFF3C4A38)
    val container = if (glassEnabled) {
        if (c.dark) Color(0xFF1C1C1E).copy(alpha = 0.55f) else Color(0xFFFAFAFA).copy(alpha = 0.4f)
    } else {
        if (c.dark) c.surface else c.sheet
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
    var openId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Transaction?>(null) }
    LaunchedEffect(sorted) { openId = null }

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
                        if (scrolling) openId = null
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
                                fadeInSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
                                placementSpec = spring(dampingRatio = 0.9f, stiffness = 320f, visibilityThreshold = IntOffset.VisibilityThreshold),
                                fadeOutSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
                            ),
                        ) {
                            val row: @Composable () -> Unit = {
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
                                    open = openId == tx.id,
                                    onOpen = { openId = tx.id },
                                    onClose = { if (openId == tx.id) openId = null },
                                    onRowClick = { if (openId != null) openId = null else onEdit(tx) },
                                    onDeleteRequest = {
                                        openId = null
                                        pendingDelete = tx
                                    },
                                )
                            }
                            if (seen != null) {
                                StaggerIn(index = idx, seen = seen, itemKey = "table-${tx.id}", modifier = Modifier.fillMaxWidth()) {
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
    open: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onRowClick: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val c = Qz.colors
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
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
            enter.snapTo(0f)
            glow.snapTo(0f)
        }
    }
    val hero = LocalSharedHero.current
    // 共享元素锚点：只存节点坐标引用，滚动时不再每帧写 Rect 状态触发整行重组
    val anchors = remember { HeroAnchors() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) QzMotion.PressScale else 1f,
        QzMotion.SpringPress,
        label = "table-row-press",
    )
    val rowBg by animateColorAsState(
        if (pressed) c.surface2 else c.sheet,
        tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "table-row-bg",
    )
    val hl = if (c.dark) c.lime else c.limeDeep
    val isTransfer = tx.type == "transfer"
    val splitCount = tx.splits?.size ?: 0
    val title = when {
        isTransfer -> "转账"
        splitCount > 1 -> "${category?.name ?: "拆分"} 等 $splitCount 类"
        else -> category?.name ?: "未分类"
    }
    val accountText = if (isTransfer) "${account?.name ?: "未知"} → ${toAccount?.name ?: "未知"}" else account?.name ?: "未知账户"
    val net = remember(tx.amount, adjustments) { LedgerMath.netAmount(tx, adjustments) }
    val amountColor = when (tx.type) {
        "income" -> c.income
        "transfer" -> c.ink2
        else -> c.ink
    }
    val hasRefund = adjustments.any { it.kind == "refund" }
    val hasReimburse = adjustments.any { it.kind == "reimbursement" }
    val badge = when {
        hasRefund && hasReimburse -> "退/报"
        hasRefund -> "退"
        hasReimburse -> "报"
        else -> ""
    }
    val adjustText = if (badge.isEmpty()) {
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
    SwipeToDeleteRow(
        open = open,
        onOpen = onOpen,
        onClose = onClose,
        onDelete = onDeleteRequest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                    val e = enter.value
                    translationX = e * 26.dp.toPx()
                    alpha = 1f - 0.45f * e
                }
                .drawBehind {
                    val a = glow.value
                    if (a > 0.01f) {
                        drawRoundRect(
                            color = c.limeSoft.copy(alpha = 0.95f * a),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                        )
                    }
                }
                .background(rowBg)
                .clickable(interactionSource = interaction, indication = null) {
                    if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    hero.capture(anchors.read())
                    onRowClick()
                }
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
                            highlightMatches(title, keyword, hl),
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
                            highlightMatches(subtitle, keyword, hl),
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
                    val noteDisplay: AnnotatedString =
                        if (noteText.isEmpty()) AnnotatedString("—") else highlightMatches(noteText, keyword, hl)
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
 * 左滑露出右侧「删除」的列表行（对应原版 Tablet SwipeRow）：
 * - 横向拖动跟手、松手按 42% 阈值吸附 / 回弹（280ms 原版缓动）；
 * - 删除按钮只在滑开或拖动中淡入，深红底 + 垃圾篓图标 + 「删除」；
 * - 滑开状态由父级统一管理（同时只开一行），自己的回弹动画只跟随 open 变化。
 */
@Composable
fun SwipeToDeleteRow(
    open: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = Qz.colors
    val density = LocalDensity.current
    val actionWidth = 96.dp
    val actionWidthPx = with(density) { actionWidth.toPx() }
    val settleEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val offset = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val openState by rememberUpdatedState(open)
    val actionAlpha by animateFloatAsState(
        targetValue = if (open || dragging) 1f else 0f,
        animationSpec = tween(140),
        label = "swipe-action-alpha",
    )

    // 外部收起（点了别的行 / 列表滚动 / 换筛选或月份 / 另一行滑开）时回弹归位
    LaunchedEffect(open) {
        if (!dragging) {
            offset.animateTo(if (open) -actionWidthPx else 0f, tween(280, easing = settleEase))
        }
    }

    Box(modifier.clip(RoundedCornerShape(14.dp))) {
        if (open || dragging || actionAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(actionWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                    .background(if (c.dark) Color(0xFF8E3B3B) else Color(0xFFA34B4B))
                    .graphicsLayer { alpha = actionAlpha }
                    .hapticClick { if (open) onDelete() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("删除", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = if (dragging) dragOffset else offset.value }
                .pointerInput(actionWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            MonthSwipeGate.active = true
                            dragging = true
                            dragOffset = offset.value
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffset = (dragOffset + dragAmount).coerceIn(-actionWidthPx, 0f)
                        },
                        onDragEnd = {
                            MonthSwipeGate.active = false
                            val landed = dragOffset
                            val nextOpen = landed < -actionWidthPx * 0.42f
                            dragging = false
                            scope.launch {
                                offset.snapTo(landed)
                                if (nextOpen) onOpen() else onClose()
                                offset.animateTo(if (nextOpen) -actionWidthPx else 0f, tween(280, easing = settleEase))
                            }
                        },
                        onDragCancel = {
                            MonthSwipeGate.active = false
                            val target = if (openState) -actionWidthPx else 0f
                            dragging = false
                            scope.launch {
                                offset.snapTo(dragOffset)
                                offset.animateTo(target, tween(280, easing = settleEase))
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}
