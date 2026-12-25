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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.domain.AiClient
import com.xiaoman.ledger.domain.AiAnalysis
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Insight
import com.xiaoman.ledger.domain.InsightEngine
import com.xiaoman.ledger.domain.Money

fun insightToneColor(tone: String, dark: Boolean = false): Color = when (tone) {
    "positive" -> if (dark) Color(0xFFB9E84A) else Color(0xFF5B7A12)
    "warning" -> if (dark) Color(0xFFFFB86B) else Color(0xFFB45309)
    else -> if (dark) Color(0xFFB7B4A9) else Color(0xFF5C5A53)
}

/** 本地洞察条目卡片（月报 / 年报共用） */
@Composable
fun InsightRow(insight: Insight, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.inset)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(c.limeSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                UiIcons.insightTone(insight.tone),
                contentDescription = null,
                tint = insightToneColor(insight.tone, c.dark),
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(insight.title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
            Spacer(Modifier.height(2.dp))
            Text(insight.detail, color = c.ink2, fontSize = 12.sp, lineHeight = 18.sp)
        }
        if (!insight.metric.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (c.dark) c.insetDeep else c.surface).padding(horizontal = 9.dp, vertical = 4.dp),
            ) { Text(insight.metric, color = insightToneColor(insight.tone, c.dark), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** AI 分析区块（月报 / 年报共用）：未配置时引导去设置，已配置可生成 / 重新生成 / 清除 */
@Composable
fun AiAnalysisCard(
    ready: Boolean,
    busy: Boolean,
    message: String?,
    analysis: AiAnalysis?,
    onRun: () -> Unit,
    onClear: () -> Unit,
    onOpenSettings: () -> Unit,
    runLabel: String = "生成 AI 分析",
) {
    val c = Qz.colors
    QzCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(c.limeSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(UiIcons.bot(), contentDescription = null, tint = c.limeDeep, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("AI 深度分析", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (ready) "只上传聚合数据，不包含备注、账户名或单笔明细" else "可选功能 · 需要你自己的 API Key",
                    color = c.ink3,
                    fontSize = 11.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!ready) {
            Text(
                "在「我的 → AI 深度分析」里填写接口地址、模型与 API Key 后，可以让 AI 基于本地洞察再写一段复盘建议。",
                color = c.ink2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(12.dp))
            LimePillButton("去配置 AI", onOpenSettings, modifier = Modifier.fillMaxWidth(), height = 44.dp, fontSize = 14)
        } else {
            if (busy) {
                // 分析中：呼吸点 + 骨架屏（轻微呼吸）+ 线性进度，不再只有「分析中…」文字
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI 正在思考", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(6.dp))
                        BreathingDots(tint = c.limeDeep)
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                        color = c.limeDeep,
                        trackColor = c.line,
                    )
                    SkeletonBlock(Modifier.fillMaxWidth(0.92f).height(11.dp), corner = 6.dp)
                    SkeletonBlock(Modifier.fillMaxWidth(0.78f).height(11.dp), corner = 6.dp)
                    SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(11.dp), corner = 6.dp)
                }
                Spacer(Modifier.height(10.dp))
            }
            if (analysis != null && !busy) {
                // 完成后逐行淡入：摘要 → 观察逐条 → 建议逐条（40ms 递增），不再整段突然出现
                key(analysis.generatedAt) {
                    StaggerItem(0) {
                        Column {
                            Text(
                                "模型 ${analysis.model.ifBlank { "AI" }} · ${java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(analysis.generatedAt))}",
                                color = c.ink3,
                                fontSize = 11.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            // 结论摘要：青柠柔底强调块
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.limeSoft)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(analysis.summary, color = c.ink, fontSize = 13.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (analysis.observations.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        AiBulletGroup(title = "观察", items = analysis.observations, accent = c.limeDeep, startIndex = 1)
                    }
                    if (analysis.suggestions.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        AiBulletGroup(
                            title = "建议",
                            items = analysis.suggestions,
                            accent = if (c.dark) c.lime else c.ink,
                            startIndex = 1 + analysis.observations.size,
                        )
                    }
                }
            } else if (analysis != null && busy) {
                // 重新分析中：旧结果暂时隐去，只显示上方骨架
            } else {
                Text("还没有生成 AI 分析。点击下方按钮，AI 会基于上面的统计数据给出复盘。", color = c.ink2, fontSize = 12.sp, lineHeight = 19.sp)
            }
            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(message, color = c.danger, fontSize = 12.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LimePillButton(
                    text = when {
                        busy -> "分析中…"
                        analysis != null -> "重新分析"
                        else -> runLabel
                    },
                    onClick = { if (!busy) onRun() },
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                    fontSize = 14,
                )
                if (analysis != null) {
                    Box(
                        Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(c.surface2)
                            .hapticClick(onClick = onClear)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("清除", color = c.ink2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/** AI 分析里的「观察 / 建议」分组：小标题 + 每条一条浅底圆角行，长文本自动换行不挤 */
@Composable
private fun AiBulletGroup(title: String, items: List<String>, accent: Color, startIndex: Int = 0) {
    val c = Qz.colors
    StaggerItem(startIndex) {
        Text(title, color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, item ->
            StaggerItem(startIndex + i) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (c.dark) c.surface2 else c.inset)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(item, color = c.ink2, fontSize = 12.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun InsightsScreen(
    vm: LedgerViewModel,
    month: String,
    onMonthChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val c = Qz.colors
    val data by vm.data.collectAsStateWithLifecycle()
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val aiAnalyses by vm.aiAnalyses.collectAsStateWithLifecycle()
    val aiBusy by vm.aiBusy.collectAsStateWithLifecycle()
    val aiMessage by vm.aiMessage.collectAsStateWithLifecycle()
    val report = remember(data, month) { InsightEngine.monthly(data, month) }
    var showShare by remember { mutableStateOf(false) }
    val cached = aiAnalyses[month]
    val currentMonthKey = Dates.currentMonth()

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        BackHeader("本月洞察", onBack, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "上个月",
                    onClick = { onMonthChange(Dates.addMonths(month, -1)) },
                    size = 34.dp,
                    iconSize = 17.dp,
                    bg = c.surface,
                )
                Text(Dates.monthLabel(month), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
                CircleIconButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "下个月",
                    onClick = { if (month < currentMonthKey) onMonthChange(Dates.addMonths(month, 1)) },
                    size = 34.dp,
                    iconSize = 17.dp,
                    bg = c.surface,
                    tint = if (month < currentMonthKey) c.ink else c.ink3.copy(alpha = 0.35f),
                )
            }
        })
        val insightSeen = remember(report) { mutableSetOf<String>() }
        val coverCard: @Composable () -> Unit = {
            val coverShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 24.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(coverShape)
                    .background(c.surface)
                    .then(
                        if (c.dark) Modifier
                        else Modifier
                            .drawBehind {
                                val w = size.width
                                val h = size.height
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colorStops = arrayOf(0f to Color(0x66C8F04A), 0.58f to Color.Transparent),
                                        center = Offset(w, -0.1f * h),
                                        radius = maxOf(w * 1.2f, h * 1.5f),
                                    ),
                                )
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colorStops = arrayOf(0f to Color(0x1FC8F04A), 0.55f to Color.Transparent),
                                        center = Offset(0f, 1.15f * h),
                                        radius = maxOf(w * 0.9f, h * 1.2f),
                                    ),
                                )
                            }
                            .border(1.dp, c.line, coverShape),
                    ),
            ) {
                Column(Modifier.padding(22.dp)) {
                    Text(
                        "${report.monthLabel} · ${if (report.isCurrent) "截至 ${report.elapsedDays} 日" else "月度回顾"}",
                        color = c.ink3,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(report.keyword, color = c.ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(report.headline, color = c.ink2, fontSize = 14.sp, lineHeight = 22.sp)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth()) {
                        MiniStat("支出", "¥" + Money.formatCents(report.totals.expense), c.ink, Modifier.weight(1f))
                        MiniStat("收入", "¥" + Money.formatCents(report.totals.income), c.income, Modifier.weight(1f))
                        MiniStat("结余", (if (report.totals.net < 0) "−" else "") + "¥" + Money.formatCents(report.totals.net), c.ink, Modifier.weight(1f))
                    }
                }
            }
        }
        val statsCard: @Composable () -> Unit = {
            QzCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    MiniStat("结余率", report.savingsRate?.let { Money.percent(it) } ?: "—", c.ink, Modifier.weight(1f))
                    MiniStat("笔数", "${report.transactionCount} 笔", c.ink, Modifier.weight(1f))
                    MiniStat("日均支出", "¥" + Money.formatCents(report.totals.expense / Math.max(1, report.elapsedDays)), c.ink, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.7f)))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    MiniStat("较${if (report.isCurrent) "上月同期" else "上月"}", report.comparisonTotals.expense.let {
                        if (it <= 0) "—" else {
                            val ratio = (report.totals.expense - it).toFloat() / it
                            (if (ratio >= 0) "+" else "−") + Money.percent(Math.abs(ratio))
                        }
                    }, c.ink, Modifier.weight(1f))
                    MiniStat("订阅每月", "¥" + Money.formatCents(report.monthlySubscriptions), c.ink, Modifier.weight(1f))
                    MiniStat("待收", "¥" + Money.formatCents(report.pendingAdjustments), c.ink, Modifier.weight(1f))
                }
            }
        }
        val topCard: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
            if (report.topCategories.isNotEmpty()) {
                SectionLabel("支出 TOP ${report.topCategories.size}", top = sectionTop)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    report.topCategories.forEach { slice ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 18.dp)).background(c.surface).padding(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MonogramBadge(label = slice.name, size = 36.dp, fontSize = 15)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(slice.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${Money.percent(slice.share)} 的支出" + (slice.change?.let { " · 较上期 ${if (it >= 0) "+" else "−"}${Money.percent(Math.abs(it))}" } ?: ""),
                                        color = c.ink3,
                                        fontSize = 11.sp,
                                    )
                                }
                                Text("¥" + Money.formatCents(slice.amount), color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        val localInsightsCard: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
            SectionLabel("本地洞察", top = sectionTop)
            if (report.insights.isEmpty()) {
                Text("记下几笔之后，这里会出现自动生成的洞察。", color = c.ink3, fontSize = 13.sp)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    report.insights.forEachIndexed { idx, insight ->
                        StaggerIn(index = idx, seen = insightSeen, itemKey = "insight-$idx-${insight.title}") {
                            InsightRow(insight)
                        }
                    }
                }
            }
        }
        val aiCard: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
            // 卡片自带「AI 深度分析」标题，不再重复 SectionLabel；只留顶部间距
            Spacer(Modifier.height(sectionTop))
            AiAnalysisCard(
                ready = AiClient.isReady(aiConfig),
                busy = aiBusy,
                message = aiMessage,
                analysis = cached,
                onRun = { vm.analyzeMonthWithAi(month) },
                onClear = { vm.clearAiAnalysis(month) },
                onOpenSettings = onOpenAiSettings,
            )
        }
        val shareBtn: @Composable () -> Unit = {
            LimePillButton(
                text = "生成月报分享卡",
                onClick = { showShare = true },
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
                fontSize = 15,
            )
        }
        // 手机端保持原竖排；平板宽屏：封面通栏 + 左右两栏（左：统计 + 本地洞察 / 右：支出 TOP），
        // AI 深度分析改为通栏整宽（长文本不再挤在窄列里拉得老长，两栏也不再一长一短留大片空白），底部通栏分享按钮
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
            if (!LocalWideLayout.current) {
                coverCard()
                Spacer(Modifier.height(14.dp))
                statsCard()
                topCard(22.dp)
                localInsightsCard(22.dp)
                aiCard(22.dp)
                Spacer(Modifier.height(14.dp))
                shareBtn()
                Spacer(Modifier.height(28.dp))
            } else {
                coverCard()
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(QzSpacing.CardGap), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        statsCard()
                        localInsightsCard(16.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        topCard(0.dp)
                    }
                }
                aiCard(16.dp)
                Spacer(Modifier.height(12.dp))
                shareBtn()
                Spacer(Modifier.height(20.dp))
            }
        }
    }
    if (showShare) {
        MonthlyShareSheet(data = data, month = month, onDismiss = { showShare = false })
    }
}

@Composable
private fun MiniStat(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(modifier) {
        Text(label, color = c.ink3, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
