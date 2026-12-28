package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.xiaoman.ledger.domain.Dates
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/* ---------------- 触觉词汇：轻刻度 / 确认 / 警告 / 重击 ---------------- */

enum class QzHaptic {
    /** 轻刻度：拖动跨数据点、日期选择、滑过阈值 */
    Tick,
    /** 确认：保存成功、开关打开 */
    Confirm,
    /** 警告：超支、删除确认 */
    Warning,
    /** 重击：删除完成、长按抬起 */
    Heavy,
}

fun QzHaptic.type(): HapticFeedbackType = when (this) {
    QzHaptic.Tick -> HapticFeedbackType.TextHandleMove
    QzHaptic.Confirm -> HapticFeedbackType.Confirm
    QzHaptic.Warning -> HapticFeedbackType.ContextClick
    QzHaptic.Heavy -> HapticFeedbackType.LongPress
}

/** 按语义发一次触感；受「触感反馈」开关控制，关闭时静默 */
@Composable
fun rememberQzHaptic(): (QzHaptic) -> Unit {
    val enabled = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    return remember(enabled, feedback) {
        { kind -> if (enabled) feedback.performHapticFeedback(kind.type()) }
    }
}

/* ---------------- 点击 + 长按（带按压回弹与震动） ---------------- */

@Composable
fun Modifier.tapOrLongPress(
    enabled: Boolean = true,
    haptic: QzHaptic = QzHaptic.Tick,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    return this
        .pressFeedback(interaction, QzMotion.PressScale, enabled = enabled)
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onLongClick = onLongClick?.let {
                {
                    if (haptics) feedback.performHapticFeedback(QzHaptic.Heavy.type())
                    it()
                }
            },
            onClick = {
                if (enabled && haptics) feedback.performHapticFeedback(haptic.type())
                onClick()
            },
        )
}

/* ---------------- 滑动操作：左滑删除 / 右滑编辑 ---------------- */

class SwipeActionsState {
    var openId by mutableStateOf<String?>(null)
}

val LocalSwipeActions = androidx.compose.runtime.compositionLocalOf<SwipeActionsState?> { null }

/**
 * 流水行滑动操作：左滑露出删除、右滑露出编辑；滑动距离与操作区宽度联动，
 * 越过阈值时图标放大并轻震一次；松手触发动作或弹簧回弹；滑动时其他已展开行自动收起。
 */
@Composable
fun SwipeActionRow(
    id: String,
    state: SwipeActionsState?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = Qz.colors
    val density = LocalDensity.current
    val actionW = with(density) { 76.dp.toPx() }
    val slop = with(density) { 10.dp.toPx() }
    val motion = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val haptic = rememberQzHaptic()
    var offset by remember { mutableFloatStateOf(0f) }
    val curEdit by rememberUpdatedState(onEdit)
    val curDelete by rememberUpdatedState(onDelete)
    var armed by remember { mutableIntStateOf(0) }
    val springSpec: AnimationSpec<Float> = if (motion) QzMotion.SpringGentle else snap()

    // 其他行开始滑动 / 展开时，已展开的行自动收起
    LaunchedEffect(state?.openId) {
        if (state?.openId != id && offset != 0f) {
            armed = 0
            animate(offset, 0f, animationSpec = springSpec) { v, _ -> offset = v }
        }
    }

    // 是否已滑出操作区：只在跨越阈值时翻转的派生状态，拖动过程中不触发重组；
    // 位移与进度只在 draw / graphicsLayer 里读取，滑动一笔流水时不重组整行内容
    val showEdit by remember { derivedStateOf { offset > 0.5f } }
    val showDelete by remember { derivedStateOf { offset < -0.5f } }
    Box(modifier) {
        // 背景操作区：左侧（右滑露出）编辑，右侧（左滑露出）删除
        Box(Modifier.matchParentSize().drawBehind {
            val cur = offset
            if (cur > 0.5f) {
                drawRoundRect(color = (if (c.dark) c.lime else QzFixed.LimeInk).copy(alpha = 0.92f), cornerRadius = CornerRadius(14.dp.toPx()))
                drawRoundRect(
                    color = if (c.dark) c.limeStrong else QzFixed.LimeInk,
                    topLeft = Offset(0f, 0f),
                    size = Size(minOf(cur, size.width), size.height),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                )
            } else if (cur < -0.5f) {
                drawRoundRect(color = c.danger.copy(alpha = 0.92f), cornerRadius = CornerRadius(14.dp.toPx()))
                drawRoundRect(
                    color = c.danger,
                    topLeft = Offset(size.width + cur, 0f),
                    size = Size(-cur, size.height),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                )
            }
        }) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 14.dp).size(44.dp), contentAlignment = Alignment.Center) {
                if (showEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "编辑",
                        tint = if (c.dark) QzFixed.LimeInk else Color.White,
                        modifier = Modifier
                            .graphicsLayer {
                                val frac = (abs(offset) / actionW).coerceIn(0f, 1f)
                                val s = 0.85f + 0.35f * frac + if (armed == 1) 0.12f else 0f
                                scaleX = s
                                scaleY = s
                            }
                            .size(22.dp),
                    )
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(44.dp), contentAlignment = Alignment.Center) {
                if (showDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = Color.White,
                        modifier = Modifier
                            .graphicsLayer {
                                val frac = (abs(offset) / actionW).coerceIn(0f, 1f)
                                val s = 0.85f + 0.35f * frac + if (armed == -1) 0.12f else 0f
                                scaleX = s
                                scaleY = s
                            }
                            .size(22.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset }
                .pointerInput(id, motion) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker()
                        val startOff = offset
                        var totalX = 0f
                        var totalY = 0f
                        var horizontal = false
                        var decided = false
                        var lastArmed = 0
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalX += dx
                            totalY += dy
                            if (!decided && (abs(totalX) > slop || abs(totalY) > slop)) {
                                decided = true
                                horizontal = abs(totalX) > abs(totalY) * 1.25f
                                if (horizontal) state?.openId = id
                            }
                            if (horizontal) {
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, Offset(totalX, 0f))
                                var raw = startOff + totalX
                                // 超过操作区宽度后加阻力
                                raw = when {
                                    raw > actionW -> actionW + (raw - actionW) * 0.18f
                                    raw < -actionW -> -actionW + (raw + actionW) * 0.18f
                                    else -> raw
                                }
                                val nextArmed = when {
                                    raw > actionW * 0.56f -> 1
                                    raw < -actionW * 0.56f -> -1
                                    else -> 0
                                }
                                if (nextArmed != lastArmed && nextArmed != 0) haptic(QzHaptic.Tick)
                                lastArmed = nextArmed
                                armed = nextArmed
                                offset = if (motion) raw else if (nextArmed != 0) nextArmed * actionW else 0f
                            }
                        }
                        if (horizontal) {
                            val vx = tracker.calculateVelocity().x
                            val curOff = offset
                            val goEdit = (armed == 1 || vx > 900f) && curOff > 0
                            val goDelete = (armed == -1 || vx < -900f) && curOff < 0
                            if (state?.openId == id) state.openId = null
                            scope.launch { animate(offset, 0f, animationSpec = springSpec) { v, _ -> offset = v } }
                            if (goEdit) {
                                haptic(QzHaptic.Confirm)
                                armed = 0
                                curEdit()
                            } else if (goDelete) {
                                haptic(QzHaptic.Warning)
                                armed = 0
                                curDelete()
                            } else {
                                armed = 0
                            }
                        }
                    }
                },
        ) {
            content()
        }
    }
}

/* ---------------- 月份横滑：跟手露出相邻月份，松手按速度吸附 ---------------- */

/** 图表 scrub、列表左滑删除等子手势横向拖动进行中的信号：页面横滑据此让位 */
object MonthSwipeGate {
    var active by mutableStateOf(false)
}

class MonthSwipeState internal constructor() {
    var offset by mutableFloatStateOf(0f)
        internal set
    var dragging by mutableStateOf(false)
        internal set
    /** 拖动中相邻月份提示：Pair(方向 1=上月/左侧, -1=下月/右侧) 与月份 key */
    var peek by mutableStateOf<Pair<Int, String>?>(null)
        internal set
    /** 每次松手自增，触发组合内 LaunchedEffect 用帧时钟驱动弹簧归零（可被打断，不会排队） */
    var settleTick by mutableIntStateOf(0)
        internal set
    internal var month: String = ""
    internal var canGoNext: Boolean = true
    internal var onMonthChange: (String) -> Unit = {}

    internal suspend fun animateTo(target: Float, spec: AnimationSpec<Float>) {
        animate(offset, target, animationSpec = spec) { v, _ -> offset = v }
        // 动画结束确保精确归零，避免残留极小位移导致内容看起来偏左
        offset = target
    }
}

@Composable
fun rememberMonthSwipeState(
    month: String,
    canGoNext: Boolean,
    onMonthChange: (String) -> Unit,
): MonthSwipeState {
    val motion = LocalMotionEnabled.current
    val state = remember { MonthSwipeState() }
    state.month = month
    state.canGoNext = canGoNext
    state.onMonthChange = onMonthChange
    // 在组合帧时钟里驱动吸附/回弹；月份切换重组时仍保留并最终精确归零
    LaunchedEffect(state.settleTick, motion) {
        if (state.settleTick > 0 && state.offset != 0f) {
            val spec: AnimationSpec<Float> = if (motion) QzMotion.SpringFollow else snap()
            state.animateTo(0f, spec)
        }
    }
    return state
}

@Composable
fun Modifier.monthSwipe(state: MonthSwipeState, enabled: Boolean = true): Modifier {
    val motion = LocalMotionEnabled.current
    val haptic = rememberQzHaptic()
    val density = LocalDensity.current
    val slop = with(density) { 12.dp.toPx() }
    return this.pointerInput(state, enabled, motion) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = VelocityTracker()
            var totalX = 0f
            var totalY = 0f
            var decided = false
            var horizontal = false
            var stolen = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                // 图表 scrub / 左滑删除等子手势已接管（横向消费事件）时，页面横滑立即退出
                if (MonthSwipeGate.active) {
                    stolen = horizontal
                    break
                }
                val dx = change.position.x - change.previousPosition.x
                val dy = change.position.y - change.previousPosition.y
                totalX += dx
                totalY += dy
                if (!decided && (abs(totalX) > slop || abs(totalY) > slop)) {
                    decided = true
                    horizontal = abs(totalX) > abs(totalY) * 1.25f
                    if (horizontal) {
                        if (MonthSwipeGate.active) {
                            // 子手势（图表 scrub / 左滑删除）正在进行：本手势完全让位
                            stolen = true
                            break
                        }
                        state.dragging = true
                        tracker.resetTracking()
                    }
                }
                if (horizontal) {
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, Offset(totalX, 0f))
                    val raw = totalX / size.width
                    val towardNext = raw < 0f
                    var visual = if (towardNext && !state.canGoNext) raw * 0.18f else raw
                    // 拖过一整屏后加阻力
                    if (abs(visual) > 1f) visual = sign(visual) * (1f + (abs(visual) - 1f) * 0.25f)
                    visual = visual.coerceIn(-1.18f, 1.18f)
                    if (visual > 0.02f) {
                        val target = Dates.addMonths(state.month, -1)
                        if (state.peek?.second != target) state.peek = 1 to target
                    } else if (visual < -0.02f) {
                        val target = Dates.addMonths(state.month, 1)
                        if (state.peek?.second != target) state.peek = -1 to target
                    } else state.peek = null
                    state.offset = if (motion) visual else 0f
                }
            }
            if (stolen) {
                // 被子手势接管：不切月，直接回弹归零
                state.dragging = false
                state.peek = null
                state.settleTick += 1
            } else if (horizontal) {
                val vx = tracker.calculateVelocity().x
                val cur = state.offset
                val w = size.width.toFloat().coerceAtLeast(1f)
                val velocityFrac = vx / w
                val commitPrev = cur > 0.24f || velocityFrac > 0.9f
                val commitNext = (cur < -0.24f || velocityFrac < -0.9f) && state.canGoNext
                state.dragging = false
                state.peek = null
                if (commitPrev) {
                    haptic(QzHaptic.Tick)
                    state.onMonthChange(Dates.addMonths(state.month, -1))
                    // 新月从左侧滑入，随后由帧时钟弹簧归零
                    state.offset = -0.30f
                    state.settleTick += 1
                } else if (commitNext) {
                    haptic(QzHaptic.Tick)
                    state.onMonthChange(Dates.addMonths(state.month, 1))
                    state.offset = 0.30f
                    state.settleTick += 1
                } else {
                    state.settleTick += 1
                }
            }
        }
    }
}

/** 拖动月份时露出的相邻月份大字提示（放在内容层后面） */
@Composable
fun MonthSwipePeek(state: MonthSwipeState, modifier: Modifier = Modifier) {
    val c = Qz.colors
    val p = state.peek ?: return
    val y = p.second
    val monthNum = "${y.substring(5, 7).toInt()}月"
    val year = y.substring(0, 4)
    Box(modifier.graphicsLayer {
        val frac = state.offset
        alpha = (abs(frac) * 1.8f).coerceIn(0f, 1f)
        translationX = (-frac * 40).dp.toPx()
    }) {
        androidx.compose.foundation.layout.Column(
            Modifier.align(Alignment.TopCenter).padding(top = 86.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(monthNum, color = c.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(year, color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("松手切换到 ${Dates.monthLabel(y)}", color = c.ink3, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/* ---------------- 越界拉伸回弹（克制） ---------------- */

class OverscrollStretch internal constructor() {
    // 越界拉伸量：普通浮点快照状态，只被 graphicsLayer 读取（只触发重绘，不触发重组）
    internal var raw by mutableFloatStateOf(0f)
    // 松手回弹动画；与滚动输入互斥，新的滚动输入会取消回弹后直接接管数值
    internal var settleJob: Job? = null
    internal lateinit var connection: NestedScrollConnection
    val value: Float get() = raw
    fun modifier(): Modifier = Modifier.nestedScroll(connection)

    internal fun cancelSettle() {
        settleJob?.cancel()
        settleJob = null
    }
}

@Composable
fun rememberOverscrollStretch(maxStretch: Float = 0.028f): OverscrollStretch {
    val motion = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val holder = remember { OverscrollStretch() }
    holder.connection = remember(motion, maxStretch) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!motion) return Offset.Zero
                val y = available.y
                if (y != 0f && source == NestedScrollSource.UserInput) {
                    // 直接写入状态，不再每个滚动事件都 launch 一个协程去 snapTo
                    holder.cancelSettle()
                    val next = (holder.raw + y / 2600f).coerceIn(-maxStretch, maxStretch)
                    if (next != holder.raw) holder.raw = next
                }
                return Offset.Zero
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = holder.raw
                if (cur != 0f && available.y * cur < 0f) {
                    holder.cancelSettle()
                    val next = cur + available.y / 900f
                    holder.raw = if (next * cur < 0f) 0f else next.coerceIn(-maxStretch, maxStretch)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (holder.raw != 0f) {
                    val spec: AnimationSpec<Float> = if (motion) QzMotion.SpringGentle else snap()
                    holder.cancelSettle()
                    holder.settleJob = scope.launch {
                        animate(holder.raw, 0f, animationSpec = spec) { v, _ -> holder.raw = v }
                    }
                }
                return Velocity.Zero
            }
        }
    }
    return holder
}

/** 把越界拉伸应用到内容：只改图层 scaleY，不触发布局 */
fun Modifier.overscrollVisual(holder: OverscrollStretch): Modifier = this.graphicsLayer {
    val s = holder.value
    scaleY = 1f + s
    transformOrigin = TransformOrigin(0.5f, if (s >= 0f) 0f else 1f)
    translationY = if (s >= 0f) (-s * size.height * 0.15f) else (s * size.height * 0.15f)
}

/* ---------------- 呼吸点（AI 思考状态） ---------------- */

@Composable
fun BreathingDots(modifier: Modifier = Modifier, tint: Color = Qz.colors.limeDeep, count: Int = 3) {
    val motion = LocalMotionEnabled.current
    val transition = if (motion) rememberInfiniteTransition(label = "breath-dots") else null
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) {
            val alpha = if (transition != null) {
                val a by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(620, delayMillis = i * 130, easing = QzMotion.EaseStandard),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    ),
                    label = "dot-$i",
                )
                a
            } else 0.7f
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .size(5.dp)
                    .graphicsLayer { this.alpha = alpha }
                    .clip(CircleShape)
                    .background(tint),
            )
        }
    }
}

/** 长按抬起：菜单打开时轻微放大 + 阴影加深 + 上移（只动图层/阴影绘制） */
@Composable
fun Modifier.liftWhen(active: Boolean, lift: Float = 1f): Modifier {
    val motion = LocalMotionEnabled.current
    val v by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (motion) QzMotion.SpringMicro else snap(),
        label = "lift",
    )
    return this
        .zIndex(if (v > 0.01f) 5f else 0f)
        .graphicsLayer {
            val p = v * lift
            scaleX = 1f + 0.03f * p
            scaleY = 1f + 0.03f * p
            translationY = -2.dp.toPx() * p
            shadowElevation = 14.dp.toPx() * p
            shape = RoundedCornerShape(16.dp)
            clip = false
        }
}

/** 列表项错峰淡入上浮（导入预览 / 搜索图标等短列表用） */
@Composable
fun StaggerItem(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = LocalMotionEnabled.current
    val anim = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) {
            val ms = (index.coerceAtMost(10)) * 40L
            if (ms > 0) delay(ms)
            anim.animateTo(1f, tween(300, easing = QzMotion.EaseEmphasized))
        }
    }
    Box(modifier.graphicsLayer {
        alpha = anim.value
        translationY = (1f - anim.value) * 10.dp.toPx()
    }) { content() }
}


/* ---------------- 长按拖动排序（分类 / 账户）：其余项让位动画，松手落位回弹 ---------------- */

class ReorderDragState {
    var draggingId by mutableStateOf<String?>(null)
    var fromIndex by mutableIntStateOf(-1)
    var targetIndex by mutableIntStateOf(-1)
    var dragY by mutableFloatStateOf(0f)
    var moved by mutableStateOf(false)
    var settleId by mutableStateOf<String?>(null)
    var settleShift by mutableFloatStateOf(0f)
    internal var rowHeightPx = 0f

    fun shiftFor(index: Int): Float {
        if (draggingId == null || fromIndex < 0) return 0f
        val from = fromIndex
        val to = targetIndex
        return when {
            from < to && index in (from + 1)..to -> -rowHeightPx
            from > to && index in to until from -> rowHeightPx
            else -> 0f
        }
    }
}

@Composable
fun rememberReorderDrag(): ReorderDragState = remember { ReorderDragState() }

/**
 * 长按后拖动排序：被拖项跟随手指放大抬起（阴影加深），其余项按目标槽位让位；
 * 松手落位并弹簧回弹；长按未移动直接松手则回调 [onMenu] 弹出操作菜单。
 */
@Composable
fun Modifier.reorderItem(
    state: ReorderDragState,
    id: String,
    index: Int,
    count: Int,
    rowHeight: Dp,
    onMove: (from: Int, to: Int) -> Unit,
    onMenu: () -> Unit,
    onClick: () -> Unit,
    hapticClick: QzHaptic = QzHaptic.Tick,
): Modifier {
    val density = LocalDensity.current
    val rowH = with(density) { rowHeight.toPx() }
    val motion = LocalMotionEnabled.current
    val haptic = rememberQzHaptic()
    val dragging = state.draggingId == id
    val rawShift = when {
        dragging -> state.dragY
        state.settleId == id -> state.settleShift
        else -> state.shiftFor(index)
    }
    val shift by animateFloatAsState(
        targetValue = rawShift,
        animationSpec = if (motion) QzMotion.SpringGentle else snap(),
        label = "reorder-shift",
    )
    val lift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = if (motion) QzMotion.SpringMicro else snap(),
        label = "reorder-lift",
    )
    LaunchedEffect(state.settleId) {
        if (state.settleId == id) {
            delay(20)
            state.settleId = null
            state.settleShift = 0f
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val liftBg = Qz.colors.surface
    return this
        .zIndex(if (dragging) 12f else 0f)
        .graphicsLayer {
            translationY = shift
            val sc = 1f + 0.035f * lift
            scaleX = sc
            scaleY = sc
            shadowElevation = 10.dp.toPx() * lift
            shape = RoundedCornerShape(16.dp)
            clip = false
        }
        .drawBehind {
            // 抬起时铺一层卡片底色，让阴影和放大效果像真实卡片浮起
            if (lift > 0.01f) {
                drawRoundRect(
                    color = liftBg.copy(alpha = 0.96f * lift),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
            }
        }
        .pressFeedback(interaction, QzMotion.PressScale, enabled = !dragging)
        .clickable(interactionSource = interaction, indication = null, onClick = {
            haptic(hapticClick)
            onClick()
        })
        .pointerInput(id, index, count, motion) {
            var movedTotal = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    movedTotal = 0f
                    haptic(QzHaptic.Heavy)
                    state.rowHeightPx = rowH
                    state.draggingId = id
                    state.fromIndex = index
                    state.targetIndex = index
                    state.dragY = 0f
                    state.moved = false
                    state.settleId = null
                    state.settleShift = 0f
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    state.dragY += dragAmount.y
                    movedTotal += kotlin.math.abs(dragAmount.y)
                    if (movedTotal > 6.dp.toPx()) state.moved = true
                    val next = (state.fromIndex + kotlin.math.round(state.dragY / rowH).toInt()).coerceIn(0, count - 1)
                    if (next != state.targetIndex) {
                        state.targetIndex = next
                        haptic(QzHaptic.Tick)
                    }
                },
                onDragEnd = finish@{
                    val from = state.fromIndex
                    val to = state.targetIndex
                    val droppedY = state.dragY
                    val deltaSlots = to - from
                    val wasMoved = state.moved
                    if (from < 0) return@finish
                    if (wasMoved && to != from) {
                        // 落位：先补偿新槽位与手指位置的偏移，再弹簧回弹到 0
                        state.settleId = id
                        state.settleShift = droppedY - deltaSlots * rowH
                        onMove(from, to)
                    } else if (droppedY != 0f) {
                        state.settleId = id
                        state.settleShift = droppedY
                    }
                    state.draggingId = null
                    state.fromIndex = -1
                    state.targetIndex = -1
                    state.dragY = 0f
                    state.moved = false
                    if (!wasMoved) onMenu()
                },
                onDragCancel = {
                    state.draggingId = null
                    state.fromIndex = -1
                    state.targetIndex = -1
                    state.dragY = 0f
                    state.moved = false
                },
            )
        }
}


/** 入场轻弹（状态按钮形变出现时：0.92 → 1 强调缓出） */
@Composable
fun Modifier.pressInPop(): Modifier {
    val motion = LocalMotionEnabled.current
    val a = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) {
            a.snapTo(0f)
            a.animateTo(1f, tween(280, easing = QzMotion.EaseEmphasized))
        }
    }
    return this.graphicsLayer {
        val p = a.value
        val s = 0.92f + 0.08f * p
        scaleX = s
        scaleY = s
        alpha = p
    }
}
