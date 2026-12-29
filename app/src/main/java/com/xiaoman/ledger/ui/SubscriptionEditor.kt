package com.xiaoman.ledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.AutoAwesome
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

internal val LEDGER_CATEGORY_PREFERENCES: Map<String, List<String>> = mapOf(
    "productivity" to listOf("学习", "其他"),
    "media" to listOf("娱乐", "其他"),
    "music" to listOf("娱乐", "其他"),
    "cloud" to listOf("通讯", "其他"),
    "software" to listOf("学习", "其他"),
    "game" to listOf("娱乐", "其他"),
    "other" to listOf("其他"),
)

internal val SUB_COLOR_SWATCH_KEYS = listOf("blue", "purple", "red", "orange", "green", "cyan")
internal val SUB_GRADIENT_SWATCH_KEYS = listOf(
    "grad-red-orange", "grad-blue-indigo", "grad-green-cyan", "grad-pink-purple", "grad-cyan-blue",
)
internal val SUB_STATUS_OPTIONS = listOf("auto" to "自动续费", "paused" to "已暂停", "ended" to "已结束")
internal val SUB_TIME_PATTERN = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
internal val SUB_GUIDE_LINES = listOf(
    "图标来自 App Store 搜索（需要联网），也可以直接用分类 emoji。",
    "开始时间按周期自动推算下次扣费日；暂停或结束后不再提醒。",
    "自动记账需要先有账户和支出分类，外币订阅暂不支持。",
)

internal fun defaultLedgerCategoryId(categoryId: String, categories: List<Category>): String {
    for (name in LEDGER_CATEGORY_PREFERENCES[categoryId].orEmpty()) {
        val hit = categories.find { it.name == name }
        if (hit != null) return hit.id
    }
    return categories.firstOrNull()?.id ?: ""
}

internal fun normalizeSubscriptionName(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFKC).trim().replace(Regex("\\s+"), " ").lowercase()

internal fun addYearsISO(iso: String, years: Int): String =
    if (Dates.isValidISO(iso)) Dates.addMonthsAnchored(iso, years * 12) else iso

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscriptionEditorScreen(
    data: LedgerData,
    existing: Subscription?,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit,
    onDelete: (String) -> Unit,
    visible: Boolean = true,
) {
    val c = Qz.colors
    val context = LocalContext.current
    // 共享元素：从订阅卡片的图标 / 名称 / 金额位置过渡到弹层对应位置，关闭时反向返回
    val hero = LocalSharedHero.current
    val focusManager = LocalFocusManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val searchFocus = remember { FocusRequester() }
    val searchBring = remember { BringIntoViewRequester() }
    val iconCache = remember { mutableStateMapOf<String, List<AppIconResult>>() }
    val today = remember { Dates.todayISO() }

    val expenseCategories = remember(data.categories) { data.categories.filter { it.type == "expense" } }
    val initialCategory = existing?.categoryId ?: "productivity"
    val initialMeta = Meta.subCategory(initialCategory)
    val savedLedgerCategory = existing?.ledgerCategoryId.orEmpty()
    val ledgerTouched = expenseCategories.any { it.id == savedLedgerCategory }
    val initialAccount = existing?.accountId?.takeIf { id -> data.accounts.any { it.id == id } }.orEmpty()

    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var planName by rememberSaveable { mutableStateOf(existing?.planName ?: "") }
    var amountText by rememberSaveable { mutableStateOf(existing?.let { Money.centsToInput(it.amount) } ?: "") }
    var currency by rememberSaveable { mutableStateOf(existing?.currency ?: "CNY") }
    var cycle by rememberSaveable { mutableStateOf(existing?.cycle ?: "monthly") }
    var categoryId by rememberSaveable { mutableStateOf(initialCategory) }
    var iconKind by rememberSaveable { mutableStateOf(if (existing?.iconKind == "app") "app" else "emoji") }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: initialMeta.emoji) }
    var colorKey by rememberSaveable { mutableStateOf(existing?.colorKey ?: "auto") }
    var status by rememberSaveable { mutableStateOf(existing?.status ?: "auto") }
    var startDate by rememberSaveable {
        mutableStateOf(existing?.startDate?.takeIf { Dates.isValidISO(it) } ?: today)
    }
    var endDateText by rememberSaveable {
        mutableStateOf(existing?.endDate?.takeIf { Dates.isValidISO(it) } ?: "")
    }
    var remindDays by rememberSaveable { mutableStateOf(existing?.remindDays ?: 3) }
    var reminderTime by rememberSaveable {
        mutableStateOf(existing?.reminderTime?.takeIf { SUB_TIME_PATTERN.matches(it) } ?: "09:00")
    }
    var amortize by rememberSaveable { mutableStateOf(existing?.amortize ?: false) }
    var autoPost by rememberSaveable { mutableStateOf(existing?.autoPost ?: false) }
    var accountId by rememberSaveable { mutableStateOf(initialAccount) }
    var ledgerCategoryId by rememberSaveable {
        mutableStateOf(
            if (ledgerTouched) savedLedgerCategory
            else defaultLedgerCategoryId(initialCategory, expenseCategories),
        )
    }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AppIconResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var requestSeq by remember { mutableIntStateOf(0) }
    var picker by remember { mutableStateOf<String?>(null) }
    var catOpen by remember { mutableStateOf(false) }
    var guideOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var duplicateOf by remember { mutableStateOf<Subscription?>(null) }
    var datePicker by remember { mutableStateOf<String?>(null) }

    val meta = Meta.subCategory(categoryId)
    val palette = remember(name, colorKey, existing?.color) {
        SubsBrand.palette(name, if (colorKey == "auto") null else colorKey, existing?.color ?: "#4A8FF9")
    }
    val brandLocked = remember(name) { SubsBrand.brandPalette(name.trim()) != null }
    val canAutoPost = data.accounts.isNotEmpty() && expenseCategories.isNotEmpty()
    val accountName = data.accounts.find { it.id == accountId }?.name ?: "未设置账户"
    val ledgerCategoryName = expenseCategories.find { it.id == ledgerCategoryId }?.name ?: "未选择"
    val nextDueISO = remember(startDate, cycle) {
        LedgerMath.nextRenewalISO(Subscription(startDate = startDate, cycle = cycle), today)
    }
    val panelTerm = query.trim()
    val panelVisible = searchOpen && panelTerm.isNotEmpty()
    val visibleResults = results.take(5)
    val appStoreSearchUrl = "https://apps.apple.com/cn/search?term=" + URLEncoder.encode(panelTerm, "UTF-8")

    fun showError(message: String) {
        error = message
        focusManager.clearFocus()
        scope.launch { scrollState.animateScrollTo(0) }
    }

    fun chooseCategory(next: String) {
        val previousMeta = Meta.subCategory(categoryId)
        categoryId = next
        error = ""
        if (!ledgerTouched) ledgerCategoryId = defaultLedgerCategoryId(next, expenseCategories)
        if (iconKind == "emoji" && (icon.isBlank() || icon == previousMeta.emoji)) {
            icon = Meta.subCategory(next).emoji
        }
        catOpen = false
    }

    fun toggleAutoPost(next: Boolean) {
        autoPost = next
        error = ""
        if (!next) return
        if (accountId.isBlank()) accountId = data.accounts.firstOrNull()?.id ?: ""
        if (ledgerCategoryId.isBlank()) ledgerCategoryId = defaultLedgerCategoryId(categoryId, expenseCategories)
    }

    fun chooseApp(result: AppIconResult) {
        iconKind = "app"
        icon = result.iconUrl
        searchError = ""
        searchOpen = false
        focusManager.clearFocus()
        if (name.isBlank()) {
            val shortName = result.name.split(Regex("[:：\\-—–－]")).firstOrNull()?.trim().orEmpty()
                .ifEmpty { result.name }
            name = shortName.take(40)
        }
    }

    fun save(allowDuplicate: Boolean) {
        if (name.trim().isEmpty()) {
            showError("给这个订阅起个名字")
            return
        }
        val amount = Money.parseAmountToCents(amountText)
        if (amount == null || amount <= 0) {
            showError("请输入大于 0 的金额")
            return
        }
        if (!Dates.isValidISO(startDate)) {
            showError("请选择有效的首次订阅日期")
            return
        }
        if (endDateText.isNotEmpty()) {
            if (!Dates.isValidISO(endDateText)) {
                showError("请选择有效的结束日期")
                return
            }
            if (endDateText < startDate) {
                showError("结束日期不能早于开始时间")
                return
            }
        }
        if (autoPost) {
            if (currency != "CNY") {
                showError("外币订阅暂不支持自动记账")
                return
            }
            if (!canAutoPost) {
                showError("需要先在账户和支出分类里添加内容")
                return
            }
            if (data.accounts.none { it.id == accountId }) {
                showError("请选择自动记账的账户")
                return
            }
            if (expenseCategories.none { it.id == ledgerCategoryId }) {
                showError("请选择自动记账的记账分类")
                return
            }
        }
        val nextName = name.trim().take(40)
        if (!allowDuplicate) {
            val key = normalizeSubscriptionName(nextName)
            val duplicate = if (key.isEmpty()) null else data.subscriptions.find {
                it.id != existing?.id && normalizeSubscriptionName(it.name) == key
            }
            if (duplicate != null) {
                duplicateOf = duplicate
                return
            }
        }
        var nextIconKind = iconKind
        var nextIcon = icon.trim()
        if (nextIcon.isEmpty()) {
            nextIconKind = "emoji"
            nextIcon = meta.emoji
        }
        val next = Subscription(
            id = existing?.id ?: Ids.new("sub"),
            name = nextName,
            amount = amount,
            currency = currency,
            cycle = cycle,
            categoryId = categoryId,
            color = existing?.color ?: "#4A8FF9",
            colorKey = if (colorKey != "auto") colorKey else null,
            iconKind = nextIconKind,
            icon = nextIcon,
            status = status,
            planName = planName.trim().take(30),
            reminderEnabled = existing?.reminderEnabled ?: true,
            remindDays = remindDays.coerceIn(0, 30),
            reminderTime = reminderTime,
            startDate = startDate,
            endDate = if (endDateText.isNotEmpty()) endDateText else null,
            amortize = amortize,
            paymentMethod = existing?.paymentMethod,
            note = note.trim(),
            autoPost = autoPost,
            accountId = accountId,
            ledgerCategoryId = ledgerCategoryId,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
        // 保存成功反馈（打勾描边 + 轻震动）由 AppRoot 统一宿主展示
        onSave(next)
    }

    // 搜索防抖 200ms + 内存缓存；关键词变化时旧请求随 LaunchedEffect 取消
    LaunchedEffect(searchOpen, query) {
        if (!searchOpen) return@LaunchedEffect
        val term = query.trim()
        if (term.isEmpty()) {
            requestSeq += 1
            results = emptyList()
            searching = false
            searchError = ""
            return@LaunchedEffect
        }
        searchError = ""
        val cached = iconCache[term]
        if (cached != null) {
            requestSeq += 1
            results = cached
            searching = false
            return@LaunchedEffect
        }
        results = emptyList()
        searching = true
        delay(200)
        val seq = ++requestSeq
        val found: List<AppIconResult>? = try {
            AppStoreSearch.search(term)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
        if (seq != requestSeq) return@LaunchedEffect
        if (found != null) {
            iconCache[term] = found
            results = found
        } else {
            results = emptyList()
            searchError = "搜索没成功，请检查网络后重试"
        }
        searching = false
    }

    LaunchedEffect(searchOpen) {
        if (!searchOpen) return@LaunchedEffect
        delay(260)
        runCatching { searchBring.bringIntoView() }
        runCatching { searchFocus.requestFocus() }
    }

    val wide = LocalWideLayout.current
    val leftPanelBg = if (c.dark) c.bg else Color(0xFFEEF0F3)
    val panelDivider = c.line.copy(alpha = 0.85f)
    val deleteColor = if (c.dark) Color(0xFFE8927F) else Color(0xFFC0533F)
    val deleteBg = if (c.dark) Color(0x24E8927F) else Color(0x17C0533F)
    val deleteBorder = if (c.dark) Color(0x4DE8927F) else Color(0x40C0533F)

    // ---- 共用区块：手机单栏与平板双栏复用同一套状态与校验 ----
    val heroBlock: @Composable () -> Unit = {
            // ---------- Hero：头像 / 名称 / 金额 / 币种与周期 ----------
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(86.dp)) {
                        // 头像按钮：点击展开图标搜索
                        Box(
                            modifier = Modifier.align(Alignment.Center).size(78.dp)
                                .hapticClick { picker = null; searchOpen = true },
                        ) {
                            Box(
                                Modifier.fillMaxSize()
                                    .sharedHeroEnter(hero, visible) { it.icon }
                                    .shadow(10.dp, RoundedCornerShape(22.dp), clip = false)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                parseHexColor(palette.from, Color(0xFF2A0E12)),
                                                parseHexColor(palette.to, Color(0xFF5E1A22)),
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val trimmedIcon = icon.trim()
                                if (iconKind == "app" && trimmedIcon.startsWith("http")) {
                                    RemoteImage(
                                        url = trimmedIcon,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)),
                                        contentDescription = "订阅图标",
                                        fallbackText = name.trim(),
                                    )
                                } else {
                                    val shown = if (iconKind == "emoji") trimmedIcon.ifEmpty { meta.emoji } else meta.emoji
                                    Text(shown, fontSize = 34.sp, color = Color.White)
                                }
                            }
                            Box(
                                Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(26.dp)
                                    .shadow(2.dp, CircleShape, clip = false)
                                    .clip(CircleShape).background(Color.White)
                                    .border(1.dp, Color(0x1020211F), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = QzFixed.LimeInk,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }

                // 名称
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(40); error = "" },
                    modifier = Modifier
                        .sharedHeroEnter(hero, visible) { it.name }
                        .padding(top = 6.dp).widthIn(max = 280.dp).fillMaxWidth().padding(horizontal = 4.dp),
                    singleLine = true,
                    textStyle = TextStyle(
                        color = c.ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 30.sp,
                    ),
                    cursorBrush = SolidColor(c.limeStrong),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.Center) {
                            if (name.isEmpty()) {
                                Text(
                                    "订阅名称",
                                    color = c.ink3,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            inner()
                        }
                    },
                )

                // 金额
                Row(
                    modifier = Modifier
                        .sharedHeroEnter(hero, visible) { it.amount }
                        .padding(top = 2.dp).widthIn(max = 280.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Meta.currencySymbol(currency), color = c.ink2, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(2.dp))
                    BasicTextField(
                        value = amountText,
                        onValueChange = { amountText = Money.normalizeAmountText(it); error = "" },
                        // 空值时为灰色占位符与光标预留宽度；有输入后随长度收缩，避免「¥」与数字之间出现大空档
                        modifier = Modifier.width(
                            if (amountText.isEmpty()) 96.dp else ((amountText.length * 21 + 10).coerceIn(26, 220)).dp,
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        textStyle = TextStyle(
                            color = c.ink,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = if (amountText.isEmpty()) TextAlign.Start else TextAlign.Center,
                            lineHeight = 42.sp,
                        ),
                        cursorBrush = SolidColor(c.limeStrong),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (amountText.isEmpty()) {
                                    Text(
                                        "0.00",
                                        color = c.ink3.copy(alpha = 0.45f),
                                        fontSize = 34.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }

                // 币种 / 周期 chip（选择菜单为浮层，不撑开页面高度）
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                    Box {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SeChip(
                                text = currency,
                                open = picker == "currency",
                                onClick = {
                                    focusManager.clearFocus()
                                    datePicker = null
                                    picker = if (picker == "currency") null else "currency"
                                },
                            )
                            SeChip(
                                text = Meta.cycleLabel(cycle),
                                open = picker == "cycle",
                                onClick = {
                                    focusManager.clearFocus()
                                    datePicker = null
                                    picker = if (picker == "cycle") null else "cycle"
                                },
                            )
                        }
                        if (picker == "currency") {
                            SePopup(align = SePopupAlign.Center, onDismiss = { picker = null }) {
                                SeMenu {
                                    Meta.CURRENCIES.forEach { option ->
                                        SeMenuItem(
                                            label = option.id,
                                            small = option.label,
                                            selected = currency == option.id,
                                            onClick = {
                                                currency = option.id
                                                if (option.id != "CNY") autoPost = false
                                                error = ""
                                                picker = null
                                            },
                                        )
                                    }
                                }
                            }
                        } else if (picker == "cycle") {
                            SePopup(align = SePopupAlign.Center, onDismiss = { picker = null }) {
                                SeMenu {
                                    Meta.SUB_CYCLES.forEach { option ->
                                        SeMenuItem(
                                            label = option.label,
                                            small = if (option.id == "once") "只扣一次" else null,
                                            selected = cycle == option.id,
                                            onClick = {
                                                cycle = option.id
                                                picker = null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    "按周期反复扣费，可以暂停或不再续费。",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = c.ink3,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
            }

            if (error.isNotEmpty()) {
                Text(
                    error,
                    color = c.danger,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                )
            }
    }
    val searchBlock: @Composable () -> Unit = {
            // ---------- 图标搜索（点头像展开） ----------
            if (searchOpen) {
                SeKicker("图标")
                SeCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
                    Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (c.dark) c.surface2 else c.inset)
                                .border(1.dp, if (searchFocused) c.lime else c.line, RoundedCornerShape(12.dp))
                                .bringIntoViewRequester(searchBring)
                                .padding(start = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it.take(40) },
                                modifier = Modifier.weight(1f)
                                    .onFocusChanged { searchFocused = it.isFocused }
                                    .focusRequester(searchFocus),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                textStyle = TextStyle(color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(c.limeStrong),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (query.isEmpty()) {
                                            Text(
                                                "搜索 App，如 网易云音乐",
                                                color = c.ink3,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                            if (query.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape)
                                        .background(if (c.dark) c.insetDeep else c.insetDeep)
                                        .hapticClick { query = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空搜索", tint = c.ink2, modifier = Modifier.size(12.dp))
                                }
                            }
                            if (searching) {
                                Spacer(Modifier.width(8.dp))
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = c.limeDeep,
                                    strokeWidth = 2.dp,
                                    trackColor = c.line,
                                )
                            }
                        }

                        if (panelVisible) {
                            Spacer(Modifier.height(8.dp))
                            val panelShape = RoundedCornerShape(14.dp)
                            Column(
                                modifier = Modifier.fillMaxWidth().height(264.dp).clip(panelShape)
                                    .background(if (c.dark) c.surface2 else c.surface)
                                    .border(1.dp, c.line, panelShape),
                            ) {
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    when {
                                        searching -> Column(Modifier.fillMaxSize().padding(5.dp)) {
                                            repeat(4) { AppRowSkeleton() }
                                        }
                                        visibleResults.isNotEmpty() -> LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(5.dp),
                                        ) {
                                            itemsIndexed(visibleResults, key = { _, item -> item.id }) { index, result ->
                                                val selected = iconKind == "app" && icon == result.iconUrl
                                                val rowBg by animateColorAsState(
                                                    targetValue = when {
                                                        selected -> c.lime.copy(alpha = 0.13f)
                                                        index == 0 -> c.lime.copy(alpha = 0.08f)
                                                        else -> Color.Transparent
                                                    },
                                                    animationSpec = tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
                                                    label = "app-row-bg",
                                                )
                                                // 搜索结果错峰淡入上浮
                                                StaggerItem(index) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().height(56.dp)
                                                        .clip(RoundedCornerShape(10.dp)).background(rowBg)
                                                        .hapticClick { chooseApp(result) }
                                                        .padding(horizontal = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    RemoteImage(
                                                        url = result.iconUrl,
                                                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp))
                                                            .background(c.inset),
                                                        contentDescription = result.name,
                                                        fallbackText = result.name,
                                                    )
                                                    Spacer(Modifier.width(10.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            result.name,
                                                            color = c.ink,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            lineHeight = 18.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            result.seller.ifBlank { "App" },
                                                            color = c.ink3,
                                                            fontSize = 11.sp,
                                                            lineHeight = 15.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    // 选中图标：对勾弹性放大 + 选中圈描边淡入
                                                    AnimatedVisibility(
                                                        visible = selected,
                                                        enter = scaleIn(QzMotion.SpringFollow, initialScale = 0.5f) + fadeIn(tween(140)),
                                                        exit = scaleOut(tween(140), targetScale = 0.7f) + fadeOut(tween(120)),
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Spacer(Modifier.width(10.dp))
                                                            Box(
                                                                Modifier.size(24.dp).clip(CircleShape).background(c.limeSoft),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(
                                                                    Icons.Rounded.Check,
                                                                    contentDescription = "已选择",
                                                                    tint = c.limeDeep,
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                }
                                            }
                                        }
                                        else -> Column(
                                            modifier = Modifier.fillMaxSize().padding(18.dp),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box(
                                                Modifier.size(38.dp).clip(CircleShape)
                                                    .background(c.inset),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(Icons.Rounded.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(20.dp))
                                            }
                                            Spacer(Modifier.height(7.dp))
                                            Text(
                                                "没有找到「$panelTerm」",
                                                color = c.ink2,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                lineHeight = 18.sp,
                                                textAlign = TextAlign.Center,
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                searchError.ifEmpty { "换个更短的关键词试试，或用名称首字母作为图标。" },
                                                color = c.ink3,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.widthIn(max = 240.dp),
                                            )
                                        }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .hapticClick { runCatching { uriHandler.openUri(appStoreSearchUrl) } }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        "在 App Store 中搜索「$panelTerm」…",
                                        color = c.limeDeep,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = c.limeDeep,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
    }
    val previewCard: @Composable () -> Unit = {
        val from = parseHexColor(palette.from, Color(0xFF2C2C2E))
        val to = parseHexColor(palette.to, Color(0xFF1C1C1E))
        val previewShape = RoundedCornerShape(16.dp)
        val statusLabel = SUB_STATUS_OPTIONS.find { it.first == status }?.second ?: "自动续费"
        val amt = amountText.trim().trimEnd('.')
        val amountPreview = Meta.currencySymbol(currency) + amt.ifEmpty { "0" }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(previewShape)
                .background(Brush.linearGradient(listOf(to, from)))
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color(0x33FFFFFF), Color.Transparent),
                            center = Offset(size.width * 0.86f, 0f),
                            radius = size.width * 0.9f,
                        ),
                    )
                }
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.94f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val trimmedIcon = icon.trim()
                    if (iconKind == "app" && trimmedIcon.startsWith("http")) {
                        RemoteImage(
                            url = trimmedIcon,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                            contentDescription = "卡片预览图标",
                            fallbackText = name.trim(),
                        )
                    } else {
                        val shown = if (iconKind == "emoji") trimmedIcon.ifEmpty { meta.emoji } else meta.emoji
                        Text(shown, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name.trim().ifEmpty { "订阅名称" },
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${meta.label} · $statusLabel",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(amountPreview, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(Meta.cycleShort(cycle), color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
    val colorBlock: @Composable () -> Unit = {
        Text(
            "卡片颜色",
            color = c.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.size(30.dp)
                    .selectPop(colorKey == "auto", 1.12f)
                    .then(seRingModifier(colorKey == "auto", pill = false))
                    .clip(CircleShape)
                    .background(if (c.dark) c.insetDeep else Color.White)
                    .border(1.dp, if (colorKey == "auto") Color.Transparent else c.line, CircleShape)
                    .hapticClick { colorKey = "auto" },
                contentAlignment = Alignment.Center,
            ) {
                if (colorKey == "auto") {
                    Icon(Icons.Rounded.Check, contentDescription = "自动配色", tint = c.ink, modifier = Modifier.size(15.dp))
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "自动配色", tint = c.ink3, modifier = Modifier.size(13.dp))
                }
            }
            SUB_COLOR_SWATCH_KEYS.forEach { key ->
                val accent = parseHexColor(SubsBrand.palette("", key, "#4A8FF9").accent, c.ink)
                Box(
                    Modifier.size(30.dp)
                        .selectPop(colorKey == key, 1.12f)
                        .then(seRingModifier(colorKey == key, pill = false))
                        .clip(CircleShape)
                        .background(accent)
                        .hapticClick { colorKey = key },
                    contentAlignment = Alignment.Center,
                ) {
                    if (colorKey == key) {
                        Icon(Icons.Rounded.Check, contentDescription = "已选颜色", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SUB_GRADIENT_SWATCH_KEYS.forEach { key ->
                val p = SubsBrand.palette("", key, "#4A8FF9")
                Box(
                    Modifier.size(30.dp)
                        .selectPop(colorKey == key, 1.12f)
                        .then(seRingModifier(colorKey == key, pill = false))
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    parseHexColor(p.from, Color(0xFF33100F)),
                                    parseHexColor(p.to, Color(0xFF7A2A16)),
                                ),
                            ),
                        )
                        .hapticClick { colorKey = key },
                    contentAlignment = Alignment.Center,
                ) {
                    if (colorKey == key) {
                        Icon(Icons.Rounded.Check, contentDescription = "已选渐变色", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
        if (brandLocked) {
            Text(
                "「${name.trim()}」是品牌订阅，卡片会自动使用品牌配色。",
                color = c.ink3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    val detailBlock: @Composable () -> Unit = {
            // ---------- 详情 ----------
            SeKicker("详情")
            SeCard {
                SeRow {
                    SeLabel("套餐")
                    BasicTextField(
                        value = planName,
                        onValueChange = { planName = it.take(30) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = TextStyle(
                            color = c.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End,
                        ),
                        cursorBrush = SolidColor(c.limeStrong),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                if (planName.isEmpty()) {
                                    Text("如 Plus", color = c.ink3, fontSize = 13.5.sp, textAlign = TextAlign.End)
                                }
                                inner()
                            }
                        },
                    )
                }
                SeDivider()
                val arrowRot by animateFloatAsState(if (catOpen) 180f else 0f, QzMotion.SpringFollow.respectMotion(LocalMotionEnabled.current))
                SeRow(Modifier.hapticClick { catOpen = !catOpen; picker = null }) {
                    SeLabel("分类")
                    Spacer(Modifier.weight(1f))
                    Text("${meta.emoji} ${meta.label}", color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = arrowRot },
                    )
                }
                if (catOpen) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Meta.SUB_CATEGORIES.forEach { item ->
                            val active = categoryId == item.id
                            val chipBg by animateColorAsState(
                                when {
                                    active -> c.lime
                                    c.dark -> c.insetDeep
                                    else -> c.inset
                                },
                                tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
                            )
                            val chipFg by animateColorAsState(
                                if (active) (if (c.dark) c.limeInk else Color.White) else c.ink2,
                                tween(QzMotion.MicroMs, easing = QzMotion.EaseStandard),
                            )
                            Row(
                                modifier = Modifier.height(32.dp)
                                    .selectPop(active, 1.04f)
                                    .clip(RoundedCornerShape(50))
                                    .background(chipBg)
                                    .hapticClick { chooseCategory(item.id) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${item.emoji} ${item.label}",
                                    color = chipFg,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
                SeDivider()
                SeRow {
                    SeLabel("状态")
                    Spacer(Modifier.weight(1f))
                    Box {
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .hapticClick {
                                    focusManager.clearFocus()
                                    datePicker = null
                                    picker = if (picker == "status") null else "status"
                                    catOpen = false
                                }
                                .padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                SUB_STATUS_OPTIONS.find { it.first == status }?.second ?: "自动续费",
                                color = c.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = c.ink3,
                                modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = if (picker == "status") 180f else 0f },
                            )
                        }
                        if (picker == "status") {
                            SePopup(align = SePopupAlign.End, onDismiss = { picker = null }) {
                                SeMenu {
                                    SUB_STATUS_OPTIONS.forEach { (id, label) ->
                                        SeMenuItem(
                                            label = label,
                                            selected = status == id,
                                            onClick = { status = id; picker = null },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                SeDivider()
                SeDateRow(
                    label = "开始时间",
                    valueISO = startDate,
                    today = today,
                    expanded = datePicker == "start",
                    onToggle = {
                        focusManager.clearFocus()
                        picker = null
                        datePicker = if (datePicker == "start") null else "start"
                    },
                    onPick = {
                        startDate = it
                        error = ""
                        datePicker = null
                    },
                )
                SeDivider()
                SeRow {
                    SeLabel("下次扣费日")
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (c.dark) c.surface2 else c.inset)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(Dates.longDate(nextDueISO), color = c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
    }
    val remindBlock: @Composable () -> Unit = {
            // ---------- 提醒 ----------
            SeKicker("提醒")
            SeCard {
                SeRow {
                    SeLabel("提前提醒")
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(if (c.dark) c.surface2 else c.inset)
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        StepperBtn(
                            icon = Icons.Rounded.Remove,
                            enabled = remindDays > 0,
                            contentDescription = "减少提醒天数",
                        ) { remindDays = (remindDays - 1).coerceAtLeast(0) }
                        Text(
                            if (remindDays == 0) "当天" else "$remindDays 天",
                            modifier = Modifier.widthIn(min = 52.dp),
                            color = c.ink,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        StepperBtn(
                            icon = Icons.Rounded.Add,
                            enabled = remindDays < 30,
                            contentDescription = "增加提醒天数",
                        ) { remindDays = (remindDays + 1).coerceAtMost(30) }
                    }
                }
                SeDivider()
                SeRow {
                    SeLabel("提醒时间")
                    Spacer(Modifier.weight(1f))
                    Box {
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(if (c.dark) c.surface2 else c.inset)
                                .hapticClick {
                                    focusManager.clearFocus()
                                    datePicker = null
                                    picker = if (picker == "time") null else "time"
                                    catOpen = false
                                }
                                .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(reminderTime, color = c.ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = c.ink3,
                                modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = if (picker == "time") 180f else 0f },
                            )
                        }
                        if (picker == "time") {
                            SePopup(align = SePopupAlign.End, onDismiss = { picker = null }) {
                                SeTimeMenu(
                                    reminderTime = reminderTime,
                                    onPickHour = { h -> reminderTime = "$h:${reminderTime.takeLast(2).ifEmpty { "00" }}" },
                                    onPickMinute = { m ->
                                        reminderTime = "${reminderTime.take(2).ifEmpty { "09" }}:$m"
                                        picker = null
                                    },
                                )
                            }
                        }
                    }
                }
                SeDivider()
                SeRow {
                    SeLabel("设置结束日期")
                    Spacer(Modifier.weight(1f))
                    QzSwitch(
                        checked = endDateText.isNotEmpty(),
                        onCheckedChange = { on ->
                            endDateText = if (on) addYearsISO(startDate, 1) else ""
                            if (!on && datePicker == "end") datePicker = null
                        },
                    )
                }
                if (endDateText.isNotEmpty()) {
                    SeDivider()
                    SeDateRow(
                        label = "结束日期",
                        valueISO = endDateText,
                        today = today,
                        expanded = datePicker == "end",
                        onToggle = {
                            focusManager.clearFocus()
                            picker = null
                            datePicker = if (datePicker == "end") null else "end"
                        },
                        onPick = {
                            endDateText = it
                            error = ""
                            datePicker = null
                        },
                    )
                }
            }
    }
    val settingsBlock: @Composable () -> Unit = {
            // ---------- 设置 ----------
            SeKicker("设置")
            SeCard {
                val hintText: String
                val hintWarn: Boolean
                when {
                    currency != "CNY" -> {
                        hintText = "外币订阅暂不支持自动记账。"
                        hintWarn = true
                    }
                    !canAutoPost -> {
                        hintText = "需要先在账户和支出分类里添加内容。"
                        hintWarn = true
                    }
                    autoPost -> {
                        hintText = "记入「$accountName」 · 分类「$ledgerCategoryName」"
                        hintWarn = false
                    }
                    else -> {
                        hintText = "开启后到期自动生成一笔支出流水。"
                        hintWarn = false
                    }
                }
                SeRow {
                    Column(Modifier.weight(1f)) {
                        SeLabel("自动记账")
                        Text(
                            hintText,
                            color = when {
                                !hintWarn -> c.ink3
                                c.dark -> Color(0xFFD99A8A)
                                else -> Color(0xFFB26B5B)
                            },
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    QzSwitch(
                        checked = autoPost,
                        onCheckedChange = { next ->
                            if (next && currency != "CNY") showError("外币订阅暂不支持自动记账")
                            else toggleAutoPost(next)
                        },
                    )
                }
                SeRow {
                    Column(Modifier.weight(1f)) {
                        SeLabel("费用分摊")
                        Text("年付订阅按月摊入月度统计。", color = c.ink3, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    QzSwitch(checked = amortize, onCheckedChange = { amortize = it })
                }
                val accountsEmpty = data.accounts.isEmpty()
                SeRow {
                    SeLabel("支付方式")
                    Spacer(Modifier.weight(1f))
                    Box {
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .then(
                                    if (accountsEmpty) Modifier
                                    else Modifier.hapticClick {
                                        focusManager.clearFocus()
                                        datePicker = null
                                        picker = if (picker == "pay") null else "pay"
                                        catOpen = false
                                    },
                                )
                                .padding(start = 4.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (accountsEmpty) "未设置账户"
                                else data.accounts.find { it.id == accountId }?.name ?: "无",
                                color = if (accountsEmpty) c.ink3 else c.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = c.ink3,
                                modifier = Modifier.size(15.dp).graphicsLayer {
                                    rotationZ = if (picker == "pay" && !accountsEmpty) 180f else 0f
                                },
                            )
                        }
                        if (picker == "pay" && data.accounts.isNotEmpty()) {
                            SePopup(align = SePopupAlign.End, onDismiss = { picker = null }) {
                                SeMenu {
                                    SeMenuItem(
                                        label = "无",
                                        selected = accountId.isEmpty(),
                                        onClick = { accountId = ""; error = ""; picker = null },
                                    )
                                    data.accounts.forEach { account ->
                                        SeMenuItem(
                                            label = account.name,
                                            selected = accountId == account.id,
                                            onClick = { accountId = account.id; error = ""; picker = null },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }
    val noteBlock: @Composable () -> Unit = {
            // ---------- 备注 ----------
            SeKicker("备注", Modifier.fillMaxWidth())
            SeCard {
                BasicTextField(
                    value = note,
                    onValueChange = { note = it.take(80) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(top = 10.dp, bottom = 12.dp),
                    minLines = 3,
                    maxLines = 5,
                    textStyle = TextStyle(color = c.ink, fontSize = 13.5.sp, lineHeight = 20.sp),
                    cursorBrush = SolidColor(c.limeStrong),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if (note.isEmpty()) {
                                Text("写点什么，如账号、优惠、共享成员…", color = c.ink3, fontSize = 13.5.sp, lineHeight = 20.sp)
                            }
                            inner()
                        }
                    },
                )
            }
    }
    val guideLines: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            SUB_GUIDE_LINES.forEach { line ->
                Row {
                    Text("•", color = c.ink3, fontSize = 12.sp, lineHeight = 18.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(line, color = c.ink3, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
    }
    val guideToggle: @Composable (Modifier) -> Unit = { mod ->
        Row(
            modifier = mod.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                .hapticClick { guideOpen = !guideOpen }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = c.ink2, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text("使用说明", color = c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = c.ink2,
                modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = if (guideOpen) 180f else 0f },
            )
        }
    }
    val deleteBlock: @Composable (Modifier) -> Unit = { mod ->
        if (existing != null) {
            Row(
                modifier = mod.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                    .background(deleteBg)
                    .border(1.dp, deleteBorder, RoundedCornerShape(50))
                    .hapticClick { confirmDelete = true }
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = deleteColor, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("删除订阅", color = deleteColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // 顶栏：关闭圆钮 + 标题 + 保存胶囊
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (wide) 10.dp else 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 38.dp,
                iconSize = 18.dp,
                bg = c.insetDeep,
            )
            Text(
                if (existing == null) "添加订阅" else "编辑订阅",
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                color = c.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            LimePillButton(
                text = "保存",
                onClick = { save(false) },
                modifier = Modifier.widthIn(min = 64.dp),
                height = 34.dp,
                fontSize = 13,
            )
        }
        if (wide) {
            // 平板双栏：左栏（微暖底色）头像 / 名称 / 金额 / 预览卡 / 卡片颜色 / 备注；
            // 右栏 详情 / 提醒 / 设置 独立滚动，底部固定「使用说明 + 删除订阅」
            Box(Modifier.fillMaxWidth().height(1.dp).background(panelDivider))
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(
                    Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .background(leftPanelBg)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    heroBlock()
                    if (searchOpen) searchBlock()
                    previewCard()
                    colorBlock()
                    noteBlock()
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(panelDivider))
                Column(Modifier.weight(0.58f).fillMaxHeight()) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(2.dp))
                        detailBlock()
                        remindBlock()
                        settingsBlock()
                        Spacer(Modifier.height(8.dp))
                    }
                    if (guideOpen) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { guideLines() }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(panelDivider))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        guideToggle(Modifier.weight(1f))
                        if (existing != null) {
                            Spacer(Modifier.width(8.dp))
                            deleteBlock(Modifier)
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp),
            ) {
                heroBlock()
                if (searchOpen) searchBlock()
                colorBlock()
                detailBlock()
                remindBlock()
                settingsBlock()
                noteBlock()
                Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    guideToggle(Modifier.fillMaxWidth())
                    if (guideOpen) {
                        Box(Modifier.padding(top = 2.dp)) { guideLines() }
                    }
                }
                if (existing != null) {
                    Spacer(Modifier.height(6.dp))
                    deleteBlock(Modifier.fillMaxWidth().height(46.dp))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "删除这条订阅？",
            message = "删除后不再出现在订阅卡片和统计里，本机数据会一并删除。",
            onConfirm = {
                confirmDelete = false
                toast(context, "已删除订阅")
                onDelete(existing.id)
            },
            onDismiss = { confirmDelete = false },
        )
    }

    val duplicate = duplicateOf
    if (duplicate != null) {
        ConfirmDialog(
            title = "已有同名订阅",
            message = if (existing != null) {
                "「${duplicate.name}」已经在订阅列表里，仍要保存这条同名订阅吗？"
            } else {
                "「${duplicate.name}」已经在订阅列表里。如果是同一个订阅，建议取消后直接编辑原订阅；确实需要两条，可以继续添加。"
            },
            confirmText = if (existing != null) "仍然保存" else "仍然添加",
            danger = false,
            onConfirm = {
                duplicateOf = null
                save(true)
            },
            onDismiss = { duplicateOf = null },
        )
    }
}

