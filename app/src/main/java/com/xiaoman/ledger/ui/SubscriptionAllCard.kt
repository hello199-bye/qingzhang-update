package com.xiaoman.ledger.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money

/** 「全部订阅」卡片里的一行：按下次扣费日期排序所需的派生字段 */
private data class AllSubEntry(
    val sub: Subscription,
    val nextIso: String,
    val days: Long,
    val endedByDate: Boolean,
)

/** 按下一次扣费日期从近到远排序（一次性订阅按购买日期，同日按名称） */
private fun allSubEntries(subs: List<Subscription>, today: String): List<AllSubEntry> =
    subs.map { sub ->
        val nextIso = if (sub.cycle == "once") {
            sub.startDate.takeIf { Dates.isValidISO(it) } ?: today
        } else {
            LedgerMath.nextRenewalISO(sub, today)
        }
        AllSubEntry(
            sub = sub,
            nextIso = nextIso,
            days = LedgerMath.daysUntil(nextIso, today),
            endedByDate = LedgerMath.subscriptionEndedByDate(sub, today),
        )
    }.sortedWith(compareBy<AllSubEntry> { it.nextIso }.thenBy { it.sub.name }.thenBy { it.sub.id })

/**
 * 订阅页下部「全部订阅」卡片：列出全部订阅（含已暂停），按扣费日期从近到远；
 * 浅灰底上的纯白卡，单行紧凑，行间 hairline，金额与日期右对齐成列，内容按行数定高、超出在卡内滚动。
 */
@Composable
fun SubscriptionAllCard(
    data: LedgerData,
    today: String = Dates.todayISO(),
    onOpen: (Subscription) -> Unit,
    onAdd: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val dark = c.dark
    val wide = LocalWideLayout.current
    val entries = remember(data.subscriptions, today) { allSubEntries(data.subscriptions, today) }
    val ink = AppleStyle.ink(dark)
    val ink2 = AppleStyle.ink2(dark)
    // 手机最多露出约 6 行，平板略高；行数少时按内容自然高度
    val maxListHeight = if (wide) 380.dp else 316.dp

    QzCard(
        modifier = modifier.fillMaxWidth(),
        color = AppleStyle.card(dark),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 13.dp, bottom = if (entries.isEmpty()) 2.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("全部订阅", color = ink, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(
                "${entries.size}",
                color = ink2,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AppleStyle.field(dark))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            if (entries.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .hapticClick(onClick = onManage)
                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("管理", color = ink2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = "订阅管理",
                        tint = ink2,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val (iconBg, iconFg) = AppleStyle.softTint(0, dark)
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.CreditCard, contentDescription = null, tint = iconFg, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("还没有订阅", color = ink2, fontSize = 12.5.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    "添加订阅",
                    color = AppleStyle.pillFg(dark),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppleStyle.pillBg(dark))
                        .hapticClick(onClick = onAdd)
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) SubRowDivider(dark)
                    AllSubscriptionRow(
                        entry = entry,
                        index = index,
                        onClick = { onOpen(entry.sub) },
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** 订阅管理弹层：集中查看全部订阅，点击任意一项进入编辑（可改状态、暂停或删除） */
@Composable
fun SubscriptionManageSheet(
    subscriptions: List<Subscription>,
    today: String = Dates.todayISO(),
    onClose: () -> Unit,
    onEdit: (Subscription) -> Unit,
    onAdd: () -> Unit,
) {
    val c = Qz.colors
    val dark = c.dark
    val entries = remember(subscriptions, today) { allSubEntries(subscriptions, today) }
    QzPageSheet(onDismiss = onClose, maxHeightFraction = 0.88f, fitContent = true) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetCloseHeader(
                title = "订阅管理",
                subtitle = if (entries.isEmpty()) "还没有订阅" else "共 ${entries.size} 个订阅 · 点击可编辑、暂停或删除",
                onClose = onClose,
                trailing = {
                    CircleIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "添加订阅",
                        onClick = onAdd,
                        size = 36.dp,
                        iconSize = 19.dp,
                        bg = AppleStyle.pillBg(dark),
                        tint = AppleStyle.pillFg(dark),
                    )
                },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = QzSpacing.pageHorizontal),
            ) {
                if (entries.isEmpty()) {
                    EmptyHint(
                        emoji = "💳",
                        icon = Icons.Rounded.CreditCard,
                        tintIndex = 0,
                        title = "还没有订阅",
                        hint = "添加第一条订阅，之后可以在这里统一管理。",
                        actionLabel = "添加订阅",
                        onAction = onAdd,
                    )
                } else {
                    QzCard(color = AppleStyle.card(dark), contentPadding = PaddingValues(0.dp)) {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) SubRowDivider(dark)
                            AllSubscriptionRow(
                                entry = entry,
                                index = index,
                                onClick = { onEdit(entry.sub) },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.CardGap else 18.dp))
            }
        }
    }
}

@Composable
private fun SubRowDivider(dark: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 58.dp, end = 14.dp)
            .height(1.dp)
            .background(AppleStyle.line(dark).copy(alpha = 0.85f)),
    )
}

@Composable
private fun AllSubscriptionRow(
    entry: AllSubEntry,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val dark = c.dark
    val sub = entry.sub
    val ink = AppleStyle.ink(dark)
    val ink2 = AppleStyle.ink2(dark)
    val paused = sub.status == "paused"
    val ended = sub.status == "ended" || entry.endedByDate
    val muted = paused || ended
    // 剩余 3 天内且仍在自动续费：弱化红；其余（含已暂停 / 已到期之外）浅灰
    val warn = sub.status == "auto" && sub.cycle != "once" && !entry.endedByDate && entry.days in 0..3
    val daysText = when {
        sub.cycle == "once" -> "无续费"
        entry.days < 0 -> "已到期"
        entry.days == 0L -> "今天"
        entry.days == 1L -> "明天"
        else -> "剩 ${entry.days} 天"
    }
    val amountText = Meta.currencySymbol(sub.currency) + Money.formatCents(sub.amount)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .hapticClick(onClick = onClick)
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SubListIcon(sub = sub, index = index, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    sub.name,
                    color = if (muted) ink2 else ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (paused) {
                    Spacer(Modifier.width(5.dp))
                    SubPill(text = "已暂停", bg = AppleStyle.field(dark), fg = ink2)
                } else if (ended) {
                    Spacer(Modifier.width(5.dp))
                    SubPill(text = "已结束", bg = AppleStyle.field(dark), fg = ink2)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Meta.cycleLabel(sub.cycle), color = ink2, fontSize = 11.sp, maxLines = 1)
                Spacer(Modifier.width(5.dp))
                if (warn) {
                    val (bg, fg) = AppleStyle.softTint(4, dark)
                    SubPill(text = daysText, bg = bg, fg = fg)
                } else {
                    SubPill(text = daysText, bg = AppleStyle.field(dark), fg = ink2)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // 金额与下次扣费日期右对齐成一列（所有行右边缘一致）
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.widthIn(min = 68.dp),
        ) {
            Text(
                amountText,
                color = if (muted) ink2 else ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                Dates.shortDate(entry.nextIso),
                color = ink2,
                fontSize = 11.sp,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.width(1.dp))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = ink2.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SubPill(text: String, bg: Color, fg: Color) {
    Text(
        text,
        color = fg,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** 小面积柔和系统色图标底：远端 App 图标可用时直接铺满，否则显示 emoji / 首字 */
@Composable
private fun SubListIcon(sub: Subscription, index: Int, size: Dp) {
    val c = Qz.colors
    val (bg, _) = AppleStyle.softTint(index, c.dark)
    val shape = RoundedCornerShape(size * 0.3f)
    val showImage = sub.iconKind == "app" && sub.icon.isNotBlank()
    val bitmap by rememberRemoteBitmap(if (showImage) sub.icon else null)
    val emoji = if (sub.iconKind == "emoji" && sub.icon.isNotBlank()) {
        sub.icon
    } else {
        Meta.subCategory(sub.categoryId).emoji.ifBlank { sub.name.trim().take(1).ifEmpty { "💳" } }
    }
    Box(
        Modifier.size(size).clip(shape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = sub.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                emoji,
                fontSize = (size.value * 0.45f).sp,
                lineHeight = (size.value * 0.52f).sp,
                maxLines = 1,
            )
        }
    }
}
