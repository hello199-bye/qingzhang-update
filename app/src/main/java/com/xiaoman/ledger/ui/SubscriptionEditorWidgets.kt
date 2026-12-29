package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

// ================= 订阅编辑页专用的小组件（苹果风分组表单） =================
// 配色约定：浅灰底 #F2F2F7、纯白分组卡、黑灰文字、柔和系统色小面积（开关绿 #34C759、今天红点）、黑色胶囊保存。

internal val SeSystemGreen = Color(0xFF34C759)
internal val SeSystemRed = Color(0xFFFF3B30)

@Composable
internal fun seInk(): Color = if (Qz.colors.dark) Color.White else Color(0xFF1C1C1E)

@Composable
internal fun seSubInk(): Color = if (Qz.colors.dark) Color(0xFF98989F) else Color(0xFF8E8E93)

@Composable
internal fun seCardBg(): Color = if (Qz.colors.dark) Qz.colors.surface else Color.White

@Composable
internal fun sePageBg(): Color = if (Qz.colors.dark) Color.Black else Color(0xFFF2F2F7)

@Composable
internal fun seFillBg(): Color = if (Qz.colors.dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)

@Composable
internal fun seHairline(): Color = if (Qz.colors.dark) Color(0xFF38383A) else Color(0xFFE5E5EA)

@Composable
internal fun SeKicker(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = seSubInk(),
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 17.sp,
        modifier = modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SeCard(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    QzCard(
        shape = RoundedCornerShape(16.dp),
        color = seCardBg(),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
internal fun SeRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (LocalWideLayout.current) 44.dp else 42.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun SeLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, color = seInk(), fontSize = 13.5.sp, lineHeight = 19.sp, modifier = modifier)
}

/** 细分隔线：左侧缩进到与文字对齐（卡片内边距 16dp） */
@Composable
internal fun SeDivider(indent: Dp = 16.dp) {
    Box(Modifier.fillMaxWidth().padding(start = indent).height(0.5.dp).background(seHairline()))
}

/** 不可点击的浅灰小胶囊标签（下次扣费日等） */
@Composable
internal fun SeTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.height(28.dp).clip(RoundedCornerShape(50)).background(seFillBg()).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = seInk(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
    }
}

/** 浅灰小胶囊触发器外壳：视觉高 30dp，触控上下扩到 38dp */
@Composable
internal fun SePillSurface(
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val ink = seInk()
    Box(
        modifier = modifier.heightIn(min = 38.dp).hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(seFillBg())
                .then(if (open) Modifier.border(1.dp, ink.copy(alpha = 0.5f), RoundedCornerShape(50)) else Modifier)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
internal fun SeChip(text: String, open: Boolean, onClick: () -> Unit) {
    SePillSurface(open = open, onClick = onClick) {
        Text(text, color = seInk(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(3.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = seSubInk(),
            modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
        )
    }
}

/** 紧凑的减 / 加步进胶囊（提前提醒天数） */
@Composable
internal fun SeStepper(
    text: String,
    canDec: Boolean,
    canInc: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
) {
    Box(Modifier.heightIn(min = 38.dp), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(seFillBg()).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepperIcon(Icons.Rounded.Remove, canDec, "减少提醒天数", onDec)
            Text(
                text,
                modifier = Modifier.widthIn(min = 46.dp),
                color = seInk(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            StepperIcon(Icons.Rounded.Add, canInc, "增加提醒天数", onInc)
        }
    }
}

@Composable
private fun StepperIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(if (enabled) Modifier.hapticClick(onClick = onClick) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.3f },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = seInk(), modifier = Modifier.size(14.dp))
    }
}

/** 颜色圆点：选中时加黑色外圈 + 对勾 */
@Composable
internal fun SeColorDot(
    selected: Boolean,
    dot: Dp,
    onClick: () -> Unit,
    backgroundColor: Color = Color.Transparent,
    gradient: Brush? = null,
    auto: Boolean = false,
    checkTint: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val ink = seInk()
    Box(
        modifier = modifier.size(dot + 12.dp).hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(dot + 6.dp)
                .border(1.5.dp, if (selected) ink else Color.Transparent, CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .then(if (gradient != null) Modifier.background(gradient) else Modifier.background(backgroundColor))
                    .then(if (auto) Modifier.border(0.5.dp, seHairline(), CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (auto) {
                    if (selected) {
                        Icon(Icons.Rounded.Check, contentDescription = "自动配色", tint = ink, modifier = Modifier.size(dot * 0.55f))
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "自动配色", tint = seSubInk(), modifier = Modifier.size(dot * 0.48f))
                    }
                } else if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = "已选颜色", tint = checkTint, modifier = Modifier.size(dot * 0.55f))
                }
            }
        }
    }
}

@Composable
internal fun SeMenu(content: @Composable ColumnScope.() -> Unit) {
    val c = Qz.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(10.dp, shape, clip = false, ambientColor = Color(0x12000000), spotColor = Color(0x1A000000)),
            )
            .width(190.dp)
            .heightIn(max = 264.dp)
            .clip(shape)
            .background(sePanelBg())
            .border(0.5.dp, seHairline(), shape)
            .verticalScroll(rememberScrollState())
            .padding(5.dp),
        content = content,
    )
}

@Composable
internal fun SeMenuItem(label: String, selected: Boolean, onClick: () -> Unit, small: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = if (LocalWideLayout.current) 42.dp else 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) seFillBg() else Color.Transparent)
            .hapticClick(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = seInk(),
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (small != null) {
            Spacer(Modifier.width(8.dp))
            Text(small, color = seSubInk(), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Check, contentDescription = null, tint = seInk(), modifier = Modifier.size(15.dp))
        }
    }
}

internal val SeEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** 浮层/面板底色：浅色用纯白，深色沿用 surface */
@Composable
internal fun sePanelBg(): Color {
    val c = Qz.colors
    return if (c.dark) c.surface else Color.White
}

internal enum class SePopupAlign { End, Center }

/** 浮层菜单定位：紧贴触发控件下方 6dp（下方放不下时翻到上方），End 右对齐 / Center 以触发控件为轴居中 */
internal class SeAnchorPositionProvider(
    private val align: SePopupAlign,
    private val gapPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = when (align) {
            SePopupAlign.End -> anchorBounds.right - popupContentSize.width
            SePopupAlign.Center -> anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        }.coerceIn(0, maxX)
        val below = anchorBounds.bottom + gapPx
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val y = if (below <= maxY) below
        else (anchorBounds.top - gapPx - popupContentSize.height).coerceIn(0, maxY)
        return IntOffset(x, y)
    }
}

/** 选择菜单 / 日期浮层：Popup 独立窗口渲染，不参与页面排版，弹出时不再把页面拉高 */
@Composable
internal fun SePopup(
    align: SePopupAlign,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 6.dp.roundToPx() }
    val provider = remember(align, gapPx) { SeAnchorPositionProvider(align, gapPx) }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(160, easing = SeEase)) }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        val t = appear.value.coerceIn(0f, 1f)
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = t
                translationY = -4.dp.toPx() * (1f - t)
            },
        ) {
            content()
        }
    }
}
