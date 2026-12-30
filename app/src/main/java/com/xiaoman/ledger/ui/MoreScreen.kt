package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money

internal data class ProfileCardDisplay(
    val signedIn: Boolean,
    val name: String,
    val avatar: String,
    val bio: String,
    val transactionsValue: String,
    val accountsValue: String,
    val netValue: String,
    val trackingDays: Int?,
)

/**
 * 「我的」页个人卡展示数据：未登录 / 游客一律使用默认头像、「未登录」与登录引导文案，三项数据归零，
 * 不读取上一账号的昵称头像与账本统计；已登录才显示当前账号自己的资料与数据。
 */
internal fun buildProfileCardDisplay(
    signedIn: Boolean,
    profileName: String,
    profileAvatar: String,
    transactionCount: Int,
    accountCount: Int,
    netWorthCents: Long,
    trackingDays: Int,
): ProfileCardDisplay {
    if (!signedIn) {
        return ProfileCardDisplay(
            signedIn = false,
            name = "未登录",
            avatar = "",
            bio = "点击登录，同步你的账目",
            transactionsValue = "0",
            accountsValue = "0",
            netValue = "¥0",
            trackingDays = null,
        )
    }
    return ProfileCardDisplay(
        signedIn = true,
        name = profileName.ifBlank { "青账" },
        avatar = profileAvatar,
        bio = "记录每一笔，心里有数。",
        transactionsValue = "$transactionCount",
        accountsValue = "$accountCount",
        netValue = (if (netWorthCents < 0) "−" else "") + "¥" + Money.compactCents(netWorthCents),
        trackingDays = trackingDays.takeIf { it > 0 },
    )
}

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
    val issueCount = maxOf(syncStatus.issues, syncIssues.size)

    val wide = LocalWideLayout.current

    // 个人卡：已登录显示当前账号头像 / 名字 / 签名 / 记账天数 / 三项数据，整卡点开编辑资料；
    // 未登录 / 游客只显示默认头像 +「未登录」+ 登录引导，三项数据归零，整卡任意位置点开登录注册页
    val card = buildProfileCardDisplay(
        signedIn = account != null,
        profileName = profileName,
        profileAvatar = profileAvatar,
        transactionCount = data.transactions.size,
        accountCount = data.accounts.size,
        netWorthCents = net.net,
        trackingDays = trackingDays,
    )
    val openProfileCard: () -> Unit = if (card.signedIn) onEditProfile else onOpenAccount
    val profileBlock: @Composable () -> Unit = {
        val shape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else QzSpacing.CardRadius)
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    if (c.dark) Modifier
                        .clip(shape)
                        .background(c.surface)
                    else Modifier
                        .shadow(4.dp, shape, clip = false, ambientColor = Color(0x0D20211F), spotColor = Color(0x1220211F))
                        .clip(shape)
                        .background(Color.White)
                        .border(1.dp, Color(0xFFE8EAEE), shape),
                )
                .hapticClick(onClick = openProfileCard)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(
                    // 未登录时传空名字 → 默认头像（品牌字「青」），绝不显示上一账号的头像图片
                    name = if (card.signedIn) card.name else "",
                    avatarPath = if (card.signedIn) card.avatar.ifBlank { null } else null,
                    size = 42.dp,
                    bg = if (c.dark) c.insetDeep else Color(0xFF1C1C1E),
                    fontSize = 17,
                )
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        card.name,
                        color = c.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        card.bio,
                        color = c.ink2,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val days = card.trackingDays
                    if (days != null) {
                        Spacer(Modifier.height(2.dp))
                        Text("已记账 $days 天", color = c.ink3, fontSize = 10.5.sp)
                    }
                }
                Spacer(Modifier.width(6.dp))
                // 小号半透明玻璃胶囊入口：已登录为「编辑」，未登录为「登录」（点击与整卡一致）
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (c.dark) Color(0x33FFFFFF) else Color(0xB3F4F6F8))
                        .border(
                            1.dp,
                            if (c.dark) Color(0x2BFFFFFF) else Color(0x99FFFFFF),
                            RoundedCornerShape(50),
                        )
                        .hapticClick(onClick = openProfileCard)
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (card.signedIn) Icons.Rounded.Tune else Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        tint = c.ink2,
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        if (card.signedIn) "编辑" else "登录",
                        color = c.ink,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.ink.copy(alpha = 0.06f)))
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth()) {
                ProfileStat(
                    card.transactionsValue,
                    "笔流水",
                    if (card.signedIn) {
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Transactions) }
                    } else {
                        Modifier.weight(1f)
                    },
                )
                ProfileStat(
                    card.accountsValue,
                    "个账户",
                    if (card.signedIn) {
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Accounts) }
                    } else {
                        Modifier.weight(1f)
                    },
                )
                ProfileStat(
                    card.netValue,
                    "净资产",
                    if (card.signedIn) {
                        Modifier.weight(1f).hapticClick { onOpenProfileStats(ProfileStatKind.Net) }
                    } else {
                        Modifier.weight(1f)
                    },
                )
            }
        }
    }

    // 左栏：个人卡 · 外观 · 触感 · 通知与数据 · 应用更新
    val leftColumn: @Composable () -> Unit = {
        profileBlock()
        MoreSectionLabel("外观")
        QzCard(contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(c.tileBg), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Vibration, contentDescription = null, tint = c.tileInk, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("深色模式", color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when (themePreference) {
                            "light" -> "始终使用浅色外观"
                            "dark" -> "始终使用深色外观"
                            else -> "跟随手机系统自动切换"
                        },
                        color = c.ink3,
                        fontSize = 11.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Segmented(
                options = listOf("system" to "跟随系统", "light" to "固定浅色", "dark" to "固定深色"),
                selected = themePreference,
                onSelect = onThemeChange,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        MoreSectionLabel("触感")
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            MoreSwitchRow(
                icon = Icons.Rounded.Vibration,
                title = "触感反馈",
                subtitle = if (hapticsEnabled) "点击、成功与失败使用不同震动" else "已关闭全部震动反馈",
                checked = hapticsEnabled,
                onCheckedChange = onHapticsChange,
            )
            MoreMenuDivider()
            MoreSwitchRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "液态玻璃",
                subtitle = if (glassEnabled) "已开启 · 卡片与悬浮栏透出玻璃质感" else "已关闭 · 恢复经典实色表面",
                checked = glassEnabled,
                onCheckedChange = onGlassChange,
                onClick = { onGlassChange(!glassEnabled) },
            )
            MoreMenuDivider()
            MoreSwitchRow(
                icon = Icons.Rounded.SwapVert,
                title = "滑动收起任务栏",
                subtitle = if (dockCollapseEnabled) "已开启 · 页面下滑时任务栏缩成小胶囊" else "已关闭 · 页面滑动时任务栏保持完整",
                checked = dockCollapseEnabled,
                onCheckedChange = onDockCollapseChange,
                onClick = { onDockCollapseChange(!dockCollapseEnabled) },
            )
        }

        MoreSectionLabel("通知与数据")
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            MoreMenuRow(
                icon = Icons.Rounded.NotificationsNone,
                title = "消息通知",
                subtitle = if (notifyEnabled) "已开启 · 每日记账、账单与月度回顾" else "每日记账、定期账单与月度回顾",
                onClick = onOpenNotifications,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.Backup,
                title = "数据与备份",
                subtitle = "导出 CSV · JSON 备份 · 导入",
                onClick = onOpenData,
            )
            if (issueCount > 0) {
                MoreMenuDivider()
                MoreMenuRow(
                    icon = Icons.Rounded.Warning,
                    title = "同步异常处理",
                    subtitle = "云端有 $issueCount 条异常，本地数据已保留 · 点这里处理",
                    onClick = onOpenSyncIssues,
                    tint = Color(0xFFB25E09),
                )
            }
        }

        MoreSectionLabel("应用更新")
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            val newer = availableUpdate
            MoreMenuRow(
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

    // 右栏：记账工具 · 回顾与洞察（账号操作固定放整页最下面，作为最后一个分组）
    val rightColumn: @Composable () -> Unit = {
        MoreSectionLabel("记账工具", first = true)
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            MoreMenuRow(
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                title = "退款与报销",
                subtitle = if (pendingAdjustments.first > 0) {
                    "${pendingAdjustments.first} 笔待报销 · ¥${Money.compactCents(pendingAdjustments.second)}"
                } else {
                    "管理退款、报销与待收"
                },
                onClick = onOpenAdjustments,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.Tune,
                title = "重复流水体检",
                subtitle = if (duplicateGroups > 0) "$duplicateGroups 组疑似重复 · 点开核对" else "检查同一天、同金额的重复记账",
                onClick = onOpenDuplicates,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.TrackChanges,
                title = "预算",
                subtitle = "查看本月预算与定期账单",
                onClick = onOpenBudget,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.Category,
                title = "分类管理",
                subtitle = "$expenseCount 个支出分类 · $incomeCount 个收入分类",
                onClick = onOpenCategories,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.AccountBalanceWallet,
                title = "账户管理",
                subtitle = "${data.accounts.size} 个账户 · 初始余额与净资产",
                onClick = onOpenAccounts,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.EventRepeat,
                title = "定期账单",
                subtitle = if (data.recurring.isEmpty()) "暂无定期账单" else "${data.recurring.size} 条规则 · 到期自动记账",
                onClick = onOpenRecurring,
            )
        }

        MoreSectionLabel("回顾与洞察")
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            MoreMenuRow(
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                title = "月度对账",
                subtitle = "$reviewMonth 收支摘要与账户余额核对",
                onClick = onOpenReview,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.WorkspacePremium,
                title = "年度报告",
                subtitle = "$annualYear 年度账单回顾 · 本地洞察 + 可选 AI",
                onClick = onOpenAnnual,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.Insights,
                title = "本月洞察",
                subtitle = "关键词、支出 TOP 与本地洞察",
                onClick = onOpenInsights,
            )
            MoreMenuDivider()
            MoreMenuRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "AI 深度分析",
                subtitle = if (aiEnabled) "已开启 · 可选，需自备 API Key" else "可选功能 · 默认关闭 · 需自备 API Key",
                onClick = onOpenAi,
            )
        }
    }

    // 账号操作：整页最后一个分组；游客模式只显示「登录 / 注册云端账号」一个入口，
    // 已登录才显示修改密码 / 退出登录 / 注销账号
    val accountBlock: @Composable () -> Unit = {
        MoreSectionLabel("账号操作")
        QzCard(contentPadding = PaddingValues(vertical = 2.dp)) {
            if (account == null) {
                MoreMenuRow(
                    icon = Icons.Rounded.PersonAdd,
                    title = "登录 / 注册云端账号",
                    subtitle = "当前离线使用 · 登录后自动同步账目到云端",
                    onClick = onOpenAccount,
                )
            } else {
                MoreMenuRow(
                    icon = Icons.Rounded.Lock,
                    title = "修改密码",
                    subtitle = "修改云端账号的登录密码",
                    onClick = onChangePassword,
                )
                MoreMenuDivider()
                MoreMenuRow(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    title = "退出登录",
                    subtitle = "本地账目保留，云端数据不会删除",
                    onClick = onLogout,
                )
                MoreMenuDivider()
                MoreMenuRow(
                    icon = Icons.Rounded.PersonRemove,
                    title = "注销账号",
                    subtitle = "删除云端数据并退出",
                    onClick = onDeleteAccount,
                    danger = true,
                )
            }
        }
    }

    // 免费云开发环境到期提醒：到期前 30 天内（含已到期）显示；写明需手动续费 6 个月、本地数据不受影响
    val expiryReminderBlock: @Composable () -> Unit = {
        val expiry = remember { EnvExpiry.info() }
        if (expiry != null && expiry.remind) {
            Spacer(Modifier.height(QzSpacing.CardGap))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (c.dark) c.surface else Color(0xFFFFF7E6))
                    .border(1.dp, Color(0x40E6A23C), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFB25E09),
                    modifier = Modifier.padding(top = 1.dp).size(15.dp),
                )
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (expiry.expired) "云开发免费环境已到期，请手动续费" else "云开发免费环境即将到期，记得手动续费",
                        color = if (c.dark) Color(0xFFFFC46B) else Color(0xFF8A4B06),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        expiry.summary,
                        color = if (c.dark) Color(0xFFE9C58F) else Color(0xFF8A5A1F),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                    Text(
                        "续费入口：腾讯云开发 CloudBase 控制台 → 套餐 / 续费（不会自动扣费）",
                        color = if (c.dark) c.ink3 else Color(0xFF8A5A1F).copy(alpha = 0.82f),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    )
                }
            }
        }
    }

    // 底部一行隐私说明小字（原有隐私页与版本号入口保留）
    val privacyFooterBlock: @Composable () -> Unit = {
        Spacer(Modifier.height(QzSpacing.CardGap))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .hapticClick(onClick = onOpenPrivacy)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    account != null -> "账目会同步到你自己的腾讯云开发空间，密码不存本机。点此查看隐私说明"
                    aiEnabled -> "未登录时账目只保存在这台设备上；点 AI 分析时才会把月度汇总发给你配置的服务商。点此查看隐私说明"
                    else -> "未登录时账目只保存在这台设备上，不会上传。点此查看隐私说明"
                },
                color = c.ink3,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "青账 · 原生 Android 版 ${BuildConfig.VERSION_NAME}",
            color = c.ink3.copy(alpha = 0.65f),
            fontSize = 10.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
        )
    }

    LazyColumn(state = rememberDockListState(), modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = QzSpacing.DockListBottom)) {
        item {
            QzTabTitle("我的", modifier = Modifier.padding(bottom = if (wide) QzSpacing.Tight else 12.dp))
        }
        if (!wide) {
            // 手机竖屏单栏：左栏 → 右栏 → 账号操作（最后一个分组）→ 页脚
            item(key = "left") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { leftColumn() }
            }
            item(key = "right") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { rightColumn() }
            }
            item(key = "account") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { accountBlock() }
            }
            item(key = "foot") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                    expiryReminderBlock()
                    privacyFooterBlock()
                }
            }
        } else {
            // 平板横屏双栏：左 · 个人卡 / 外观 / 触感 / 通知与数据 / 应用更新；右 · 记账工具 / 回顾与洞察；
            // 两栏下方整宽放「账号操作」作为最后一个分组，再放页脚
            item(key = "wide-cols") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page),
                    horizontalArrangement = Arrangement.spacedBy(QzSpacing.CardGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(1f)) {
                        leftColumn()
                    }
                    Column(Modifier.weight(1f)) {
                        rightColumn()
                    }
                }
            }
            item(key = "wide-account") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) { accountBlock() }
            }
            item(key = "wide-foot") {
                Column(Modifier.padding(horizontal = QzSpacing.Page)) {
                    expiryReminderBlock()
                    privacyFooterBlock()
                }
            }
        }
    }
}

@Composable
private fun MoreSectionLabel(text: String, first: Boolean = false) {
    SectionLabel(text, top = if (first) 0.dp else QzSpacing.CardGap)
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(
            value,
            color = c.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(label, color = c.ink3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 「我的」页专用紧凑菜单行：不影响其他页面沿用全局 MenuRow */
@Composable
private fun MoreMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: Color? = null,
    badge: String? = null,
    danger: Boolean = false,
) {
    val c = Qz.colors
    val titleColor = if (danger) c.danger.copy(alpha = 0.82f) else c.ink
    val subColor = if (danger) c.danger.copy(alpha = 0.58f) else c.ink3
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClick(onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (danger) c.danger.copy(alpha = 0.10f) else c.tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tint ?: if (danger) c.danger.copy(alpha = 0.82f) else c.tileInk,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = titleColor,
                    fontSize = 13.5.sp,
                    fontWeight = if (danger) FontWeight.Medium else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    Spacer(Modifier.width(5.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(c.lime)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(badge, color = if (c.dark) c.limeInk else Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                subtitle,
                color = subColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = if (danger) c.danger.copy(alpha = 0.45f) else c.ink3,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun MoreSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: (() -> Unit)? = null,
) {
    val c = Qz.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .hapticClick(enabled = onClick != null, onClick = onClick ?: {})
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(c.tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.tileInk, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = c.ink3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        QzSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MoreMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 14.dp)
            .height(1.dp)
            .background(Qz.colors.line.copy(alpha = 0.55f)),
    )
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
                        Text(badge, color = if (c.dark) c.limeInk else Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
