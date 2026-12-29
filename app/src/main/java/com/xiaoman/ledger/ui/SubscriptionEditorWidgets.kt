package com.xiaoman.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.SubsBrand
import java.net.URLEncoder
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ================= 以下为订阅编辑页专用的小组件 =================

@Composable
internal fun seRingModifier(selected: Boolean, pill: Boolean): Modifier {
    val c = Qz.colors
    val gap = c.surface
    val ring = if (c.dark) c.lime else c.ink
    return Modifier.drawBehind {
        if (!selected) return@drawBehind
        val stroke = 2.dp.toPx()
        val gapW = 2.dp.toPx()
        if (pill) {
            val r = size.height / 2f
            drawRoundRect(
                color = gap,
                topLeft = Offset(-gapW, -gapW),
                size = Size(size.width + gapW * 2, size.height + gapW * 2),
                cornerRadius = CornerRadius(r + gapW),
                style = Stroke(stroke),
            )
            drawRoundRect(
                color = ring,
                topLeft = Offset(-gapW * 2, -gapW * 2),
                size = Size(size.width + gapW * 4, size.height + gapW * 4),
                cornerRadius = CornerRadius(r + gapW * 2),
                style = Stroke(stroke),
            )
        } else {
            val r = size.minDimension / 2f
            drawCircle(color = gap, radius = r + gapW, style = Stroke(stroke))
            drawCircle(color = ring, radius = r + gapW * 2, style = Stroke(stroke))
        }
    }
}

@Composable
internal fun SeKicker(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Qz.colors.ink3,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 17.sp,
        modifier = modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 3.dp),
    )
}

@Composable
internal fun SeCard(
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Qz.colors
    QzCard(
        shape = RoundedCornerShape(16.dp),
        color = c.surface,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
internal fun SeRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun SeLabel(text: String) {
    Text(text, color = Qz.colors.ink2, fontSize = 13.5.sp, lineHeight = 20.sp)
}

@Composable
internal fun SeDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Qz.colors.line))
}

@Composable
internal fun SeHint(text: String, warn: Boolean = false) {
    val c = Qz.colors
    Text(
        text,
        color = when {
            !warn -> c.ink3
            c.dark -> Color(0xFFD99A8A)
            else -> Color(0xFFB26B5B)
        },
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
    )
}

@Composable
internal fun SeChip(text: String, open: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    Row(
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .background(c.surface)
            .border(1.dp, if (open) c.lime else c.line, RoundedCornerShape(50))
            .hapticClick(onClick = onClick)
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = c.ink3,
            modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
        )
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
                else Modifier.shadow(10.dp, shape, clip = false, ambientColor = Color(0x1420211F), spotColor = Color(0x1A20211F)),
            )
            .width(190.dp)
            .heightIn(max = 264.dp)
            .clip(shape)
            .background(sePanelBg())
            .border(1.dp, c.line, shape)
            .verticalScroll(rememberScrollState())
            .padding(5.dp),
        content = content,
    )
}

@Composable
internal fun SeMenuItem(label: String, selected: Boolean, onClick: () -> Unit, small: String? = null) {
    val c = Qz.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.lime.copy(alpha = 0.13f) else Color.Transparent)
            .hapticClick(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = c.ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (small != null) {
            Spacer(Modifier.width(8.dp))
            Text(small, color = c.ink3, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.limeDeep, modifier = Modifier.size(15.dp))
        }
    }
}

internal val SeEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** 浮层/面板底色：浅色用纯白（对齐原版 --surface: #ffffff），深色沿用 surface */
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

/** 选择菜单浮层：Popup 独立窗口渲染，不参与页面排版，弹出时不再把页面拉高 */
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

