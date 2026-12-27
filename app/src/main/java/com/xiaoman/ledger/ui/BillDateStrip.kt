package com.xiaoman.ledger.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.domain.BillDay
import com.xiaoman.ledger.domain.BillGlyph
import com.xiaoman.ledger.domain.BillWeek
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.DueBill
import com.xiaoman.ledger.domain.billDayLabel
import com.xiaoman.ledger.domain.formatBillAmount
import com.xiaoman.ledger.domain.readableInkHex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ---------------- 订阅账单日历（对应旧版 BillDateStrip phone 版） ---------------- */

private val BdsSpringDrop = CubicBezierEasing(0.34f, 1.32f, 0.56f, 1f)
private val BdsSpringTuck = CubicBezierEasing(0.34f, 1.32f, 0.56f, 1f)
private val BdsSpringRowIn = CubicBezierEasing(0.34f, 1.32f, 0.56f, 1f)
private val BdsSpringCard = CubicBezierEasing(0.34f, 1.32f, 0.56f, 1f)
private val BdsSpringDrift = CubicBezierEasing(0.34f, 1.32f, 0.56f, 1f)
private val BdsFillEaseIn = CubicBezierEasing(0.55f, 0f, 0.75f, 0.2f)
private val BdsFillEaseOut = CubicBezierEasing(0.34f, 1.45f, 0.55f, 1f)
private val BdsDayPressEase = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val BdsDayReleaseEase = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
private val BdsRiseIn = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val BdsEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

// 设计稿（参考图）实测的冷色中性调，浅色模式日历专用：
// 纯白卡 / #F3F4F6 灰底 / #17181C 墨色数字与选中胶囊 / #646A73 星期灰 / #C4C8CF 虚线圆环
private val CalInk = Color(0xFF17181C)
private val CalSub = Color(0xFF646A73)
private val CalGray = Color(0xFFF3F4F6)
private val CalDash = Color(0xFFC4C8CF)

private val BdsNotePath: Path by lazy {
    PathParser().parsePathString(
        "M6.6 3.1a.7.7 0 0 1 .54-.68l5.2-1.2a.7.7 0 0 1 .86.68v6.8a2.15 2.15 0 1 1-1.4-2v-3.5l-3.8.88v4.9a2.15 2.15 0 1 1-1.4-2z",
    ).toPath()
}
private val BdsPlayPath: Path by lazy {
    PathParser().parsePathString(
        "M5.3 3.2a.7.7 0 0 1 1.06-.6l7 4.4a.7.7 0 0 1 0 1.2l-7 4.4a.7.7 0 0 1-1.06-.6z",
    ).toPath()
}
private val BdsCloudPath: Path by lazy {
    PathParser().parsePathString(
        "M5.2 13a3.3 3.3 0 0 1-.3-6.58 4.2 4.2 0 0 1 7.94 1A2.8 2.8 0 0 1 12.4 13z",
    ).toPath()
}

private fun DrawScope.drawBillGlyph(glyph: BillGlyph, color: Color, sizePx: Float) {
    val factor = sizePx / 16f
    val left = (size.width - sizePx) / 2f
    val top = (size.height - sizePx) / 2f
    translate(left, top) {
        scale(factor, factor, pivot = Offset.Zero) {
            when (glyph) {
                BillGlyph.Note -> drawPath(BdsNotePath, color)
                BillGlyph.Play -> drawPath(BdsPlayPath, color)
                BillGlyph.Cloud -> drawPath(BdsCloudPath, color)
                BillGlyph.Block -> {
                    val r = CornerRadius(1.2f, 1.2f)
                    drawRoundRect(color, Offset(2.9f, 2.9f), Size(4.4f, 4.4f), r)
                    drawRoundRect(color, Offset(8.7f, 2.9f), Size(4.4f, 4.4f), r)
                    drawRoundRect(color, Offset(2.9f, 8.7f), Size(4.4f, 4.4f), r)
                    drawRoundRect(color, Offset(8.7f, 8.7f), Size(4.4f, 4.4f), r)
                }
            }
        }
    }
}

private class BillSwapPrev(var iso: String, var open: Boolean, var bill: DueBill?)

@Composable
fun SubscriptionBillStrip(
    week: BillWeek,
    selected: String,
    onSelect: (String) -> Unit,
    onOpenDay: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    // 平板端：按原版 .t-sub-weekcard / .bds--tablet 放大日期条与账单卡，手机端保持原尺寸
    val wide = LocalWideLayout.current
    val days = week.days
    val selectedIndex = days.indexOfFirst { it.iso == selected }.coerceAtLeast(0)
    val selectedDay = days.getOrNull(selectedIndex) ?: return
    val open = selectedDay.bills.isNotEmpty()
    val currentBill = selectedDay.bills.firstOrNull()
    val moreCount = if (open) selectedDay.bills.size - 1 else 0
    val weekEmpty = days.all { it.bills.isEmpty() }

    var outgoing by remember { mutableStateOf<DueBill?>(null) }
    var swapToken by remember { mutableIntStateOf(0) }
    // 同一天有多笔时，点日历格子先选中当天，再展开当天全部订阅
    var pendingOpenDay by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected, pendingOpenDay) {
        val target = pendingOpenDay
        if (target != null && selected == target) {
            onOpenDay(target)
            pendingOpenDay = null
        }
    }
    val prev = remember { BillSwapPrev(selected, open, currentBill) }
    if (prev.iso != selected) {
        if (prev.open && open && prev.bill != null) {
            outgoing = prev.bill
            swapToken += 1
        } else if (!open) {
            outgoing = null
        }
    }
    prev.iso = selected
    prev.open = open
    prev.bill = currentBill
    LaunchedEffect(swapToken) {
        if (outgoing != null) {
            delay(560)
            outgoing = null
        }
    }

    val stackShift by animateDpAsState(
        targetValue = if (open) 0.dp else 36.dp,
        animationSpec = tween(durationMillis = 500, easing = BdsSpringDrift),
        label = "bds-stack",
    )
    val billShift by animateDpAsState(
        targetValue = if (open) 0.dp else (-72).dp,
        animationSpec = tween(durationMillis = if (open) 500 else 320, easing = if (open) BdsSpringDrop else BdsSpringTuck),
        label = "bds-bill-shift",
    )
    val billScale by animateFloatAsState(
        targetValue = if (open) 1f else 0.94f,
        animationSpec = tween(durationMillis = if (open) 500 else 320, easing = if (open) BdsSpringDrop else BdsSpringTuck),
        label = "bds-bill-scale",
    )

    val billInteraction = remember { MutableInteractionSource() }
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 参照设计稿：白色圆角外卡 → 浅灰圆角日历底 → 星期行 + 竖向胶囊日期卡
        // 所有尺寸以胶囊宽度 baseW 为基准等比缩放（胶囊宽:高 = 1:1.425，实测自参考图）
        val baseW = (maxWidth / 9.636f).coerceAtMost(46.dp)
        val pillW = baseW
        val pillH = baseW * 1.425f
        val cardPadH = baseW * 0.45f
        val cardPadV = baseW * 0.39f
        val colGap = baseW * 0.206f
        val grayW = maxWidth - cardPadH * 2
        val padH = ((grayW - pillW * 7 - colGap * 6) / 2).coerceAtLeast(baseW * 0.25f)
        val padTop = baseW * 0.305f
        val padBottom = baseW * 0.2625f
        val labelGap = baseW * 0.17f
        val weekdayVal = baseW.value * 0.26f
        val weekdayLineVal = weekdayVal * 1.25f
        val numVal = baseW.value * 0.385f
        val circleD = baseW * 0.4375f
        val emptyH = if (weekEmpty) baseW * 0.55f else 0.dp
        val calH = padTop + weekdayLineVal.dp + labelGap + pillH + emptyH + padBottom
        val cardH = calH + cardPadV * 2
        val cardsGap = if (wide) QzSpacing.CardGap else 12.dp
        val billH = if (wide) 64.dp else 60.dp
        val stageH = cardH + cardsGap + billH
        val cardShape = RoundedCornerShape(baseW * 0.60f)
        val calShape = RoundedCornerShape(baseW * 0.40f)
        val billShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 20.dp)
        val ink = if (c.dark) c.ink else CalInk
        val sub = if (c.dark) c.ink3 else CalSub
        val cardBg = if (c.dark) c.solid else Color.White
        val grayBg = if (c.dark) c.surface2 else CalGray

        Box(Modifier.fillMaxWidth().height(stageH)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = stackShift.toPx() },
            ) {
                // 账单卡（层级在下，收起时藏进日历卡背后）
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(y = cardH + cardsGap)
                        .fillMaxWidth()
                        .height(billH)
                        .graphicsLayer {
                            translationY = billShift.toPx()
                            scaleX = billScale
                            scaleY = billScale
                        }
                        .then(
                            if (c.dark) Modifier
                            else Modifier.shadow(12.dp, billShape, clip = false, ambientColor = Color(0x0A20211F), spotColor = Color(0x0F20211F)),
                        )
                        .clip(billShape)
                        .background(c.surface)
                        .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, billShape))
                        .then(
                            if (open) Modifier.clickable(interactionSource = billInteraction, indication = null) {
                                if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                onOpenDay(selected)
                            } else Modifier,
                        )
                        .semantics {
                            if (open && currentBill != null) {
                                contentDescription = buildString {
                                    append(Dates.shortDate(selectedDay.iso)).append("，").append(currentBill.name)
                                        .append("，").append(formatBillAmount(currentBill.amount, currentBill.currency))
                                    if (moreCount > 0) append("，还有 ").append(moreCount).append(" 笔")
                                }
                            }
                        },
                ) {
                    BillCardInner(
                        selectedIso = selected,
                        swapToken = swapToken,
                        swapping = outgoing != null,
                        outgoing = outgoing,
                        currentBill = currentBill,
                        moreCount = moreCount,
                        wide = wide,
                    )
                }

                // 订阅日历（层级在上）：白色外卡 + 浅灰圆角容器 + 星期行 + 竖向胶囊日期卡
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .then(
                            if (c.dark) Modifier
                            else Modifier.shadow(6.dp, cardShape, clip = false, ambientColor = Color(0x0A101828), spotColor = Color(0x0F101828)),
                        )
                        .clip(cardShape)
                        .background(cardBg)
                        .padding(horizontal = cardPadH, vertical = cardPadV),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(calShape)
                            .background(grayBg)
                            .padding(start = padH, end = padH, top = padTop, bottom = padBottom),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(colGap, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            days.forEach { day ->
                                val daySelected = day.iso == selected
                                Box(
                                    modifier = Modifier.width(pillW),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        day.weekday,
                                        color = if (daySelected) ink else sub,
                                        fontSize = weekdayVal.sp,
                                        fontWeight = if (daySelected) FontWeight.Bold else FontWeight.Medium,
                                        lineHeight = weekdayLineVal.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(labelGap))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(colGap, Alignment.CenterHorizontally),
                        ) {
                            days.forEach { day ->
                                BillDayButton(
                                    day = day,
                                    selected = day.iso == selected,
                                    onClick = {
                                        onSelect(day.iso)
                                        if (day.bills.size > 1) pendingOpenDay = day.iso
                                    },
                                    pillW = pillW,
                                    pillH = pillH,
                                    numVal = numVal,
                                    circleD = circleD,
                                )
                            }
                        }
                        if (weekEmpty) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(emptyH),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "这一周没有要付的账单",
                                    color = sub,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BillDayButton(
    day: BillDay,
    selected: Boolean,
    onClick: () -> Unit,
    pillW: Dp,
    pillH: Dp,
    numVal: Float,
    circleD: Dp,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(50)
    val hasBills = day.bills.isNotEmpty()
    val firstBill = day.bills.firstOrNull()
    val tone = firstBill?.let { parseHexColor(it.tone, c.lime) }
    val haptics = LocalHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val ink = if (c.dark) c.ink else CalInk
    val selBg = if (c.dark) c.ink else CalInk
    val selInk = if (c.dark) c.bg else Color.White
    val dash = if (c.dark) c.ink.copy(alpha = 0.28f) else CalDash

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) 120 else 380,
            easing = if (pressed) BdsDayPressEase else BdsDayReleaseEase,
        ),
        label = "bds-day-press",
    )
    val fill = remember { Animatable(if (selected) 1f else 0f) }
    LaunchedEffect(selected) {
        if (selected) fill.animateTo(1f, tween(durationMillis = 460, delayMillis = 40, easing = BdsFillEaseOut))
        else fill.animateTo(0f, tween(durationMillis = 220, easing = BdsFillEaseIn))
    }
    val numColor by animateColorAsState(
        targetValue = if (selected) selInk else ink,
        animationSpec = tween(durationMillis = 120, delayMillis = if (selected) 50 else 90, easing = BdsEase),
        label = "bds-num-color",
    )
    val dotDelay = if (selected) 0 else 120
    val dotBg by animateColorAsState(
        targetValue = when {
            hasBills -> tone ?: c.lime
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 160, delayMillis = dotDelay, easing = BdsEase),
        label = "bds-dot-bg",
    )
    val dotBorder by animateColorAsState(
        targetValue = when {
            hasBills -> Color.Transparent
            selected && !hasBills -> if (c.dark) c.bg.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.38f)
            else -> dash
        },
        animationSpec = tween(durationMillis = 160, delayMillis = dotDelay, easing = BdsEase),
        label = "bds-dot-border",
    )
    val glyphColor = firstBill?.let { parseHexColor(readableInkHex(it.tone), Color.White) } ?: Color.White
    // 账单日历圆点使用订阅选择的应用图标；未选择应用图标（emoji）或图片未就绪时回退到分类字形
    val appIconUrl = firstBill?.takeIf { it.iconKind == "app" && it.icon.startsWith("http") }?.icon
    val appIcon by rememberRemoteBitmap(appIconUrl)

    Box(
        modifier = Modifier
            .width(pillW)
            .height(pillH)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(
                if (c.dark) Modifier
                else Modifier.shadow(
                    2.5.dp,
                    shape,
                    clip = false,
                    ambientColor = Color(0x0A101828),
                    spotColor = Color(0x12101828),
                ),
            )
            .clip(shape)
            .background(c.solid)
            .then(if (c.dark) Modifier.border(0.5.dp, Color(0x14FFFFFF), shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null) {
                if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .semantics { contentDescription = billDayLabel(day) },
    ) {
        Box(
            Modifier.matchParentSize().drawBehind {
                val t = fill.value
                if (t <= 0.001f) return@drawBehind
                val insetX = size.width * 0.18f * (1f - t)
                val insetTop = size.height * 0.40f * (1f - t)
                val insetBottom = size.height * 0.14f * (1f - t)
                val radius = size.width * (0.18f + 0.32f * t)
                val w = size.width - insetX * 2f
                val h = size.height - insetTop - insetBottom
                if (w > 0f && h > 0f) {
                    drawRoundRect(
                        color = selBg,
                        topLeft = Offset(insetX, insetTop),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                }
            },
        )
        // 数字：上区垂直居中（视觉中心约在胶囊高度 1/3 处，与设计稿一致）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(pillH * 0.64f),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(),
                color = numColor,
                fontSize = numVal.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = (numVal * 1.1f).sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val billCount = day.bills.size
        if (billCount <= 1) {
            Canvas(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = pillH * 0.088f)
                    .size(circleD),
            ) {
                if (dotBg.alpha > 0.01f) {
                    drawCircle(dotBg)
                }
                if (dotBorder.alpha > 0.01f) {
                    // 虚线圆环：细描边 + 细密短划线（实测环宽约直径 5.7%，划/隙约各 12%）
                    val stroke = size.minDimension * 0.057f
                    val dashPx = size.minDimension * 0.118f
                    drawCircle(
                        color = dotBorder,
                        radius = (size.minDimension - stroke) / 2f,
                        style = Stroke(
                            width = stroke,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, dashPx)),
                        ),
                    )
                }
                if (hasBills && firstBill != null && appIcon == null) {
                    drawBillGlyph(firstBill.glyph, glyphColor, (circleD * 0.60f).toPx())
                }
            }
            val icon = appIcon
            if (hasBills && icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = pillH * 0.088f)
                        .size(circleD)
                        .clip(RoundedCornerShape(50)),
                )
            }
        } else {
            // 同一天多笔订阅：格子放得下就列出两个图标，放不下显示第一个加「+N」
            val showTwo = billCount == 2 || (pillW >= 42.dp && billCount == 3)
            val shownCount = if (showTwo) 2 else 1
            val miniD = if (showTwo) 11.dp else 12.dp
            val extra = billCount - shownCount
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = pillH * 0.088f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                day.bills.take(shownCount).forEach { bill ->
                    val billTone = parseHexColor(bill.tone, c.lime)
                    val billInk = parseHexColor(readableInkHex(bill.tone), Color.White)
                    Canvas(Modifier.size(miniD)) {
                        drawCircle(billTone, radius = size.minDimension / 2f)
                        drawBillGlyph(bill.glyph, billInk, size.minDimension * 0.62f)
                    }
                }
                if (extra > 0) {
                    Text(
                        "+$extra",
                        color = if (selected) selInk else if (c.dark) c.ink3 else CalSub,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

@Composable
private fun BillCardInner(
    selectedIso: String,
    swapToken: Int,
    swapping: Boolean,
    outgoing: DueBill?,
    currentBill: DueBill?,
    moreCount: Int,
    wide: Boolean,
) {
    key(selectedIso, swapToken) {
        val cardPop = remember { Animatable(if (swapping) 0f else 1f) }
        val inAnim = remember { Animatable(if (swapping) 0f else 1f) }
        val outAnim = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            if (swapping) {
                launch { cardPop.animateTo(1f, tween(durationMillis = 450, easing = BdsSpringCard)) }
                launch { inAnim.animateTo(1f, tween(durationMillis = 420, delayMillis = 50, easing = BdsSpringRowIn)) }
                launch { outAnim.animateTo(1f, tween(durationMillis = 160, easing = BdsRiseIn)) }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 0.97f + 0.03f * cardPop.value
                    scaleX = s
                    scaleY = s
                },
        ) {
            val bill = currentBill
            if (bill != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = inAnim.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = 10.dp.toPx() * (1f - p)
                            if (Build.VERSION.SDK_INT >= 31) {
                                val blur = (4.dp.toPx() * (1f - p)).coerceAtLeast(0f)
                                renderEffect = if (blur > 0.05f) {
                                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP).asComposeRenderEffect()
                                } else {
                                    null
                                }
                            }
                        },
                ) {
                    BillRowContent(bill = bill, more = moreCount, wide = wide)
                }
            }
            val out = outgoing
            if (out != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = outAnim.value
                            alpha = (1f - p).coerceIn(0f, 1f)
                            translationY = (-8).dp.toPx() * p
                            if (Build.VERSION.SDK_INT >= 31) {
                                val blur = (4.dp.toPx() * p).coerceAtLeast(0f)
                                renderEffect = if (blur > 0.05f) {
                                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP).asComposeRenderEffect()
                                } else {
                                    null
                                }
                            }
                        },
                ) {
                    BillRowContent(bill = out, more = 0, wide = wide)
                }
            }
        }
    }
}

@Composable
private fun BillRowContent(bill: DueBill, more: Int, wide: Boolean = false, showChevron: Boolean = wide) {
    val c = Qz.colors
    Row(
        modifier = Modifier.fillMaxSize().padding(
            start = if (wide) 14.dp else 12.dp,
            end = if (wide) 10.dp else 16.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 11.dp),
    ) {
        BillIcon(
            bill = bill,
            size = if (wide) 40.dp else 36.dp,
            radius = if (wide) 11.dp else 10.dp,
            emojiSize = if (wide) 21.sp else 19.sp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                bill.name,
                color = c.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                letterSpacing = (-0.01).em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${bill.kind} · ${bill.cycleLabel}",
                color = c.ink3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formatBillAmount(bill.amount, bill.currency),
                color = c.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                letterSpacing = (-0.01).em,
                maxLines = 1,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            )
            if (more > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surface2)
                        .padding(horizontal = 6.dp),
                ) {
                    Text(
                        "+$more",
                        color = c.ink3,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 15.sp,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
        if (wide && showChevron) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = c.ink3,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun BillIcon(bill: DueBill, size: Dp, radius: Dp, emojiSize: TextUnit) {
    val c = Qz.colors
    val showImage = bill.iconKind == "app" && bill.icon.isNotBlank()
    val bitmap by rememberRemoteBitmap(if (showImage) bill.icon else null)
    val image = bitmap
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(parseHexColor(bill.tone, c.lime)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            bill.emoji,
            fontSize = emojiSize,
            lineHeight = emojiSize,
            modifier = Modifier.graphicsLayer { alpha = if (image != null) 0.72f else 1f },
        )
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/* ---------------- 某一天到期的全部账单 ---------------- */

@Composable
fun BillDaySheet(
    day: BillDay,
    onClose: () -> Unit,
    onPick: (DueBill) -> Unit,
) {
    val c = Qz.colors
    QzBottomSheet(onDismiss = onClose) {
        SheetHeader(
            title = "${Dates.shortDate(day.iso)}的账单",
            subtitle = "${Dates.weekdayOf(day.iso)} · ${day.bills.size} 笔到期",
            onClose = onClose,
        )
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            day.bills.forEachIndexed { index, bill ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .hapticClick { onPick(bill) }
                        .padding(vertical = 11.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BillIcon(bill = bill, size = 40.dp, radius = 12.dp, emojiSize = 21.sp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            bill.name,
                            color = c.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 21.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${bill.kind} · ${bill.cycleLabel} · ${bill.reminderTime} 提醒",
                            color = c.ink3,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        formatBillAmount(bill.amount, bill.currency),
                        color = c.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }
                if (index < day.bills.lastIndex) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
