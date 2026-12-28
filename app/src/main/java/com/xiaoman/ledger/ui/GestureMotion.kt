package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.xiaoman.ledger.domain.Dates
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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

/* ---------------- 轻量行按压：点击 / 长按 + 按压进度（无常驻收集器 / 动画协程） ---------------- */

/**
 * 行按压进度（0..1）：只在真正按下时由 [qzRowPress] 在行级 scope 上驱动一根弹簧，
 * 静止时不占用任何收集器或动画协程；调用方在 graphicsLayer / drawBehind 里读取 [progress]，
 * 按压动画全程只重绘、不重组。
 */
@Stable
class RowPressState internal constructor() {
    internal val progress = Animatable(0f)
    internal var scope: CoroutineScope? = null
    internal var motion: Boolean = true
}

@Composable
fun rememberRowPressState(scope: CoroutineScope = rememberCoroutineScope()): RowPressState {
    val motion = LocalMotionEnabled.current
    return remember { RowPressState() }.also {
        it.scope = scope
        it.motion = motion
    }
}

/**
 * 替代「clickable / combinedClickable + collectIsPressedAsState + animateFloatAsState」的轻量行点击：
 * - 用 detectTapGestures 同时处理点击 / 长按 / 按压进度，每行只保留手势本身那一个协程；
 * - 按下的弹簧用 UNDISPATCHED 同步启动（不丢首帧），松手、被外层滑动删除接管或滑出边界时
 *   在 finally 里回弹，长按弹出菜单后也不会残留缩小态；
 * - 横向滑动被父级 SwipeActionRow 消费事件时 detectTapGestures 自动取消点击，不会误触发；
 * - 触感 / 回调都取最新值，语义层保留无障碍点击与长按入口。
 */
@Composable
fun Modifier.qzRowPress(
    state: RowPressState,
    onClick: () -> Unit,
    haptic: QzHaptic? = QzHaptic.Tick,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    longPressHaptic: QzHaptic = QzHaptic.Heavy,
): Modifier {
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    val enabledState by rememberUpdatedState(enabled)
    val clickState by rememberUpdatedState(onClick)
    val longState by rememberUpdatedState(onLongClick)
    val hapticState by rememberUpdatedState(haptic)
    val longHapticState by rememberUpdatedState(longPressHaptic)
    // 组合期只读普通值（不订阅 rememberUpdatedState 的 State，避免回调换实例时白白重组）
    val hasLongClick = onLongClick != null
    return this
        .semantics {
            onClick {
                if (enabledState) {
                    clickState()
                    true
                } else false
            }
            if (hasLongClick) {
                onLongClick {
                    if (enabledState) {
                        longState?.invoke()
                        true
                    } else false
                }
            }
        }
        .pointerInput(state) {
            fun launchPress(target: Float) {
                val s = state.scope ?: return
                s.launch(start = CoroutineStart.UNDISPATCHED) {
                    if (state.motion) state.progress.animateTo(target, QzMotion.SpringPress)
                    else state.progress.snapTo(target)
                }
            }
            detectTapGestures(
                onPress = {
                    if (enabledState) launchPress(1f)
                    try {
                        tryAwaitRelease()
                    } finally {
                        launchPress(0f)
                    }
                },
                onLongPress = {
                    if (enabledState && longState != null) {
                        if (haptics) feedback.performHapticFeedback(longHapticState.type())
                        longState?.invoke()
                    }
                },
                onTap = {
                    if (enabledState) {
                        val h = hapticState
                        if (h != null && haptics) feedback.performHapticFeedback(h.type())
                        clickState()
                    }
                },
            )
        }
}

/* ---------------- 滑动操作：左滑删除 / 右滑编辑 ---------------- */

@Stable
class SwipeActionsState {
    /** 当前展开行的 id（普通字段：只在点击 / 手势里读取，不进快照，开合不触发任何组合） */
    var openId: String? = null
        private set

    /** 当前展开方向：1 = 右滑露出「编辑」（左侧），-1 = 左滑露出「删除」（右侧），0 = 未展开 */
    var openSide: Int = 0
        private set

    /** 已挂载的可见行运行时：开合直接调用对应行吸附，不给每个可见行挂常驻 snapshotFlow */
    private val runtimes = HashMap<String, SwipeRowRuntime>()

    internal fun attach(id: String, runtime: SwipeRowRuntime) {
        runtimes[id] = runtime
        // 行重新进入组合时若正处于展开态（如滚回屏幕），直接落位
        if (openId == id && openSide != 0) {
            runtime.offset = if (openSide > 0) runtime.actionWPx else -runtime.actionWPx
        } else if (runtime.offset != 0f) {
            runtime.offset = 0f
        }
    }

    internal fun detach(id: String, runtime: SwipeRowRuntime) {
        if (runtimes[id] === runtime) runtimes.remove(id)
        if (openId == id) {
            openId = null
            openSide = 0
        }
    }

    fun open(id: String, side: Int) = markOpen(id, side, null)

    /** 记账式展开：只更新状态并收起别的行，不启动本行吸附（留给调用方带速度吸附） */
    internal fun markOpen(id: String, side: Int, skip: SwipeRowRuntime?) {
        val prev = openId
        openId = id
        openSide = side
        if (prev != null && prev != id) runtimes[prev]?.settleTo(0f)
        val rt = runtimes[id]
        if (rt != null && rt !== skip) rt.settleTo(if (side > 0) rt.actionWPx else -rt.actionWPx)
    }

    fun close() = markClosed(null)

    internal fun markClosed(skip: SwipeRowRuntime?) {
        val prev = openId
        if (prev == null && openSide == 0) return
        openId = null
        openSide = 0
        if (prev != null) {
            val rt = runtimes[prev]
            if (rt != null && rt !== skip) rt.settleTo(0f)
        }
    }
}

/**
 * 单行滑动操作的运动状态（普通字段 + 一个只在绘制阶段读取的 offset）：
 * - 拖动时直接写 [offset]，只有 graphicsLayer 在绘制阶段读它 → 拖动 / 回弹全程零重组；
 * - 松手 / 外部收起时由 [settle] 用带初速度的弹簧吸附（UNDISPATCHED 立即起动画，不丢首帧），
 *   新的吸附会取消上一次，避免两段动画打架；
 * - [actionWPx] / [scope] / [spec] 是组合期写入的普通字段，供 [SwipeActionsState] 直接驱动吸附。
 */
internal class SwipeRowRuntime {
    var offset by mutableFloatStateOf(0f)
    var dragging: Boolean = false
    var actionWPx: Float = 0f
    var scope: CoroutineScope? = null
    var spec: AnimationSpec<Float> = SwipeSettleSpring
    internal var settleJob: Job? = null
    internal var animTarget: Float = Float.NaN

    fun cancelSettle() {
        settleJob?.cancel()
        settleJob = null
        animTarget = Float.NaN
    }

    fun settleTo(target: Float) {
        val s = scope ?: return
        settle(target, 0f, spec, s)
    }

    fun settle(target: Float, velocity: Float, spec: AnimationSpec<Float>, scope: CoroutineScope) {
        // 已经在朝同一个目标吸附（松手动画刚启动、状态同步又跟到）时不重启，避免回顿一下
        if (settleJob?.isActive == true && animTarget == target) return
        settleJob?.cancel()
        if (offset == target && abs(velocity) < 1f) {
            settleJob = null
            animTarget = Float.NaN
            return
        }
        animTarget = target
        // UNDISPATCHED：在松手事件里同步启动弹簧，不等下一轮调度，手感不迟一拍
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            animate(
                initialValue = offset,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spec,
            ) { value, _ -> offset = value }
            offset = target
            animTarget = Float.NaN
        }
    }
}

/** 滑动操作胶囊的吸附弹簧：比全局 SpringGentle 更硬，松手后约 200ms 落位，跟手且不拖泥带水 */
internal val SwipeSettleSpring: AnimationSpec<Float> =
    spring<Float>(dampingRatio = 0.9f, stiffness = 640f, visibilityThreshold = 0.5f)

/** 拖动手势的方向锁兜底阈值（实际优先用系统 touchSlop，保证先于列表滚动决定方向） */
internal val SwipeSlop = 7.dp

/** 已在操作区外再滑时的阻力系数（橡皮筋） */
internal const val SWIPE_OVERDRAG = 0.18f
/** 松手判定展开的速度阈值（px/s） */
internal const val SWIPE_FLING_PX = 750f
/** 吸附时传给弹簧的初速度上限（px/s），避免甩太猛冲过头 */
internal const val SWIPE_MAX_VELOCITY = 2400f
/** 展开阈值：滑开操作区宽度的 42% 即吸附展开 */
internal const val SWIPE_OPEN_FRACTION = 0.42f

val LocalSwipeActions = androidx.compose.runtime.compositionLocalOf<SwipeActionsState?> { null }

/** 手机端操作胶囊挂载点：首次按下（[armed]）后才组合两枚胶囊；未触碰过的行零胶囊开销 */
@Composable
private fun BoxScope.RowActionPills(
    id: String,
    state: SwipeActionsState,
    runtime: SwipeRowRuntime,
    actionW: Dp,
    actionWPx: Float,
    armed: State<Boolean>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    if (!armed.value) return
    val scope = runtime.scope ?: return
    SwipeEditPill(
        id = id, state = state, runtime = runtime, scope = scope,
        actionWPx = actionWPx, onEdit = onEdit,
        modifier = Modifier.align(Alignment.CenterStart).width(actionW).fillMaxHeight(),
    )
    SwipeDeletePill(
        id = id, state = state, runtime = runtime, scope = scope,
        actionWPx = actionWPx, onDelete = onDelete,
        modifier = Modifier.align(Alignment.CenterEnd).width(actionW).fillMaxHeight(),
    )
}

/** 左侧「编辑」胶囊（手机端右滑露出） */
@Composable
private fun SwipeEditPill(
    id: String,
    state: SwipeActionsState,
    runtime: SwipeRowRuntime,
    scope: CoroutineScope,
    actionWPx: Float,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    SwipeActionPill(
        icon = Icons.Rounded.Edit,
        label = "编辑",
        container = if (c.dark) c.lime else QzFixed.LimeInk,
        content = if (c.dark) QzFixed.LimeInk else Color.White,
        hapticType = HapticFeedbackType.Confirm,
        scope = scope,
        onClick = onEdit,
        guard = { state.openId == id && state.openSide == 1 },
        modifier = modifier,
        layerBlock = pillReveal(runtime, actionWPx, towardPositive = true),
    )
}

/** 右侧「删除」胶囊（手机端左滑、平板端左滑共用） */
@Composable
internal fun SwipeDeletePill(
    id: String,
    state: SwipeActionsState,
    runtime: SwipeRowRuntime,
    scope: CoroutineScope,
    actionWPx: Float,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    SwipeActionPill(
        icon = Icons.Rounded.DeleteOutline,
        label = "删除",
        container = c.danger,
        content = Color.White,
        hapticType = QzHaptic.Warning.type(),
        scope = scope,
        onClick = onDelete,
        guard = { state.openId == id && state.openSide == -1 },
        modifier = modifier,
        layerBlock = pillReveal(runtime, actionWPx, towardPositive = false),
    )
}

/**
 * 苹果风滑动操作胶囊：圆角实色胶囊 + 白色图标与文字（深色下「编辑」为白底深墨字），
 * 四周内缩 3dp 与行做同心圆角；按压回弹 + 触感。手机端左滑删除 / 右滑编辑与平板端左滑删除共用。
 * 轻量实现：复用行级 scope，不额外 rememberCoroutineScope；不挂 collectIsPressedAsState /
 * animateFloatAsState（每颗省 2 个常驻协程），按压只在真正按下时才启动弹簧；胶囊常驻列表行背后，
 * 靠透明度显隐，[guard] 在松手瞬间校验是否真的可点。
 * 圆角裁切、按压缩放与露出进度（[layerBlock]）合并在同一个 graphicsLayer 里，每颗胶囊只占 1 个图层。
 */
@Composable
internal fun SwipeActionPill(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    scope: CoroutineScope,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    guard: () -> Boolean = { true },
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
) {
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    val motion = LocalMotionEnabled.current
    val pressScale = remember { Animatable(1f) }
    val pillShape = remember { RoundedCornerShape(11.dp) }
    val guardState by rememberUpdatedState(guard)
    val clickState by rememberUpdatedState(onClick)
    val hapticState by rememberUpdatedState(hapticType)
    val enabledState by rememberUpdatedState(enabled)
    Box(
        modifier
            .padding(3.dp)
            .graphicsLayer {
                shape = pillShape
                clip = true
                scaleX = pressScale.value
                scaleY = pressScale.value
                layerBlock?.invoke(this)
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        fun launchScale(target: Float) {
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                if (motion) pressScale.animateTo(target, QzMotion.SpringPress)
                                else pressScale.snapTo(target)
                            }
                        }
                        if (enabledState) launchScale(QzMotion.PressScale)
                        try {
                            tryAwaitRelease()
                        } finally {
                            launchScale(1f)
                        }
                    },
                    onTap = {
                        // 胶囊常驻背后、靠透明度显隐：只有真正滑开对应方向时才响应点击与触感
                        if (enabledState && guardState()) {
                            if (haptics) feedback.performHapticFeedback(hapticState)
                            clickState()
                        }
                    },
                )
            }
            .background(container, pillShape),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = content, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/**
 * 操作胶囊随露出程度淡入 + 轻微放大：只在绘制阶段读 offset，不触发组合；
 * 作为 [SwipeActionPill] 的 layerBlock 与按压缩放进同一个图层，不再额外叠一层 graphicsLayer。
 */
internal fun pillReveal(runtime: SwipeRowRuntime, actionWPx: Float, towardPositive: Boolean): GraphicsLayerScope.() -> Unit = {
    val raw = if (towardPositive) runtime.offset else -runtime.offset
    val t = (raw / actionWPx).coerceIn(0f, 1f)
    alpha = (t * 1.6f).coerceIn(0f, 1f)
    val sc = 0.86f + 0.14f * t
    scaleX *= sc
    scaleY *= sc
}

/**
 * 手机端流水行滑动操作（苹果风，性能优化版）：
 * - 左滑露出红色「删除」胶囊、右滑露出「编辑」胶囊；松手按 42% 阈值或甩动速度吸附展开，
 *   展开后点按胶囊执行操作；点行内容 / 滚动列表 / 切换筛选月份都会收起；
 * - 两个胶囊常驻背后，透明度 / 缩放只由 offset 在绘制阶段驱动：拖动跨过 0 不再临时组合组件，起手不卡帧；
 * - 开合由 [SwipeActionsState] 通过 runtime 注册表直接驱动本行吸附：不读组合状态、不开
 *   snapshotFlow 收集器，开关或拖动任意一行都不会让其他可见行被唤醒 / 重组；
 * - 松手用 UNDISPATCHED 立即启动带手指速度的弹簧，不等下一轮调度；拖动松手都用同一帧的当前位移。
 */
@Composable
fun SwipeActionRow(
    id: String,
    state: SwipeActionsState,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = Qz.colors
    val density = LocalDensity.current
    val actionW = 92.dp
    val actionWPx = with(density) { actionW.toPx() }
    val motion = LocalMotionEnabled.current
    val haptic = rememberQzHaptic()
    val scope = rememberCoroutineScope()
    val runtime = remember { SwipeRowRuntime() }
    val curEdit by rememberUpdatedState(onEdit)
    val curDelete by rememberUpdatedState(onDelete)
    val spec = remember(motion) { if (motion) SwipeSettleSpring else snap<Float>() }

    // 配置写普通字段（不进快照），供状态直接驱动本行吸附
    runtime.actionWPx = actionWPx
    runtime.scope = scope
    runtime.spec = spec
    // 挂载到共享状态：开合由状态直接调用本行 runtime 吸附（普通方法调用，不订阅快照）。
    // 不再给每个可见行挂常驻 snapshotFlow：任意行拖动每帧写 offset 都不会唤醒其他行。
    DisposableEffect(state, id) {
        state.attach(id, runtime)
        onDispose {
            runtime.cancelSettle()
            if (runtime.dragging) MonthSwipeGate.active = false
            state.detach(id, runtime)
        }
    }

    val shape = remember { RoundedCornerShape(14.dp) }
    // 操作胶囊延迟到该行首次被按住时再组合（未触碰过的行不创建胶囊节点/图层/手势协程）；
    // 以 State 传入子挂载点，武装时只重组挂载点，不带动整行内容重组
    val armed = remember { mutableStateOf(false) }

    // 外层不再套 clip(shape)：行内容自带圆角底、胶囊自身有 11dp 圆角并内缩 3dp，少一个裁剪图层
    Box(modifier) {
        // 背景操作区：左侧（右滑露出）编辑、右侧（左滑露出）删除；首次按下后组合，靠绘制层透明度显隐
        RowActionPills(
            id = id,
            state = state,
            runtime = runtime,
            actionW = actionW,
            actionWPx = actionWPx,
            armed = armed,
            onEdit = {
                state.close()
                curEdit()
            },
            onDelete = { curDelete() },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = runtime.offset }
                .background(c.sheet, shape)
                .pointerInput(id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // 手指一落下就武装操作胶囊：滑过 touchSlop 前的几帧足够完成组合，滑开首帧不空白
                        armed.value = true
                        val tracker = VelocityTracker()
                        val wasOpen = state.openId == id
                        val prevSide = state.openSide
                        var startOff = 0f
                        var totalX = 0f
                        var totalY = 0f
                        var horizontal = false
                        var decided = false
                        var dragStarted = false
                        var lastArmed = 0
                        var completed = false
                        // 与系统滚动同一触摸阈值：本行在子级先拿到 Main 事件，横滑时先决定并消费，列表抢不走
                        val slop = viewConfiguration.touchSlop
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalX += dx
                                totalY += dy
                                if (!decided) {
                                    // 列表纵向滚动 / 页面横滑等其他手势已经接管本事件 → 本行立即让位，
                                    // 同时立刻收起已展开的行（不等 isScrollInProgress 的快照回调，跟手收起）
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
                                        // 回弹中途再次接住时从当前实际位置续拖；并扣掉判定前的 slop 位移，
                                        // 锁定横向的这一帧位移仍为 0（零跳变起手，紧贴手指）
                                        runtime.cancelSettle()
                                        startOff = runtime.offset - totalX
                                        runtime.dragging = true
                                        MonthSwipeGate.active = true
                                        // 开始滑本行时先收起其他已展开的行（对方 runtime 直接回弹，不重组本行）
                                        if (state.openId != id) state.close()
                                    }
                                }
                                if (horizontal) {
                                    change.consume()
                                    tracker.addPosition(change.uptimeMillis, Offset(totalX, 0f))
                                    var raw = startOff + totalX
                                    // 超过操作区宽度后加阻力
                                    raw = when {
                                        raw > actionWPx -> actionWPx + (raw - actionWPx) * SWIPE_OVERDRAG
                                        raw < -actionWPx -> -actionWPx + (raw + actionWPx) * SWIPE_OVERDRAG
                                        else -> raw
                                    }
                                    val nextArmed = when {
                                        raw > actionWPx * SWIPE_OPEN_FRACTION -> 1
                                        raw < -actionWPx * SWIPE_OPEN_FRACTION -> -1
                                        else -> 0
                                    }
                                    if (nextArmed != lastArmed && nextArmed != 0) haptic(QzHaptic.Tick)
                                    lastArmed = nextArmed
                                    runtime.offset = raw
                                }
                            }
                            if (horizontal) {
                                val vx = tracker.calculateVelocity().x
                                val cur = runtime.offset
                                val threshold = actionWPx * SWIPE_OPEN_FRACTION
                                val nextSide = when {
                                    // 已展开时拖回阈值内或反向轻甩：收起
                                    wasOpen && prevSide > 0 && (cur < threshold || vx < -SWIPE_FLING_PX) -> 0
                                    wasOpen && prevSide < 0 && (cur > -threshold || vx > SWIPE_FLING_PX) -> 0
                                    cur > threshold || (cur > 0f && vx > SWIPE_FLING_PX) -> 1
                                    cur < -threshold || (cur < 0f && vx < -SWIPE_FLING_PX) -> -1
                                    wasOpen -> prevSide
                                    else -> 0
                                }
                                val target = when (nextSide) {
                                    1 -> actionWPx
                                    -1 -> -actionWPx
                                    else -> 0f
                                }
                                runtime.dragging = false
                                // 状态只记账、不自己启动吸附，把手指速度留给下面带初速度的弹簧
                                if (nextSide == 0) state.markClosed(runtime)
                                else state.markOpen(id, nextSide, runtime)
                                // 与最终方向同向的甩动速度交给弹簧当初速度，松手不回顿
                                val v0 = if (target == 0f || target * cur > 0f) vx.coerceIn(-SWIPE_MAX_VELOCITY, SWIPE_MAX_VELOCITY) else 0f
                                runtime.settle(target, v0, spec, scope)
                                completed = true
                            }
                        } finally {
                            if (dragStarted) {
                                MonthSwipeGate.active = false
                                runtime.dragging = false
                            }
                            if (horizontal && !completed) {
                                // 手势被打断：回到拖动前的展开态
                                val target = when {
                                    !wasOpen -> 0f
                                    prevSide > 0 -> actionWPx
                                    else -> -actionWPx
                                }
                                if (wasOpen) state.markOpen(id, prevSide, runtime) else state.markClosed(runtime)
                                runtime.settle(target, 0f, spec, scope)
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
    /** 主线程读写即可；普通字段、不写快照：拖动每帧不产生额外的快照通知 */
    var active: Boolean = false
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
