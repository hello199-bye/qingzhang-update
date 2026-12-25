package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.BuildConfig
import com.xiaoman.ledger.data.EnvExpiry
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.SyncIssue
import com.xiaoman.ledger.data.SyncStatus
import com.xiaoman.ledger.data.SyncTime
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money

@Composable
fun MoreScreen(
    data: LedgerData,
    profileName: String,
    profileAvatar: String = "",
    themePreference: String,
    hapticsEnabled: Boolean,
    glassEnabled: Boolean = true,
    onGlassChange: (Boolean) -> Unit = {},
    dockCollapseEnabled: Boolean = true,
    onDockCollapseChange: (Boolean) -> Unit = {},
    notifyEnabled: Boolean,
    pendingAdjustments: Pair<Int, Long>,
    duplicateGroups: Int,
    aiEnabled: Boolean,
    onEditProfile: () -> Unit,
    onThemeChange: (String) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onOpenInsights: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenAnnual: () -> Unit,
    onOpenAdjustments: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenBudget: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenData: () -> Unit,
    availableUpdate: com.xiaoman.ledger.domain.UpdateInfo? = null,
    onOpenUpdate: () -> Unit,
    onOpenProfileStats: (ProfileStatKind) -> Unit = {},
    account: com.xiaoman.ledger.data.CloudUser? = null,
    onOpenAccount: () -> Unit = {},
    syncStatus: SyncStatus = SyncStatus(),
    syncIssues: List<SyncIssue> = emptyList(),
    onOpenSyncIssues: () -> Unit = {},
    onChangePassword: () -> Unit = {},
    onLogout: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    // 净资产只读流水 / 账户初始余额 / 退款报销，别让改分类、订阅等无关字段也重算
    val net = remember(data.transactions, data.accounts, data.adjustments) { LedgerMath.netWorth(data) }
    val today = Dates.todayISO()
    val trackingDays = remember(data.transactions, today) {
        val earliest = data.transactions.minOfOrNull { it.date } ?: return@remember 0
        (Dates.dayNumber(today) - Dates.dayNumber(earliest) + 1).toInt().coerceAtLeast(1)
    }
    val expenseCount = remember(data.categories) { data.categories.count { it.type == "expense" } }
    val incomeCount = remember(data.categories) { data.categories.count { it.type == "income" } }
    val reviewMonth = remember { Dates.monthShortLabel(Dates.addMonths(Dates.currentMonth(), -1)) }
    val annualYear = today.substring(0, 4)

    val wide = LocalWideLayout.current
    // 资料卡
    val profileBlock: @Composable () -> Unit = {
            val profileShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 28.dp)
            Column(
                Modifier
                    .padding(horizontal = if (wide) 0.dp else 20.dp)
                    .fillMaxWidth()
                    .clip(profileShape)
                    .then(
                        if (c.dark) Modifier.background(c.surface)
                        else Modifier
                            .background(Brush.linearGradient(listOf(Color(0xD9F5FFE0), Color(0xCCE9FAC2))))
                            .border(1.dp, Color(0xCCFFFFFF), profileShape),
                    )
                    .padding(
                        horizontal = if (wide) 20.dp else 18.dp,
                        vertical = 16.dp,
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(
                        name = profileName,
                        avatarPath = profileAvatar.ifBlank { null },
                        size = if (wide) 56.dp else 48.dp,
                        bg = if (c.dark) c.insetDeep else Color(0xFF1D1E1B),
                        fontSize = if (wide) 21 else 19,
                    )
                    Spacer(Modifier.width(if (wide) 14.dp else 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profileName, color = c.ink, fontSize = if (wide) 19.sp else 18.sp, fontWeight = FontWeight.Bold)
                        Text("记录每一笔，心里有数。", color = c.ink2, fontSize = if (wide) 12.5.sp else 12.sp)
                        if (trackingDays > 0) {
                            Text(
                                "已记账 $trackingDays 天",
                                color = c.ink3,
                                fontSize = if (wide) 11.5.sp else 11.sp,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(c.lime)
                            .hapticClick(onClick = onEditProfile)
                            .padding(horizontal = if (wide) 14.dp else 12.dp, vertical = if (wide) 8.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = c.limeInk, modifier = Modifier.size(if (wide) 15.dp else 13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("编辑", color = c.limeInk, fontSize = if (wide) 12.5.sp else 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(if (wide) 12.dp else 10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.08f)))
                Spacer(Modifier.height(if (wide) 12.dp else 10.dp))
                Row(Modifier.fillMaxWidth()) {
                    ProfileStat(
                        "${data.transactions.size}",
                        "笔流水 ›",
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Transactions) },
                    )
                    ProfileStat(
                        "${data.accounts.size}",
                        "个账户 ›",
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Accounts) },
                    )
                    ProfileStat(
                        (if (net.net < 0) "−" else "") + "¥" + Money.compactCents(net.net),
                        "净资产 ›",
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Net) },
                    )
                }
                Spacer(Modifier.height(if (wide) 12.dp else 10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.08f)))
                Spacer(Modifier.height(if (wide) 11.dp else 9.dp))
                // 账号区合并进资料卡：未登录时是登录入口；已登录时显示邮箱、同步状态、上次同步时间与账号操作
                if (account == null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (c.dark) c.insetDeep else Color(0x80FFFFFF))
                            .hapticClick(onClick = onOpenAccount)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(if (wide) 38.dp else 34.dp)
                                .clip(CircleShape)
                                .background(c.lime),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                tint = c.limeInk,
                                modifier = Modifier.size(if (wide) 19.dp else 17.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "登录 / 注册云端账号",
                                color = c.ink,
                                fontSize = if (wide) 14.5.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "当前离线使用 · 登录后自动同步账目到云端",
                                color = c.ink2,
                                fontSize = if (wide) 12.sp else 11.5.sp,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = c.ink2,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    val statusColor = when {
                        syncStatus.syncing -> c.ink2
                        syncStatus.offline || syncStatus.pending > 0 -> Color(0xFFE6A23C)
                        syncStatus.failed -> Color(0xFFE6A23C)
                        syncStatus.issues > 0 -> Color(0xFFE6A23C)
                        syncStatus.synced -> Color(0xFF34B27B)
                        else -> c.ink3
                    }
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            account.email,
                            color = c.ink,
                            fontSize = if (wide) 14.5.sp else 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                            Spacer(Modifier.width(5.dp))
                            val statusLabel = syncStatus.label.ifBlank { "等待同步" }
                            val lastSync = SyncTime.relative(syncStatus.lastSyncedAt)
                            Text(
                                buildString {
                                    append(statusLabel)
                                    if (lastSync != "尚未同步") {
                                        append("  ·  ")
                                        append(if (statusLabel == "已同步") lastSync else "上次同步 $lastSync")
                                    }
                                },
                                color = c.ink2,
                                fontSize = if (wide) 12.sp else 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        val issueCount = maxOf(syncStatus.issues, syncIssues.size)
                        if (issueCount > 0) {
                            Spacer(Modifier.height(9.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (c.dark) c.insetDeep else Color(0xFFFFF3E0))
                                    .hapticClick(onClick = onOpenSyncIssues)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = Color(0xFFB25E09),
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "云端有 $issueCount 条异常，本地数据已保留 · 点这里处理 ›",
                                    color = if (c.dark) Color(0xFFFFC46B) else Color(0xFF8A4B06),
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccountPillAction(
                                icon = Icons.Rounded.Lock,
                                label = "修改密码",
                                modifier = Modifier.weight(1f),
                                onClick = onChangePassword,
                            )
                            AccountPillAction(
                                icon = Icons.Rounded.Logout,
                                label = "退出登录",
                                modifier = Modifier.weight(1f),
                                onClick = onLogout,
                            )
                            AccountDangerAction(
                                icon = Icons.Rounded.PersonRemove,
                                label = "注销账号",
                                onClick = onDeleteAccount,
                            )
                        }
                    }
                }
            }
    }
    // 免费云开发环境到期提醒：到期前 30 天内（含已到期）显示；写明需手动续费 6 个月、本地数据不受影响
    val expiryReminderBlock: @Composable () -> Unit = {
        val expiry = remember { EnvExpiry.info() }
        if (expiry != null && expiry.remind) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (c.dark) c.surface else Color(0xFFFFF7E6))
                    .border(1.dp, Color(0x40E6A23C), RoundedCornerShape(16.dp))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFB25E09),
                    modifier = Modifier.padding(top = 1.dp).size(17.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (expiry.expired) "云开发免费环境已到期，请手动续费" else "云开发免费环境即将到期，记得手动续费",
                        color = if (c.dark) Color(0xFFFFC46B) else Color(0xFF8A4B06),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        expiry.summary,
                        color = if (c.dark) Color(0xFFE9C58F) else Color(0xFF8A5A1F),
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "续费入口：腾讯云开发 CloudBase 控制台 → 套餐 / 续费（不会自动扣费）",
                        color = if (c.dark) c.ink3 else Color(0xFF8A5A1F).copy(alpha = 0.82f),
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }
    // 外观 + 触感
    val appearanceBlock: @Composable () -> Unit = {
                SectionLabel("外观")
                QzCard(contentPadding = PaddingValues(QzSpacing.CardPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(c.tileBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = c.tileInk,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("深色模式", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                when (themePreference) {
                                    "light" -> "始终使用浅色外观"
                                    "dark" -> "始终使用深色外观"
                                    else -> "跟随手机系统自动切换"
                                },
                                color = c.ink3,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Segmented(
                        options = listOf("system" to "跟随系统", "light" to "固定浅色", "dark" to "固定深色"),
                        selected = themePreference,
                        onSelect = onThemeChange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 触感
                SectionLabel("触感")
                QzCard(contentPadding = PaddingValues(QzSpacing.CardPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(c.tileBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = c.tileInk,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("触感反馈", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (hapticsEnabled) "点击、成功与失败使用不同震动" else "已关闭全部震动反馈",
                                color = c.ink3,
                                fontSize = 12.sp,
                            )
                        }
                        QzSwitch(checked = hapticsEnabled, onCheckedChange = onHapticsChange)
                    }
                    MenuDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hapticClick { onGlassChange(!glassEnabled) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(c.tileBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = c.tileInk,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("液态玻璃", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (glassEnabled) "已开启 · 卡片与悬浮栏透出玻璃质感" else "已关闭 · 恢复经典实色表面",
                                color = c.ink3,
                                fontSize = 12.sp,
                            )
                        }
                        QzSwitch(checked = glassEnabled, onCheckedChange = onGlassChange)
                    }
                    MenuDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hapticClick { onDockCollapseChange(!dockCollapseEnabled) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(c.tileBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.SwapVert,
                                contentDescription = null,
                                tint = c.tileInk,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("滑动收起任务栏", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (dockCollapseEnabled) "已开启 · 页面下滑时任务栏缩成小胶囊" else "已关闭 · 页面滑动时任务栏保持完整",
                                color = c.ink3,
                                fontSize = 12.sp,
                            )
                        }
                        QzSwitch(checked = dockCollapseEnabled, onCheckedChange = onDockCollapseChange)
                    }
                }
    }
    // 记账工具 + 回顾与洞察（账本功能区）
    val ledgerToolsBlock: @Composable () -> Unit = {
                // 记账工具
                SectionLabel("记账工具")
                QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    MenuRow(
                        icon = Icons.AutoMirrored.Rounded.FactCheck,
                        title = "退款与报销",
                        subtitle = if (pendingAdjustments.first > 0) {
                            "${pendingAdjustments.first} 笔待报销 · ¥${Money.compactCents(pendingAdjustments.second)}"
                        } else {
                            "管理退款、报销与待收"
                        },
                        onClick = onOpenAdjustments,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.Tune,
                        title = "重复流水体检",
                        subtitle = if (duplicateGroups > 0) "$duplicateGroups 组疑似重复 · 点开核对" else "检查同一天、同金额的重复记账",
                        onClick = onOpenDuplicates,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.TrackChanges,
                        title = "预算",
                        subtitle = "查看本月预算与定期账单",
                        onClick = onOpenBudget,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.Category,
                        title = "分类管理",
                        subtitle = "$expenseCount 个支出分类 · $incomeCount 个收入分类",
                        onClick = onOpenCategories,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        title = "账户管理",
                        subtitle = "${data.accounts.size} 个账户 · 初始余额与净资产",
                        onClick = onOpenAccounts,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.EventRepeat,
                        title = "定期账单",
                        subtitle = if (data.recurring.isEmpty()) "暂无定期账单" else "${data.recurring.size} 条规则 · 到期自动记账",
                        onClick = onOpenRecurring,
                    )
                }

                // 回顾与洞察
                SectionLabel("回顾与洞察")
                QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    MenuRow(
                        icon = Icons.AutoMirrored.Rounded.FactCheck,
                        title = "月度对账",
                        subtitle = "$reviewMonth 收支摘要与账户余额核对",
                        onClick = onOpenReview,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.WorkspacePremium,
                        title = "年度报告",
                        subtitle = "$annualYear 年度账单回顾 · 本地洞察 + 可选 AI",
                        onClick = onOpenAnnual,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.Insights,
                        title = "本月洞察",
                        subtitle = "关键词、支出 TOP 与本地洞察",
                        onClick = onOpenInsights,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "AI 深度分析",
                        subtitle = if (aiEnabled) "已开启 · 可选，需自备 API Key" else "可选功能 · 默认关闭 · 需自备 API Key",
                        onClick = onOpenAi,
                    )
                }
    }
    // 通知与数据 + 应用更新（系统设置区，平板放左栏与外观/触感同列）
    val dataToolsBlock: @Composable () -> Unit = {
                // 通知与数据
                SectionLabel("通知与数据")
                QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    MenuRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = "消息通知",
                        subtitle = if (notifyEnabled) "已开启 · 每日记账、账单与月度回顾" else "每日记账、定期账单与月度回顾",
                        onClick = onOpenNotifications,
                    )
                    MenuDivider()
                    MenuRow(
                        icon = Icons.Rounded.Backup,
                        title = "数据与备份",
                        subtitle = "导出 CSV · JSON 备份 · 导入",
                        onClick = onOpenData,
                    )
                }

                // 应用更新
                SectionLabel("应用更新")
                QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    val newer = availableUpdate
                    MenuRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = if (newer != null) "发现新版本 ${newer.tag}" else "检查更新",
                        subtitle = if (newer != null) {
                            "当前 ${BuildConfig.VERSION_NAME} · 点按查看更新内容并安装"
                        } else {
                            "当前版本 ${BuildConfig.VERSION_NAME} · 从 GitHub Releases 更新"
                        },
                        badge = if (newer != null) "新" else null,
                        onClick = onOpenUpdate,
                    )
                }
    }
    // 隐私说明 + 版本号（页脚；手机沿用原位置，平板放到两栏下方通栏）
    val footerBlock: @Composable () -> Unit = {
                // 隐私说明
                Spacer(Modifier.height(if (wide) QzSpacing.CardGap else 20.dp))
                val footerShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.SmallCardRadius else 18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(footerShape)
                        .background(if (c.dark) c.surface else Color(0x66FFFFFF))
                        .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x80FFFFFF), footerShape))
                        .hapticClick(onClick = onOpenPrivacy)
                        .padding(horizontal = 14.dp, vertical = if (wide) 10.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        tint = c.ink2,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            account != null -> "账目会同步到你自己的腾讯云开发空间，密码不存本机。点此查看隐私说明 ›"
                            aiEnabled -> "未登录时账目只保存在这台设备上；点 AI 分析时才会把月度汇总发给你配置的服务商。点此看隐私说明 ›"
                            else -> "未登录时账目只保存在这台设备上，不会上传。点此查看隐私说明 ›"
                        },
                        color = c.ink3,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "青账 · 原生 Android 版 ${BuildConfig.VERSION_NAME}",
                    color = c.ink3.copy(alpha = 0.7f),
                    fontSize = 10.5.sp,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
    }
    // 手机端保持原有顺序：外观 + 全部工具（账本功能 → 通知/更新 → 隐私/版本）
    val toolsBlock: @Composable () -> Unit = {
        ledgerToolsBlock()
        dataToolsBlock()
        footerBlock()
    }

    LazyColumn(state = rememberDockListState(), modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = QzSpacing.DockListBottom)) {
        item {
            QzTabTitle("我的", modifier = Modifier.padding(bottom = if (wide) QzSpacing.Tight else 14.dp))
        }
        if (!wide) {
            item(key = "profile") { profileBlock() }
            item(key = "expiry") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { expiryReminderBlock() }
            }
            item(key = "appearance") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                    appearanceBlock()
                    toolsBlock()
                }
            }
        } else {
            // 宽屏双栏：左 · 资料卡 + 外观/触感 + 通知与数据/应用更新；右 · 记账工具 / 回顾与洞察。
            // 左列放系统设置、右列放账本功能，两栏高度基本齐平；隐私说明与版本号收到两栏下方通栏。
            item(key = "wide-cols") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page),
                    horizontalArrangement = Arrangement.spacedBy(QzSpacing.CardGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(1f)) {
                        profileBlock()
                        expiryReminderBlock()
                        appearanceBlock()
                        dataToolsBlock()
                    }
                    Column(Modifier.weight(1f)) {
                        ledgerToolsBlock()
                    }
                }
            }
            item(key = "wide-foot") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { footerBlock() }
            }
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier = Modifier) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(
            value,
            color = c.ink,
            fontSize = if (wide) 22.sp else 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(label, color = c.ink2, fontSize = if (wide) 12.5.sp else 12.sp)
    }
}

@Composable
fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: Color? = null,
    badge: String? = null,
) {
    val c = Qz.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClick(onClick = onClick)
            .heightIn(min = QzSpacing.MinTouch + 4.dp)
            .padding(
                horizontal = 14.dp,
                vertical = if (LocalWideLayout.current) 8.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(c.tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tint ?: c.tileInk,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = c.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(c.lime)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(badge, color = c.limeInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                subtitle,
                color = c.ink3,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = c.ink3,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun MenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 68.dp, end = 16.dp)
            .height(1.dp)
            .background(Qz.colors.line.copy(alpha = 0.55f)),
    )
}

@Composable
private fun AccountPillAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (c.dark) c.insetDeep else Color(0x99FFFFFF))
            .hapticClick(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            color = c.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun AccountDangerAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .hapticClick(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.danger, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(3.dp))
        Text(
            label,
            color = c.danger,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
