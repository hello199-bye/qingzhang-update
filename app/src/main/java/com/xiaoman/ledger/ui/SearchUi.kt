package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Adjustment
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.RefundMerge

/** 搜索结果分组：按命中字段归类，每组内按日期与创建时间倒序 */
internal data class SearchSection(val title: String, val transactions: List<Transaction>)

/** 把已过滤的流水按「分类 / 账户 / 备注 / 金额」分组；同一笔可出现在多个命中的组里 */
internal fun groupSearchResults(
    transactions: List<Transaction>,
    keyword: String,
    categories: Map<String, Category>,
    accounts: Map<String, Account>,
): List<SearchSection> {
    val kw = keyword.trim().lowercase()
    if (kw.isEmpty()) return emptyList()
    val sorted = transactions.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdAt })
    fun containsAny(values: List<String>): Boolean = values.any { it.lowercase().contains(kw) }
    fun categoryNames(tx: Transaction): List<String> = buildList {
        tx.categoryId?.let { categories[it]?.name }?.let(::add)
        tx.splits?.forEach { split -> categories[split.categoryId]?.name?.let(::add) }
    }
    fun accountNames(tx: Transaction): List<String> = buildList {
        accounts[tx.accountId]?.name?.let(::add)
        tx.toAccountId?.let { accounts[it]?.name }?.let(::add)
    }
    fun amountTexts(tx: Transaction): List<String> {
        val plain = Money.formatCents(tx.amount)
        val compact = plain.replace(",", "")
        return listOf(plain, compact, "¥$plain", "¥$compact", Money.signedExpense(tx.amount), Money.signedIncome(tx.amount))
    }
    val definitions = listOf(
        "分类" to ::categoryNames,
        "账户" to ::accountNames,
        "备注" to { tx: Transaction -> listOf(tx.note) },
        "金额" to ::amountTexts,
    )
    return definitions.mapNotNull { (title, fields) ->
        val hits = sorted.filter { tx -> containsAny(fields(tx)) }
        if (hits.isEmpty()) null else SearchSection(title, hits)
    }
}

/** 苹果风搜索框：浅灰填充、无描边、小圆角、右侧清空按钮 */
@Composable
internal fun AppleSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索分类、账户、备注或金额",
    height: Dp = 40.dp,
) {
    val c = Qz.colors
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AppleStyle.field(c.dark))
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = AppleStyle.ink2(c.dark),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        BasicTextField(
            value = value,
            onValueChange = { onValueChange(it.take(30)) },
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.5.sp, color = AppleStyle.ink(c.dark)),
            cursorBrush = SolidColor(AppleStyle.highlight(c.dark)),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            color = AppleStyle.ink2(c.dark),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .hapticClick(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "清空搜索",
                    tint = AppleStyle.ink2(c.dark),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * 分组搜索结果扁平化为 LazyColumn 的独立条目：组标题一行，组内每笔流水各自一行（带 key 与 contentType），
 * 只组合屏幕附近的命中行，关键词较宽时不再一次性排版几十上百行。视觉仍保持「组标题 + 圆角白卡分组」。
 */
internal fun LazyListScope.searchResultItems(
    sections: List<SearchSection>,
    keyword: String,
    categoriesById: Map<String, Category>,
    accountsById: Map<String, Account>,
    onEdit: (Transaction) -> Unit,
    adjustmentsByTx: Map<String, List<Adjustment>> = emptyMap(),
    horizontalPadding: Dp = QzSpacing.Page,
    keyPrefix: String = "search",
) {
    sections.forEachIndexed { sectionIndex, section ->
        item(key = "$keyPrefix-$sectionIndex-head", contentType = "search-header") {
            val c = Qz.colors
            Text(
                section.title,
                color = AppleStyle.ink2(c.dark),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .padding(start = 4.dp, top = 12.dp, bottom = 6.dp),
            )
        }
        val lastIndex = section.transactions.lastIndex
        itemsIndexed(
            items = section.transactions,
            key = { idx, tx -> "$keyPrefix-$sectionIndex-$idx-${tx.id}" },
            contentType = { _, _ -> "search-row" },
        ) { idx, tx ->
            val c = Qz.colors
            // 与 QzCard 一致：浅色 14dp，深色跟随卡片大圆角
            val radius = if (c.dark) QzSpacing.cardRadius else 14.dp
            val shape = when {
                lastIndex == 0 -> RoundedCornerShape(radius)
                idx == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
                idx == lastIndex -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
                else -> RoundedCornerShape(0.dp)
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .clip(shape)
                    .background(AppleStyle.card(c.dark))
                    .padding(
                        top = if (idx == 0) 4.dp else 0.dp,
                        bottom = if (idx == lastIndex) 4.dp else 0.dp,
                    ),
            ) {
                SearchHitRow(
                    tx = tx,
                    keyword = keyword,
                    category = tx.categoryId?.let { categoriesById[it] }
                        ?: tx.splits?.firstOrNull()?.categoryId?.let { categoriesById[it] },
                    accountsById = accountsById,
                    adjustments = adjustmentsByTx[tx.id].orEmpty(),
                    onClick = { onEdit(tx) },
                )
                if (idx != lastIndex) {
                    Box(
                        Modifier.fillMaxWidth().padding(start = 52.dp, end = 12.dp)
                            .height(1.dp).background(AppleStyle.line(c.dark)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(
    tx: Transaction,
    keyword: String,
    category: Category?,
    accountsById: Map<String, Account>,
    onClick: () -> Unit,
    adjustments: List<Adjustment> = emptyList(),
) {
    val c = Qz.colors
    val isTransfer = tx.type == "transfer"
    val adjustBadge = RefundMerge.adjustBadge(adjustments)
    val adjustSummary = RefundMerge.adjustSummaryText(tx, adjustments)
    val displayAmount = if (tx.type == "expense") LedgerMath.netAmount(tx, adjustments) else tx.amount
    val title = if (isTransfer) "转账" else category?.name ?: "未分类"
    val from = accountsById[tx.accountId]?.name
    val to = tx.toAccountId?.let { accountsById[it]?.name }
    val subtitle = buildString {
        append(Dates.shortDate(tx.date))
        if (isTransfer) {
            if (from != null || to != null) append(" · ").append(from ?: "").append(" → ").append(to ?: "")
        } else if (from != null) {
            append(" · ").append(from)
        }
        if (tx.note.isNotBlank()) append(" · ").append(tx.note)
        if (adjustSummary.isNotBlank()) append(" · ").append(adjustSummary)
    }
    val amount = when (tx.type) {
        "income" -> Money.signedIncome(displayAmount)
        "expense" -> Money.signedExpense(displayAmount)
        else -> "¥" + Money.formatCents(displayAmount)
    }
    val (tileBg, tileInk) = AppleStyle.softTint(title.hashCode(), c.dark)
    val hl = AppleStyle.highlight(c.dark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                title.take(1).ifBlank { "账" },
                color = tileInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    highlightMatches(title, keyword, hl),
                    color = AppleStyle.ink(c.dark),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (adjustBadge.isNotBlank()) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        adjustBadge,
                        color = hl,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(c.limeSoft)
                            .padding(horizontal = 3.5.dp, vertical = 1.dp),
                    )
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    highlightMatches(subtitle, keyword, hl),
                    color = AppleStyle.ink2(c.dark),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            highlightMatches(amount, keyword, hl),
            color = if (tx.type == "income") AppleStyle.softTint(1, c.dark).second else AppleStyle.ink(c.dark),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 最近搜索（最多 5 条，可一键清空；无历史时不显示） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecentSearchesCard(
    terms: List<String>,
    onPick: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    if (terms.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("最近搜索", color = AppleStyle.ink2(c.dark), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                "清空",
                color = AppleStyle.ink2(c.dark),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .hapticClick(onClick = onClearAll)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        QzCard(
            shape = RoundedCornerShape(14.dp),
            color = AppleStyle.card(c.dark),
            contentPadding = PaddingValues(12.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                terms.take(5).forEach { term ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppleStyle.field(c.dark))
                            .hapticClick { onPick(term) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = AppleStyle.ink2(c.dark),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            term,
                            color = AppleStyle.ink(c.dark),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
