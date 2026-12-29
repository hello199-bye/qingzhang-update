package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.koaidev.backdrop.Backdrop
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Money

/** 列表增删 / 重排动画规格：顶层单例，避免每次组合、每行动画都新建 tween / spring 对象 */
internal val ItemFadeSpec: FiniteAnimationSpec<Float> = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard)
internal val ItemPlacementSpec: FiniteAnimationSpec<IntOffset> =
    spring(dampingRatio = 0.9f, stiffness = 320f, visibilityThreshold = IntOffset.VisibilityThreshold)

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    bg: Color = Qz.colors.surface,
    tint: Color = Qz.colors.ink,
    iconSize: Dp = 20.dp,
    border: Boolean = false,
    minTouchSize: Dp = 0.dp,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType = HapticFeedbackType.LongPress,
    borderColor: Color? = null,
) {
    val c = Qz.colors
    // 视觉圆形保持 size；可点区域至少 40dp（规范触控下限），需要时用 minTouchSize 再扩大（外观不变）
    Box(
        modifier = modifier
            .size(maxOf(size, minTouchSize, QzSpacing.MinTouch))
            .clip(CircleShape)
            .then(
                if (enabled) Modifier.hapticClick(hapticType = hapticType, onClick = onClick)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 浅色统一为纯白实色圆钮（细淡描边）；深色保留玻璃质感
        val useGlass = c.dark &&
            LocalGlassEnabled.current &&
            LocalGlassBackdrop.current != null &&
            bg == c.surface
        Box(
            Modifier
                .size(size)
                .then(
                    if (useGlass) Modifier.qzLiquidGlass(shape = CircleShape, container = qzGlassContainer(), rim = qzGlassRim())
                    else Modifier.clip(CircleShape).background(bg),
                )
                .then(
                    if (!useGlass && (border || (!c.dark && bg == c.surface))) {
                        Modifier.border(1.dp, borderColor ?: c.line, CircleShape)
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
fun LimePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bg: Color = Qz.colors.lime,
    fg: Color = if (Qz.colors.dark) Qz.colors.limeInk else QzFixed.Lime,
    height: Dp = QzSpacing.controlHeight,
    fontSize: Int = 14,
    enabled: Boolean = true,
    contentPadding: Dp = 0.dp,
) {
    val motion = LocalMotionEnabled.current
    val bgColor by animateColorAsState(
        targetValue = if (enabled) bg else bg.copy(alpha = 0.42f),
        animationSpec = tween<Color>(QzMotion.MicroMs, easing = QzMotion.EaseStandard).respectMotion(motion),
        label = "lime-pill-bg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (enabled) fg else fg.copy(alpha = 0.5f),
        animationSpec = tween<Color>(QzMotion.MicroMs, easing = QzMotion.EaseStandard).respectMotion(motion),
        label = "lime-pill-fg",
    )
    // 置灰 → 可用：颜色与缩放平滑恢复（0.95 → 1），不突然跳变
    val enableScale by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.95f,
        animationSpec = if (motion) QzMotion.SpringMicro else snap(),
        label = "lime-pill-scale",
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer { scaleX = enableScale; scaleY = enableScale }
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .then(if (enabled) Modifier.hapticClick(hapticType = HapticFeedbackType.Confirm, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = fgColor,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = contentPadding),
        )
    }
}

@Composable
fun InkPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = QzSpacing.ControlHeight,
    enabled: Boolean = true,
) {
    val c = Qz.colors
    val bg = if (c.dark) c.lime else c.ink
    val fg = if (c.dark) c.limeInk else QzFixed.Lime
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .then(if (enabled) Modifier.hapticClick(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, top: Dp = QzSpacing.sectionTop) {
    Text(
        text,
        modifier = modifier.padding(top = top, bottom = QzSpacing.Tight),
        color = Qz.colors.ink,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
    )
}

/**
 * 平板宽屏「固定栏 + 独立滚动栏」双栏容器。
 * 手机端保持原竖排（两块内容同一滚动流）；平板端左侧固定不滚动、右侧独立垂直滚动。
 * [fixedWeight] / [scrollWeight] 控制两栏宽度比例，默认左 0.85 : 右 1.15。
 */
@Composable
internal fun WideFixedScrollPane(
    modifier: Modifier = Modifier,
    fixedWeight: Float = 0.85f,
    scrollWeight: Float = 1.15f,
    spacing: Dp = QzSpacing.CardGap,
    fitHeight: Boolean = false,
    fixed: @Composable ColumnScope.() -> Unit,
    scroll: @Composable ColumnScope.() -> Unit,
) {
    if (!LocalWideLayout.current) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            fixed()
            scroll()
        }
    } else {
        Row(
            modifier.fillMaxWidth().then(if (fitHeight) Modifier else Modifier.fillMaxSize()),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Column(Modifier.weight(fixedWeight)) { fixed() }
            Column(
                Modifier
                    .weight(scrollWeight)
                    .verticalScroll(rememberScrollState()),
            ) { scroll() }
        }
    }
}

/* ---------------- 液态玻璃材质（与底部任务栏同源） ---------------- */

/**
 * 底部任务栏同款玻璃容器色：浅色暖白 / 深色半透明深灰（#1C1C1E，默认 55%）；
 * 弹层等大块文字区可传入更高不透明度保证可读性。
 */
@Composable
internal fun qzGlassContainer(alpha: Float = 0.4f): Color {
    val dark = Qz.colors.dark
    return if (dark) Color(0xFF1C1C1E).copy(alpha = 0.55f) else Color(0xFFFAFAFA).copy(alpha = alpha)
}

/**
 * 液态玻璃材质（与底部任务栏 LiquidBottomTabs 的玻璃层同参数）：
 * vibrancy + blur(8dp) + lens(24dp)，采样 [LocalGlassBackdrop]（页底柔光层），
 * 玻璃容器色叠加在采样结果上；默认高光描边与柔和投影由库绘制。
 * backdrop 为空（无采样源或未提供）时不加任何玻璃层，由调用方退回实色。
 */
@Composable
internal fun Modifier.qzLiquidGlass(
    shape: Shape,
    container: Color,
    backdrop: Backdrop? = LocalGlassBackdrop.current,
    sheen: Float = 0.10f,
    rim: Color? = null,
): Modifier {
    if (backdrop == null) return this
    val dark = Qz.colors.dark
    // 采样源（ambientBackdrop）整页只铺一层纯色底（qzAmbient 仅 drawRect(c.bg)），
    // 对纯色底做 vibrancy + blur + lens 的结果与直接叠半透明容器色像素一致；
    // 所以卡片 / 圆形按钮的玻璃直接用「容器色 + 斜向柔光 + 高光描边 + 柔和投影」复刻，
    // 不再为每个元素创建离屏层并逐帧跑 AGSL 采样（列表滚动与新建页面时省掉大量 GPU 开销）。
    val clipShape = shape
    val surface = Modifier
        .graphicsLayer {
            this.shape = clipShape
            clip = true
            // 单一图层同时承担裁切 + 柔和投影（等效原库默认 24dp 模糊、10% 黑投影）
            shadowElevation = 10.dp.toPx()
            ambientShadowColor = Color(0x1A000000)
            spotShadowColor = Color(0x12000000)
        }
        .background(container)
        .then(
            if (sheen > 0f) Modifier.drawBehind {
                // 与底部任务栏一致的通透层次：左上斜向柔光（深色减半，避免发灰）
                val a = if (dark) sheen * 0.45f else sheen
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color.White.copy(alpha = a), Color.Transparent),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.85f, size.height * 0.85f),
                    ),
                )
            } else Modifier,
        )
    return this
        .then(surface)
        .then(if (rim != null) Modifier.border(1.dp, rim, shape) else Modifier)
}

/** 玻璃描边色：浅色为暖白高光边，深色为细白高光边 */
@Composable
internal fun qzGlassRim(): Color {
    val c = Qz.colors
    return if (c.dark) Color(0x33FFFFFF) else Color(0xB3FFFFFF)
}

/**
 * 表面材质选择：开启液态玻璃且传入采样源时用同款玻璃（仅对默认 surface 表面生效，自定义颜色保持原样）；
 * 否则退回经典「裁切 + 实色背景」。
 */
@Composable
internal fun Modifier.qzGlassOrSurface(
    shape: Shape,
    solid: Color = Qz.colors.surface,
    glassAlpha: Float = 0.4f,
): Modifier {
    val useGlass = LocalGlassEnabled.current &&
        LocalGlassBackdrop.current != null &&
        solid == Qz.colors.surface
    return if (useGlass) {
        qzLiquidGlass(shape = shape, container = qzGlassContainer(glassAlpha), rim = qzGlassRim())
    } else {
        this.clip(shape).background(solid)
    }
}

@Composable
fun QzCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(QzSpacing.cardRadius),
    color: Color = Qz.colors.surface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Qz.colors
    // 苹果风：浅色为纯白卡片（无玻璃、无阴影、靠浅灰底衬出层次），深色为深灰大圆角卡片
    val effectiveShape = if (c.dark) RoundedCornerShape(QzSpacing.cardRadius) else shape
    val base = modifier
        .fillMaxWidth()
        .clip(effectiveShape)
        .background(color)
        .then(if (onClick != null) Modifier.hapticClick(onClick = onClick) else Modifier)
        .padding(contentPadding)
    Column(modifier = base, content = content)
}

@Composable
fun FullScreenDialog(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        var appear by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appear = true }
        val enter by animateFloatAsState(
            targetValue = if (appear) 1f else 0f,
            animationSpec = tween(durationMillis = QzMotion.PageMs, easing = QzMotion.EaseEmphasized),
            label = "screen-enter",
        )
        Box(
            Modifier
                .fillMaxSize()
                .qzAmbient()
                .systemBarsPadding()
                .imePadding()
                .graphicsLayer {
                    alpha = enter
                    translationY = (1f - enter) * 28.dp.toPx()
                },
        ) {
            content()
        }
    }
}

@Composable
fun BackHeader(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = QzSpacing.pageHorizontal,
                vertical = QzSpacing.Tight,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
            bg = Qz.colors.surface,
            size = 38.dp,
            iconSize = 18.dp,
            border = true,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            modifier = Modifier.weight(1f),
            color = Qz.colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

/** Sheet 内页标题：标题 + 可选副标题 + 右侧关闭圆钮（与 Duplicates / Adjustments 弹层一致） */
@Composable
fun SheetCloseHeader(
    title: String,
    onClose: () -> Unit,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Qz.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            start = QzSpacing.pageHorizontal,
            end = QzSpacing.Page,
            top = QzSpacing.Tight,
            bottom = QzSpacing.Tight,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = c.ink,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = c.ink3, fontSize = 12.sp)
        }
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(8.dp))
        }
        CircleIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "关闭",
            onClick = onClose,
            size = 38.dp,
            iconSize = 18.dp,
            bg = c.insetDeep,
        )
    }
}

@Composable
fun QzTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    textStyle: TextStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Qz.colors.ink),
    trailingIcon: (@Composable () -> Unit)? = null,
    minHeight: Dp = QzSpacing.fieldHeight,
    containerColor: Color? = null,
    containerShape: Shape = RoundedCornerShape(QzSpacing.SmallCardRadius),
    horizontalPadding: Dp = 14.dp,
    placeholderStyle: TextStyle? = null,
    cursorColor: Color? = null,
) {
    val c = Qz.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = textStyle,
        visualTransformation = visualTransformation,
        cursorBrush = SolidColor(cursorColor ?: c.limeStrong),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(minHeight)
                    .clip(containerShape)
                    .background(containerColor ?: c.inset)
                    .padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        val base = placeholderStyle ?: TextStyle(fontSize = 15.sp)
                        Text(placeholder, style = if (base.color == Color.Unspecified) base.copy(color = c.ink3) else base)
                    }
                    inner()
                }
                trailingIcon?.invoke()
            }
        },
    )
}

@Composable
fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedBg: Color = Qz.colors.lime,
    selectedFg: Color = if (Qz.colors.dark) Qz.colors.limeInk else QzFixed.Lime,
    icon: ImageVector? = null,
) {
    val c = Qz.colors
    // 选中态：背景 / 描边 / 文字颜色平滑过渡 + 小幅弹起（只动图层颜色与缩放）
    val bg by animateColorAsState(
        targetValue = if (selected) selectedBg else c.chipBg,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "chip-bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) selectedFg else c.ink2,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "chip-fg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) selectedBg else c.line,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "chip-border",
    )
    Box(
        modifier = modifier
            .selectPop(selected, selectedScale = 1.035f)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .hapticClick(onClick = onClick)
            .heightIn(min = QzSpacing.MinTouch)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text,
                color = fg,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
fun Segmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val n = options.size.coerceAtLeast(1)
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    // 荧光胶囊在选项之间弹簧跟随滑动（统一规范：阻尼 0.88 / 刚度 420），移动中轻微拉伸
    val pos by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = QzMotion.SpringFollow.respectMotion(LocalMotionEnabled.current),
        label = "segmented-pill",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(c.segBg)
            .drawBehind {
                val pad = 4.dp.toPx()
                val segW = (size.width - pad * 2f) / n
                if (segW > 0f) {
                    // 与目标距离越远拉伸越明显（最多 10% 宽），胶囊滑动更有手感
                    val stretch = kotlin.math.abs(pos - selectedIndex.toFloat()).coerceIn(0f, 1f)
                    val w = segW * (1f + 0.10f * stretch)
                    val centerX = pad + segW * (pos + 0.5f)
                    drawRoundRect(
                        color = c.lime,
                        topLeft = Offset(centerX - w / 2f, pad),
                        size = Size(w, size.height - pad * 2f),
                        cornerRadius = CornerRadius((size.height - pad * 2f) / 2f),
                    )
                }
            }
            .padding(4.dp),
    ) {
        options.forEach { (id, label) ->
            val active = id == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .hapticClick { onSelect(id) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) (if (c.dark) c.limeInk else QzFixed.Lime) else c.ink2,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun QzSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = Qz.colors
    val haptic = rememberQzHaptic()
    val trackWidth = 36.dp
    val trackHeight = 20.dp
    val thumbSize = 16.dp
    val travel = trackWidth - thumbSize - QzSpacing.Micro
    val targetX = if (checked) travel else 0.dp
    val thumbX by animateDpAsState(
        targetValue = targetX,
        animationSpec = spring<Dp>(dampingRatio = 0.88f, stiffness = 420f).respectMotion(LocalMotionEnabled.current),
        label = "switch-thumb",
    )
    // 滑块移动中沿行进方向轻微拉伸（到位后弹回正圆）
    val moving = kotlin.math.abs((thumbX - targetX).value) > 0.25f
    val stretch by animateFloatAsState(
        targetValue = if (moving) 1.28f else 1f,
        animationSpec = QzMotion.SpringMicro.respectMotion(LocalMotionEnabled.current),
        label = "switch-stretch",
    )
    // iOS 风格开关：开启为系统绿轨道 + 白色滑块
    val trackColor by animateColorAsState(
        targetValue = if (checked) (if (c.dark) Color(0xFF30D158) else Color(0xFF34C759)) else c.line,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "switch-track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color.White else c.surface,
        animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
        label = "switch-thumb-color",
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(QzSpacing.MinTouch)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = {
                    haptic(QzHaptic.Tick)
                    onCheckedChange(it)
                },
                interactionSource = interaction,
                indication = null,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(trackColor),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = thumbX + QzSpacing.Micro / 2)
                    .size(thumbSize)
                    .graphicsLayer {
                        scaleX = stretch
                        transformOrigin = TransformOrigin(if (checked) 1f else 0f, 0.5f)
                    }
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "删除",
    dismissText: String = "取消",
    danger: Boolean = true,
) {
    RegisterSheetBackdrop()
    val c = Qz.colors
    // 危险确认（删除）用 Reject 触感，普通确认用 Confirm
    val confirmHaptic = rememberHapticAction(if (danger) HapticFeedbackType.Reject else HapticFeedbackType.Confirm)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleStyle.card(c.dark),
        shape = RoundedCornerShape(if (LocalWideLayout.current) QzSpacing.CardRadius else 26.dp),
        title = { Text(title, color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = c.ink2, fontSize = 14.sp, lineHeight = 21.sp) },
        confirmButton = {
            TextButton(onClick = { confirmHaptic(); onConfirm() }) {
                Text(confirmText, color = if (danger) c.danger else c.ink, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText, color = c.ink2) }
        },
    )
}

/**
 * 苹果风空状态：小号柔和系统色图标 + 居中灰字引导 + 黑色小胶囊操作按钮。
 * 按内容自然定高，不占满屏；[icon] 可指定 Material 图标，未指定时用 [emoji] 映射的线条矢量图。
 */
@Composable
fun EmptyHint(
    emoji: String,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector? = null,
    tintIndex: Int = 0,
) {
    val c = Qz.colors
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    // 空状态图标极轻微的呼吸浮动（±1dp，随组合销毁自动停止）；关闭系统动画时保持静止
    val motion = LocalMotionEnabled.current
    val breath = if (motion) {
        val t = rememberInfiniteTransition(label = "empty-breath")
        val v by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
            label = "empty-breath-v",
        )
        v
    } else 0f
    val (iconBg, iconInk) = AppleStyle.softTint(tintIndex, c.dark)
    AnimatedVisibility(
        visible = appeared,
        modifier = modifier.fillMaxWidth(),
        enter = fadeIn(tween(QzMotion.MicroMs)) + slideInVertically(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized)) { it / 10 },
    ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .graphicsLayer { translationY = kotlin.math.sin(breath * Math.PI.toFloat()) * (-1f).dp.toPx() }
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            val vector = icon ?: EmptyHintIcons.iconFor(emoji)
            if (vector != null) {
                Icon(vector, contentDescription = null, tint = iconInk, modifier = Modifier.size(20.dp))
            } else {
                Text(emoji, fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            color = AppleStyle.title(c.dark),
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            hint,
            color = AppleStyle.ink2(c.dark),
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AppleStyle.pillBg(c.dark))
                    .hapticClick(onClick = onAction)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    actionLabel,
                    color = AppleStyle.pillFg(c.dark),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
    }
}

/**
 * 列表轻量入场：淡入 + 上移 12dp，按 index 错峰（30ms 间隔，最多 8 档），只对「第一次出现」的条目播放。
 * [seen] 由调用方按列表上下文 remember（页面常驻组合，返回页面不会重播）。
 *
 * 只为首屏（index <= [maxAnimatedIndex]）的新条目播放入场并挂 graphicsLayer：滚动时后续滑入视口的
 * 条目直接以完全不透明状态出现——不会在快速滚动中整屏「先空白再淡入」，也不再给每个行 / 卡片
 * 常驻一个空转的图层。
 */
@Composable
fun StaggerIn(
    index: Int,
    seen: MutableSet<String>,
    itemKey: String,
    modifier: Modifier = Modifier,
    maxAnimatedIndex: Int = 8,
    content: @Composable () -> Unit,
) {
    val motion = LocalMotionEnabled.current
    val fresh = remember(itemKey) { seen.add(itemKey) }
    if (!fresh || !motion || index > maxAnimatedIndex) {
        // 不需要入场动画：不建动画对象、不套图层；没有额外 modifier 时直接呈现，连包装 Box 节点也省掉
        if (modifier == Modifier) content() else Box(modifier) { content() }
        return
    }
    val progress = remember(itemKey) { Animatable(0f) }
    LaunchedEffect(itemKey) {
        val wait = index.coerceIn(0, 8) * QzMotion.StaggerStepMs
        if (wait > 0) delay(wait)
        progress.animateTo(1f, tween(300, easing = QzMotion.EaseEmphasized))
    }
    // 在图层块里读动画值：入场每帧只更新图层属性，不再重组 content
    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * 12.dp.toPx()
        },
    ) { content() }
}

/** 原版风格的字母徽章：浅荧光底 + 分类名首字，选中态反色为炭黑底荧光字 */
@Composable
fun MonogramBadge(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    fontSize: Int = 17,
    selected: Boolean = false,
) {
    val c = Qz.colors
    val bg = when {
        selected && c.dark -> c.lime
        selected -> QzFixed.LimeInk
        else -> c.limeSoft
    }
    val fg = when {
        selected && c.dark -> c.limeInk
        selected -> QzFixed.Lime
        else -> c.limeDeep
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.trim().take(1).ifEmpty { "·" },
            color = fg,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 深色主卡右上角的柔光 + 同心细环装饰 */
@Composable
fun BoxScope.HeroDecor() {
    val c = Qz.colors
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(x = 46.dp, y = (-56).dp)
            .size(220.dp)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(c.limeStrong.copy(alpha = 0.34f), Color.Transparent))),
    )
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(x = 22.dp, y = (-88).dp)
            .size(208.dp)
            .border(1.dp, c.lime.copy(alpha = 0.16f), CircleShape),
    )
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(x = 72.dp, y = (-38).dp)
            .size(118.dp)
            .border(1.dp, c.lime.copy(alpha = 0.09f), CircleShape),
    )
}

/** 主卡大金额：整数大字、小数与 ¥ 小一号，带滚动动画 */
@Composable
fun HeroMoney(
    cents: Long,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    fontSize: Int = 40,
) {
    val animated by animateFloatAsState(
        targetValue = cents.toFloat(),
        animationSpec = tween<Float>(durationMillis = QzMotion.ChartMs, easing = QzMotion.EaseEmphasized).respectMotion(LocalMotionEnabled.current),
        label = "hero-money",
    )
    val value = if (animated.isFinite()) animated.toLong() else cents
    val negative = value < 0
    val abs = kotlin.math.abs(value)
    val grouped = remember { java.text.NumberFormat.getIntegerInstance(java.util.Locale.CHINA) }
    val intText = grouped.format(abs / 100)
    val decText = (abs % 100).toString().padStart(2, '0')
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            (if (negative) "−" else "") + "¥",
            color = color.copy(alpha = 0.78f),
            fontSize = (fontSize * 0.56f).sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.alignByBaseline().padding(end = 3.dp),
        )
        Text(
            intText,
            color = color,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        Text(
            ".$decText",
            color = color.copy(alpha = 0.72f),
            fontSize = (fontSize * 0.56f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

fun parseHexColor(hex: String, fallback: Color = QzFixed.LimeInk): Color = try {
    val cleaned = if (hex.startsWith("#")) hex else "#$hex"
    Color(android.graphics.Color.parseColor(cleaned))
} catch (_: Throwable) {
    fallback
}

/** 图表分类色：深色模式下过暗的颜色（如旧数据的炭黑分类色）自动提亮为米白，保证环图与进度条可见 */
fun adaptiveSliceColor(hex: String, dark: Boolean, fallback: Color): Color {
    val color = parseHexColor(hex, fallback)
    val lum = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
    return if (dark && lum < 0.32f) Color(0xFFE6E2D6) else color
}

fun readableInk(hex: String): Color {
    val color = parseHexColor(hex, QzFixed.LimeInk)
    val lum = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
    return if (lum > 0.58f) QzFixed.LimeInk else Color.White
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QzDatePickerDialog(
    initialISO: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val initialMillis = if (Dates.isValidISO(initialISO)) Dates.dayNumber(initialISO) * 86_400_000L else null
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) onSelect(isoFromUtcMillis(millis)) else onDismiss()
            }) { Text("确定", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        DatePicker(state = state, showModeToggle = false)
    }
}

fun isoFromUtcMillis(millis: Long): String {
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = millis
    return "%04d-%02d-%02d".format(
        cal.get(java.util.Calendar.YEAR),
        cal.get(java.util.Calendar.MONTH) + 1,
        cal.get(java.util.Calendar.DAY_OF_MONTH),
    )
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(horizontal = QzSpacing.Page),
        color = Qz.colors.ink,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
    )
}

/** 各 Tab 页顶部统一标题行：相同起点、字号，右侧可带操作按钮 */
@Composable
fun QzTabTitle(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(
            start = QzSpacing.pageHorizontal,
            end = QzSpacing.pageHorizontal,
            top = if (LocalWideLayout.current) QzSpacing.Tight else 12.dp,
        ),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            title,
            color = Qz.colors.ink,
            fontSize = if (LocalWideLayout.current) 20.sp else 24.sp,
            lineHeight = if (LocalWideLayout.current) 28.sp else 30.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun PillTag(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private object AvatarBitmapCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(8)
    fun get(path: String): ImageBitmap? = cache.get(path)
    fun put(path: String, bmp: ImageBitmap) { cache.put(path, bmp) }
}

/** 头像：有上传的本地图片就显示图片，否则回退名字首字的炭黑圆 */
@Composable
fun ProfileAvatar(
    name: String,
    avatarPath: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    bg: Color = Color(0xFF1C1C1E),
    textColor: Color = QzFixed.Lime,
    fontSize: Int = 19,
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = avatarPath?.takeIf { it.isNotBlank() }?.let { AvatarBitmapCache.get(it) },
        key1 = avatarPath,
    ) {
        val path = avatarPath
        if (path.isNullOrBlank()) {
            value = null
            return@produceState
        }
        AvatarBitmapCache.get(path)?.let { value = it; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val file = java.io.File(path)
                if (!file.exists()) return@runCatching null
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                android.graphics.BitmapFactory.decodeFile(path, opts)?.asImageBitmap()?.also { AvatarBitmapCache.put(path, it) }
            }.getOrNull()
        }
    }
    val bmp = bitmap
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "头像",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(name.trim().take(1).ifEmpty { "青" }, color = textColor, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
        }
    }
}

val LocalHapticsEnabled = staticCompositionLocalOf { true }

/** 带触感反馈的点击（可在「我的」里关闭触感） */
@Composable
fun Modifier.hapticClick(
    enabled: Boolean = true,
    hapticType: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    onClick: () -> Unit,
): Modifier {
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    // 统一按压反馈：按下 0.97，松手弹簧回弹（只动图层）；水波纹已移除
    return this
        .pressFeedback(interaction, QzMotion.PressScale, enabled = enabled)
        .clickable(interactionSource = interaction, indication = null) {
            if (enabled && haptics) feedback.performHapticFeedback(hapticType)
            onClick()
        }
}

/** 在普通按钮的 onClick 里按语义发一次触感：Confirm 用于保存/到账，Reject 用于删除/失败 */
@Composable
fun rememberHapticAction(type: HapticFeedbackType): () -> Unit {
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    return remember(haptics, type) {
        { if (haptics) feedback.performHapticFeedback(type) }
    }
}

/** 金额滚动动画（对应旧版 CountUpMoney） */
@Composable
fun AnimatedMoney(
    cents: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    symbol: Boolean = true,
) {
    val animated by animateFloatAsState(
        targetValue = cents.toFloat(),
        animationSpec = tween<Float>(durationMillis = QzMotion.ChartMs, easing = QzMotion.EaseEmphasized).respectMotion(LocalMotionEnabled.current),
        label = "animated-money",
    )
    val value = if (animated.isFinite()) animated.toLong() else cents
    val text = (if (symbol) (if (cents < 0) "−¥" else "¥") else (if (cents < 0) "−" else "")) + Money.formatCents(value)
    Text(text, modifier = modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** 记录当前打开的弹层数量：>0 时 AppRoot 给主窗口页面层加高斯模糊（模拟原版 backdrop-filter） */
class SheetBlurState {
    var depth by mutableIntStateOf(0)
        private set

    fun acquire() {
        depth += 1
    }

    fun release() {
        depth = (depth - 1).coerceAtLeast(0)
    }
}

val LocalSheetBlur = staticCompositionLocalOf<SheetBlurState?> { null }

/** 在弹层/对话框进入组合时登记，离开时自动注销 */
@Composable
fun RegisterSheetBackdrop(active: Boolean = true) {
    val host = LocalSheetBlur.current ?: return
    // active 作为 key：弹层 visible 转 false（开始退出）时立即 release 背景模糊，
    // 让主页恢复清晰与 sheet 滑出动画同步，而不是等 Dialog 被 retainedSheet 多保持
    // 260ms 销毁后才 release——否则退出末段全屏 blur 逐帧重算会明显掉帧。
    DisposableEffect(host, active) {
        if (active) host.acquire()
        onDispose { if (active) host.release() }
    }
}

/** 大幅底部弹层（原版 sheet 页面容器）：暗化遮罩 + 顶部圆角 + 上滑入场，背景页面仍可见 */
@Composable
fun QzPageSheet(
    onDismiss: () -> Unit,
    maxHeightFraction: Float = 0.94f,
    showHandle: Boolean = true,
    large: Boolean = false,
    extraWide: Boolean = false,
    visible: Boolean = true,
    // 平板居中弹层：按内容自然高度出卡（短页面底部不再留一大截空白），超过视口 86% 时封顶并滚动。
    // 手机端走底部弹层分支，不读取该值，显示不受影响。
    contentHeightDp: androidx.compose.ui.unit.Dp? = null,
    // 高度按内容自适应（手机 / 平板均生效）：内容短时贴合内容，内容长时到达上限并在内容区内部滚动
    fitContent: Boolean = false,
    content: @Composable () -> Unit,
) {
    val c = Qz.colors
    RegisterSheetBackdrop(active = visible)
    val density = LocalDensity.current
    val dismissThreshold = with(density) { 96.dp.toPx() }
    // 快速下滑（超过 760dp/s）即使位移不到阈值也直接关闭
    val flickThreshold = with(density) { 760.dp.toPx() }
    val offscreen = with(density) { 1400.dp.toPx() }
    val motionEnabled = LocalMotionEnabled.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        var appear by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appear = true }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val scope = rememberCoroutineScope()
        val velocityTracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
        val shown = appear && visible
        val sheetHaptic = rememberQzHaptic()
        var dragArmed by remember { mutableStateOf(false) }
        // 预测性返回：弹层跟随手指下滑 / 缩小并露出上一页，松手按进度决定关闭或回弹
        PredictiveBackHandler(enabled = shown) { events ->
            var committed = false
            try {
                events.collect { ev ->
                    dragOffset = ev.progress.coerceIn(0f, 1f) * dismissThreshold * 2.4f
                }
                committed = true
            } finally {
                if (committed) {
                    dragOffset = 0f
                    onDismiss()
                } else {
                    scope.launch {
                        val start = dragOffset
                        val spec: androidx.compose.animation.core.AnimationSpec<Float> = QzMotion.SpringGentle.respectMotion(motionEnabled)
                        animate(start, 0f, animationSpec = spec) { v, _ -> dragOffset = v }
                    }
                }
            }
        }
        // 原版 sheet 在视口 ≥640px 时改为居中卡片，与平板 Rail 阈值（768dp）相互独立
        val windowWidth = LocalWindowWidth.current
        val centered = windowWidth >= 640.dp
        // 平板（wide）居中弹层做成悬浮卡片：两侧留出边距，不再铺满窗口（extraWide 720dp / 其余 660dp）；
        // 视口较窄的居中窗口（640–767dp）再按窗口宽度留出 40dp 边距；手机端 centered=false 走底部弹层，宽度不受影响。
        val tabletWide = LocalWideLayout.current
        val baseMaxWidth = when {
            extraWide -> 700.dp
            large -> if (tabletWide) 660.dp else 620.dp
            else -> if (tabletWide) 640.dp else 440.dp
        }
        val sheetMaxWidth = if (centered) minOf(baseMaxWidth, (windowWidth - 80.dp).coerceAtLeast(360.dp)) else baseMaxWidth
        val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
        // 平板宽弹层（如左右结构的记一笔）：高度上限 720dp，避免大屏上留出过多空白
        val extraWideHeight = screenHeight * 0.86f
        // 平板居中弹层的内容高度：最多占视口 86%，内容再长就在卡片内滚动
        val sheetFitHeight = contentHeightDp?.coerceAtMost(screenHeight * 0.86f)
        // 自适应高度弹层的上限：平板居中按视口 86%，手机底部弹层按 maxHeightFraction
        val fitMaxHeight = if (centered) (sheetFitHeight ?: (screenHeight * 0.86f)) else screenHeight * maxHeightFraction
        // 键盘弹起时整个弹层顶到键盘上方（imePadding 跟随系统 inset 动画平滑避让，不跳动）
        Box(Modifier.fillMaxSize().imePadding()) {
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(if (centered) 220 else QzMotion.PageMs, easing = QzMotion.EaseStandard)),
                exit = fadeOut(tween(180)),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // 下滑跟手 / 预测性返回时遮罩同步变淡
                        .graphicsLayer {
                            alpha = (1f - (dragOffset / (dismissThreshold * 2.4f)) * 0.78f).coerceIn(0.22f, 1f)
                        }
                        .background(Color(0x66111827))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                )
            }
            AnimatedVisibility(
                visible = shown,
                modifier = Modifier.align(if (centered) Alignment.Center else Alignment.BottomCenter),
                enter = if (centered) {
                    // 居中悬浮卡片：强调缓出 scale 0.94 → 1 + 淡入
                    fadeIn(tween(QzMotion.MicroMs)) +
                        scaleIn(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized), initialScale = 0.94f)
                } else {
                    // 手机底部弹层：从加号按钮一侧（右下）附近展开 + 上滑淡入
                    slideInVertically(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized)) { it } +
                        scaleIn(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized), initialScale = 0.94f, transformOrigin = TransformOrigin(0.9f, 1f)) +
                        fadeIn(tween(QzMotion.MicroMs))
                },
                exit = if (centered) {
                    fadeOut(tween(150)) + scaleOut(tween(180, easing = QzMotion.EaseStandard), targetScale = 0.97f)
                } else {
                    slideOutVertically(tween(240, easing = QzMotion.EaseStandard)) { it } + fadeOut(tween(180))
                },
            ) {
                val sheetShape = if (centered) RoundedCornerShape(32.dp) else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                Column(
                    Modifier
                        .then(
                            if (centered) {
                                Modifier
                                    .widthIn(max = sheetMaxWidth)
                                    .fillMaxWidth()
                                    .then(
                                        when {
                                            fitContent -> Modifier.heightIn(max = fitMaxHeight)
                                            sheetFitHeight != null -> Modifier.height(sheetFitHeight)
                                            extraWide -> Modifier.height(minOf(extraWideHeight, 720.dp))
                                            else -> Modifier.fillMaxHeight((maxHeightFraction - 0.06f).coerceIn(0.5f, 0.88f))
                                        },
                                    )
                            } else {
                                Modifier.fillMaxWidth().then(
                                    if (fitContent) Modifier.heightIn(max = fitMaxHeight)
                                    else Modifier.fillMaxHeight(maxHeightFraction),
                                )
                            },
                        )
                        .then(if (centered) Modifier.shadow(28.dp, sheetShape, clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x33000000)) else Modifier)
                        .graphicsLayer {
                            val backFrac = (dragOffset / (dismissThreshold * 2.4f)).coerceIn(0f, 1f)
                            translationY = dragOffset
                            val s = 1f - 0.05f * backFrac
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                        }
                        .clip(sheetShape)
                        .background(Qz.sheetBg)
                        .then(if (centered) Modifier.border(1.dp, if (c.dark) Color(0x1FFFFFFF) else Color(0xE6FFFFFF), sheetShape) else Modifier),
                ) {
                    if (showHandle) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .pointerInput(shown) {
                                    if (!shown) return@pointerInput
                                    detectVerticalDragGestures(
                                        onDragStart = { velocityTracker.resetTracking(); dragArmed = false },
                                        onVerticalDrag = { change, dy ->
                                            change.consume()
                                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, dragOffset))
                                            dragOffset = (dragOffset + dy).coerceAtLeast(0f)
                                            val over = dragOffset > dismissThreshold
                                            if (over && !dragArmed) sheetHaptic(QzHaptic.Tick)
                                            dragArmed = over
                                        },
                                        onDragEnd = {
                                            // 松手按「位移 + 速度」决定：够远或甩得够快直接关闭，否则弹簧回弹
                                            val speed = velocityTracker.calculateVelocity().y
                                            if (dragOffset > dismissThreshold || speed > flickThreshold) {
                                                val start = dragOffset
                                                scope.launch {
                                                    animate(
                                                        start,
                                                        offscreen,
                                                        animationSpec = tween<Float>(190, easing = QzMotion.EaseStandard).respectMotion(motionEnabled),
                                                    ) { v, _ -> dragOffset = v }
                                                    dragOffset = 0f
                                                    onDismiss()
                                                }
                                            } else {
                                                val start = dragOffset
                                                scope.launch {
                                                    animate(
                                                        start,
                                                        0f,
                                                        animationSpec = QzMotion.SpringGentle.respectMotion(motionEnabled),
                                                    ) { v, _ -> dragOffset = v }
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            val start = dragOffset
                                            scope.launch {
                                                animate(
                                                    start,
                                                    0f,
                                                    animationSpec = QzMotion.SpringGentle.respectMotion(motionEnabled),
                                                ) { v, _ -> dragOffset = v }
                                            }
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // 原版：视口 ≥640px 时隐藏 grabber（.sheet-grab { display: none }），仅保留下拉关闭手势
                            if (!centered) {
                                Box(
                                    Modifier
                                        .size(width = 38.dp, height = 4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(c.line),
                                )
                            }
                        }
                    }
                    Box(if (fitContent) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f)) { content() }
                }
            }
            // 成功打勾 / 失败抖动反馈：渲染在弹层窗口内，确保盖在弹层之上
            MotionFeedbackHost(LocalMotionFeedback.current, Modifier.align(Alignment.Center))
        }
    }
}

/** 底部弹层容器（圆角顶部 + 点击遮罩关闭） */
@Composable
fun QzBottomSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Qz.colors
    RegisterSheetBackdrop()
    // 平板宽屏（视口 ≥640dp）：底部弹层升级为居中的悬浮圆角卡片（宽 560dp + 投影 + 高光描边），
    // 与 QzPageSheet 的平板悬浮卡片形态一致；手机 / 窄屏保持原来的底部滑出样式不变。
    val centered = LocalWindowWidth.current >= 640.dp
    val maxCardHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.86f
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        var appear by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appear = true }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .then(if (centered) Modifier else Modifier.navigationBarsPadding()),
            contentAlignment = if (centered) Alignment.Center else Alignment.BottomCenter,
        ) {
            AnimatedVisibility(visible = appear, enter = fadeIn(tween(QzMotion.PageMs, easing = QzMotion.EaseStandard))) {
                Box(Modifier.fillMaxSize().background(Color(0x66111827)))
            }
            AnimatedVisibility(
                visible = appear,
                enter = if (centered) {
                    fadeIn(tween(QzMotion.MicroMs)) +
                        scaleIn(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized), initialScale = 0.94f)
                } else {
                    slideInVertically(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized)) { it / 5 } +
                        fadeIn(tween(QzMotion.MicroMs))
                },
            ) {
                val sheetShape = if (centered) RoundedCornerShape(32.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                Column(
                    Modifier
                        .then(
                            if (centered) {
                                Modifier
                                    .widthIn(max = 560.dp)
                                    .fillMaxWidth()
                                    .heightIn(max = maxCardHeight)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 680.dp)
                            },
                        )
                        .then(if (centered) Modifier.shadow(28.dp, sheetShape, clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x33000000)) else Modifier)
                        .clip(sheetShape)
                        .background(Qz.sheetBg)
                        .then(if (centered) Modifier.border(1.dp, if (c.dark) Color(0x1FFFFFFF) else Color(0xE6FFFFFF), sheetShape) else Modifier)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .imePadding()
                        .padding(top = if (centered) 14.dp else 0.dp)
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun SheetHeader(
    title: String,
    subtitle: String? = null,
    onClose: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    showGrabber: Boolean = LocalWindowWidth.current < 640.dp,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    if (showGrabber) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width = 38.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(c.line))
        }
    } else {
        Spacer(Modifier.height(8.dp))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = if (wide) 8.dp else 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = if (wide) 20.sp else 19.sp, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = c.ink3, fontSize = 12.sp)
            }
        }
        trailing?.invoke()
        if (onClose != null) {
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose,
                size = 36.dp,
                minTouchSize = if (wide) QzSpacing.MinTouch else 0.dp,
                iconSize = 18.dp,
                bg = c.insetDeep,
            )
        }
    }
}

private object RemoteImageCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(64)
    fun get(url: String): ImageBitmap? = cache.get(url)
    fun put(url: String, bitmap: ImageBitmap) { cache.put(url, bitmap) }
}

@Composable
fun rememberRemoteBitmap(url: String?): androidx.compose.runtime.State<ImageBitmap?> {
    return produceState<ImageBitmap?>(initialValue = url?.let { RemoteImageCache.get(it) }, key1 = url) {
        if (url.isNullOrBlank()) { value = null; return@produceState }
        RemoteImageCache.get(url)?.let { value = it; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                conn.inputStream.use { stream ->
                    val bitmap = android.graphics.BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    if (bitmap != null) RemoteImageCache.put(url, bitmap)
                    bitmap
                }
            } catch (_: Throwable) {
                null
            }
        }
    }
}

@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    fallbackText: String = "",
) {
    val bitmap = rememberRemoteBitmap(url)
    val current = bitmap.value
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        // 没有远程图片时统一用与全应用一致的首字徽章（浅荧光圆底 + 深色字），不再裸放一个字符
        val c = Qz.colors
        val initial = fallbackText.trim().take(1)
        if (initial.isNotEmpty()) {
            Box(
                modifier = modifier.clip(CircleShape).background(c.tileBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(initial, color = c.tileInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Box(modifier, contentAlignment = Alignment.Center) {}
        }
    }
}

/** 月份左右滑手势：仅在明确横向意图时消费事件，纵向滚动不受影响 */
@Composable
fun Modifier.swipeMonth(
    enabled: Boolean = true,
    onPrev: () -> Unit,
    onNext: () -> Unit,
): Modifier {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val slop = with(LocalDensity.current) { 14.dp.toPx() }
    return this.pointerInput(enabled, onPrev, onNext) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var totalX = 0f
            var totalY = 0f
            var decided = false
            var horizontal = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dx = change.position.x - change.previousPosition.x
                val dy = change.position.y - change.previousPosition.y
                totalX += dx
                totalY += dy
                if (!decided && (kotlin.math.abs(totalX) > slop || kotlin.math.abs(totalY) > slop)) {
                    decided = true
                    horizontal = kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.4f
                }
                if (horizontal) change.consume()
            }
            if (decided && horizontal && kotlin.math.abs(totalX) > threshold) {
                if (totalX > 0) onPrev() else onNext()
            }
        }
    }
}
