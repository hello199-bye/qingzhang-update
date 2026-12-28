package com.xiaoman.ledger.ui

import android.os.SystemClock
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koaidev.backdrop.backdrops.LayerBackdrop
import com.koaidev.backdrop.backdrops.emptyBackdrop
import com.koaidev.backdrop.drawBackdrop
import com.koaidev.backdrop.effects.blur
import com.koaidev.backdrop.effects.lens
import com.koaidev.backdrop.effects.vibrancy
import com.koaidev.backdrop.components.LiquidBottomTab
import com.koaidev.backdrop.components.LiquidBottomTabs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

/* ---------------- 任务栏滚动联动（滚动收起 / 双击回顶） ---------------- */

/** 底部任务栏读取的滚动量：各 tab 主列表通过 [rememberDockListState] 上报 */
class DockScrollState {
    /** 列表顶部偏移（dp）：普通字段，不写快照，列表滚动时由 [onScroll] 直接通知任务栏 */
    var topDp: Float = 0f
    /** 滚动速度（dp/s，向下为正），任务栏收起/展开与滚动速度联动 */
    var velocityDp: Float = 0f
    var scrollToTopTicks by mutableIntStateOf(0)
    /** 任务栏注册的滚动回调：省掉每帧两次快照写入 + snapshotFlow 收集与 Pair 分配 */
    internal var onScroll: ((top: Float, vel: Float) -> Unit)? = null
}

val LocalDockScroll = staticCompositionLocalOf<DockScrollState?> { null }

/** tab 主列表专用：自动上报顶部偏移，并响应任务栏双击回顶 */
@Composable
fun rememberDockListState(): LazyListState {
    val state = rememberLazyListState()
    val host = LocalDockScroll.current
    val density = LocalDensity.current
    LaunchedEffect(state, host, density) {
        val h = host ?: return@LaunchedEffect
        launch {
            var lastTop = 0f
            var lastAt = 0L
            snapshotFlow {
                val idx = state.firstVisibleItemIndex
                val off = state.firstVisibleItemScrollOffset
                if (idx == 0) off else 1_000_000
            }.collect { offsetPx ->
                val top = with(density) { offsetPx.toDp().value }
                val now = SystemClock.uptimeMillis()
                val dt = (now - lastAt).coerceIn(1L, 120L)
                if (lastAt != 0L) {
                    val v = (top - lastTop) / (dt / 1000f)
                    h.velocityDp = h.velocityDp * 0.55f + v * 0.45f
                }
                lastTop = top
                lastAt = now
                h.topDp = top
                h.onScroll?.invoke(top, h.velocityDp)
            }
        }
        launch {
            snapshotFlow { h.scrollToTopTicks }.drop(1).collect {
                state.animateScrollToItem(0)
            }
        }
    }
    return state
}

/* ---------------- 物理常量（与 WebView dockLens.ts 一致） ---------------- */

internal const val PRESS_SCALE = 1.035f
internal const val DRAG_START_DP = 6f
internal const val JELLY_ALONG = 0.055f
internal const val JELLY_ACROSS = 0.045f
private const val LENS_W_DP = 88f
private const val LENS_H_DP = 70f

private class DockSpring(val k: Float, val d: Float)

private val DOCK_SPRING = DockSpring(380f, 30f)
private val GROW_SPRING = DockSpring(230f, 21f)
private val SHRINK_SPRING = DockSpring(280f, 28f)
private val ALPHA_SPRING = DockSpring(200f, 24f)
private val SNAP_SPRING = DockSpring(340f, 18f)


private fun springStep(value: Float, velocity: Float, target: Float, spring: DockSpring, dt: Float): Pair<Float, Float> {
    val accel = velocity + ((target - value) * spring.k - velocity * spring.d) * dt
    return (value + accel * dt) to accel
}

/** 透镜 / 任务栏动画状态：位置类字段单位为 dp（与 WebView CSS px 一致） */
internal class DockLensState {
    var frame by mutableIntStateOf(0)
    var visible by mutableStateOf(false)
    var lensing by mutableStateOf(false)

    var dock = 1f
    var dv = 0f
    var dockTarget = 1f
    var following = false
    var followV = 0f
    var jelly = 0f

    var pos = 0f
    var posV = 0f
    var snap = false
    var snapPos = 0f
    var cross0 = 30f
    var cross1 = 30f
    var p = 0f
    var pv = 0f
    var pTarget = 0f
    var alpha = 0f
    var av = 0f
    var aTarget = 0f
    var shrink = false
    var delay = 0f
    var stretch = 0f
    var lastPos = 0f
    var scalePos0 = 1f
    var scaleCross0 = 1f
}

/** 推进一帧；返回是否仍需继续动画（逐行对齐 dockLens.ts stepDockLens） */
internal fun stepDockLens(s: DockLensState, dt: Float): Boolean {
    var active = false

    var step = springStep(s.dock, s.dv, s.dockTarget, DOCK_SPRING, dt)
    s.dock = step.first
    s.dv = step.second
    if (abs(s.dock - s.dockTarget) > 0.0004f || abs(s.dv) > 0.004f) {
        active = true
    } else {
        s.dock = s.dockTarget
        s.dv = 0f
    }

    val jellyTarget = if (s.following) minOf(1f, abs(s.followV) / 3200f) else 0f
    s.jelly += (jellyTarget - s.jelly) * minOf(1f, dt * 16f)
    if (s.jelly > 0.002f) active = true else s.jelly = 0f
    s.followV *= maxOf(0f, 1f - dt * 14f)

    if (s.snap) {
        step = springStep(s.pos, s.posV, s.snapPos, SNAP_SPRING, dt)
        s.pos = step.first
        s.posV = step.second
        if (abs(s.snapPos - s.pos) < 0.1f && abs(s.posV) < 4f) {
            s.pos = s.snapPos
            s.posV = 0f
            s.snap = false
        } else {
            active = true
        }
    }

    if (s.visible && s.shrink) {
        if (s.delay > 0f) {
            s.delay = maxOf(0f, s.delay - dt)
            active = true
        } else if (s.pTarget != 0f) {
            s.pTarget = 0f
            s.aTarget = 0f
            active = true
        }
    }

    step = springStep(s.p, s.pv, s.pTarget, if (s.pTarget < s.p) SHRINK_SPRING else GROW_SPRING, dt)
    s.p = minOf(1.02f, step.first)
    s.pv = step.second
    if (s.p < 0f) {
        s.p = 0f
        s.pv = 0f
    }
    if (abs(s.pTarget - s.p) > 0.002f || abs(s.pv) > 0.02f) active = true
    else {
        s.p = s.pTarget
        s.pv = 0f
    }

    step = springStep(s.alpha, s.av, s.aTarget, ALPHA_SPRING, dt)
    s.alpha = step.first
    s.av = step.second
    if (s.alpha < 0f) {
        s.alpha = 0f
        s.av = 0f
    }
    if (abs(s.aTarget - s.alpha) > 0.004f || abs(s.av) > 0.02f) active = true
    else {
        s.alpha = s.aTarget
        s.av = 0f
    }

    if (s.visible) {
        val velocity = (s.pos - s.lastPos) / dt
        s.lastPos = s.pos
        val stretchTarget = minOf(0.13f, abs(velocity) * 0.00003f)
        s.stretch += (stretchTarget - s.stretch) * minOf(1f, dt * 10f)
        if (s.stretch > 0.002f) active = true else s.stretch = 0f
    }

    if (s.visible && s.shrink && s.p < 0.02f && s.alpha < 0.03f) {
        s.visible = false
        s.shrink = false
        s.delay = 0f
        s.p = 0f
        s.alpha = 0f
        s.snap = false
        s.posV = 0f
        s.stretch = 0f
    }

    return active
}

/**
 * 透镜左上角在任务栏容器内的像素位置：
 * 胶囊以底边为锚点按 [dock] 放大（60dp 高的视觉中心上移 30·(dock−1)dp），透镜跟随胶囊视觉中心，
 * 让 88×70 的透镜在胶囊上下露出一样多。
 */
internal fun lensPlacementPx(
    posDp: Float,
    p: Float,
    cross0: Float,
    cross1: Float,
    dock: Float,
    density: Density,
): IntOffset {
    val grow = p.coerceIn(0f, 1f)
    val cross = cross0 + (cross1 - cross0) * grow
    val centerYDp = cross - 30f * (dock - 1f)
    return with(density) {
        IntOffset(
            (posDp - LENS_W_DP / 2f).dp.roundToPx(),
            (centerYDp - LENS_H_DP / 2f).dp.roundToPx(),
        )
    }
}

/* ---------------- 底部液态玻璃任务栏 ---------------- */

/* 滚动收起联动阈值（与旧版底栏一致）：列表下滑超过 64dp 收起，回到顶部 16dp 内自动展开 */
private const val COLLAPSE_AT_DP = 64f
private const val EXPAND_AT_DP = 16f
private const val CLICK_ARM_MS = 320L
private const val KEEP_EXPANDED_MS = 800L
private val DockEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * 手机端底部液态玻璃任务栏（koai-dev backdrop 的 LiquidBottomTabs），按原来的布局排列：
 * - 左侧玻璃胶囊里放 4 个页面入口（首页 / 统计 / 订阅 / 我的，原图标），右侧是独立的 56dp 圆形「+」按钮（记一笔）；
 * - 胶囊高 60dp、左右边距 16dp、与加号间距 16dp、距底 20dp，宽度随屏宽自适应（上限 340dp）；
 * - 选中项由透镜胶囊 + 选中色（浅色深绿 #15803D，深色青柠绿）区分；按住 / 横向拖动时透镜升起跟手，松手吸附；
 * - 列表下滑超过 64dp 时整颗胶囊收起成 56dp 圆形（只留当前页图标，其余淡出缩小），回到顶部 16dp 内自动展开；
 *   收起态点胶囊展开；双击当前页入口回到列表顶部并保持展开（《旧版底栏》同款交互）；
 * - 分类页由「我的」进入，高亮归在「我的」；页面层通过 [backdrop] 提供折射源，
 *   关闭「液态玻璃」开关时退回实色栏，不采样背景。
 */
@Composable
fun GlassDock(
    tab: QzTab,
    wide: Boolean,
    backdrop: LayerBackdrop,
    onTab: (QzTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onScrubChange: (Boolean) -> Unit = {},
    addExpanded: Boolean = false,
) {
    val c = Qz.colors
    // 记一笔打开时加号旋转成 ×（弹簧跟随，关闭时反向转回）
    val addRotation by animateFloatAsState(
        targetValue = if (addExpanded) 45f else 0f,
        animationSpec = QzMotion.SpringFollow.respectMotion(LocalMotionEnabled.current),
        label = "dock-add-rotate",
    )
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val glassEnabled = LocalGlassEnabled.current
    // 「滑动收起任务栏」开关：关闭后不再随列表下滑收起（保持完整胶囊）
    val collapseEnabled = LocalDockCollapseEnabled.current
    val dockScroll = LocalDockScroll.current
    val scope = rememberCoroutineScope()

    // 胶囊里的 4 个页面入口（原图标）
    val entries: List<DockEntry> = remember {
        listOf(
            DockEntry(QzTab.Home, QzTab.Home.icon, QzTab.Home.label),
            DockEntry(QzTab.Stats, QzTab.Stats.icon, QzTab.Stats.label),
            DockEntry(QzTab.Subs, QzTab.Subs.icon, QzTab.Subs.label),
            DockEntry(QzTab.More, QzTab.More.icon, QzTab.More.label),
        )
    }
    // 当前页对应的标签下标（分类页由「我的」进入，归在「我的」）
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
    val currentDockScroll by rememberUpdatedState(dockScroll)

    // 滚动收起 / 展开：带回差，避免在顶部附近反复抖动
    var collapsed by remember { mutableStateOf(false) }
    var keepExpanded by remember { mutableStateOf(false) }
    var keepJob by remember { mutableStateOf<Job?>(null) }
    var tapArmedUntil by remember { mutableStateOf(0L) }

    DisposableEffect(dockScroll, collapseEnabled) {
        val host = dockScroll
        if (!collapseEnabled || host == null) {
            // 关闭开关（或启动时就是关闭）：恢复展开，不监听滚动
            collapsed = false
            keepExpanded = false
            keepJob?.cancel()
            onDispose {}
        } else {
            // 列表每次滚动直接回调（不再经快照状态 + snapshotFlow）：与列表滚动同帧同线程，零额外分配
            host.onScroll = { top, vel ->
                if (keepExpanded) {
                    if (top <= 0f) {
                        keepExpanded = false
                        keepJob?.cancel()
                        collapsed = false
                    }
                } else if (collapsed) {
                    // 已收起：只有真正回到顶部附近才展开，且要求不是快速向上甩动中途（避免滚停反复开合）
                    if (top <= EXPAND_AT_DP && vel > -900f) collapsed = false
                } else {
                    // 展开态：向下滚动超过阈值收起；快速下滑（>600dp/s）时更早响应，速度很慢时保持展开
                    val collapseAt = if (vel > 600f) COLLAPSE_AT_DP * 0.78f else COLLAPSE_AT_DP
                    if (top > collapseAt && vel > -500f) collapsed = true
                }
            }
            onDispose { if (host.onScroll != null) host.onScroll = null }
        }
    }

    // 切换页面时恢复展开并清空上一页的滚动量
    LaunchedEffect(tab) {
        collapsed = false
        keepExpanded = false
        keepJob?.cancel()
        tapArmedUntil = 0L
        dockScroll?.topDp = 0f
        dockScroll?.velocityDp = 0f
    }

    DisposableEffect(Unit) {
        onDispose { keepJob?.cancel() }
    }

    fun scrollToTop() {
        val host = currentDockScroll ?: return
        if (collapseEnabled) {
            keepExpanded = true
            keepJob?.cancel()
            keepJob = scope.launch {
                delay(KEEP_EXPANDED_MS)
                keepExpanded = false
            }
        }
        host.scrollToTopTicks += 1
    }

    // 苹果风：浅色选中为黑、未选中为灰；深色选中为白、未选中为灰
    val accent = if (c.dark) c.lime else QzFixed.LimeInk
    val idleInk = c.ink2
    val container = if (glassEnabled) {
        if (c.dark) Color(0xFF1C1C1E).copy(alpha = 0.55f) else Color(0xFFFFFFFF).copy(alpha = 0.82f)
    } else {
        if (c.dark) c.surface else c.surface
    }
    val dockBackdrop = if (glassEnabled) backdrop else emptyBackdrop()

    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(60.dp)) {
            // 原布局：胶囊宽度 = 可用宽度减去 56dp 圆形加号与 16dp 间距（上限 340dp，下限 56dp）
            val expandedPillW = (maxWidth - 56.dp - 16.dp).coerceIn(56.dp, 340.dp)
            val pillW by animateDpAsState(
                targetValue = if (collapsed) 56.dp else expandedPillW,
                animationSpec = tween(280, easing = DockEase),
                label = "dock-pill-w",
            )
            val pillH by animateDpAsState(
                targetValue = if (collapsed) 56.dp else 60.dp,
                animationSpec = tween(280, easing = DockEase),
                label = "dock-pill-h",
            )
            // 收起进度 0..1（直接由宽度插值得到，位移 / 淡出与胶囊同步）
            val progress = ((expandedPillW - pillW) / (expandedPillW - 56.dp).coerceAtLeast(1.dp)).coerceIn(0f, 1f)

            // 展开时胶囊内 4 个入口等分；收起时内容整体左移，让当前页入口落在 56dp 圆形中心（旧版 tabsShift 同效果）
            val tabW = (expandedPillW - 8.dp) / entries.size
            val activeCenter = 4.dp + tabW * (selectedIndex + 0.5f)
            val shiftX = (pillW / 2f - activeCenter) * progress

            Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(pillW)
                        .height(pillH)
                        // 只在收起 / 收起展开动画中裁成圆形；展开态不裁切，否则按压缩放的透镜（上下各探出约 6dp）会被切掉高度
                        .then(if (collapsed || progress > 0f) Modifier.clip(CircleShape) else Modifier),
                ) {
                    LiquidBottomTabs(
                        selectedTabIndex = { selectedState.value },
                        onTabSelected = { index -> currentOnTab(entries[index].target) },
                        backdrop = dockBackdrop,
                        tabsCount = entries.size,
                        height = 60.dp,
                        contentPadding = 4.dp,
                        shape = CircleShape,
                        indicatorShape = CircleShape,
                        accentColor = accent,
                        containerColor = container,
                        // 收起时选中指示淡出，圆形胶囊保持清透玻璃（展开态仍是 10% 黑白指示）
                        indicatorColor = (if (c.dark) Color.White else Color.Black).copy(alpha = 0.1f * (1f - progress)),
                        // 不能再用 requiredWidth：父约束只有 56dp 时它会把 340dp 内容居中裁切，额外引入半个宽度的偏移；
                        // wrapContentWidth(unbounded = true) 按实际宽度布局向左溢出，再由 offset 把当前页入口对准圆心
                        modifier = Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                            .width(expandedPillW)
                            .height(60.dp)
                            .offset(x = shiftX),
                    ) {
                        entries.forEachIndexed { index, entry ->
                            val selected = index == selectedIndex
                            LiquidBottomTab(onClick = {
                                if (currentHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (selected) {
                                    val now = SystemClock.uptimeMillis()
                                    if (now < tapArmedUntil) {
                                        tapArmedUntil = 0L
                                        scrollToTop()
                                    } else {
                                        tapArmedUntil = now + CLICK_ARM_MS
                                    }
                                } else {
                                    tapArmedUntil = 0L
                                    currentOnTab(entry.target)
                                }
                            }) {
                                val color = if (selected) accent else idleInk
                                // 收起：未选中标签淡出并缩小，当前页标签淡出并让出高度（图标居中在圆形胶囊里）
                                val otherAlpha = if (selected) 1f else 1f - progress
                                val otherScale = if (selected) 1f else 1f - 0.4f * progress
                                Box(
                                    Modifier
                                        .graphicsLayer {
                                            alpha = otherAlpha
                                            scaleX = otherScale
                                            scaleY = otherScale
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                                    ) {
                                        Icon(
                                            entry.icon,
                                            contentDescription = entry.label,
                                            tint = color,
                                            modifier = Modifier.size(23.dp),
                                        )
                                        Box(
                                            Modifier
                                                .height(13.dp * (1f - progress))
                                                .clipToBounds()
                                                .graphicsLayer { alpha = if (selected) 1f - progress else 1f },
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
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
                            }
                        }
                    }
                    // 收起态：点胶囊展开（不触发切页，和旧版「点胶囊展开」一致）
                    if (collapsed) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .hapticClick { collapsed = false },
                        )
                    }
                }
                // 原布局：加号靠最右侧（与胶囊之间留空），16dp 右边距由外层 padding 提供
                Spacer(Modifier.weight(1f))
                // 右侧独立的圆形「+」（记一笔，56dp）：同一套玻璃折射
                Box(
                    modifier = Modifier
                        .size(56.dp)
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
}

/** 底部任务栏入口：页面入口（图标与文案沿用项目现有图标） */
private data class DockEntry(val target: QzTab, val icon: ImageVector, val label: String)

/** 椭圆径向渐变（对应 CSS radial-gradient(rx% ry% at cx% cy%, color, transparent stop%)） */
internal fun ellipticalRadial(
    color: Color,
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    stop: Float,
): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val centerX = size.width * cx
        val centerY = size.height * cy
        val shader = android.graphics.RadialGradient(
            centerX,
            centerY,
            1f,
            intArrayOf(color.toArgb(), color.copy(alpha = 0f).toArgb()),
            floatArrayOf(0f, stop),
            android.graphics.Shader.TileMode.CLAMP,
        )
        val matrix = android.graphics.Matrix()
        matrix.setScale(size.width * rx, size.height * ry, centerX, centerY)
        shader.setLocalMatrix(matrix)
        return shader
    }
}
