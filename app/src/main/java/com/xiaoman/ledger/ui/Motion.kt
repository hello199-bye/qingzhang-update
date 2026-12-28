package com.xiaoman.ledger.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * 青账全局动效规范（所有页面共用，不在各页另写一套参数）：
 * - 微交互 120–180ms（[MicroMs] = 160）
 * - 页面 / 弹窗过渡 240–320ms（[PageMs] = 280）
 * - 图表入场 / 数值生长 500–700ms（[ChartMs] = 620）
 * - 优先弹簧：阻尼比 0.85–0.95，禁止可见过冲与蹦跳
 * - 位移动画使用 FastOutSlowIn 或强调缓出曲线（[EaseStandard] / [EaseEmphasized]）
 * - 尊重系统「动画时长缩放」：关闭（缩放为 0）时直接到达终态；触感仍由「触感反馈」开关控制
 */
object QzMotion {
    const val MicroMs = 160
    const val PageMs = 280
    const val ChartMs = 620
    const val PressScale = 0.97f
    const val StaggerStepMs = 30L
    const val HeroEnterMs = 340
    const val HeroExitMs = 220

    val EaseStandard: Easing = FastOutSlowInEasing
    /** Material 强调缓出（emphasized decelerate） */
    val EaseEmphasized: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** 微交互弹簧（按压回弹 / 选中弹出） */
    val SpringMicro = spring<Float>(dampingRatio = 0.9f, stiffness = 520f)
    /** 跟随 / 吸附弹簧（导航指示、卡片位置） */
    val SpringFollow = spring<Float>(dampingRatio = 0.88f, stiffness = 420f)
    /** 位移 / 布局弹簧（温和、无过冲） */
    val SpringGentle = spring<Float>(dampingRatio = 0.9f, stiffness = 320f)
    /** 按压缩放专用（略硬，回弹干脆） */
    val SpringPress = spring<Float>(dampingRatio = 0.9f, stiffness = 640f)

    fun microTween(): TweenSpec<Float> = tween(MicroMs, easing = EaseStandard)
    fun pageTween(): TweenSpec<Float> = tween(PageMs, easing = EaseEmphasized)
    fun chartTween(): TweenSpec<Float> = tween(ChartMs, easing = EaseEmphasized)
}

/** 系统动画是否开启（读取系统「动画时长缩放」；为 0 表示关闭动画） */
val LocalMotionEnabled = compositionLocalOf { true }

@Composable
fun rememberSystemMotionEnabled(): Boolean {
    val context = LocalContext.current
    fun read(): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0.01f
    }.getOrDefault(true)
    var enabled by remember { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled = read()
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }
        onDispose { runCatching { context.contentResolver.unregisterContentObserver(observer) } }
    }
    return enabled
}

/** 关闭系统动画时把任意动画参数降级为 snap（直接到终态） */
fun <T> AnimationSpec<T>.respectMotion(enabled: Boolean): AnimationSpec<T> =
    if (enabled) this else snap()

/** 统一按压反馈：按下缩到 0.97，松手用弹簧回弹；只动图层，不触发重排 */
@Composable
fun Modifier.pressFeedback(
    interactionSource: InteractionSource,
    pressedScale: Float = QzMotion.PressScale,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = if (motion) QzMotion.SpringPress else snap(),
        label = "press-feedback",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** 选中胶囊 / 分类块的小幅弹起：选中时放大一点（配合颜色过渡） */
@Composable
fun Modifier.selectPop(selected: Boolean, selectedScale: Float = 1.04f): Modifier {
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (selected) selectedScale else 1f,
        animationSpec = if (motion) QzMotion.SpringPress else snap(),
        label = "select-pop",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 进度条 / 占比条比例：首次进入（或 key 变化）从 0 生长到目标，之后数据变化用 animateFloatAsState 平滑跟随。
 * 返回 State，调用方在 graphicsLayer / draw 中读 `.value`，动画期间不重组、不重排布局。
 */
@Composable
fun rememberGrowFraction(target: Float, key: Any? = null): State<Float> {
    val motion = LocalMotionEnabled.current
    var started by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { started = true }
    return animateFloatAsState(
        targetValue = if (started) target.coerceIn(0f, 1f) else 0f,
        animationSpec = if (motion) QzMotion.chartTween() else snap(),
        label = "grow-fraction",
    )
}

/**
 * 环形图 / 堆叠图各扇区比例：数据变化时平滑增减（按 id 记忆，新增扇区直接显示）。
 * 返回 State，请只在 Canvas / draw 的 lambda 里读 `.value`：动画每帧只触发重绘，不重组也不重新测量文字。
 */
@Composable
fun rememberAnimatedSharesState(entries: List<Pair<String, Float>>, keyPrefix: String = "share"): State<Map<String, Float>> {
    val pairs = entries.map { (id, share) ->
        key(keyPrefix, id) {
            id to animateFloatAsState(
                targetValue = share,
                animationSpec = QzMotion.SpringGentle.respectMotion(LocalMotionEnabled.current),
                label = "$keyPrefix-$id",
            )
        }
    }
    return remember(pairs) {
        androidx.compose.runtime.derivedStateOf {
            val out = HashMap<String, Float>(pairs.size)
            pairs.forEach { (id, st) -> out[id] = st.value }
            out
        }
    }
}

/** 骨架屏占位块（轻微呼吸透明度；系统关闭动画时静态显示） */
@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
) {
    val c = Qz.colors
    val base = if (c.dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
    val motion = LocalMotionEnabled.current
    val alpha = if (motion) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val a by transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(tween(880, easing = QzMotion.EaseStandard), RepeatMode.Reverse),
            label = "skeleton-alpha",
        )
        a
    } else 0.7f
    Box(modifier.clip(RoundedCornerShape(corner)).background(base.copy(alpha = alpha)))
}

/** 打勾描边动画（progress 0..1 逐步画出对勾） */
@Composable
fun AnimatedCheck(
    progress: Float,
    modifier: Modifier = Modifier,
    tint: Color = Qz.colors.limeInk,
    strokeWidth: Dp = 2.5.dp,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val full = Path().apply {
            moveTo(w * 0.18f, h * 0.54f)
            lineTo(w * 0.42f, h * 0.77f)
            lineTo(w * 0.84f, h * 0.24f)
        }
        val measure = PathMeasure()
        measure.setPath(full, false)
        val drawn = Path()
        val p = progress.coerceIn(0f, 1f)
        if (p > 0.001f) {
            measure.getSegment(0f, measure.length * p, drawn, true)
        }
        drawPath(
            drawn,
            color = tint,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** 一次全局反馈事件：成功显示打勾描边 + 轻震动；失败轻微左右抖动一次 + Reject 触感 */
data class MotionFeedback(val id: Long, val message: String, val success: Boolean)

class MotionFeedbackState {
    var current by mutableStateOf<MotionFeedback?>(null)
        private set
    private var seq = 0L
    private var hapticPending = false

    fun success(message: String) {
        hapticPending = true
        current = MotionFeedback(++seq, message, true)
    }

    fun error(message: String) {
        hapticPending = true
        current = MotionFeedback(++seq, message, false)
    }

    fun clear(id: Long) {
        if (current?.id == id) current = null
    }

    fun consumeHaptic(): Boolean {
        if (!hapticPending) return false
        hapticPending = false
        return true
    }
}

val LocalMotionFeedback = compositionLocalOf { MotionFeedbackState() }

@Composable
fun MotionFeedbackHost(state: MotionFeedbackState, modifier: Modifier = Modifier) {
    val event = state.current
    val haptics = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val motion = LocalMotionEnabled.current
    LaunchedEffect(event?.id) {
        val ev = event ?: return@LaunchedEffect
        if (haptics && state.consumeHaptic()) {
            haptic.performHapticFeedback(if (ev.success) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
        }
        delay(1350)
        state.clear(ev.id)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = event != null,
            enter = fadeIn(tween(QzMotion.MicroMs)) + scaleIn(QzMotion.SpringFollow, initialScale = 0.9f),
            exit = fadeOut(tween(140)),
        ) {
            val ev = event ?: return@AnimatedVisibility
            val shake = remember(ev.id) { Animatable(0f) }
            val check = remember(ev.id) { Animatable(if (ev.success) 0f else 1f) }
            LaunchedEffect(ev.id) {
                if (ev.success) {
                    if (motion) check.animateTo(1f, tween(380, easing = QzMotion.EaseEmphasized)) else check.snapTo(1f)
                } else if (motion) {
                    for (s in floatArrayOf(-7f, 6f, -4f, 2f, 0f)) {
                        shake.animateTo(s, tween(46))
                    }
                }
            }
            val dark = Qz.colors.dark
            Row(
                modifier = Modifier
                    .graphicsLayer { translationX = shake.value.dp.toPx() }
                    .clip(RoundedCornerShape(50))
                    .background(if (dark) Color(0xFF2C2C2E) else Color(0xFF1C1C1E))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(if (ev.success) (if (dark) Color(0xFF30D158) else Color(0xFF34C759)) else (if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30))),
                    contentAlignment = Alignment.Center,
                ) {
                    if (ev.success) {
                        AnimatedCheck(
                            progress = check.value,
                            modifier = Modifier.size(14.dp),
                            tint = Color.White,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("!", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    ev.message,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    modifier = Modifier.widthIn(max = 240.dp),
                )
            }
        }
    }
}

/**
 * 主题 / 玻璃质感切换时的整页交叉淡入：内容切到新配色后，用旧底色盖一层并快速淡出，
 * 避免整棵树双份组合，同时获得整页交叉淡入的观感。
 */
@Composable
fun ThemeSwitchVeil(dark: Boolean, glass: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotionEnabled.current
    val pageBgNow = Qz.pageBg
    var prevDark by remember { mutableStateOf(dark) }
    var prevGlass by remember { mutableStateOf(glass) }
    val veil = remember { Animatable(0f) }
    var veilColor by remember { mutableStateOf(if (dark) DarkQz.bg else LightQz.bg) }
    LaunchedEffect(dark, glass) {
        val darkChanged = dark != prevDark
        val glassChanged = glass != prevGlass
        if (darkChanged || glassChanged) {
            veilColor = if (darkChanged) (if (prevDark) DarkQz.bg else LightQz.bg) else pageBgNow
            prevDark = dark
            prevGlass = glass
            if (motion) {
                veil.snapTo(if (darkChanged) 1f else 0.6f)
                veil.animateTo(0f, tween(if (darkChanged) 320 else 260, easing = QzMotion.EaseEmphasized))
            } else {
                veil.snapTo(0f)
            }
        }
    }
    // 是否处于遮罩可见状态：只在开始 / 结束时翻转，淡出过程不逐帧重组整页覆盖层
    val showVeil by remember { derivedStateOf { veil.value > 0.001f } }
    if (showVeil) {
        Box(
            modifier
                .fillMaxSize()
                .graphicsLayer { alpha = veil.value }
                .background(veilColor),
        )
    }
}

/* ---------------- 共享元素过渡（卡片 → 弹层，窗口坐标对齐） ---------------- */

data class SharedHeroAnchors(
    val icon: Rect? = null,
    val name: Rect? = null,
    val amount: Rect? = null,
)

/**
 * 共享元素锚点：只记住节点的 [LayoutCoordinates] 引用（普通字段，不写快照），
 * 真正取窗口矩形延后到点击 / 打开弹层的那一刻。
 * 列表滚动时 onGloballyPositioned 每帧都会回调，这里只做一次引用赋值，不再每帧分配 Rect、也不触发重组。
 */
class HeroAnchor {
    private var coords: LayoutCoordinates? = null

    fun update(c: LayoutCoordinates) {
        coords = c
    }

    fun rect(): Rect? {
        val c = coords?.takeIf { it.isAttached } ?: return null
        val r = c.boundsInWindow()
        return r.takeIf { it.width > 0f }
    }
}

/** 一行内容（图标 / 名称 / 金额）的三个共享元素锚点 */
class HeroAnchors {
    val icon = HeroAnchor()
    val name = HeroAnchor()
    val amount = HeroAnchor()

    fun read(): SharedHeroAnchors? {
        val i = icon.rect()
        val n = name.rect()
        val a = amount.rect()
        if (i == null && n == null && a == null) return null
        return SharedHeroAnchors(icon = i, name = n, amount = a)
    }
}

/** 把锚点绑到元素上：回调只更新坐标引用，零分配 */
fun Modifier.heroAnchor(anchor: HeroAnchor): Modifier =
    this.onGloballyPositioned { anchor.update(it) }

class SharedHeroState {
    var origin by mutableStateOf<SharedHeroAnchors?>(null)
    var active by mutableStateOf(false)

    fun capture(anchors: SharedHeroAnchors?) {
        origin = anchors
        active = anchors != null
    }

    fun clear() {
        active = false
    }
}

val LocalSharedHero = compositionLocalOf { SharedHeroState() }

/**
 * 目标元素与来源矩形之间的共享过渡：进入时从来源位置（中心对齐 + 等比缩放）滑到自身位置，
 * 关闭（visible=false）时反向返回。只改图层 translation/scale，不触发重排。
 */
@Composable
fun Modifier.sharedHeroEnter(
    hero: SharedHeroState,
    visible: Boolean,
    source: (SharedHeroAnchors) -> Rect?,
): Modifier {
    val motion = LocalMotionEnabled.current
    val origin = hero.origin
    val active = hero.active && origin != null && motion
    if (!active || origin == null) return this
    var dst by remember { mutableStateOf(Rect.Zero) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(QzMotion.HeroEnterMs, easing = QzMotion.EaseEmphasized))
        } else {
            progress.animateTo(0f, tween(QzMotion.HeroExitMs, easing = QzMotion.EaseStandard))
        }
    }
    val src = source(origin)
    return this
        .onGloballyPositioned { coords ->
            val b = coords.boundsInWindow()
            if (b != dst) dst = b
        }
        .graphicsLayer {
            val d = dst
            if (src != null && d.width > 0.5f && d.height > 0.5f) {
                val p = progress.value.coerceIn(0f, 1f)
                val t = 1f - p
                translationX = (src.center.x - d.center.x) * t
                translationY = (src.center.y - d.center.y) * t
                val sc = (1f + ((src.width.coerceAtMost(src.height)) / d.width.coerceAtLeast(1f) - 1f) * t)
                    .coerceIn(0.55f, 1.5f)
                scaleX = sc
                scaleY = sc
            }
        }
}

/** 记录当前元素在窗口中的位置（供共享元素过渡取来源矩形） */
fun Modifier.recordWindowRect(slot: (Rect) -> Unit): Modifier =
    this.onGloballyPositioned { slot(it.boundsInWindow()) }
