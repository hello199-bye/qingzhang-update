package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Duplicates
import com.xiaoman.ledger.domain.Money

/** 重复流水体检：疑似重复的流水按组列出，推荐保留最早录入的一笔 */
@Composable
fun DuplicatesScreen(vm: LedgerViewModel, onBack: () -> Unit) {
    val c = Qz.colors
    val data by vm.data.collectAsStateWithLifecycle()
    val dismissed by vm.dismissedDuplicates.collectAsStateWithLifecycle()
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val groups = remember(data.transactions, dismissed) {
        Duplicates.findGroups(data.transactions).filter { it.id !in dismissed }
    }
    val duplicateCount = groups.sumOf { it.transactions.size - 1 }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
    ) {
        SheetCloseHeader(
            title = "重复流水体检",
            subtitle = "同天同额，快速核对",
            onClose = onBack,
        )

        WideFixedScrollPane(
            modifier = Modifier.weight(1f).padding(horizontal = QzSpacing.pageHorizontal),
            fixed = {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("疑似重复", color = c.ink3, fontSize = 12.sp)
                        Spacer(Modifier.height(3.dp))
                        Text("${groups.size} 组", color = c.ink, fontSize = if (LocalWideLayout.current) 18.sp else 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("建议清理", color = c.ink3, fontSize = 12.sp)
                        Spacer(Modifier.height(3.dp))
                        Text("$duplicateCount 笔", color = c.ink, fontSize = if (LocalWideLayout.current) 18.sp else 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.8f)))
                Spacer(Modifier.height(12.dp))
                Text(
                    "每组保留一笔最早录入的记录，点选其他记录可改为保留它。删除流水会同时移除关联的退款与报销记录。",
                    color = c.ink3,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            },
            scroll = {
                Spacer(Modifier.height(8.dp))
                if (groups.isEmpty()) {
                    EmptyHint(emoji = "✅", title = "没有发现重复流水", hint = "账本很干净；以后导入账单后可以再回来体检。")
                }
                groups.forEach { group ->
                    DuplicateGroupCard(
                        group = group,
                        categories = categories,
                        accounts = accounts,
                        onDeleteOthers = { keepId ->
                            group.transactions.forEach { tx -> if (tx.id != keepId) vm.deleteTransaction(tx.id) }
                        },
                        onDismiss = { vm.dismissDuplicateGroup(group.id) },
                    )
                }
                Spacer(Modifier.height(if (LocalWideLayout.current) QzSpacing.SectionGap else 24.dp))
            },
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: Duplicates.Group,
    categories: Map<String, com.xiaoman.ledger.data.Category>,
    accounts: Map<String, com.xiaoman.ledger.data.Account>,
    onDeleteOthers: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Qz.colors
    var keptId by remember(group.id, group.transactions) { mutableStateOf(group.keepId) }
    val high = group.confidence == "high"
    QzCard(
        shape = RoundedCornerShape(if (LocalWideLayout.current) QzSpacing.CardRadius else 22.dp),
        modifier = Modifier.padding(vertical = if (LocalWideLayout.current) 6.dp else 8.dp),
        contentPadding = PaddingValues(
            horizontal = if (LocalWideLayout.current) QzSpacing.CardPadding else 14.dp,
            vertical = if (LocalWideLayout.current) QzSpacing.CardPadding else 12.dp,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (high) (c.warnSoft) else c.limeSoft)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    if (high) "高度疑似" else "可能重复",
                    color = if (high) (if (c.dark) Color(0xFFF6C177) else Color(0xFFB4532A)) else (if (c.dark) c.lime else c.limeDeep),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(group.reason, color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        group.transactions.forEach { tx ->
            val cat = tx.categoryId?.let { categories[it] }
            val kept = tx.id == keptId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(if (LocalWideLayout.current) QzSpacing.SmallCardRadius else 14.dp))
                    .background(if (kept) (if (c.dark) Color(0x331A2A40) else Color(0xFFEAF3FF)) else Color.Transparent)
                    .hapticClick { keptId = tx.id }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (kept) c.lime else Color.Transparent)
                        .border(1.5.dp, if (kept) c.limeStrong else c.ink3.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (kept) Icon(Icons.Rounded.Check, contentDescription = "保留", tint = if (c.dark) c.limeInk else Color.White, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(9.dp))
                MonogramBadge(label = cat?.name ?: "未", size = 36.dp, fontSize = 15)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    val title = (cat?.name ?: "未分类") + if (tx.note.isNotBlank()) " · ${tx.note}" else ""
                    Text(
                        title,
                        color = c.ink,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${Dates.shortDate(tx.date)} · ${accounts[tx.accountId]?.name ?: "未知账户"}",
                        color = c.ink3,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    (if (tx.type == "income") "+" else "−") + "¥" + Money.formatCents(tx.amount),
                    color = if (tx.type == "income") c.income else c.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(1.dp).background(c.line.copy(alpha = 0.5f)))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "忽略这组",
                color = c.ink3,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .hapticClick(onClick = onDismiss)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.lime)
                    .hapticClick { onDeleteOthers(keptId) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = if (c.dark) c.limeInk else Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    "删除其余 ${(group.transactions.size - 1).coerceAtLeast(0)} 笔",
                    color = if (c.dark) c.limeInk else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
