package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.SubsBrand

private fun fullDate(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    val y = parts[0].toIntOrNull() ?: return iso
    val m = parts[1].toIntOrNull() ?: return iso
    val d = parts[2].toIntOrNull() ?: return iso
    return "${y}年${m}月${d}日"
}

private fun chargedPeriods(sub: Subscription, today: String): Int {
    if (sub.cycle == "once") return 1
    val start = if (Dates.isValidISO(sub.startDate)) sub.startDate else today
    val end = sub.endDate?.takeIf { Dates.isValidISO(it) }
    val limit = if (end != null && end < today) end else today
    if (limit < start) return 0
    if (sub.cycle == "weekly") {
        return ((Dates.dayNumber(limit) - Dates.dayNumber(start)) / 7).toInt() + 1
    }
    val step = when (sub.cycle) {
        "quarterly" -> 3
        "yearly" -> 12
        else -> 1
    }
    var count = 1
    while (count < 2400 && Dates.addMonthsAnchored(start, count * step) <= limit) count += 1
    return count
}

@Composable
fun SubscriptionDetailSheet(
    data: LedgerData,
    subscription: Subscription,
    today: String = Dates.todayISO(),
    onClose: () -> Unit,
    onEdit: (Subscription) -> Unit,
) {
    val c = Qz.colors
    val palette = remember(subscription.name, subscription.colorKey, subscription.color) {
        SubsBrand.palette(subscription.name, subscription.colorKey, subscription.color)
    }
    val meta = Meta.subCategory(subscription.categoryId)
    val endedByDate = LedgerMath.subscriptionEndedByDate(subscription, today)
    val inactive = when {
        subscription.status == "paused" -> "已暂停"
        subscription.status == "ended" || endedByDate -> "已结束"
        else -> null
    }
    val showRenewal = inactive == null && subscription.cycle != "once"
    val renewal = if (showRenewal) LedgerMath.nextRenewalISO(subscription, today) else null
    val badge = when {
        renewal == null -> null
        else -> {
            val days = LedgerMath.daysUntil(renewal, today)
            when {
                days < 0 -> "已到期" to true
                days == 0L -> "今天" to false
                days == 1L -> "明天" to false
                days == 2L -> "后天" to false
                else -> "${days}天后" to false
            }
        }
    }
    val statusTag = inactive ?: if (subscription.cycle == "once") "一次性" else "自动续费"
    val reminder = if (subscription.reminderEnabled) {
        (if (subscription.remindDays > 0) "提前 ${subscription.remindDays} 天" else "当天") + " ${subscription.reminderTime}"
    } else null
    val accountName = data.accounts.find { it.id == subscription.accountId }?.name
    val payMethod = (accountName ?: subscription.paymentMethod)?.takeIf { it.isNotBlank() }
    val periods = remember(subscription, today) { chargedPeriods(subscription, today) }
    val spent = subscription.amount * periods
    val symbol = Meta.currencySymbol(subscription.currency)
    val cycleShort = if (subscription.cycle == "once") "" else Meta.cycleShort(subscription.cycle)

    QzPageSheet(onDismiss = onClose, maxHeightFraction = 0.9f) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = QzSpacing.Page),
        ) {
            // 头部：左编辑胶囊 + 居中标题 + 右关闭
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.lime)
                        .hapticClick { onEdit(subscription) }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Text("编辑订阅", color = if (c.dark) c.limeInk else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "订阅详情",
                    color = c.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                CircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    onClick = onClose,
                    size = 34.dp,
                    iconSize = 16.dp,
                    bg = c.insetDeep,
                )
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // 品牌卡
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(parseHexColor(palette.from, Color(0xFF2C2C2E)), parseHexColor(palette.to, Color(0xFF1C1C1E))),
                            ),
                        )
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(150.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(parseHexColor(palette.accent, QzFixed.Lime).copy(alpha = 0.32f), Color.Transparent),
                                ),
                            ),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (subscription.iconKind == "app" && subscription.icon.startsWith("http")) {
                                RemoteImage(
                                    url = subscription.icon,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                                    contentDescription = subscription.name,
                                    fallbackText = subscription.name,
                                )
                            } else {
                                Text(subscription.icon.ifBlank { subscription.name.trim().take(1).ifEmpty { "✨" } }, fontSize = 28.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(subscription.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subscription.planName.isNotBlank()) {
                            Text(subscription.planName, color = Color.White.copy(alpha = 0.68f), fontSize = 12.5.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DetailTag(meta.label, lime = true)
                            DetailTag(statusTag)
                            if (subscription.autoPost) DetailTag("自动记账")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                DetailKicker("当前状态")
                QzCard(shape = RoundedCornerShape(22.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    DetailRow("当前单价", "$symbol${Money.formatCents(subscription.amount)}", suffix = cycleShort)
                    if (renewal != null) {
                        DetailRow(
                            label = "下次扣费",
                            value = fullDate(renewal),
                            sub = badge?.first,
                            subDanger = badge?.second == true,
                        )
                    }
                    if (inactive != null) DetailRow("状态", inactive)
                    DetailRow("开始时间", fullDate(subscription.startDate))
                    if (reminder != null) DetailRow("提前提醒", reminder)
                }
                Spacer(Modifier.height(14.dp))

                DetailKicker("花费")
                QzCard(shape = RoundedCornerShape(22.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    DetailRow(
                        label = "总花费",
                        value = "$symbol${Money.formatCents(spent)}",
                        sub = "$symbol${Money.formatCents(subscription.amount)}$cycleShort × $periods 期",
                    )
                }

                if (payMethod != null || subscription.note.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    DetailKicker("其他")
                    QzCard(shape = RoundedCornerShape(22.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        if (payMethod != null) DetailRow("支付方式", payMethod)
                        if (subscription.note.isNotBlank()) DetailRow("备注", subscription.note, multiline = true)
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun DetailTag(text: String, lime: Boolean = false) {
    val c = Qz.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (lime) c.lime else Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(text, color = if (lime) (if (c.dark) c.limeInk else Color.White) else Color.White.copy(alpha = 0.86f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DetailKicker(text: String) {
    Text(
        text,
        color = Qz.colors.ink3,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 6.dp, bottom = 7.dp),
    )
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    suffix: String? = null,
    sub: String? = null,
    subDanger: Boolean = false,
    multiline: Boolean = false,
) {
    val c = Qz.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
    ) {
        Text(label, color = c.ink3, fontSize = 13.sp, modifier = Modifier.width(86.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    color = c.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    maxLines = if (multiline) 4 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!suffix.isNullOrBlank()) {
                    Text(" / $suffix", color = c.ink3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 1.dp))
                }
            }
            if (!sub.isNullOrBlank()) {
                Text(
                    sub,
                    color = if (subDanger) c.danger else c.ink3,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
