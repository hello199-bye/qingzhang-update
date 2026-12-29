package com.xiaoman.ledger.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.koaidev.backdrop.Backdrop
import com.koaidev.backdrop.RuntimeShader
import com.koaidev.backdrop.asComposeShader
import com.koaidev.backdrop.backdrops.layerBackdrop
import com.koaidev.backdrop.backdrops.rememberCombinedBackdrop
import com.koaidev.backdrop.backdrops.rememberLayerBackdrop
import com.koaidev.backdrop.drawBackdrop
import com.koaidev.backdrop.effects.blur
import com.koaidev.backdrop.effects.lens
import com.koaidev.backdrop.effects.vibrancy
import com.koaidev.backdrop.highlight.Highlight
import com.koaidev.backdrop.isRuntimeShaderSupported
import com.koaidev.backdrop.shadow.InnerShadow
import com.koaidev.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/*
 * 竖排版液态玻璃标签栏：从 koai-dev/AndroidLiquidGlass（io.github.koai-dev:backdrop 2.0.2，Apache-2.0）的
 * LiquidBottomTabs / LiquidBottomTab 及内部拖拽、高光逻辑移植为竖向（Column）布局，供平板左侧任务栏使用。
 * 说明：不能直接把横排组件旋转 90°——库内 LayerBackdrop 采样按 localPositionOf 平移换算、不含旋转矩阵，
 * 旋转后选中胶囊会采样错位出现灰影；竖排移植后仍在未旋转坐标系里采样，玻璃折射与透镜都正常。
 */

/** 竖向标签内容按压缩放（拖动时放大 1.2 倍） */
internal val LocalVerticalLiquidTabScale = staticCompositionLocalOf { { 1f } }

/** 每个竖向标签均分栏高，内容居中排列；对应横排组件的 LiquidBottomTab */
@Composable
fun ColumnScope.VerticalLiquidBottomTab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalVerticalLiquidTabScale.current
    Column(
        modifier
            .clip(shape)
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .fillMaxWidth()
            .weight(1f)
            .graphicsLayer {
                val s = scale()
                scaleX = s
                scaleY = s
            }
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/**
 * 竖排液态玻璃标签栏（LiquidBottomTabs 的竖向移植）：
 * - 胶囊玻璃底 + 淡化选中指示胶囊（由选中项内容着选色构成）+ 按压/上下拖动时升起的透镜；
 * - 手势沿竖向：按住选中项或上下拖动，松手按弹簧吸附到最近入口并切换；
 * - [content] 需放 [tabsCount] 个等分的 [VerticalLiquidBottomTab]。
 */
@Composable
fun VerticalLiquidTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    contentPadding: Dp = 4.dp,
    shape: Shape = CircleShape,
    indicatorShape: Shape = shape,
    accentColor: Color = Color.Unspecified,
    containerColor: Color = Color.Unspecified,
    indicatorColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(tabsCount > 0) { "tabsCount must be positive" }
    require(contentPadding.value.isFinite() && contentPadding >= 0.dp) { "contentPadding must be non-negative" }

    val isLightTheme = !Qz.colors.dark
    val resolvedAccentColor = if (accentColor.isSpecified) {
        accentColor
    } else if (isLightTheme) {
        Color(0xFF0088FF)
    } else {
        Color(0xFF0091FF)
    }
    val resolvedContainerColor = if (containerColor.isSpecified) {
        containerColor
    } else if (isLightTheme) {
        Color(0xFFFAFAFA).copy(alpha = 0.4f)
    } else {
        Color(0xFF1C1C1E).copy(alpha = 0.55f)
    }
    val resolvedIndicatorColor = if (indicatorColor.isSpecified) {
        indicatorColor
    } else if (isLightTheme) {
        Color.Black.copy(alpha = 0.1f)
    } else {
        Color.White.copy(alpha = 0.1f)
    }
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val density = LocalDensity.current
        require(constraints.hasBoundedHeight && maxHeight > contentPadding * 2) {
            "VerticalLiquidTabs needs a bounded height greater than twice contentPadding"
        }
        require(constraints.hasBoundedWidth && maxWidth > contentPadding * 2) {
            "VerticalLiquidTabs needs a bounded width greater than twice contentPadding"
        }
        // 指示胶囊横向铺满内宽，竖向占一个入口的高度
        val indicatorWidth = maxWidth - contentPadding * 2
        val tabHeightDp = (maxHeight - contentPadding * 2) / tabsCount
        val tabHeight by rememberUpdatedState(with(density) { tabHeightDp.toPx() })

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, constraints.maxHeight) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxHeight).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val animationScope = rememberCoroutineScope()
        var currentIndex by remember(tabsCount) {
            mutableIntStateOf(selectedTabIndex().fastCoerceIn(0, tabsCount - 1))
        }
        val dampedDragAnimation = remember(animationScope, tabsCount) {
            RailDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().fastCoerceIn(0, tabsCount - 1).toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.y / tabHeight)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.y)
                    }
                },
            )
        }
        LaunchedEffect(selectedTabIndex, tabsCount) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index -> currentIndex = index.fastCoerceIn(0, tabsCount - 1) }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                    currentOnTabSelected(index)
                }
        }

        val highlightPadding by rememberUpdatedState(with(density) { contentPadding.toPx() })
        val currentPanelOffset by rememberUpdatedState(panelOffset)
        val interactiveHighlight = remember(animationScope, dampedDragAnimation) {
            RailHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        size.width / 2f,
                        highlightPadding + (dampedDragAnimation.value + 0.5f) * tabHeight + currentPanelOffset,
                    )
                },
            )
        }

        // 1) 胶囊玻璃底 + 标签内容（内容用选色/未选色自绘），按压时整体轻微鼓起
        Column(
            Modifier
                .graphicsLayer { translationY = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx())
                    },
                    // 注意：竖排栏厚度仅 62dp，不能沿用横排「整条按 16dp/宽度 等比放大」——
                    // 那会让整栏放大 25.8%，可见内容与选色副本/透镜错位，出现图标重影。按压反馈交给指示透镜本身。
                    onDrawSurface = { drawRect(resolvedContainerColor) },
                )
                .then(interactiveHighlight.modifier)
                .fillMaxSize()
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )

        // 2) 选色副本层（alpha=0，只录进 tabsBackdrop）：供底部指示胶囊采样着色，按压时透镜采样它
        CompositionLocalProvider(
            LocalVerticalLiquidTabScale provides { lerp(1f, 1.2f, dampedDragAnimation.pressProgress) }
        ) {
            Column(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationY = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(24f.dp.toPx() * progress, 24f.dp.toPx() * progress)
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(resolvedContainerColor) },
                    )
                    .then(interactiveHighlight.modifier)
                    .width(indicatorWidth)
                    .fillMaxHeight()
                    .padding(vertical = contentPadding)
                    .graphicsLayer(colorFilter = ColorFilter.tint(resolvedAccentColor)),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }

        // 3) 选中指示胶囊：未按压时是淡色药丸，按住/拖动时升起成透镜并跟手（阴影、内阴影、色散）
        Box(
            Modifier
                .padding(vertical = contentPadding)
                .graphicsLayer {
                    translationY = dampedDragAnimation.value * tabHeight + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { indicatorShape },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            10f.dp.toPx() * progress,
                            14f.dp.toPx() * progress,
                            chromaticAberration = true,
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = progress,
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(resolvedIndicatorColor, alpha = 1f - progress)
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    },
                )
                .width(indicatorWidth)
                .height(tabHeightDp)
        )
    }
}

/* ---------------- 以下为库内 internal 逻辑的竖排移植（koai-dev backdrop 2.0.2, Apache-2.0） ---------------- */

private suspend fun awaitRailFrame() {
    withFrameNanos { }
}

/** 带阻尼的拖动值动画：弹簧跟手 + 按压缩放 + 惯性，对应库内 DampedDragAnimation */
internal class RailDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: RailDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: RailDragAnimation.() -> Unit,
    val onDrag: RailDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {

    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    private val valueSpan: Float get() = valueRange.endInclusive - valueRange.start
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(this) {
        inspectRailDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitRailFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        animationScope.launch {
            launch { valueAnimation.animateTo(target, valueAnimationSpec) { updateVelocity() } }
        }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                press()
                val target = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(target, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            SystemClock.uptimeMillis(),
            Offset(value, 0f),
        )
        val targetVelocity = if (valueSpan > 0f) velocityTracker.calculateVelocity().x / valueSpan else 0f
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}

/** 按压高光：白色柔光跟随手指位置淡入淡出，对应库内 InteractiveHighlight */
internal class RailHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {
    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero

    // 拖动中的高光位置直接写状态（绘制阶段读取），不再每帧启动协程排队 snapTo，避免高负载时慢半拍
    private var dragPosition by mutableStateOf<Offset?>(null)

    private val shader = if (isRuntimeShaderSupported()) {
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}"""
        )
    } else {
        null
    }

    val modifier: Modifier = Modifier.drawWithContent {
        val progress = pressProgressAnimation.value
        if (progress > 0f) {
            if (shader != null) {
                drawRect(
                    Color.White.copy(0.08f * progress),
                    blendMode = BlendMode.Plus,
                )
                shader.apply {
                    val position = position(size, dragPosition ?: positionAnimation.value)
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", Color.White.copy(0.15f * progress))
                    setFloatUniform("radius", size.minDimension * 1.5f)
                    setFloatUniform(
                        "position",
                        position.x.fastCoerceIn(0f, size.width),
                        position.y.fastCoerceIn(0f, size.height),
                    )
                }
                drawRect(
                    ShaderBrush(shader.asComposeShader()),
                    blendMode = BlendMode.Plus,
                )
            } else {
                drawRect(
                    Color.White.copy(0.25f * progress),
                    blendMode = BlendMode.Plus,
                )
            }
        }
        drawContent()
    }

    private fun settlePosition() {
        val from = dragPosition ?: startPosition
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch {
                // 松手后从最后跟手的位置自然弹回起点
                positionAnimation.snapTo(from)
                dragPosition = null
                positionAnimation.animateTo(startPosition, positionAnimationSpec)
            }
        }
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectRailDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                dragPosition = startPosition
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                    launch { positionAnimation.snapTo(startPosition) }
                }
            },
            onDragEnd = { settlePosition() },
            onDragCancel = { settlePosition() },
        ) { change, _ ->
            dragPosition = change.position
        }
    }
}

internal suspend fun PointerInputScope.inspectRailDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        val drag = initialDown
        onDragStart(down)
        onDrag(drag, Offset.Zero)
        val upEvent = drag(
            pointerId = drag.id,
            onDrag = { onDrag(it, it.positionChange()) },
        )
        if (upEvent == null) {
            onDragCancel()
        } else {
            onDragEnd(upEvent)
        }
    }
}

private suspend fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) {
                return dragEvent
            } else {
                pointer = otherDown.id
            }
        } else {
            val hasDragged = dragEvent.previousPosition != dragEvent.position
            if (hasDragged) return dragEvent
        }
    }
}
