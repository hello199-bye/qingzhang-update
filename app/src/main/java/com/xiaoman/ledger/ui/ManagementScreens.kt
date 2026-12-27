package com.xiaoman.ledger.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Meta
import com.xiaoman.ledger.domain.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun toast(context: Context, message: String, long: Boolean = false) {
    Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

@Composable
fun FormDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String = "保存",
    confirmEnabled: Boolean = true,
    titleModifier: Modifier = Modifier,
    blackConfirm: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    RegisterSheetBackdrop()
    val c = Qz.colors
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    // 关闭时先播退场动画再真正 dismiss（取消按钮 / 系统返回键）
    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        visible = false
        scope.launch {
            delay(150)
            onDismiss()
        }
    }
    // 与 QzPageSheet 一致：edge-to-edge 居中卡片 + 键盘避让（imePadding）+ 内容可滚动 + 弹出/收起动效
    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(QzMotion.MicroMs)) +
                    scaleIn(tween(QzMotion.PageMs, easing = QzMotion.EaseEmphasized), initialScale = 0.94f),
                exit = fadeOut(tween(140)) +
                    scaleOut(tween(170, easing = QzMotion.EaseStandard), targetScale = 0.96f),
            ) {
                Column(
                    Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .then(
                            if (LocalWideLayout.current && !c.dark) {
                                Modifier.shadow(28.dp, RoundedCornerShape(28.dp), clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x33000000))
                            } else Modifier,
                        )
                        .clip(RoundedCornerShape(28.dp))
                        .background(Qz.sheetBg)
                        .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(28.dp)))
                        .padding(22.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(title, color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = titleModifier)
                    Spacer(Modifier.height(14.dp))
                    content()
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { close() }) { Text("取消", color = c.ink2) }
                        Spacer(Modifier.weight(1f))
                        LimePillButton(
                            text = confirmText,
                            onClick = onConfirm,
                            modifier = Modifier.width(120.dp),
                            height = 44.dp,
                            bg = if (blackConfirm) {
                                if (confirmEnabled) AppleStyle.pillBg(c.dark) else AppleStyle.pillBg(c.dark).copy(alpha = 0.4f)
                            } else {
                                if (confirmEnabled) c.lime else c.lime.copy(alpha = 0.4f)
                            },
                            fg = if (blackConfirm) AppleStyle.pillFg(c.dark) else c.limeInk,
                        )
                    }
                }
            }
            // 成功打勾 / 失败抖动反馈：渲染在对话框窗口内，盖在对话框之上
            MotionFeedbackHost(LocalMotionFeedback.current, Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun PageContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .qzAmbient()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) { content() }
}

// ======================= 账户管理 =======================

@Composable
fun AccountsScreen(
    data: LedgerData,
    onBack: () -> Unit,
    onSave: (Account) -> Unit,
    onDelete: (String) -> Boolean,
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
    onReorder: (List<String>) -> Unit = {},
) {
    val c = Qz.colors
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    val reorder = rememberReorderDrag()
    val balances = remember(data) { LedgerMath.accountBalances(data) }
    val net = remember(data) { LedgerMath.netWorth(data) }
    // 共享元素：账户行（图标 / 名称 / 余额）过渡到编辑弹层
    val hero = LocalSharedHero.current
    LaunchedEffect(adding, editing) {
        if (!adding && editing == null) {
            delay(320)
            hero.clear()
        }
    }

    val addButton: @Composable () -> Unit = {
        CircleIconButton(
            icon = Icons.Rounded.Add,
            contentDescription = "添加账户",
            onClick = { hero.clear(); adding = true },
            size = 40.dp,
            iconSize = 22.dp,
            bg = c.chipBg,
            border = true,
        )
    }
    val content: @Composable ColumnScope.() -> Unit = {
        if (inSheet) {
            SheetCloseHeader(
                title = "账户管理",
                subtitle = "管理现金、银行卡与信用账户",
                onClose = onBack,
                trailing = { addButton() },
            )
        } else {
            BackHeader("账户", onBack, trailing = { addButton() })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 26.dp))
                    .then(
                        if (c.dark) Modifier.background(c.surface)
                        else Modifier.background(Brush.linearGradient(listOf(Color(0xFF2A2B22), Color(0xFF15160F)))),
                    ),
            ) {
                if (!c.dark) HeroDecor()
                Column(Modifier.padding(20.dp)) {
                    Text("净资产", color = if (c.dark) c.ink3 else Color(0xFFC6C9BA), fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    HeroMoney(cents = net.net, color = Color.White, fontSize = 30)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("总资产", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 12.sp)
                            Text("¥" + Money.formatCents(net.assets), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("总负债", color = if (c.dark) c.ink3 else QzFixed.HeroMuted, fontSize = 12.sp)
                            Text("¥" + Money.formatCents(net.liabilities), color = Color(0xFFFF9B8C), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Text(
                "全部账户 · ${data.accounts.size} 个",
                color = c.ink3,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 18.dp, bottom = 10.dp, start = 4.dp),
            )
            if (balances.isNotEmpty()) {
                QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    balances.forEachIndexed { index, item ->
                        val meta = Meta.ACCOUNT_KINDS.find { it.id == item.account.kind }
                        // 共享元素锚点：只存节点坐标引用，滚动时不写 Rect 状态触发重组
                        val anchors = remember(item.account.id) { HeroAnchors() }
                        var menu by remember(item.account.id) { mutableStateOf(false) }
                        fun openEditor() {
                            hero.capture(anchors.read())
                            editing = item.account
                        }
                        fun deleteThis() {
                            if (onDelete(item.account.id)) {
                                editing = null
                                toast(context, "账户已删除")
                            } else {
                                toast(context, "该账户还有账单或定期账单，无法删除")
                            }
                        }
                        key(item.account.id) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .reorderItem(
                                            state = reorder,
                                            id = item.account.id,
                                            index = index,
                                            count = balances.size,
                                            rowHeight = 68.dp,
                                            onMove = { from, to ->
                                                val ids = balances.map { it.account.id }.toMutableList()
                                                if (from in ids.indices && to in ids.indices) {
                                                    val moved = ids.removeAt(from)
                                                    ids.add(to, moved)
                                                    onReorder(ids)
                                                }
                                            },
                                            onMenu = { menu = true },
                                            onClick = { openEditor() },
                                        )
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MonogramBadge(
                                        label = item.account.name,
                                        modifier = Modifier.heroAnchor(anchors.icon),
                                        size = 42.dp,
                                        fontSize = 17,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            item.account.name,
                                            color = c.ink,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.heroAnchor(anchors.name),
                                        )
                                        Text(
                                            (meta?.label ?: "其他") + " · 初始 ¥" + Money.formatCents(item.account.initialBalance).removeSuffix(".00"),
                                            color = c.ink3,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            Money.formatMoney(item.balance),
                                            color = if (item.balance < 0) c.danger else c.ink,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.heroAnchor(anchors.amount),
                                        )
                                        Text("余额", color = c.ink3, fontSize = 11.sp)
                                    }
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.sheet) {
                                    DropdownMenuItem(
                                        text = { Text("编辑", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp)) },
                                        onClick = { menu = false; openEditor() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("删除", color = c.danger, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp)) },
                                        onClick = { menu = false; deleteThis() },
                                    )
                                }
                            }
                        }
                        if (index != balances.lastIndex) MenuDivider()
                    }
                }
            } else {
                EmptyHint(emoji = "👛", title = "还没有账户", hint = "点右上角 + 添加一个账户。")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (inSheet) {
        Column(Modifier.fillMaxSize().navigationBarsPadding(), content = content)
    } else {
        PageContainer(modifier, content = content)
    }

    val target = editing
    if (adding || target != null) {
        AccountEditorDialog(
            existing = target,
            canDelete = target != null,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { account ->
                onSave(account)
                adding = false
                editing = null
                toast(context, "已保存")
            },
            onDelete = {
                if (target != null) {
                    if (onDelete(target.id)) {
                        editing = null
                        toast(context, "账户已删除")
                    } else {
                        toast(context, "该账户还有账单或定期账单，无法删除")
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountEditorDialog(
    existing: Account?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (Account) -> Unit,
    onDelete: () -> Unit,
) {
    val c = Qz.colors
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: "cash") }
    var balanceText by remember {
        mutableStateOf(existing?.let { Money.centsToInput(it.initialBalance) } ?: "")
    }
    val cents = if (balanceText.isBlank() || balanceText == "-") 0L else Money.parseAmountToCents(balanceText) ?: 0L
    // 共享元素：名称 → 弹层标题、图标 → 名称输入框、余额 → 初始余额输入框
    val hero = LocalSharedHero.current

    FormDialog(
        title = if (existing == null) "添加账户" else "编辑账户",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = name.trim().isNotEmpty(),
        titleModifier = Modifier.sharedHeroEnter(hero, true) { it.name },
        onConfirm = {
            onSave(
                Account(
                    id = existing?.id ?: Ids.new("acc"),
                    name = name.trim().take(14),
                    kind = kind,
                    initialBalance = cents,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                ),
            )
        },
    ) {
        QzTextField(
            value = name,
            onValueChange = { name = it.take(14) },
            placeholder = "账户名称，如 工资卡",
            modifier = Modifier.sharedHeroEnter(hero, true) { it.icon }.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(12.dp))
        Text("账户类型", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Meta.ACCOUNT_KINDS.forEach { meta ->
                SelectChip(text = meta.label, icon = UiIcons.accountKind(meta.id), selected = kind == meta.id, onClick = { kind = meta.id })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("初始余额（支持负数，如信用卡欠款）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        QzTextField(
            value = balanceText,
            onValueChange = { raw ->
                val cleaned = Money.normalizeAmountText(raw)
                balanceText = if (raw.trimStart().startsWith("-")) "-$cleaned" else cleaned
            },
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.sharedHeroEnter(hero, true) { it.amount }.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        if (canDelete) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) {
                Text("删除这个账户", color = c.danger, fontSize = 13.sp)
            }
        }
    }
}

// ======================= 预算管理 =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetsScreen(
    data: LedgerData,
    onBack: () -> Unit,
    onSetBudget: (String, Long) -> Unit,
    onToggleRecurring: (String) -> Unit = {},
    onOpenRecurring: () -> Unit = {},
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
) {
    val c = Qz.colors
    val context = LocalContext.current
    val wide = LocalWideLayout.current
    val currentMonth = Dates.currentMonth()
    var month by rememberSaveable { mutableStateOf(currentMonth) }
    val overview = remember(data, month) { LedgerMath.budgetOverview(data, month) }
    var dialogTarget by remember { mutableStateOf<String?>(null) }
    val categoriesById = remember(data.categories) { data.categories.associateBy { it.id } }
    val accountsById = remember(data.accounts) { data.accounts.associateBy { it.id } }

    val editButton: @Composable () -> Unit = {
        CircleIconButton(
            icon = Icons.Rounded.Edit,
            contentDescription = "设置总预算",
            onClick = { dialogTarget = "total" },
            size = 40.dp,
            iconSize = 19.dp,
            bg = c.chipBg,
            border = true,
        )
    }
    val content: @Composable ColumnScope.() -> Unit = {
        if (inSheet) {
            SheetCloseHeader(
                title = "预算管理",
                subtitle = "设定总预算与分类预算，掌握每月花销",
                onClose = onBack,
                trailing = { editButton() },
            )
        } else {
            BackHeader("预算", onBack, trailing = { editButton() })
        }
        if (wide) {
            BudgetsWidePane(
                month = month,
                currentMonth = currentMonth,
                onMonthChange = { month = it },
                overview = overview,
                data = data,
                categoriesById = categoriesById,
                accountsById = accountsById,
                onEditTotal = { dialogTarget = "total" },
                onEditCategory = { dialogTarget = it },
                onAddCategory = { dialogTarget = "new" },
                onAdjust = { dialogTarget = "adjust" },
                onOpenRecurring = onOpenRecurring,
                onToggleRecurring = onToggleRecurring,
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
                // 月份切换
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
                        Text("${month.substring(5, 7).toInt()}月", color = c.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Text(month.substring(0, 4), color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    CircleIconButton(
                        icon = Icons.Rounded.ChevronLeft,
                        contentDescription = "上个月",
                        onClick = { month = Dates.addMonths(month, -1) },
                        size = 38.dp,
                        iconSize = 18.dp,
                        bg = c.chipBg,
                        border = true,
                    )
                    Spacer(Modifier.width(10.dp))
                    CircleIconButton(
                        icon = Icons.Rounded.ChevronRight,
                        contentDescription = "下个月",
                        onClick = { if (month < currentMonth) month = Dates.addMonths(month, 1) },
                        size = 38.dp,
                        iconSize = 18.dp,
                        bg = c.chipBg,
                        tint = if (month < currentMonth) c.ink else c.ink3.copy(alpha = 0.35f),
                        border = true,
                    )
                }
                Spacer(Modifier.height(14.dp))

                // 总预算玻璃卡 + 圆环进度
                QzCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (month == currentMonth) "本月总预算" else "${Dates.monthShortLabel(month)}总预算",
                                color = c.ink3,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(4.dp))
                            if (overview.hasTotal) {
                                HeroMoney(cents = overview.totalBudget, color = c.ink, fontSize = 30)
                            } else {
                                Text("未设置", color = c.ink3, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f)) {
                                    Text("已用", color = c.ink3, fontSize = 11.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text("¥" + Money.formatCents(overview.spentTotal), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Column(Modifier.weight(1f)) {
                                    val over = overview.hasTotal && overview.ratio > 1f
                                    Text(if (over) "已超" else "剩余", color = c.ink3, fontSize = 11.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "¥" + Money.formatCents(if (over) overview.spentTotal - overview.totalBudget else overview.remaining.coerceAtLeast(0)),
                                        color = if (over) c.danger else (if (c.dark) c.lime else c.limeDeep),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        BudgetRing(ratio = overview.ratio, over = overview.hasTotal && overview.ratio > 1f)
                    }
                }

                // 分类预算
                Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("分类预算", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        if (overview.rows.isEmpty()) "＋ 新增" else "调整",
                        color = if (c.dark) c.lime else c.limeDeep,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick { dialogTarget = if (overview.rows.isEmpty()) "new" else "adjust" }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                if (overview.rows.isEmpty()) {
                    QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        EmptyHint(
                            emoji = "🎯",
                            title = "还没有分类预算",
                            hint = "给餐饮、交通这些常花的分类定个上限，超支一眼就能看到。",
                            actionLabel = "添加分类预算",
                            onAction = { dialogTarget = "new" },
                        )
                    }
                } else {
                    QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        overview.rows.forEachIndexed { index, row ->
                            val over = row.spent > row.budget
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .hapticClick { dialogTarget = row.categoryId }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MonogramBadge(label = row.name, size = 36.dp, fontSize = 15)
                                    Spacer(Modifier.width(10.dp))
                                    Text(row.name, color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(
                                        "¥${Money.formatCents(row.spent).removeSuffix(".00")} / ¥${Money.formatCents(row.budget).removeSuffix(".00")}",
                                        color = if (over) c.danger else c.ink2,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        Money.percent(row.ratio),
                                        color = if (over) c.danger else c.ink3,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.width(36.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                    )
                                }
                                Spacer(Modifier.height(9.dp))
                                Box(Modifier.fillMaxWidth().padding(start = 46.dp)) {
                                    BudgetProgress(ratio = row.ratio, over = over, height = 5.dp)
                                }
                            }
                            if (index != overview.rows.lastIndex) MenuDivider()
                        }
                    }
                }

                // 定期账单（原版预算页内的联动区）
                if (data.recurring.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("定期账单", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            "＋ 新增",
                            color = if (c.dark) c.lime else c.limeDeep,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick { onOpenRecurring() }.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        data.recurring.forEachIndexed { index, rule ->
                            val category = categoriesById[rule.categoryId]
                            val freq = when (rule.frequency) {
                                "daily" -> "每天"
                                "weekly" -> "每周"
                                "quarterly" -> "每季"
                                "yearly" -> "每年"
                                else -> "每月"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MonogramBadge(label = category?.name ?: rule.name.ifBlank { "定" }, size = 36.dp, fontSize = 15)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(rule.name.ifBlank { category?.name ?: "定期账单" }, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(
                                        "$freq · 下次 ${Dates.shortDate(rule.nextDate)}" + (accountsById[rule.accountId]?.let { " · ${it.name}" } ?: ""),
                                        color = c.ink3,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    (if (rule.type == "income") "+" else "−") + "¥" + Money.formatCents(rule.amount).removeSuffix(".00"),
                                    color = if (rule.type == "income") c.income else c.ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                                QzSwitch(checked = rule.active, onCheckedChange = { onToggleRecurring(rule.id) })
                            }
                            if (index != data.recurring.lastIndex) MenuDivider()
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (inSheet) {
        Column(Modifier.fillMaxSize().navigationBarsPadding(), content = content)
    } else {
        PageContainer(modifier, content = content)
    }

    val target = dialogTarget
    if (target != null) {
        if (target == "adjust") {
            // 调整：列出已有分类预算逐个编辑 + 新增入口
            val options = overview.rows.map { it.categoryId } + "new"
            FormDialog(
                title = "调整分类预算",
                onDismiss = { dialogTarget = null },
                onConfirm = { dialogTarget = null },
                confirmText = "完成",
                confirmEnabled = true,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    overview.rows.forEach { row ->
                        SelectChip(
                            text = "${row.name} ¥${Money.formatCents(row.budget).removeSuffix(".00")}",
                            selected = false,
                            onClick = { dialogTarget = row.categoryId },
                        )
                    }
                    SelectChip("＋ 新增预算", selected = false, onClick = { dialogTarget = "new" })
                }
                if (options.isEmpty()) Spacer(Modifier.height(1.dp))
            }
        } else {
            BudgetEditorDialog(
                target = target,
                data = data,
                currentAmount = when (target) {
                    "total" -> data.budgets.find { it.categoryId == "total" }?.amount ?: 0L
                    "new" -> 0L
                    else -> data.budgets.find { it.categoryId == target }?.amount ?: 0L
                },
                onDismiss = { dialogTarget = null },
                onSave = { categoryId, amount ->
                    onSetBudget(categoryId, amount)
                    dialogTarget = null
                    toast(context, if (amount > 0) "预算已保存" else "预算已移除")
                },
            )
        }
    }
}

/** 平板端预算窗口：左栏固定（月份 + 总预算圆环主卡 + 概览），右栏独立滚动（分类预算 + 定期账单列表） */
@Composable
private fun BudgetsWidePane(
    month: String,
    currentMonth: String,
    onMonthChange: (String) -> Unit,
    overview: LedgerMath.BudgetOverview,
    data: LedgerData,
    categoriesById: Map<String, Category>,
    accountsById: Map<String, Account>,
    onEditTotal: () -> Unit,
    onEditCategory: (String) -> Unit,
    onAddCategory: () -> Unit,
    onAdjust: () -> Unit,
    onOpenRecurring: () -> Unit,
    onToggleRecurring: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    val limeAction = if (c.dark) c.lime else c.limeDeep
    val totalOver = overview.hasTotal && overview.ratio > 1f
    val overCount = overview.rows.count { it.spent > it.budget }
    val activeRecurring = data.recurring.count { it.active }
    WideFixedScrollPane(
        modifier = modifier.fillMaxWidth().padding(horizontal = QzSpacing.Page),
        fixedWeight = 0.84f,
        scrollWeight = 1.16f,
        spacing = 16.dp,
        fixed = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
                        Text("${month.substring(5, 7).toInt()}月", color = c.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Text(month.substring(0, 4), color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    CircleIconButton(
                        icon = Icons.Rounded.ChevronLeft,
                        contentDescription = "上个月",
                        onClick = { onMonthChange(Dates.addMonths(month, -1)) },
                        size = 36.dp,
                        iconSize = 17.dp,
                        bg = c.chipBg,
                        border = true,
                    )
                    Spacer(Modifier.width(8.dp))
                    CircleIconButton(
                        icon = Icons.Rounded.ChevronRight,
                        contentDescription = "下个月",
                        onClick = { if (month < currentMonth) onMonthChange(Dates.addMonths(month, 1)) },
                        size = 36.dp,
                        iconSize = 17.dp,
                        bg = c.chipBg,
                        tint = if (month < currentMonth) c.ink else c.ink3.copy(alpha = 0.35f),
                        border = true,
                    )
                }
                Spacer(Modifier.height(12.dp))

                // 总预算主卡：金额 + 大圆环 + 已用 / 剩余
                QzCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (month == currentMonth) "本月总预算" else "${Dates.monthShortLabel(month)}总预算",
                                color = c.ink3,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(3.dp))
                            if (overview.hasTotal) {
                                HeroMoney(cents = overview.totalBudget, color = c.ink, fontSize = 30)
                            } else {
                                Text("未设置", color = c.ink3, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (overview.hasTotal) {
                            Text(
                                "修改",
                                color = limeAction,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick { onEditTotal() }.padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (overview.hasTotal) {
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BudgetRing(ratio = overview.ratio, over = totalOver, size = 138.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BudgetStatTile(
                                label = "已用",
                                value = "¥" + Money.formatCents(overview.spentTotal),
                                valueColor = c.ink,
                                modifier = Modifier.weight(1f),
                            )
                            BudgetStatTile(
                                label = if (totalOver) "已超" else "剩余",
                                value = "¥" + Money.formatCents(if (totalOver) overview.spentTotal - overview.totalBudget else overview.remaining.coerceAtLeast(0)),
                                valueColor = if (totalOver) c.danger else limeAction,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "设定每月总预算后，可在这里查看整体花销进度与剩余。",
                            color = c.ink3,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        LimePillButton(text = "设置总预算", onClick = onEditTotal, modifier = Modifier.fillMaxWidth(), height = 44.dp)
                    }
                }
                Spacer(Modifier.height(12.dp))

                // 概览：分类预算 / 定期账单 状态
                QzCard(shape = RoundedCornerShape(22.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BudgetGlanceCell(
                            label = "分类预算",
                            count = overview.rows.size,
                            caption = when {
                                overview.rows.isEmpty() -> "还没有设置"
                                overCount > 0 -> "$overCount 项超支"
                                else -> "全部在预算内"
                            },
                            captionColor = if (overCount > 0) c.danger else c.ink3,
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(44.dp).background(c.line.copy(alpha = 0.8f)))
                        BudgetGlanceCell(
                            label = "定期账单",
                            count = data.recurring.size,
                            caption = when {
                                data.recurring.isEmpty() -> "还没有设置"
                                activeRecurring == data.recurring.size -> "全部自动记账"
                                activeRecurring == 0 -> "已全部暂停"
                                else -> "$activeRecurring 项自动记账"
                            },
                            captionColor = c.ink3,
                            modifier = Modifier.weight(1f).padding(start = 16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        },
        scroll = {
            Spacer(Modifier.height(4.dp))
            // 分类预算
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("分类预算", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (overview.rows.isEmpty()) "按分类控制花销" else "${overview.rows.size} 项",
                    color = c.ink3,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (overview.rows.isEmpty()) "＋ 新增" else "调整",
                    color = limeAction,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick { if (overview.rows.isEmpty()) onAddCategory() else onAdjust() }.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            if (overview.rows.isEmpty()) {
                QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    EmptyHint(
                        emoji = "🎯",
                        title = "还没有分类预算",
                        hint = "给餐饮、交通这些常花的分类定个上限，超支一眼就能看到。",
                        actionLabel = "添加分类预算",
                        onAction = onAddCategory,
                    )
                }
            } else {
                overview.rows.forEach { row ->
                    val over = row.spent > row.budget
                    QzCard(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.padding(bottom = 9.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                        onClick = { onEditCategory(row.categoryId) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MonogramBadge(label = row.name, size = 40.dp, fontSize = 16)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(row.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                                    Text(
                                        "¥${Money.formatCents(row.spent).removeSuffix(".00")}",
                                        color = if (over) c.danger else c.ink,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        " / ¥${Money.formatCents(row.budget).removeSuffix(".00")}",
                                        color = c.ink3,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        Money.percent(row.ratio),
                                        color = if (over) c.danger else c.ink2,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(42.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                BudgetProgress(ratio = row.ratio, over = over, height = 5.dp)
                            }
                        }
                    }
                }
            }

            // 定期账单（与手机端一致：仅有规则时展示）
            if (data.recurring.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("定期账单", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text("${data.recurring.size} 项", color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(
                        "＋ 新增",
                        color = limeAction,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).hapticClick { onOpenRecurring() }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                data.recurring.forEach { rule ->
                    val category = categoriesById[rule.categoryId]
                    val freq = when (rule.frequency) {
                        "daily" -> "每天"
                        "weekly" -> "每周"
                        "quarterly" -> "每季"
                        "yearly" -> "每年"
                        else -> "每月"
                    }
                    QzCard(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.padding(bottom = 9.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MonogramBadge(label = category?.name ?: rule.name.ifBlank { "定" }, size = 38.dp, fontSize = 15)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rule.name.ifBlank { category?.name ?: "定期账单" }, color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "$freq · 下次 ${Dates.shortDate(rule.nextDate)}" + (accountsById[rule.accountId]?.let { " · ${it.name}" } ?: ""),
                                    color = c.ink3,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                (if (rule.type == "income") "+" else "−") + "¥" + Money.formatCents(rule.amount).removeSuffix(".00"),
                                color = if (rule.type == "income") c.income else c.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                            )
                            QzSwitch(checked = rule.active, onCheckedChange = { onToggleRecurring(rule.id) })
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        },
    )
}

@Composable
private fun BudgetStatTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (c.dark) c.surface2 else c.inset)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, color = c.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun BudgetGlanceCell(label: String, count: Int, caption: String, captionColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(modifier) {
        Text(label, color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$count", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(3.dp))
            Text("项", color = c.ink3, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 2.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(caption, color = captionColor, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun BudgetRing(ratio: Float, over: Boolean, size: androidx.compose.ui.unit.Dp = 112.dp) {
    val c = Qz.colors
    val clamped = ratio.coerceIn(0f, 1f)
    // 环形进度：首次进入从 0 扫入，预算变化时用 animateFloatAsState 平滑跟随（绘制块内读值，只重绘）
    val grow = rememberGrowFraction(clamped)
    // 正常 → 接近上限（>=80%）→ 超支：绿 → 黄 → 红平滑过渡
    val ringColor by animateColorAsState(
        targetValue = when {
            ratio > 1f -> c.danger
            ratio >= 0.8f -> if (c.dark) Color(0xFFF2C14E) else Color(0xFFE9A23B)
            else -> c.limeStrong
        },
        animationSpec = tween<Color>(360, easing = QzMotion.EaseStandard),
        label = "budget-ring-color",
    )
    val pulse = remember { Animatable(0f) }
    val overHaptic = rememberQzHaptic()
    var wasOver by remember { mutableStateOf(over) }
    LaunchedEffect(over) {
        if (over && !wasOver) {
            overHaptic(QzHaptic.Warning)
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(640, easing = QzMotion.EaseEmphasized))
        }
        wasOver = over
    }
    Box(
        Modifier.size(size).graphicsLayer {
            val p = pulse.value
            val s = 1f + 0.045f * p
            scaleX = s
            scaleY = s
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = c.line.copy(alpha = 0.85f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke),
            )
            val frac = grow.value.coerceIn(0f, 1f)
            if (frac > 0.004f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * frac,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                Money.percent(ratio),
                color = if (over) c.danger else c.ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            Text("已用", color = c.ink3, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetEditorDialog(
    target: String,
    data: LedgerData,
    currentAmount: Long,
    onDismiss: () -> Unit,
    onSave: (String, Long) -> Unit,
) {
    val c = Qz.colors
    val existingCategories = data.budgets.map { it.categoryId }.toSet()
    val expenseCategories = data.categories.filter { it.type == "expense" }
    var selectedCategory by remember {
        mutableStateOf(
            when (target) {
                "total" -> "total"
                "new" -> expenseCategories.firstOrNull { it.id !in existingCategories }?.id ?: expenseCategories.firstOrNull()?.id ?: ""
                else -> target
            },
        )
    }
    var amountText by remember { mutableStateOf(if (currentAmount > 0) Money.centsToInput(currentAmount) else "") }
    val cents = Money.parseAmountToCents(amountText) ?: 0L

    FormDialog(
        title = when (target) {
            "total" -> "本月总预算"
            "new" -> "添加分类预算"
            else -> "编辑分类预算"
        },
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = cents > 0 && selectedCategory.isNotBlank(),
        onConfirm = { onSave(selectedCategory, cents) },
    ) {
        if (target == "new") {
            Text("选择分类", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                expenseCategories.forEach { category ->
                    SelectChip(
                        text = "${category.emoji} ${category.name}",
                        selected = selectedCategory == category.id,
                        onClick = { selectedCategory = category.id },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Text("预算金额（元）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        // 金额输入框：灰色占位符 0.00 与光标留出正常间距，避免光标压在 0 上；金额须大于 0 才能保存
        BasicTextField(
            value = amountText,
            onValueChange = { amountText = Money.normalizeAmountText(it) },
            modifier = Modifier
                .fillMaxWidth()
                .height(QzSpacing.fieldHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(c.inset)
                .border(1.dp, c.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.ink),
            cursorBrush = SolidColor(c.limeStrong),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (amountText.isEmpty()) {
                        Text(
                            "0.00",
                            color = c.ink3,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    inner()
                }
            },
        )
        if (amountText.isNotEmpty() && cents <= 0L) {
            Spacer(Modifier.height(6.dp))
            Text("请输入大于 0 的金额", color = c.danger, fontSize = 12.sp)
        }
        if (currentAmount > 0 && target != "new") {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { onSave(target, 0L) }, contentPadding = PaddingValues(0.dp)) {
                Text("移除这项预算", color = c.danger, fontSize = 13.sp)
            }
        }
    }
}

// ======================= 分类管理 =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(
    data: LedgerData,
    onBack: () -> Unit,
    onSave: (Category) -> Unit,
    onDelete: (String) -> Boolean,
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
    onReorder: (List<String>) -> Unit = {},
) {
    val c = Qz.colors
    val context = LocalContext.current
    val wide = LocalWideLayout.current
    var tab by rememberSaveable { mutableStateOf("expense") }
    var editing by remember { mutableStateOf<Category?>(null) }
    var addingType by remember { mutableStateOf<String?>(null) }
    val reorder = rememberReorderDrag()
    val reorderExpense = rememberReorderDrag()
    val reorderIncome = rememberReorderDrag()
    val list = data.categories.filter { it.type == tab }
    fun deleteCat(cat: Category) {
        if (onDelete(cat.id)) {
            editing = null
            toast(context, "分类已删除")
        } else {
            toast(context, "该分类还有账单或预算在用，无法删除")
        }
    }
    val txCounts = remember(data.transactions) {
        val map = HashMap<String, Int>()
        for (tx in data.transactions) {
            val splits = tx.splits
            if (splits != null && splits.size > 1) {
                splits.forEach { s -> map[s.categoryId] = (map[s.categoryId] ?: 0) + 1 }
            } else {
                tx.categoryId?.let { map[it] = (map[it] ?: 0) + 1 }
            }
        }
        map
    }
    val recurringCounts = remember(data.recurring) {
        val map = HashMap<String, Int>()
        data.recurring.forEach { r -> map[r.categoryId] = (map[r.categoryId] ?: 0) + 1 }
        map
    }
    // 平板两列视图：每列右侧显示该分类累计金额（支出按退款报销冲减后净额）
    val categoryAmounts = remember(data.transactions, data.categories, data.adjustments) {
        val map = HashMap<String, Long>()
        LedgerMath.categoryBreakdown(data.transactions, data.categories, "expense", data.adjustments)
            .forEach { map[it.categoryId] = it.amount }
        LedgerMath.categoryBreakdown(data.transactions, data.categories, "income", data.adjustments)
            .forEach { map[it.categoryId] = it.amount }
        map
    }

    val addButton: @Composable () -> Unit = {
        CircleIconButton(
            icon = Icons.Rounded.Add,
            contentDescription = "添加分类",
            onClick = { addingType = tab },
            size = 40.dp,
            iconSize = 22.dp,
            bg = c.chipBg,
            border = true,
        )
    }
    val content: @Composable ColumnScope.() -> Unit = {
        if (inSheet) {
            SheetCloseHeader(
                title = "分类管理",
                subtitle = "管理支出与收入分类的图标、名称和颜色",
                onClose = onBack,
                trailing = if (wide) null else {
                    { addButton() }
                },
            )
        } else {
            BackHeader("分类", onBack) {
                if (!wide) addButton()
            }
        }
        if (wide) {
            // 平板端：两列并排（左支出 / 右收入），每列独立表头 + 新增 + 金额
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = QzSpacing.Page),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val expenseList = data.categories.filter { it.type == "expense" }
                val incomeList = data.categories.filter { it.type == "income" }
                CategoryColumn(
                    type = "expense",
                    title = "支出分类",
                    list = expenseList,
                    txCounts = txCounts,
                    recurringCounts = recurringCounts,
                    amounts = categoryAmounts,
                    reorder = reorderExpense,
                    onMoveIds = { onReorder(it) },
                    onDelete = { deleteCat(it) },
                    onAdd = { addingType = "expense" },
                    onEdit = { editing = it },
                    modifier = Modifier.weight(1f),
                )
                CategoryColumn(
                    type = "income",
                    title = "收入分类",
                    list = incomeList,
                    txCounts = txCounts,
                    recurringCounts = recurringCounts,
                    amounts = categoryAmounts,
                    reorder = reorderIncome,
                    onMoveIds = { onReorder(it) },
                    onDelete = { deleteCat(it) },
                    onAdd = { addingType = "income" },
                    onEdit = { editing = it },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
                Segmented(
                    options = listOf("expense" to "支出分类", "income" to "收入分类"),
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "共 ${list.size} 个分类",
                    color = c.ink3,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 14.dp, bottom = 10.dp, start = 4.dp),
                )
                if (list.isNotEmpty()) {
                    QzCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        list.forEachIndexed { index, category ->
                            val txCount = txCounts[category.id] ?: 0
                            val recCount = recurringCounts[category.id] ?: 0
                            var menu by remember(category.id) { mutableStateOf(false) }
                            key(category.id) {
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .reorderItem(
                                                state = reorder,
                                                id = category.id,
                                                index = index,
                                                count = list.size,
                                                rowHeight = 68.dp,
                                                onMove = { from, to ->
                                                    val ids = list.map { it.id }.toMutableList()
                                                    if (from in ids.indices && to in ids.indices) {
                                                        val moved = ids.removeAt(from)
                                                        ids.add(to, moved)
                                                        onReorder(ids)
                                                    }
                                                },
                                                onMenu = { menu = true },
                                                onClick = { editing = category },
                                            )
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CategoryGlyph(
                                            emoji = category.emoji,
                                            name = category.name,
                                            size = 44.dp,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(category.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "$txCount 笔流水" + if (recCount > 0) " · $recCount 个定期" else "",
                                                color = c.ink3,
                                                fontSize = 12.sp,
                                            )
                                        }
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.sheet) {
                                        DropdownMenuItem(
                                            text = { Text("编辑", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp)) },
                                            onClick = { menu = false; editing = category },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("删除", color = c.danger, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp)) },
                                            onClick = { menu = false; deleteCat(category) },
                                        )
                                    }
                                }
                            }
                            if (index != list.lastIndex) MenuDivider()
                        }
                    }
                } else {
                    EmptyHint(emoji = "🗂️", title = "还没有分类", hint = "点下面的按钮添加一个分类。")
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, c.line, RoundedCornerShape(16.dp))
                        .background(if (c.dark) Color.Transparent else Color(0x66FFFFFF))
                        .hapticClick { addingType = tab },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("添加${if (tab == "expense") "支出" else "收入"}分类", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (inSheet) {
        Column(Modifier.fillMaxSize().navigationBarsPadding(), content = content)
    } else {
        PageContainer(modifier, content = content)
    }

    val target = editing
    val addPreset = addingType
    if (addPreset != null || target != null) {
        CategoryEditorDialog(
            existing = target,
            presetType = addPreset ?: tab,
            onDismiss = {
                addingType = null
                editing = null
            },
            onSave = { category ->
                onSave(category)
                addingType = null
                editing = null
                toast(context, "已保存")
            },
            onDelete = {
                if (target != null) {
                    if (onDelete(target.id)) {
                        editing = null
                        toast(context, "分类已删除")
                    } else {
                        toast(context, "该分类还有账单或预算在用，无法删除")
                    }
                }
            },
        )
    }
}

/** 平板分类页单列：列头（名称 + 数量 + 新增）、分类卡（图标 / 名称 / 笔数 / 累计金额）、底部新增条 */
@Composable
private fun CategoryColumn(
    type: String,
    title: String,
    list: List<Category>,
    txCounts: Map<String, Int>,
    recurringCounts: Map<String, Int>,
    amounts: Map<String, Long>,
    reorder: ReorderDragState,
    onMoveIds: (List<String>) -> Unit,
    onDelete: (Category) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    Column(modifier.fillMaxHeight()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                "${list.size} 个",
                color = c.ink3,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            CircleIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "新增$title",
                onClick = onAdd,
                size = 34.dp,
                iconSize = 18.dp,
                bg = c.chipBg,
                border = true,
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (list.isNotEmpty()) {
                QzCard(shape = RoundedCornerShape(22.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    list.forEachIndexed { index, category ->
                        val txCount = txCounts[category.id] ?: 0
                        val recCount = recurringCounts[category.id] ?: 0
                        var menu by remember(category.id) { mutableStateOf(false) }
                        key(category.id) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .reorderItem(
                                            state = reorder,
                                            id = category.id,
                                            index = index,
                                            count = list.size,
                                            rowHeight = 62.dp,
                                            onMove = { from, to ->
                                                val ids = list.map { it.id }.toMutableList()
                                                if (from in ids.indices && to in ids.indices) {
                                                    val moved = ids.removeAt(from)
                                                    ids.add(to, moved)
                                                    onMoveIds(ids)
                                                }
                                            },
                                            onMenu = { menu = true },
                                            onClick = { onEdit(category) },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CategoryGlyph(emoji = category.emoji, name = category.name, size = 40.dp)
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            category.name,
                                            color = c.ink,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "$txCount 笔流水" + if (recCount > 0) " · $recCount 个定期" else "",
                                            color = c.ink3,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        "¥${Money.formatCents(amounts[category.id] ?: 0L)}",
                                        color = c.ink2,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = c.ink3,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.sheet) {
                                    DropdownMenuItem(
                                        text = { Text("编辑", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp)) },
                                        onClick = { menu = false; onEdit(category) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("删除", color = c.danger, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp)) },
                                        onClick = { menu = false; onDelete(category) },
                                    )
                                }
                            }
                        }
                        if (index != list.lastIndex) MenuDivider()
                    }
                }
            } else {
                EmptyHint(
                    emoji = if (type == "expense") "🧾" else "💰",
                    title = "还没有${if (type == "expense") "支出" else "收入"}分类",
                    hint = "添加后就能在记账、筛选和统计里选用。",
                    actionLabel = "添加分类",
                    onAction = onAdd,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, c.line, RoundedCornerShape(16.dp))
                    .background(if (c.dark) Color.Transparent else Color(0x66FFFFFF))
                    .hapticClick(onClick = onAdd),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = c.ink2, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("添加$title", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditorDialog(
    existing: Category?,
    presetType: String,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    onDelete: () -> Unit,
) {
    val c = Qz.colors
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var emoji by remember { mutableStateOf(existing?.emoji ?: "🧾") }
    var color by remember { mutableStateOf(existing?.color ?: "#F97316") }

    FormDialog(
        title = if (existing == null) "添加${if (presetType == "expense") "支出" else "收入"}分类" else "编辑分类",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = name.trim().isNotEmpty(),
        onConfirm = {
            onSave(
                Category(
                    id = existing?.id ?: Ids.new("cat"),
                    name = name.trim().take(10),
                    emoji = emoji,
                    type = existing?.type ?: presetType,
                    color = color,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                ),
            )
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryGlyph(
                emoji = emoji,
                name = name,
                size = 54.dp,
            )
            Spacer(Modifier.width(12.dp))
            QzTextField(
                value = name,
                onValueChange = { name = it.take(10) },
                placeholder = "分类名称",
                modifier = Modifier.weight(1f).border(1.dp, c.line, RoundedCornerShape(16.dp)),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("图标", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Meta.CATEGORY_EMOJIS.forEach { item ->
                CategoryGlyph(
                    emoji = item,
                    name = name,
                    size = 40.dp,
                    selected = emoji == item,
                    modifier = Modifier.hapticClick(enabled = false) { emoji = item },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("颜色", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Meta.CATEGORY_COLORS.forEach { hex ->
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(hex, Color(0xFF94A3B8)))
                        .then(if (hex.equals(color, true)) Modifier.border(2.5.dp, c.ink, CircleShape) else Modifier)
                        .hapticClick { color = hex },
                )
            }
        }
        if (existing != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) {
                Text("删除这个分类", color = c.danger, fontSize = 13.sp)
            }
        }
    }
}
