package com.xiaoman.ledger.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import com.koaidev.backdrop.backdrops.layerBackdrop
import com.koaidev.backdrop.backdrops.rememberLayerBackdrop
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.BuildConfig
import com.xiaoman.ledger.data.AuthState
import com.xiaoman.ledger.data.CloudUser
import com.xiaoman.ledger.data.DeletedSnapshot
import com.xiaoman.ledger.notify.Reminders
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerSyncCodec
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.data.Subscription
import com.xiaoman.ledger.data.Transaction
import com.xiaoman.ledger.domain.AiClient
import com.xiaoman.ledger.domain.AppUpdater
import com.xiaoman.ledger.domain.CheckResult
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Duplicates
import com.xiaoman.ledger.domain.UpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class QzTab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.AutoMirrored.Rounded.ReceiptLong),
    Stats("统计", Icons.Rounded.DonutLarge),
    Subs("订阅", Icons.Rounded.CreditCard),
    Categories("分类", Icons.AutoMirrored.Rounded.Label),
    More("我的", Icons.Rounded.Person),
}

enum class QzPage {
    Accounts, Budgets, Categories, Recurring, Data,
    Insights, Review, Annual, Adjustments, Duplicates, Notifications, AiSettings,
    Privacy, SyncIssues,
}

sealed interface QzOverlay {
    data class TxEditor(val existing: Transaction?, val preset: String) : QzOverlay
    data class SubEditor(val existing: Subscription?) : QzOverlay
    data class Page(val page: QzPage) : QzOverlay
    data class ProfileStats(val kind: ProfileStatKind) : QzOverlay
    data object ProfileEdit : QzOverlay
}

@Composable
fun AppRoot(
    vm: LedgerViewModel,
    shortcutAction: String? = null,
    onShortcutConsumed: () -> Unit = {},
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val themePreference by vm.themePreference.collectAsStateWithLifecycle()
    val profileName by vm.profileName.collectAsStateWithLifecycle()
    val profileAvatar by vm.profileAvatar.collectAsStateWithLifecycle()
    val hapticsEnabled by vm.hapticsEnabled.collectAsStateWithLifecycle()
    val glassEnabled by vm.glassEnabled.collectAsStateWithLifecycle()
    val dockCollapseEnabled by vm.dockCollapseEnabled.collectAsStateWithLifecycle()
    val notifyPrefs by vm.notifyPrefs.collectAsStateWithLifecycle()
    val dismissedDuplicateGroups by vm.dismissedDuplicates.collectAsStateWithLifecycle()
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val recoveryNotice by vm.recoveryNotice.collectAsStateWithLifecycle()
    val authState by vm.authState.collectAsStateWithLifecycle()
    val cloudNotice by vm.cloudNotice.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val syncIssues by vm.syncIssues.collectAsStateWithLifecycle()

    QingZhangTheme(themePreference) {
        val c = Qz.colors
        // 全局动效状态：系统动画缩放开关 / 共享元素锚点 / 成功失败反馈宿主
        val motionEnabled = rememberSystemMotionEnabled()
        val motionFeedback = remember { MotionFeedbackState() }
        val sharedHero = remember { SharedHeroState() }
        val view = LocalView.current
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            android.util.Log.i("QzBoot", "AppRoot first frame +${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()}ms")
            (view.context as? android.app.Activity)?.reportFullyDrawn()
        }
        SideEffect {
            val activity = view.context as? Activity
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !c.dark
                controller.isAppearanceLightNavigationBars = !c.dark
            }
        }

        var tab by rememberSaveable { mutableStateOf(QzTab.Home) }
        var homeMonth by rememberSaveable { mutableStateOf(Dates.currentMonth()) }
        var statsMonth by rememberSaveable { mutableStateOf(Dates.currentMonth()) }
        var insightsMonth by rememberSaveable { mutableStateOf(Dates.currentMonth()) }
        var reviewMonth by rememberSaveable { mutableStateOf(Dates.currentMonth()) }
        var annualYear by rememberSaveable { mutableStateOf(Dates.todayISO().substring(0, 4).toInt()) }
        var overlay by remember { mutableStateOf<QzOverlay?>(null) }
        // 检查更新：点击后原地检查，结果用 toast / 更新提示弹窗，不再跳转页面
        val appContext = LocalContext.current
        val appScope = rememberCoroutineScope()
        // Android 13+ 首次启动主动申请通知权限（只自动问一次）；授权后立刻按通知设置排期
        val notifyPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) vm.updateNotifyPrefs(vm.notifyPrefs.value)
        }
        LaunchedEffect(Unit) {
            delay(700)
            if (Reminders.shouldRequestPermission(appContext)) {
                Reminders.markPermissionAsked(appContext)
                notifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        var updateChecking by remember { mutableStateOf(false) }
        var updatePrompt by remember { mutableStateOf<UpdateInfo?>(null) }
        // 自动检查发现的可用新版本（同时缓存在本机偏好设置里），用于「我的」入口提示
        var remoteUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
        // 下载状态放在这里：弹窗关闭后下载继续、结果不丢
        val updateDownload = remember { UpdateDownloadSlot() }
        var todayBrief by remember { mutableStateOf(false) }
        // 本机账本模式下打开登录/注册弹层；已登录时打开账号安全相关弹窗
        var authDialog by remember { mutableStateOf(false) }
        var logoutConfirm by remember { mutableStateOf(false) }
        var changePasswordDialog by remember { mutableStateOf(false) }
        var deleteAccountDialog by remember { mutableStateOf(false) }
        // 最近搜索（仅搜索功能本机历史，最多 5 条）
        var recentSearches by remember { mutableStateOf(vm.prefs.recentSearches) }
        fun recordRecentSearch(term: String) {
            val clean = term.trim()
            if (clean.isEmpty()) return
            val next = (listOf(clean) + recentSearches.filter { it != clean }).take(5)
            if (next == recentSearches) return
            recentSearches = next
            vm.prefs.recentSearches = next
        }
        fun clearRecentSearches() {
            recentSearches = emptyList()
            vm.prefs.recentSearches = emptyList()
        }

        // 已登录但刷新令牌时断网 / 云端暂时不可用：明确告诉用户可以继续离线记账
        LaunchedEffect(cloudNotice) {
            val notice = cloudNotice ?: return@LaunchedEffect
            toast(appContext, notice, long = true)
            vm.clearCloudNotice()
        }
        // 启动时账本损坏 / 从备份恢复的一次性提示
        LaunchedEffect(recoveryNotice) {
            val notice = recoveryNotice ?: return@LaunchedEffect
            toast(appContext, notice, long = true)
            vm.clearRecoveryNotice()
        }

        // 启动后静默自动检查更新：每天最多一次，有新版本只在入口提示、不打断；失败不打扰
        LaunchedEffect(Unit) {
            val cached = vm.prefs.availableUpdate
            if (cached != null) {
                if (AppUpdater.isNewer(cached.tag, cached.title, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                    remoteUpdate = cached
                } else {
                    vm.prefs.availableUpdate = null
                }
            }
            val repo = AppUpdater.normalizeRepo(vm.prefs.updateRepo) ?: return@LaunchedEffect
            val now = System.currentTimeMillis()
            if (now - vm.prefs.lastUpdateCheckAt < AppUpdater.AUTO_CHECK_INTERVAL_MS) return@LaunchedEffect
            when (val r = AppUpdater.check(repo, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                is CheckResult.NewVersion -> {
                    remoteUpdate = r.info
                    vm.prefs.availableUpdate = r.info
                    vm.prefs.lastUpdateCheckAt = now
                }
                CheckResult.UpToDate -> {
                    remoteUpdate = null
                    vm.prefs.availableUpdate = null
                    vm.prefs.lastUpdateCheckAt = now
                }
                is CheckResult.Failure -> Unit
            }
        }

        // 桌面快捷方式：长按图标进入「记一笔」/「今日支出」
        LaunchedEffect(shortcutAction) {
            when (shortcutAction) {
                AppShortcuts.ACTION_NEW_EXPENSE -> { sharedHero.clear(); overlay = QzOverlay.TxEditor(null, "expense") }
                AppShortcuts.ACTION_TODAY_BRIEF -> {
                    tab = QzTab.Home
                    todayBrief = true
                }
            }
            if (shortcutAction != null) onShortcutConsumed()
        }

        fun prepareUpdateSlot(info: UpdateInfo) {
            val slot = updateDownload
            if (slot.info?.tag == info.tag) return
            slot.job?.cancel()
            slot.job = null
            slot.info = info
            slot.downloading = false
            slot.progress = 0f
            slot.error = ""
            slot.file = AppUpdater.cachedApk(appContext, info)
            if (slot.file != null) slot.progress = 1f
        }

        fun showUpdatePrompt(info: UpdateInfo) {
            prepareUpdateSlot(info)
            updatePrompt = info
        }

        fun startUpdateDownload(info: UpdateInfo) {
            val slot = updateDownload
            if (slot.info?.tag != info.tag) {
                slot.job?.cancel()
                slot.job = null
                slot.info = info
                slot.downloading = false
                slot.progress = 0f
                slot.file = null
                slot.error = ""
            }
            if (slot.downloading) return
            AppUpdater.cachedApk(appContext, info)?.let {
                slot.file = it
                slot.progress = 1f
                slot.error = ""
                return
            }
            slot.file = null
            slot.error = ""
            slot.progress = 0f
            slot.downloading = true
            slot.job = appScope.launch {
                try {
                    val file = AppUpdater.download(appContext, info) { slot.progress = it }
                    slot.file = file
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    slot.error = "下载失败：${e.message ?: "未知错误"}"
                } finally {
                    slot.downloading = false
                }
            }
        }

        fun cancelUpdateDownload() {
            val slot = updateDownload
            slot.job?.cancel()
            slot.job = null
            slot.downloading = false
            slot.progress = 0f
            slot.error = ""
        }

        fun checkUpdateInline() {
            if (updateChecking) return
            remoteUpdate?.let { showUpdatePrompt(it); return }
            val repo = AppUpdater.normalizeRepo(vm.prefs.updateRepo)
            if (repo == null) {
                toast(appContext, "更新源未配置，暂时无法检查更新")
                return
            }
            updateChecking = true
            toast(appContext, "正在检查更新…")
            appScope.launch {
                try {
                    when (val r = AppUpdater.check(repo, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                        is CheckResult.NewVersion -> {
                            remoteUpdate = r.info
                            vm.prefs.availableUpdate = r.info
                            vm.prefs.lastUpdateCheckAt = System.currentTimeMillis()
                            showUpdatePrompt(r.info)
                        }
                        CheckResult.UpToDate -> {
                            remoteUpdate = null
                            vm.prefs.availableUpdate = null
                            vm.prefs.lastUpdateCheckAt = System.currentTimeMillis()
                            toast(appContext, "当前已是最新版本")
                        }
                        is CheckResult.Failure -> toast(appContext, r.message)
                    }
                } finally {
                    updateChecking = false
                }
            }
        }
        // 删除后的撤销快照：5 秒内可把流水和关联的退款/报销记录一起放回
        var undoSnapshot by remember { mutableStateOf<DeletedSnapshot?>(null) }
        LaunchedEffect(undoSnapshot) {
            if (undoSnapshot != null) {
                delay(5000)
                undoSnapshot = null
            }
        }
        val pageBackdrop = rememberLayerBackdrop()
        // 玻璃采样源：只录页底柔光，不与页面内容互相采样（避免卡片/弹层递归采样自身）
        val ambientBackdrop = rememberLayerBackdrop()
        val dockScroll = remember { DockScrollState() }
        val sheetBlur = remember { SheetBlurState() }
        var retainedSheet by remember { mutableStateOf<QzOverlay?>(null) }
        LaunchedEffect(overlay) {
            val cur = overlay
            if (cur != null) {
                retainedSheet = if (cur.isSheetOverlay()) cur else null
            } else if (retainedSheet != null) {
                delay(260)
                retainedSheet = null
            }
        }
        // 共享元素：编辑弹层退场结束后清掉来源锚点，避免下次新开弹层误播
        LaunchedEffect(overlay) {
            if (overlay == null) {
                delay(380)
                if (overlay == null) sharedHero.clear()
            }
        }
        // 低端机降级：全屏高斯模糊在低内存设备上跳过，避免弹层进出时掉帧
        val lowRamDevice = remember(appContext) {
            (appContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
        }
        // 弹层打开时直接对页面层应用固定半径高斯模糊：半径不逐帧插值，RenderEffect 只生成一次，
        // 弹层覆盖期间页面层内容不变，模糊结果可被复用；进出场的柔和过渡由弹层自带遮罩淡入承担。
        val blurPage = sheetBlur.depth > 0 && !lowRamDevice
        // 任务栏按住/滑动激活透镜时，页面整体弹簧缩小
        var dockScrubbing by remember { mutableStateOf(false) }
        val pageScale by animateFloatAsState(
            targetValue = if (dockScrubbing) 0.93f else 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
            label = "page-shrink",
        )
        // 5 个 tab 常驻组合：组合过的页面一直留在树里，切页只切 alpha，
        // 消除 AnimatedContent 在切换首帧现场组合目标页造成的"顿一下"。
        // 启动后后台逐个挂载分摊开销；切页时若目标页尚未挂载则立即补挂。
        var mountedTabs by remember { mutableStateOf(setOf(tab)) }
        // 每个常驻页各持一份账本快照：当前页直读最新 data，隐藏页延后逐个同步，
        // 记账保存时只重算当前页，其余页在后台错帧跟上，不再 5 页同时算指标
        val tabSnapshots = remember { QzTab.entries.associateWith { mutableStateOf(data) } }
        val latestData = rememberUpdatedState(data)
        val activeTabState = rememberUpdatedState(tab)
        // 当前页直读 data，快照随手对齐（切走那一刻隐藏页直接沿用，不闪旧数据）
        SideEffect {
            val snap = tabSnapshots.getValue(tab)
            if (snap.value !== data) snap.value = data
        }
        LaunchedEffect(Unit) {
            delay(900)
            QzTab.entries.forEach { t ->
                // 用户正在操作（拖动任务栏 / 开着面板）时先让路，别把挂载帧叠在交互上
                while (dockScrubbing || overlay != null) delay(120)
                if (t !in mountedTabs) {
                    // 挂载前先对齐最新账本，后台页首次组合就显示当前数据
                    val snap = tabSnapshots.getValue(t)
                    if (snap.value !== latestData.value) snap.value = latestData.value
                    mountedTabs = mountedTabs + t
                }
                delay(220)
            }
        }
        LaunchedEffect(tab) {
            if (tab !in mountedTabs) mountedTabs = mountedTabs + tab
        }
        // 账本变化后，隐藏页在后台逐页同步最新快照（每页错开一段时间，重算不挤在同一帧）
        LaunchedEffect(data) {
            delay(HIDDEN_SYNC_START_MS)
            QzTab.entries.forEach { t ->
                val snap = tabSnapshots.getValue(t)
                if (snap.value === data) return@forEach
                while (dockScrubbing || overlay != null) delay(120)
                snap.value = data
                // 隐藏页更新会触发该页重算，留出下一帧间隙；当前页直读 data，写入无观察者不触发重算
                if (activeTabState.value != t) delay(HIDDEN_SYNC_GAP_MS)
            }
        }

        // 预测性返回：主页面在非首页时从边缘滑动，页面跟手缩小位移并露出底层，松手按进度决定完成或回弹；
        // 弹窗内部由 QzPageSheet 自己注册同样的跟手返回逻辑
        val backProgress = remember { Animatable(0f) }
        val backScope = rememberCoroutineScope()
        PredictiveBackHandler(enabled = overlay == null && tab != QzTab.Home) { events ->
            var committed = false
            try {
                events.collect { ev ->
                    backProgress.snapTo(ev.progress.coerceIn(0f, 1f))
                }
                committed = true
            } finally {
                if (committed) {
                    backProgress.snapTo(0f)
                    tab = QzTab.Home
                } else {
                    backScope.launch { backProgress.animateTo(0f, QzMotion.SpringGentle.respectMotion(motionEnabled)) }
                }
            }
        }
        BackHandler(enabled = overlay != null) { overlay = null }
        val rootHaptic = rememberQzHaptic()

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .then(
                    if (blurPage) Modifier.blur(14.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    else Modifier,
                ),
        ) {
            // 平板 / 展开的折叠屏才进入宽屏布局：手机横屏宽度虽可到 800dp+，但短边不足 600dp，仍走手机布局
            val tabletForm = LocalConfiguration.current.smallestScreenWidthDp >= 600
            val wide = tabletForm && maxWidth >= 768.dp
            // 页底背景录进 ambientBackdrop：卡片、弹层、悬浮控件按底部任务栏同款材质采样它做模糊 + 折射
            // （qzAmbient：浅色手机与平板均为白色偏浅灰纯色底；深色为近黑底 + 低透明度光晕）
            CompositionLocalProvider(LocalWideLayout provides wide) {
                Box(Modifier.matchParentSize().layerBackdrop(ambientBackdrop).qzAmbient())
            }
            // 第二参 tabData 是该页自己的账本快照：当前页直读最新 data，隐藏页用延后同步的快照
            val tabContent: @Composable (QzTab, LedgerData) -> Unit = { currentTab, tabData ->
                when (currentTab) {
                    QzTab.Home -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        HomeScreen(
                            data = tabData,
                            profileName = profileName,
                            profileAvatar = profileAvatar,
                            month = homeMonth,
                            onMonthChange = { homeMonth = it },
                            onEditProfile = { overlay = QzOverlay.ProfileEdit },
                            onAdd = { preset -> sharedHero.clear(); overlay = QzOverlay.TxEditor(null, preset) },
                            onEdit = { tx -> overlay = QzOverlay.TxEditor(tx, tx.type) },
                            onDelete = { tx ->
                                undoSnapshot = vm.deleteTransactionWithUndo(tx.id)
                                rootHaptic(QzHaptic.Heavy)
                            },
                            onOpenBudget = { overlay = QzOverlay.Page(QzPage.Budgets) },
                            onLinkRefund = { expenseId, incomeId -> vm.linkRefund(expenseId, incomeId) },
                            onUnlinkRefund = { expenseId -> vm.unlinkRefund(expenseId) },
                            recentSearches = recentSearches,
                            onRecordSearch = ::recordRecentSearch,
                            onClearRecentSearches = ::clearRecentSearches,
                            // 手机横屏保持手机单列布局，限宽居中（宽屏平板 / 展开折叠屏走 1240dp）
                            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = if (wide) 1240.dp else 760.dp),
                        )
                    }
                    QzTab.Stats -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        StatsScreen(
                            data = tabData,
                            month = statsMonth,
                            onMonthChange = { statsMonth = it },
                            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = if (wide) 1240.dp else 760.dp),
                            onEdit = { tx -> sharedHero.clear(); overlay = QzOverlay.TxEditor(tx, tx.type) },
                            onOpenInsights = { m ->
                                insightsMonth = m
                                overlay = QzOverlay.Page(QzPage.Insights)
                            },
                            onOpenAnnual = { y ->
                                annualYear = y
                                overlay = QzOverlay.Page(QzPage.Annual)
                            },
                            onAdd = { preset -> sharedHero.clear(); overlay = QzOverlay.TxEditor(null, preset) },
                        )
                    }
                    QzTab.Subs -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        SubscriptionsScreen(
                            data = tabData,
                            onAdd = { sharedHero.clear(); overlay = QzOverlay.SubEditor(null) },
                            onEdit = { sub -> overlay = QzOverlay.SubEditor(sub) },
                            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = if (wide) 1240.dp else 760.dp),
                        )
                    }
                    QzTab.Categories -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        CategoriesScreen(
                            data = tabData,
                            onBack = { tab = QzTab.More },
                            onSave = { vm.saveCategory(it) },
                            onDelete = { vm.deleteCategory(it) },
                            onReorder = { vm.reorderCategories(it) },
                            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = if (wide) 1240.dp else 760.dp),
                        )
                    }
                    QzTab.More -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        // 这两个角标只在「我的」页用到，跟着该页的快照算：隐藏时随同步才重算
                        val pendingAdjustments = remember(tabData.adjustments) {
                            val pending = tabData.adjustments.filter { it.receivedAmount < it.amount }
                            pending.size to pending.sumOf { it.amount - it.receivedAmount }
                        }
                        val duplicateGroups = remember(tabData.transactions, dismissedDuplicateGroups) {
                            Duplicates.findGroups(tabData.transactions).count { it.id !in dismissedDuplicateGroups }
                        }
                        MoreScreen(
                            data = tabData,
                            profileName = profileName,
                            profileAvatar = profileAvatar,
                            themePreference = themePreference,
                            hapticsEnabled = hapticsEnabled,
                            glassEnabled = glassEnabled,
                            onGlassChange = { vm.setGlassEnabled(it) },
                            dockCollapseEnabled = dockCollapseEnabled,
                            onDockCollapseChange = { vm.setDockCollapseEnabled(it) },
                            notifyEnabled = notifyPrefs.enabled,
                            pendingAdjustments = pendingAdjustments,
                            duplicateGroups = duplicateGroups,
                            aiEnabled = AiClient.isReady(aiConfig),
                            onEditProfile = { overlay = QzOverlay.ProfileEdit },
                            onThemeChange = { vm.setThemePreference(it) },
                            onHapticsChange = { vm.setHapticsEnabled(it) },
                            onOpenInsights = {
                                insightsMonth = statsMonth
                                overlay = QzOverlay.Page(QzPage.Insights)
                            },
                            onOpenReview = {
                                reviewMonth = Dates.currentMonth()
                                overlay = QzOverlay.Page(QzPage.Review)
                            },
                            onOpenAnnual = {
                                annualYear = Dates.todayISO().substring(0, 4).toInt()
                                overlay = QzOverlay.Page(QzPage.Annual)
                            },
                            onOpenAdjustments = { overlay = QzOverlay.Page(QzPage.Adjustments) },
                            onOpenDuplicates = { overlay = QzOverlay.Page(QzPage.Duplicates) },
                            onOpenAi = { overlay = QzOverlay.Page(QzPage.AiSettings) },
                            onOpenBudget = { overlay = QzOverlay.Page(QzPage.Budgets) },
                            onOpenAccounts = { overlay = QzOverlay.Page(QzPage.Accounts) },
                            onOpenCategories = { overlay = QzOverlay.Page(QzPage.Categories) },
                            onOpenRecurring = { overlay = QzOverlay.Page(QzPage.Recurring) },
                            onOpenNotifications = { overlay = QzOverlay.Page(QzPage.Notifications) },
                            onOpenData = { overlay = QzOverlay.Page(QzPage.Data) },
                            availableUpdate = remoteUpdate,
                            onOpenUpdate = ::checkUpdateInline,
                            onOpenProfileStats = { kind -> overlay = QzOverlay.ProfileStats(kind) },
                            account = (authState as? AuthState.SignedIn)?.user,
                            onOpenAccount = {
                                if (authState is AuthState.SignedIn) changePasswordDialog = true else authDialog = true
                            },
                            syncStatus = syncStatus,
                            syncIssues = syncIssues,
                            onOpenSyncIssues = { overlay = QzOverlay.Page(QzPage.SyncIssues) },
                            onChangePassword = { changePasswordDialog = true },
                            onLogout = { logoutConfirm = true },
                            onDeleteAccount = { deleteAccountDialog = true },
                            onOpenPrivacy = { overlay = QzOverlay.Page(QzPage.Privacy) },
                            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = if (wide) 1240.dp else 760.dp),
                        )
                    }
                }
            }
            CompositionLocalProvider(
                LocalHapticsEnabled provides hapticsEnabled,
                LocalMotionEnabled provides motionEnabled,
                LocalSharedHero provides sharedHero,
                LocalMotionFeedback provides motionFeedback,
                LocalGlassEnabled provides glassEnabled,
                LocalDockCollapseEnabled provides dockCollapseEnabled,
                LocalGlassBackdrop provides ambientBackdrop,
                LocalWideLayout provides wide,
                LocalWindowWidth provides maxWidth,
                LocalSheetBlur provides sheetBlur,
                LocalDockScroll provides dockScroll,
            ) {
                // 预测性返回：底层露出暗色上一页，页面层跟手缩小 + 位移 + 圆角。
                // 只在手势开始 / 结束时翻转显隐，进度本身在 graphicsLayer 里读，手势过程不重组整页
                val backActive by remember { derivedStateOf { backProgress.value > 0.001f } }
                if (backActive) {
                    Box(Modifier.matchParentSize().graphicsLayer { alpha = backProgress.value }.background(Color(0x66111827)))
                }
                // 页面层录制进 backdrop：底部液态玻璃 Dock 实时采样它做模糊 / 折射 / 透镜
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (wide) Modifier.padding(start = 100.dp) else Modifier)
                        .layerBackdrop(pageBackdrop)
                        .qzAmbient()
                        .graphicsLayer {
                            val backP = backProgress.value
                            val scale = pageScale * (1f - 0.07f * backP)
                            scaleX = scale
                            scaleY = scale
                            translationX = 26.dp.toPx() * backP
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            val shrink = ((1f - pageScale) / 0.07f).coerceIn(0f, 1f)
                            val radius = (shrink * 28.dp.toPx()).coerceAtLeast(backP * 26.dp.toPx())
                            shape = RoundedCornerShape(radius)
                            clip = radius > 0.5f
                        },
                ) {
                    // 已挂载过的 tab 常驻组合：切页只改 alpha，不再现场组合目标页（消除"顿一下"）。
                    // 隐藏页 alpha=0 不绘制、不参与 backdrop 采样；用 pointerInput 吃掉触摸避免误触。
                    QzTab.entries.forEach { t ->
                        if (t !in mountedTabs) return@forEach
                        key(t) {
                            val visible = t == tab
                            // 当前页直读最新 data；隐藏页只读自己延后同步的快照（不变就不重算）
                            val feed = if (visible) data else tabSnapshots.getValue(t).value
                            val alpha by animateFloatAsState(
                                targetValue = if (visible) 1f else 0f,
                                animationSpec = tween(if (visible) QzMotion.PageMs else 140, easing = QzMotion.EaseEmphasized),
                                label = "tab-alpha-$t",
                            )
                            // 按方向滑动淡入：目标页在右侧（ordinal 更大）就从右侧滑入，在左侧就从左侧滑入；
                            // 切走的页沿切换方向的反侧滑出（只动图层 translation，不参与重排）
                            val slideUnit by animateFloatAsState(
                                targetValue = if (visible) 0f else if (t.ordinal < tab.ordinal) -1f else 1f,
                                animationSpec = if (visible) QzMotion.SpringGentle.respectMotion(motionEnabled) else tween<Float>(180, easing = QzMotion.EaseStandard).respectMotion(motionEnabled),
                                label = "tab-slide-$t",
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .zIndex(if (visible) 1f else 0f)
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        translationX = slideUnit * 22.dp.toPx()
                                        val s = 1f - 0.012f * kotlin.math.abs(slideUnit)
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                                    }
                                    .then(
                                        if (visible) Modifier
                                        else Modifier.pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                        .changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                    ),
                            ) {
                                CompositionLocalProvider(
                                    LocalDockScroll provides if (visible) dockScroll else null,
                                    // 隐藏页暂停呼吸浮动 / 骨架屏等常驻无限动画，把绘制帧让给当前页并省电
                                    LocalMotionEnabled provides (motionEnabled && visible),
                                ) {
                                    tabContent(t, feed)
                                }
                            }
                        }
                    }
                }

                if (wide) {
                    TabletRail(
                        tab = if (tab == QzTab.Categories) QzTab.Categories else tab,
                        backdrop = pageBackdrop,
                        onTab = { tab = it },
                        onAdd = { sharedHero.clear(); overlay = QzOverlay.TxEditor(null, "expense") },
                        addExpanded = overlay is QzOverlay.TxEditor,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                } else {
                    GlassDock(
                        tab = tab,
                        wide = wide,
                        backdrop = pageBackdrop,
                        onTab = { tab = it },
                        onAdd = { sharedHero.clear(); overlay = QzOverlay.TxEditor(null, "expense") },
                        addExpanded = overlay is QzOverlay.TxEditor,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        onScrubChange = { dockScrubbing = it },
                    )
                }

                UndoBar(
                    visible = undoSnapshot != null,
                    message = "已删除一笔账单",
                    onUndo = {
                        undoSnapshot?.let { vm.restoreDeleted(it) }
                        undoSnapshot = null
                    },
                    onDismiss = { undoSnapshot = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (wide) 28.dp else 104.dp),
                )

                val shownOverlay = overlay ?: retainedSheet
                val sheetVisible = overlay != null
                when (val current = shownOverlay) {
                    is QzOverlay.TxEditor -> QzPageSheet(
                        onDismiss = { overlay = null },
                        maxHeightFraction = 0.94f,
                        // 平板居中弹层没有抓手圆点，不再留 26dp 拖拽带；手机端底部弹层保留
                        showHandle = !wide,
                        extraWide = wide,
                        // 平板按收紧后的表单内容估高，弹层不再固定 720 高；内容超出仍可在卡片内滚动
                        contentHeightDp = if (wide) 640.dp else null,
                        visible = sheetVisible,
                    ) {
                        TransactionEditorScreen(
                            data = data,
                            existing = current.existing,
                            presetType = current.preset,
                            visible = sheetVisible,
                            onDismiss = { overlay = null },
                            onSave = { tx ->
                                vm.saveTransaction(tx)
                                overlay = null
                                motionFeedback.success(if (current.existing == null) "已记下这一笔" else "已保存修改")
                            },
                            onDelete = { id ->
                                undoSnapshot = vm.deleteTransactionWithUndo(id)
                                overlay = null
                            },
                            onSaveAdjustment = { adjustment -> vm.saveAdjustment(adjustment) },
                            onDeleteAdjustment = { id -> vm.deleteAdjustment(id) },
                            onLinkRefund = { expenseId, incomeId -> vm.linkRefund(expenseId, incomeId) },
                            onUnlinkRefund = { expenseId -> vm.unlinkRefund(expenseId) },
                        )
                    }
                    is QzOverlay.SubEditor -> QzPageSheet(
                        onDismiss = { overlay = null },
                        maxHeightFraction = 0.94f,
                        // 平板宽屏用双栏「编辑订阅」弹层：无抓手拖拽带、加宽到 extraWide、按双栏内容定高
                        showHandle = !wide,
                        large = true,
                        extraWide = wide,
                        contentHeightDp = if (wide) 688.dp else null,
                        visible = sheetVisible,
                    ) {
                        SubscriptionEditorScreen(
                            data = data,
                            existing = current.existing,
                            visible = sheetVisible,
                            onDismiss = { overlay = null },
                            onSave = { sub ->
                                vm.saveSubscription(sub)
                                overlay = null
                                motionFeedback.success(if (current.existing == null) "已添加订阅" else "已保存订阅")
                            },
                            onDelete = { id ->
                                vm.deleteSubscription(id)
                                overlay = null
                            },
                        )
                    }
                    is QzOverlay.Page -> when (current.page) {
                        QzPage.Insights -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.93f,
                            contentHeightDp = 780.dp,
                            extraWide = wide,
                            visible = sheetVisible,
                        ) {
                            InsightsScreen(
                                vm = vm,
                                month = insightsMonth,
                                onMonthChange = { insightsMonth = it },
                                onBack = { overlay = null },
                                onOpenAiSettings = { overlay = QzOverlay.Page(QzPage.AiSettings) },
                            )
                        }
                        QzPage.Review -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = (0.6f + 0.06f * data.accounts.size).coerceIn(0.68f, 0.92f),
                            // 平板双栏按账户数收紧卡片高度，底部不再留大块空白
                            contentHeightDp = if (wide) 400.dp + 126.dp * data.accounts.size else null,
                            visible = sheetVisible,
                        ) {
                            MonthlyReviewScreen(
                                vm = vm,
                                data = data,
                                month = reviewMonth,
                                onMonthChange = { reviewMonth = it },
                                onBack = { overlay = null },
                                onViewReport = {
                                    statsMonth = reviewMonth
                                    overlay = null
                                    tab = QzTab.Stats
                                },
                            )
                        }
                        QzPage.Annual -> QzPageSheet(onDismiss = { overlay = null }, maxHeightFraction = 0.94f, contentHeightDp = 880.dp, extraWide = wide, visible = sheetVisible) {
                            AnnualReportScreen(
                                vm = vm,
                                year = annualYear,
                                onYearChange = { annualYear = it },
                                onBack = { overlay = null },
                                onOpenAiSettings = { overlay = QzOverlay.Page(QzPage.AiSettings) },
                            )
                        }
                        QzPage.Adjustments -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = (0.44f + 0.075f * data.adjustments.size).coerceIn(0.54f, 0.86f),
                            contentHeightDp = 504.dp + 128.dp * data.adjustments.size,
                            visible = sheetVisible,
                        ) {
                            AdjustmentsScreen(
                                data = data,
                                onBack = { overlay = null },
                                onSaveAdjustment = { vm.saveAdjustment(it) },
                                onDeleteAdjustment = { vm.deleteAdjustment(it) },
                            )
                        }
                        QzPage.Duplicates -> {
                            // 弹层打开时才统计重复组（只用于决定弹层高度），不再在每次改账时全量扫描
                            val dupGroups = remember(data.transactions, dismissedDuplicateGroups) {
                                Duplicates.findGroups(data.transactions).count { it.id !in dismissedDuplicateGroups }
                            }
                            QzPageSheet(
                                onDismiss = { overlay = null },
                                maxHeightFraction = (0.46f + 0.1f * dupGroups).coerceIn(0.56f, 0.9f),
                                contentHeightDp = 418.dp + 148.dp * dupGroups,
                                visible = sheetVisible,
                            ) {
                                DuplicatesScreen(vm = vm, onBack = { overlay = null })
                            }
                        }
                        QzPage.Notifications -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.84f,
                            contentHeightDp = 840.dp,
                            visible = sheetVisible,
                        ) {
                            NotificationSettingsScreen(vm = vm, onBack = { overlay = null })
                        }
                        QzPage.AiSettings -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.86f,
                            contentHeightDp = 842.dp,
                            visible = sheetVisible,
                        ) {
                            AiSettingsScreen(vm = vm, onBack = { overlay = null })
                        }
                        QzPage.Categories -> QzPageSheet(onDismiss = { overlay = null }, maxHeightFraction = 0.92f, contentHeightDp = 864.dp, extraWide = wide, visible = sheetVisible) {
                            CategoriesScreen(
                                data = data,
                                onBack = { overlay = null },
                                onSave = { vm.saveCategory(it) },
                                onDelete = { vm.deleteCategory(it) },
                                onReorder = { vm.reorderCategories(it) },
                                inSheet = true,
                            )
                        }
                        QzPage.Recurring -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.9f,
                            fitContent = true,
                            visible = sheetVisible,
                        ) {
                            RecurringScreen(
                                data = data,
                                onBack = { overlay = null },
                                onSave = { vm.saveRecurring(it) },
                                onToggle = { vm.toggleRecurring(it) },
                                onDelete = { vm.deleteRecurring(it) },
                                inSheet = true,
                            )
                        }
                        QzPage.Data -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.92f,
                            contentHeightDp = 914.dp,
                            visible = sheetVisible,
                        ) {
                            DataScreen(vm = vm, onBack = { overlay = null }, inSheet = true)
                        }
                        QzPage.Accounts -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.92f,
                            contentHeightDp = 404.dp + 72.dp * data.accounts.size,
                            visible = sheetVisible,
                        ) {
                            AccountsScreen(
                                data = data,
                                onBack = { overlay = null },
                                onSave = { vm.saveAccount(it) },
                                onDelete = { vm.deleteAccount(it) },
                                onReorder = { vm.reorderAccounts(it) },
                                inSheet = true,
                            )
                        }
                        QzPage.Budgets -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.9f,
                            extraWide = wide,
                            // 平板双栏布局固定窗口高度（左栏固定、右栏独立滚动）；手机沿用按内容估算的高度
                            contentHeightDp = if (wide) 672.dp else 648.dp +
                                58.dp * data.budgets.count { it.categoryId != "total" && it.amount > 0 } +
                                if (data.recurring.isEmpty()) 0.dp else 150.dp + 60.dp * data.recurring.size,
                            visible = sheetVisible,
                        ) {
                            BudgetsScreen(
                                data = data,
                                onBack = { overlay = null },
                                onSetBudget = { categoryId, amount -> vm.setBudget(categoryId, amount) },
                                onToggleRecurring = { vm.toggleRecurring(it) },
                                onOpenRecurring = { overlay = QzOverlay.Page(QzPage.Recurring) },
                                inSheet = true,
                            )
                        }
                        QzPage.Privacy -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.92f,
                            contentHeightDp = 1040.dp,
                            extraWide = wide,
                            visible = sheetVisible,
                        ) {
                            PrivacyScreen(onBack = { overlay = null })
                        }
                        QzPage.SyncIssues -> QzPageSheet(
                            onDismiss = { overlay = null },
                            maxHeightFraction = 0.9f,
                            contentHeightDp = if (syncIssues.isEmpty()) 360.dp else 470.dp + 300.dp * syncIssues.size,
                            extraWide = wide,
                            visible = sheetVisible,
                        ) {
                            SyncIssuesScreen(
                                issues = syncIssues,
                                data = data,
                                localExists = { issue ->
                                    LedgerSyncCodec.snapshotRecord(data, issue.kind, issue.recordId) != null
                                },
                                canUseCloud = { issue -> vm.canUseCloudForIssue(issue.key) },
                                onKeepLocal = { issue -> vm.resolveIssueKeepLocal(issue.key) },
                                onUseCloud = { issue -> vm.resolveIssueUseCloud(issue.key) },
                                onBack = { overlay = null },
                            )
                        }
                    }
                    is QzOverlay.ProfileStats -> QzPageSheet(
                        onDismiss = { overlay = null },
                        maxHeightFraction = 0.9f,
                        contentHeightDp = when (current.kind) {
                            ProfileStatKind.Transactions -> if (wide) 210.dp + 68.dp * data.transactions.size else 270.dp + 60.dp * data.transactions.size
                            ProfileStatKind.Accounts -> if (wide) 220.dp + 68.dp * data.accounts.size else 260.dp + 72.dp * data.accounts.size
                            ProfileStatKind.Net -> if (wide) 286.dp + 62.dp * data.accounts.size else 510.dp + 64.dp * data.accounts.size
                        },
                        visible = sheetVisible,
                    ) {
                        ProfileStatsSheet(
                            data = data,
                            kind = current.kind,
                            onClose = { overlay = null },
                            onEdit = { tx -> sharedHero.clear(); overlay = QzOverlay.TxEditor(tx, tx.type) },
                            onOpenAccounts = { overlay = QzOverlay.Page(QzPage.Accounts) },
                        )
                    }
                    QzOverlay.ProfileEdit -> ProfileEditDialog(
                        currentName = profileName,
                        currentAvatar = profileAvatar,
                        email = (authState as? AuthState.SignedIn)?.user?.email,
                        syncStatus = syncStatus,
                        syncIssues = syncIssues,
                        onOpenSyncIssues = { overlay = QzOverlay.Page(QzPage.SyncIssues) },
                        onDismiss = { overlay = null },
                        onSave = { name, avatar ->
                            vm.setProfileName(name)
                            vm.setProfileAvatar(avatar)
                            overlay = null
                        },
                    )
                    null -> Unit
                }

                // 检查更新结果弹窗（原地提示，不跳转页面）；下载状态在 AppRoot 里，关掉弹窗也不中断
                updatePrompt?.let { info ->
                    UpdatePromptDialog(
                        info = info,
                        download = updateDownload,
                        onDownload = { startUpdateDownload(info) },
                        onCancelDownload = { cancelUpdateDownload() },
                        onDismiss = { updatePrompt = null },
                    )
                }

                // 桌面快捷方式「今日支出」：轻量今日汇总
                if (todayBrief) {
                    TodayBriefDialog(
                        data = data,
                        onDismiss = { todayBrief = false },
                        onAdd = {
                            todayBrief = false
                            overlay = QzOverlay.TxEditor(null, "expense")
                        },
                        onEdit = { tx ->
                            todayBrief = false
                            sharedHero.clear()
                            overlay = QzOverlay.TxEditor(tx, tx.type)
                        },
                    )
                }

                // 深浅色 / 玻璃质感切换：整页交叉淡入
                ThemeSwitchVeil(dark = c.dark, glass = glassEnabled, modifier = Modifier.matchParentSize())
                // 成功打勾 / 失败抖动反馈（主窗口内，盖在页面与 Dock 之上）
                MotionFeedbackHost(motionFeedback, Modifier.align(Alignment.Center))

                // 账号弹层：本机模式点「登录 / 注册」；已登录点账号入口查看信息或退出
                if (authDialog) {
                    AuthDialog(
                        vm = vm,
                        onDismiss = { authDialog = false },
                        onSuccess = { authDialog = false },
                    )
                }
                val signedInAccount: CloudUser? = (authState as? AuthState.SignedIn)?.user
                // 退出登录确认：明确告诉用户本地账目保留、云端数据不删
                if (logoutConfirm) {
                    ConfirmDialog(
                        title = "退出登录",
                        message = "退出后，这台手机上的账目会保留，云端数据也不会删除；重新登录同一个账号就能继续同步。确定要退出登录吗？",
                        confirmText = "退出登录",
                        dismissText = "取消",
                        danger = false,
                        onConfirm = {
                            logoutConfirm = false
                            vm.logout()
                            toast(appContext, "已退出登录，本地账目已保留")
                        },
                        onDismiss = { logoutConfirm = false },
                    )
                }
                if (changePasswordDialog && signedInAccount != null) {
                    ChangePasswordDialog(
                        vm = vm,
                        email = signedInAccount.email,
                        onDismiss = { changePasswordDialog = false },
                        onSuccess = {
                            changePasswordDialog = false
                            toast(appContext, "密码已修改，其他设备需要用新密码重新登录")
                        },
                    )
                }
                if (deleteAccountDialog && signedInAccount != null) {
                    DeleteAccountDialog(
                        vm = vm,
                        email = signedInAccount.email,
                        onDismiss = { deleteAccountDialog = false },
                        onDeleted = { note ->
                            deleteAccountDialog = false
                            toast(appContext, "账号已注销，云端数据已删除；$note", long = true)
                        },
                    )
                }
            }
        }
    }
}

/** 隐藏页延迟同步账本快照：先等可见页保存 / 弹层退场动画走完，再逐页错帧喂最新数据 */
private const val HIDDEN_SYNC_START_MS = 360L

/** 相邻两个隐藏页同步之间至少间隔一帧以上，避免多个页面的指标重算挤在同一帧 */
private const val HIDDEN_SYNC_GAP_MS = 90L

private val SheetPages = setOf(
    QzPage.Insights, QzPage.Review, QzPage.Annual, QzPage.Adjustments,
    QzPage.Duplicates, QzPage.Notifications, QzPage.AiSettings,
    QzPage.Categories, QzPage.Recurring, QzPage.Data,
    QzPage.Accounts, QzPage.Budgets, QzPage.Privacy, QzPage.SyncIssues,
)

private fun QzOverlay.isSheetOverlay(): Boolean = when (this) {
    is QzOverlay.TxEditor, is QzOverlay.SubEditor, is QzOverlay.ProfileStats -> true
    is QzOverlay.Page -> page in SheetPages
    else -> false
}
