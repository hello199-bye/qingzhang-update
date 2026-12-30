package com.xiaoman.ledger.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoman.ledger.BuildConfig
import com.xiaoman.ledger.domain.AiAnalysis
import com.xiaoman.ledger.domain.AiConfig
import com.xiaoman.ledger.domain.BillImport
import com.xiaoman.ledger.domain.BillRule
import com.xiaoman.ledger.domain.CsvIo
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Ids
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.NotifyPrefs
import com.xiaoman.ledger.domain.RefundMerge
import com.xiaoman.ledger.domain.isAccountInUse
import com.xiaoman.ledger.notify.Reminders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 未登录 / 游客 / 新账号的默认昵称；账号自己的昵称按 uid 独立保存在偏好设置里 */
private const val DEFAULT_PROFILE_NAME = "青账"

class LedgerViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext: Context = application.applicationContext
    val prefs = AppPrefs(appContext)

    // ---- 云端账号（腾讯云开发 CloudBase HTTP API；只放环境 ID，不放任何密钥） ----
    private val sessionStore = CloudSessionStore(appContext)
    private val cloudEnvId: String = BuildConfig.CLOUDBASE_ENV_ID.trim()
    private val cloudApi: CloudBaseAuthApi? = if (cloudEnvId.isNotBlank()) {
        CloudBaseAuthApi(
            baseUrl = "https://$cloudEnvId.api.tcloudbasegateway.com",
            clientId = cloudEnvId,
            deviceId = sessionStore.deviceId(),
        )
    } else null
    private val cloudAuth = CloudAuthManager(cloudApi, sessionStore)
    private val cloudSyncBaseUrl: String = if (cloudEnvId.isNotBlank()) {
        "https://$cloudEnvId.api.tcloudbasegateway.com"
    } else ""

    // ---- 账目上云同步状态（只保存同步元数据/待传队列，不改变 ledger.json 结构） ----
    private val _syncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    /** 需要手动处理的同步异常列表（云端记录损坏 / 同时间戳内容冲突） */
    private val _syncIssues = MutableStateFlow<List<SyncIssue>>(emptyList())
    val syncIssues: StateFlow<List<SyncIssue>> = _syncIssues.asStateFlow()

    /** 账号安全操作（改密码 / 注销）进行中 */
    private val _accountBusy = MutableStateFlow(false)
    val accountBusy: StateFlow<Boolean> = _accountBusy.asStateFlow()

    /** 当前同步所属云账号 id（JWT sub）；未登录 / 离线访客为空 */
    @Volatile
    private var activeUserId: String? = null
    /** 本地账本文件作用域：空串 = 访客账本 ledger.json；账号 = 该账号独立的 ledger_<uid>.json */
    @Volatile
    private var ledgerScope: String = ""
    private var syncStore: SyncStateStore? = null
    @Volatile
    private var syncState: SyncState? = null
    private var syncApi: CloudSyncApi? = null
    private var syncJob: Job? = null
    private var syncDebounceJob: Job? = null
    private var syncInFlight = false
    private var syncAgain = false
    private var lastSyncFailed = false
    private var ledgerFromStoredFile = false
    private val syncMutex = Mutex()
    private val syncStateWriteMutex = Mutex()
    private var networkRegistered = false

    private val _data = MutableStateFlow(LedgerData())
    val data: StateFlow<LedgerData> = _data.asStateFlow()

    private val _hydrated = MutableStateFlow(false)
    val hydrated: StateFlow<Boolean> = _hydrated.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _codeBusy = MutableStateFlow(false)
    val codeBusy: StateFlow<Boolean> = _codeBusy.asStateFlow()

    /** 登录页顶部的一次性提示（如登录已过期被退出） */
    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage.asStateFlow()

    /** 已登录但当前处于离线 / 服务暂时不可用时的提示 */
    private val _cloudNotice = MutableStateFlow<String?>(null)
    val cloudNotice: StateFlow<String?> = _cloudNotice.asStateFlow()

    private val _themePreference = MutableStateFlow(prefs.themePreference)
    val themePreference: StateFlow<String> = _themePreference.asStateFlow()

    private val _profileName = MutableStateFlow("青账")
    val profileName: StateFlow<String> = _profileName.asStateFlow()

    private val _profileAvatar = MutableStateFlow("")
    val profileAvatar: StateFlow<String> = _profileAvatar.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(prefs.hapticsEnabled)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _glassEnabled = MutableStateFlow(prefs.glassEnabled)
    val glassEnabled: StateFlow<Boolean> = _glassEnabled.asStateFlow()

    private val _dockCollapseEnabled = MutableStateFlow(prefs.dockCollapseEnabled)
    val dockCollapseEnabled: StateFlow<Boolean> = _dockCollapseEnabled.asStateFlow()

    private val _notifyPrefs = MutableStateFlow(prefs.notifyPrefs)
    val notifyPrefs: StateFlow<NotifyPrefs> = _notifyPrefs.asStateFlow()

    private val _billRules = MutableStateFlow(prefs.billRules)
    val billRules: StateFlow<List<BillRule>> = _billRules.asStateFlow()

    private data class PendingCode(val email: String, val verificationId: String)
    private var registerCode: PendingCode? = null
    private var resetCode: PendingCode? = null
    private var ledgerLoaded = false
    private var pendingLegacyJson: String? = null
    private var tokenWatchdog: Job? = null
    private var offlineNotified = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch {
                offlineNotified = false
                if (_authState.value is AuthState.SignedIn) {
                    refreshSyncStatus()
                    if (initialized && _hydrated.value) {
                        viewModelScope.launch { refreshSessionNow(force = false) }
                        requestSync()
                    }
                }
            }
        }

        override fun onLost(network: Network) {
            viewModelScope.launch { refreshSyncStatus() }
        }
    }

    init {
        // 先解析登录态：本地有令牌记录时乐观进入，是否过期 / 被撤销由随后的静默刷新判定
        val cached = cloudAuth.currentSession()
        val guestChosen = sessionStore.guestMode
        val prompted = sessionStore.cloudPrompted
        val hasLocalLedger = LedgerStore.exists(appContext)
        _authState.value = when {
            cached != null -> {
                val uid = sessionUserId(cached)
                activeUserId = uid
                ledgerScope = uid
                // 从上一版升级：把本机离线账本先备份、再采纳为当前账号的独立账本
                prepareAccountScope(uid)
                attachSync(uid)
                AuthState.SignedIn(cached.user)
            }
            guestChosen -> AuthState.Guest
            // 老用户升级：本机已有账本且第一次进入这个版本，直接沿用离线账本，不打断记账
            !prompted && hasLocalLedger -> {
                sessionStore.guestMode = true
                sessionStore.cloudPrompted = true
                AuthState.Guest
            }
            else -> {
                sessionStore.cloudPrompted = true
                AuthState.SignedOut
            }
        }
        // 资料按当前身份加载：已登录只读该账号自己的昵称/头像；游客/未登录只显示默认资料，不沿用上一账号
        if (_authState.value is AuthState.SignedIn) {
            val uid = activeUserId.orEmpty()
            // 旧版未分账号的资料只迁移给升级时仍登录着的这个账号，迁移后旧键删除
            prefs.migrateLegacyProfileTo(uid)
            loadAccountProfile(uid)
        } else {
            showDefaultProfile()
        }
        registerNetworkCallback()
        if (_authState.value is AuthState.SignedIn) {
            viewModelScope.launch {
                if (!isNetworkAvailable()) notifyOffline() else refreshSessionNow(force = false)
                refreshSyncStatus()
            }
            startTokenWatchdog()
        }
        refreshSyncStatus()
    }

    private fun sessionUserId(session: CloudSession): String =
        session.userId.takeIf { it.isNotBlank() } ?: session.user.email

    private fun registerNetworkCallback() {
        if (networkRegistered) return
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(networkCallback)
            networkRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkRegistered) return
        networkRegistered = false
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(networkCallback)
        }
    }

    /** 当前是否有可用网络（只用于决定要不要提示离线；真实连通性仍以请求结果为准） */
    private fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** 已登录状态下断网：保留令牌与会话，提示用户继续离线记账（同一次断网只提示一次） */
    private fun notifyOffline() {
        if (offlineNotified) return
        offlineNotified = true
        _cloudNotice.value = "当前网络不可用，已离线使用；恢复网络后会自动刷新登录状态并补传账目"
        refreshSyncStatus()
    }

    /** 刷新「已同步 / 同步中 / 离线待同步」小状态 */
    private fun refreshSyncStatus() {
        val signedIn = _authState.value is AuthState.SignedIn
        if (!signedIn) {
            _syncIssues.value = emptyList()
            _syncStatus.value = SyncStatus(signedIn = false)
            return
        }
        val st = syncState
        val blocked = st?.issues?.keys ?: emptySet()
        val pending = st?.outbox?.keys?.count { it !in blocked } ?: 0
        val issueCount = st?.issues?.size ?: 0
        val offline = !isNetworkAvailable()
        val syncedClean = st?.mergedOnce == true && pending == 0 && issueCount == 0 &&
            (st.lastSyncedAt > 0L || st.records.isNotEmpty() || st.cursorUpdatedAt > 0L) && !lastSyncFailed
        _syncIssues.value = st?.issues?.values?.sortedBy { it.detectedAt } ?: emptyList()
        _syncStatus.value = SyncStatus(
            signedIn = true,
            syncing = syncInFlight,
            pending = pending,
            offline = offline,
            synced = syncedClean && !syncInFlight,
            failed = lastSyncFailed && !offline && pending == 0,
            lastSyncedAt = st?.lastSyncedAt ?: 0L,
            issues = issueCount,
        )
    }

    fun clearAuthMessage() {
        _authMessage.value = null
    }

    fun clearCloudNotice() {
        _cloudNotice.value = null
    }

    /** 回到前台时检查一次：刷新令牌，并拉取云端增量 / 补传离线队列 */
    fun onAppForeground() {
        if (_authState.value !is AuthState.SignedIn) return
        if (!isNetworkAvailable()) {
            notifyOffline()
            return
        }
        offlineNotified = false
        viewModelScope.launch {
            if (cloudAuth.needsRefresh() || _cloudNotice.value != null) {
                refreshSessionNow(force = false)
            }
            if (_authState.value is AuthState.SignedIn) {
                refreshSyncStatus()
                requestSync()
            }
        }
    }

    private fun startTokenWatchdog() {
        tokenWatchdog?.cancel()
        tokenWatchdog = viewModelScope.launch {
            // 每分钟检查一次：临近过期才真正刷新；有离线待传队列时顺便自动重试
            while (isActive) {
                delay(60_000L)
                if (_authState.value is AuthState.SignedIn) {
                    if (cloudAuth.needsRefresh()) refreshSessionNow(force = false)
                    if (_authState.value is AuthState.SignedIn && isNetworkAvailable() &&
                        (syncState?.pendingCount ?: 0) > 0
                    ) {
                        requestSync()
                    }
                }
            }
        }
    }

    private suspend fun refreshSessionNow(force: Boolean) {
        if (_authState.value !is AuthState.SignedIn) return
        try {
            cloudAuth.freshAccessToken(force)
            offlineNotified = false
            _cloudNotice.value = null
        } catch (e: CloudAuthException) {
            when (e.kind) {
                AuthErrorKind.SessionExpired -> expireSession()
                AuthErrorKind.Network -> {
                    _cloudNotice.value = "当前网络不可用，已离线使用；恢复网络后会自动刷新登录状态并补传账目"
                    refreshSyncStatus()
                }
                else -> _cloudNotice.value = e.message
            }
        }
    }

    /** 刷新令牌确认失效：清本地令牌、回登录页；本地账本与待传队列原样保留，重新登录后继续同步 */
    private suspend fun expireSession() {
        syncJob?.cancel()
        syncDebounceJob?.cancel()
        syncJob = null
        syncDebounceJob = null
        syncInFlight = false
        syncAgain = false
        // 把尚未落盘的本地账本 / 同步队列写盘，再回登录页，确保数据一条不丢
        val snapshot = pendingSave ?: _data.value
        pendingSave = null
        saveJob?.cancel()
        saveJob = null
        val scope = ledgerScope
        runCatching {
            withContext(Dispatchers.IO) {
                if (scope.isNotBlank()) {
                    LedgerStore.save(appContext, snapshot, scope)
                    Reminders.scheduleNext(appContext, snapshot)
                }
                val st = syncState
                if (st != null) syncStore?.save(st)
            }
        }
        cloudAuth.clearLocal()
        tokenWatchdog?.cancel()
        tokenWatchdog = null
        sessionStore.guestMode = false
        sessionStore.cloudPrompted = true
        offlineNotified = false
        registerCode = null
        resetCode = null
        ledgerLoaded = false
        ledgerFromStoredFile = false
        activeUserId = null
        ledgerScope = ""
        syncStore = null
        syncState = null
        syncApi = null
        lastSyncFailed = false
        _data.value = LedgerData()
        showDefaultProfile()
        _cloudNotice.value = null
        _authMessage.value = "登录已过期，请重新登录"
        _authState.value = AuthState.SignedOut
        refreshSyncStatus()
    }

    val ai = AiManager(prefs, viewModelScope) { _data.value }
    val aiConfig: StateFlow<AiConfig> get() = ai.config
    val aiAnalyses: StateFlow<Map<String, AiAnalysis>> get() = ai.analyses
    val aiBusy: StateFlow<Boolean> get() = ai.busy
    val aiMessage: StateFlow<String?> get() = ai.message

    private val _dismissedDuplicates = MutableStateFlow(prefs.dismissedDuplicateGroups)
    val dismissedDuplicates: StateFlow<Set<String>> = _dismissedDuplicates.asStateFlow()

    private val _recoveryNotice = MutableStateFlow<String?>(null)
    /** 启动时账本损坏 / 从备份恢复的一次性提示文案，由界面 toast 后清空 */
    val recoveryNotice: StateFlow<String?> = _recoveryNotice.asStateFlow()

    private var initialized = false
    private var saveJob: Job? = null

    /** 防抖窗口内还没写盘的最新账本；null 表示磁盘已是最新 */
    private var pendingSave: LedgerData? = null

    fun storeExists(): Boolean = LedgerStore.exists(appContext, ledgerScope)

    fun clearRecoveryNotice() {
        _recoveryNotice.value = null
    }

    /** 首次启动：未登录时先不读账本，等用户登录或选择「先逛逛，离线使用」后再载入 */
    fun initialize(legacyJson: String?) {
        if (initialized) return
        initialized = true
        pendingLegacyJson = legacyJson
        if (_authState.value is AuthState.SignedOut) {
            prefs.legacyMigrationDone = true
            _hydrated.value = true
            refreshSyncStatus()
            return
        }
        val allowEmpty = _authState.value is AuthState.SignedIn
        viewModelScope.launch {
            loadLedger(legacyJson, allowEmptyForCloud = allowEmpty)
            prefs.legacyMigrationDone = true
            _hydrated.value = true
            refreshSyncStatus()
            if (_authState.value is AuthState.SignedIn) launchStartupSync()
        }
    }

    /** 启动 / 回到前台时触发一次同步：在线就拉增量并补传，离线只更新状态 */
    private fun launchStartupSync() {
        if (_authState.value !is AuthState.SignedIn) return
        if (!isNetworkAvailable()) {
            notifyOffline()
            return
        }
        viewModelScope.launch {
            refreshSessionNow(force = false)
            if (_authState.value is AuthState.SignedIn) {
                refreshSyncStatus()
                requestSync()
            }
        }
    }

    /** 登录成功 / 选择离线使用时，确保本机账本已经读入内存（只读一次，后续仍用同一份本地账本） */
    private suspend fun ensureLedgerLoaded() {
        if (ledgerLoaded) return
        if (!initialized) {
            initialized = true
        }
        loadLedger(pendingLegacyJson)
        prefs.legacyMigrationDone = true
        _hydrated.value = true
    }

    /**
     * 读取本机账本（旧 WebView 迁出的 JSON 作为兜底）；没有账本时创建默认账本并落盘。
     * 已登录账号尚未落过账本文件时 allowEmptyForCloud=true：先保持空账本，等云端首次合并结果再落盘，
     * 避免把默认账户/分类当成用户数据覆盖云端。
     */
    private suspend fun loadLedger(legacyJson: String? = null, allowEmptyForCloud: Boolean = false) {
        if (ledgerLoaded) return
        val scope = ledgerScope
        val launchAt = android.os.SystemClock.uptimeMillis()
        val loaded = withContext(Dispatchers.Default) { LedgerStore.loadDetailed(appContext, scope) }
        val stored = when (loaded) {
            is LedgerStore.LoadResult.Ok -> loaded.data
            is LedgerStore.LoadResult.Recovered -> loaded.data
            else -> null
        }
        val useEmpty = stored == null && legacyJson == null && allowEmptyForCloud
        val normalized = if (useEmpty) {
            LedgerData()
        } else {
            withContext(Dispatchers.Default) {
                val raw = stored ?: legacyJson?.let { LedgerStore.decode(it) } ?: createDefaultData()
                LedgerStore.normalizeLedger(raw)
            }
        }
        android.util.Log.i("QzBoot", "ledger ready +${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()}ms (background ${android.os.SystemClock.uptimeMillis() - launchAt}ms, tx=${normalized.transactions.size}, src=${loaded::class.simpleName})")
        _data.value = normalized
        ledgerLoaded = true
        ledgerFromStoredFile = stored != null
        if (!useEmpty) {
            // 只有正常读取到账本才不写盘；首次安装 / 从备份恢复 / 损坏后重建都需要落盘
            if (loaded !is LedgerStore.LoadResult.Ok) {
                persistNow(normalized, scope)
            }
            when (loaded) {
                is LedgerStore.LoadResult.Recovered -> {
                    _recoveryNotice.value = "检测到账本文件损坏，已保留损坏文件，并从上一份备份恢复了数据"
                }
                is LedgerStore.LoadResult.Corrupt -> {
                    _recoveryNotice.value = if (loaded.corruptFile.isNotBlank()) {
                        "检测到账本文件损坏，已保留损坏文件（${loaded.corruptFile}），账本已从空账本重新开始"
                    } else {
                        "检测到账本文件损坏，账本已从空账本重新开始"
                    }
                }
                else -> Unit
            }
            settleRecurring()
            withContext(Dispatchers.IO) {
                Reminders.ensureChannels(appContext)
                Reminders.scheduleNext(appContext, normalized)
            }
        }
    }

    private var settleJob: Job? = null

    fun settleRecurring() {
        if (!initialized) return
        if (settleJob?.isActive == true) return
        settleJob = viewModelScope.launch {
            val snapshot = _data.value
            // 物化规则与已有流水的去重计算放到 Default 线程，并用 Set 查重避免大数据量下 O(n²)
            val result = withContext(Dispatchers.Default) {
                LedgerMath.materializeRecurring(snapshot, Dates.todayISO())
            } ?: return@launch
            val updatedRules = result.rules.associateBy { it.id }
            val existingIds = snapshot.transactions.mapTo(HashSet()) { it.id }
            val posted = snapshot.transactions.mapNotNullTo(HashSet()) { tx -> tx.recurringId?.let { it to tx.date } }
            val additions = result.transactions.filter { tx ->
                tx.id !in existingIds && (tx.recurringId == null || (tx.recurringId to tx.date) !in posted)
            }
            update { state ->
                val known = state.transactions.mapTo(HashSet()) { it.id }
                state.copy(
                    transactions = state.transactions + additions.filter { it.id !in known },
                    recurring = state.recurring.map { updatedRules[it.id] ?: it },
                )
            }
        }
    }

    /**
     * 所有账本变更的唯一入口：直接信任各 action 产出的数据（写操作本身已保证合法性），
     * 不再每次全量 normalize，避免大账本下每次记账都 O(n) 重建并过滤全部流水。
     * 只有首次加载 / 导入 / 迁移这类外部数据入口才调用 normalizeLedger。
     */
    private fun update(transform: (LedgerData) -> LedgerData) {
        val old = _data.value
        val next = transform(old)
        _data.value = next
        // 已登录时把本地新增 / 修改 / 删除登记进同步队列（不改变 ledger.json 结构）
        if (initialized && ledgerLoaded && _authState.value is AuthState.SignedIn) {
            val changes = LedgerSyncCodec.diff(old, next)
            if (changes.isNotEmpty()) onLocalSyncChanges(changes)
        }
        pendingSave = next
        val scope = ledgerScope
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            val snapshot = pendingSave ?: return@launch
            pendingSave = null
            withContext(Dispatchers.IO) {
                LedgerStore.save(appContext, snapshot, scope)
                Reminders.scheduleNext(appContext, snapshot)
            }
        }
    }

    private fun schedulePendingSave() {
        val scope = ledgerScope
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            val snapshot = pendingSave ?: return@launch
            pendingSave = null
            withContext(Dispatchers.IO) {
                LedgerStore.save(appContext, snapshot, scope)
                Reminders.scheduleNext(appContext, snapshot)
            }
        }
    }

    /**
     * 把防抖窗口内还没落盘的账本立即写到磁盘（IO 线程）。
     * 页面进入后台时调用：否则用户刚记完一笔就划掉应用，防抖还没触发就会丢最后一次修改。
     */
    fun flushPending() {
        persistSyncStateAsync()
        val snapshot = pendingSave ?: return
        pendingSave = null
        saveJob?.cancel()
        saveJob = null
        val scope = ledgerScope
        viewModelScope.launch(Dispatchers.IO) {
            LedgerStore.save(appContext, snapshot, scope)
            Reminders.scheduleNext(appContext, snapshot)
        }
    }

    override fun onCleared() {
        super.onCleared()
        unregisterNetworkCallback()
        val scope = ledgerScope
        val snapshot = pendingSave
        pendingSave = null
        // 作用域已取消、协程不会再跑：这里同步写盘，保证 ViewModel 销毁前最后一笔修改 / 离线队列不丢
        runCatching {
            if (snapshot != null && scope.isNotBlank()) {
                LedgerStore.save(appContext, snapshot, scope)
                Reminders.scheduleNext(appContext, snapshot)
            }
            val st = syncState
            if (st != null) syncStore?.save(st)
        }
    }

    private fun persistNow(data: LedgerData, scope: String = ledgerScope) {
        viewModelScope.launch(Dispatchers.IO) { LedgerStore.save(appContext, data, scope) }
    }

    // ---------------- 账目上云同步 ----------------

    /**
     * 首次把本机离线账本归入某个云账号：
     * 先自动备份一份本地 ledger.json（ledger.before-merge-<时间>.json），再复制为该账号独立的 ledger_<uid>.json，
     * 然后移除访客账本，避免同一台设备换账号登录时把上一个账号 / 访客的数据带给新账号。
     */
    private fun prepareAccountScope(uid: String) {
        if (uid.isBlank()) return
        if (LedgerStore.exists(appContext, uid)) return
        val rootMain = File(appContext.filesDir, "ledger.json")
        if (!rootMain.exists()) return
        runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            var backup = File(appContext.filesDir, "ledger.before-merge-$stamp.json")
            var n = 1
            while (backup.exists()) {
                backup = File(appContext.filesDir, "ledger.before-merge-$stamp-$n.json")
                n++
            }
            rootMain.copyTo(backup, overwrite = true)
            val data = LedgerStore.load(appContext, "")
            if (data != null) LedgerStore.save(appContext, data, uid)
            // 访客账本已归属该账号：移除根文件，防止后续其他账号再次采纳
            rootMain.delete()
            File(appContext.filesDir, "ledger.json.bak").delete()
            File(appContext.filesDir, "ledger.json.tmp").delete()
        }
    }

    private fun attachSync(uid: String) {
        syncStore = SyncStateStore(appContext, uid)
        syncState = syncStore?.load() ?: SyncState(userId = uid)
        syncApi = if (cloudSyncBaseUrl.isNotBlank()) CloudSyncApi(cloudSyncBaseUrl, uid) else null
        lastSyncFailed = false
        syncInFlight = false
        syncAgain = false
    }

    private fun detachSync() {
        syncJob?.cancel()
        syncDebounceJob?.cancel()
        syncJob = null
        syncDebounceJob = null
        syncInFlight = false
        syncAgain = false
        syncStore = null
        syncState = null
        syncApi = null
        lastSyncFailed = false
    }

    private fun persistSyncStateAsync() {
        val store = syncStore ?: return
        val uid = activeUserId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            syncStateWriteMutex.withLock {
                val latest = syncState?.takeIf { it.userId == uid } ?: return@withLock
                store.save(latest)
            }
        }
    }

    /** 本地新增 / 修改 / 删除后尽快上传：入队并防抖触发同步（不阻塞当前记账操作） */
    private fun onLocalSyncChanges(changes: List<LocalChange>) {
        val current = syncState ?: return
        val next = LedgerSyncMerge.enqueueLocalChanges(current, changes, System.currentTimeMillis())
        if (next == current) return
        syncState = next
        persistSyncStateAsync()
        refreshSyncStatus()
        if (!isNetworkAvailable()) notifyOffline()
        syncDebounceJob?.cancel()
        syncDebounceJob = viewModelScope.launch {
            delay(SYNC_DEBOUNCE_MS)
            requestSync()
        }
    }

    private fun requestSync() {
        if (_authState.value !is AuthState.SignedIn) return
        if (!initialized || !_hydrated.value) return
        if (syncApi == null || syncStore == null) return
        if (!isNetworkAvailable()) {
            refreshSyncStatus()
            return
        }
        if (syncInFlight) {
            syncAgain = true
            return
        }
        syncDebounceJob?.cancel()
        syncDebounceJob = null
        syncJob?.cancel()
        syncInFlight = true
        lastSyncFailed = false
        refreshSyncStatus()
        syncJob = viewModelScope.launch {
            try {
                do {
                    syncAgain = false
                    runSyncCore()
                } while (syncAgain && _authState.value is AuthState.SignedIn)
            } finally {
                syncInFlight = false
                refreshSyncStatus()
            }
        }
    }

    private suspend fun <T> withSyncAuth(block: suspend (String) -> T): T {
        val first = cloudAuth.freshAccessToken(force = false)
        return try {
            block(first)
        } catch (e: SyncHttpException) {
            if (!e.authExpired) throw e
            // 令牌过期：先强制刷新一次再重试；刷新失败（会话失效）由上层回登录页并保留本地数据
            val second = cloudAuth.freshAccessToken(force = true)
            try {
                block(second)
            } catch (e2: SyncHttpException) {
                if (e2.authExpired) {
                    throw CloudAuthException(
                        AuthErrorKind.SessionExpired,
                        CloudAuthErrors.messageFor(AuthErrorKind.SessionExpired),
                        e2.code,
                        e2.status,
                    )
                }
                throw e2
            }
        }
    }

    /** 挂起式保存合并后的账本；期间若用户又记了一笔，防抖落盘会继续把更新的版本写下去 */
    private suspend fun persistMergedLedger(next: LedgerData) {
        val scope = ledgerScope
        _data.value = next
        pendingSave = next
        saveJob?.cancel()
        saveJob = null
        withContext(Dispatchers.IO) {
            LedgerStore.save(appContext, next, scope)
            runCatching { Reminders.scheduleNext(appContext, next) }
        }
        if (pendingSave === next) {
            pendingSave = null
        } else {
            schedulePendingSave()
        }
    }

    /**
     * 首次登录合并：云端已有、本地为空 -> 全量下载；本地已有、云端为空 -> 全量上传；
     * 两边都有 -> 按 ID 合并去重（本地独有上传，云端独有下载，同 ID 采用云端版本，含删除墓碑）。
     * 返回 false 表示网络失败/未配置，稍后重试。
     */
    private suspend fun initialCloudMergeIfNeeded(
        createDefaultsWhenBothEmpty: Boolean,
    ): Boolean {
        val api = syncApi ?: return false
        val cur = syncState ?: return false
        if (cur.mergedOnce) return true
        if (!isNetworkAvailable()) return false
        val cloud = ArrayList<CloudRecord>()
        var afterAt = 0L
        var afterId = ""
        while (true) {
            val page = withSyncAuth { token -> api.pull(token, afterAt, afterId, CloudSyncApi.PAGE_SIZE) }
            if (page.isEmpty()) break
            cloud.addAll(page)
            val last = page.last()
            if (last.updatedAt == afterAt && last.recordId == afterId) break
            afterAt = last.updatedAt
            afterId = last.recordId
            if (page.size < CloudSyncApi.PAGE_SIZE) break
        }
        var outcome = LedgerSyncMerge.initialMerge(_data.value, cur, cloud, System.currentTimeMillis())
        var nextLedger = outcome.ledger
        var nextState = outcome.state
        if (createDefaultsWhenBothEmpty && LedgerSyncCodec.snapshot(nextLedger).isEmpty()) {
            // 全新安装且云端也没有数据：生成默认账户/分类并排队上传，保证登录后马上能记账
            val defaults = createDefaultData()
            val extra = LedgerSyncCodec.diff(LedgerData(), defaults)
            nextState = LedgerSyncMerge.enqueueLocalChanges(nextState, extra, System.currentTimeMillis())
            nextLedger = defaults
        }
        if (nextLedger != _data.value) {
            persistMergedLedger(nextLedger)
        } else {
            val scope = ledgerScope
            withContext(Dispatchers.IO) { LedgerStore.save(appContext, nextLedger, scope) }
        }
        syncState = nextState
        ledgerFromStoredFile = true
        persistSyncStateAsync()
        refreshSyncStatus()
        return true
    }

    private suspend fun runSyncCore() {
        val api = syncApi ?: return
        if (_authState.value !is AuthState.SignedIn) return
        syncMutex.withLock {
            try {
                var st = syncState ?: return@withLock
                if (!st.mergedOnce) {
                    if (!isNetworkAvailable()) {
                        refreshSyncStatus()
                        return@withLock
                    }
                    val ok = initialCloudMergeIfNeeded(!ledgerFromStoredFile)
                    if (!ok) {
                        refreshSyncStatus()
                        return@withLock
                    }
                    st = syncState ?: return@withLock
                }
                // 1) 增量拉取云端变更（本地修改较新的保留在 outbox，稍后上传）
                while (true) {
                    if (_authState.value !is AuthState.SignedIn) return@withLock
                    val cur = syncState ?: return@withLock
                    val page = withSyncAuth { token -> api.pull(token, cur.cursorUpdatedAt, cur.cursorRecordId) }
                    if (page.isEmpty()) break
                    val outcome = LedgerSyncMerge.mergeIncremental(_data.value, cur, page)
                    if (outcome.ledgerChanged) persistMergedLedger(outcome.ledger)
                    if (outcome.stateChanged || outcome.ledgerChanged) {
                        syncState = outcome.state
                        persistSyncStateAsync()
                    }
                    refreshSyncStatus()
                    if (page.size < CloudSyncApi.PAGE_SIZE) break
                    val after = syncState ?: return@withLock
                    if (after.cursorUpdatedAt == cur.cursorUpdatedAt && after.cursorRecordId == cur.cursorRecordId) break
                }
                // 2) 上传离线队列：按批上传，成功一批才从队列移除；失败保留队列稍后重试
                //    有未处理异常（云端损坏 / 冲突）的记录先不上传，等用户在异常页明确选择，避免静默覆盖云端
                while (true) {
                    if (_authState.value !is AuthState.SignedIn) return@withLock
                    val cur = syncState ?: return@withLock
                    val blockedKeys = cur.issues.keys
                    val batch = cur.outbox.values
                        .filter { LedgerSyncCodec.key(it.kind, it.recordId) !in blockedKeys }
                        .take(CloudSyncApi.PUSH_BATCH)
                    if (batch.isEmpty()) break
                    withSyncAuth { token -> api.push(token, batch) }
                    val latest = syncState ?: return@withLock
                    val remaining = latest.outbox.toMutableMap()
                    for (op in batch) {
                        val key = LedgerSyncCodec.key(op.kind, op.recordId)
                        // 只移除上传期间没有被更新修改替换过的条目
                        if (remaining[key]?.updatedAt == op.updatedAt) remaining.remove(key)
                    }
                    syncState = latest.copy(outbox = remaining, lastSyncedAt = System.currentTimeMillis())
                    persistSyncStateAsync()
                    refreshSyncStatus()
                }
                val done = syncState
                if (done != null) {
                    syncState = done.copy(lastSyncedAt = System.currentTimeMillis())
                    persistSyncStateAsync()
                }
                lastSyncFailed = false
                refreshSyncStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudAuthException) {
                handleSyncFailure(e)
            } catch (e: SyncHttpException) {
                if (e.authExpired) expireSession() else {
                    lastSyncFailed = true
                    refreshSyncStatus()
                }
            } catch (e: Exception) {
                lastSyncFailed = true
                refreshSyncStatus()
            }
        }
    }

    private suspend fun handleSyncFailure(e: CloudAuthException) {
        when (e.kind) {
            AuthErrorKind.SessionExpired -> expireSession()
            AuthErrorKind.Network -> {
                // 网络故障：保留令牌、账本与队列，恢复网络后自动补传
                _cloudNotice.value = "当前网络不可用，已离线使用；恢复网络后会自动刷新登录状态并补传账目"
                refreshSyncStatus()
            }
            else -> {
                lastSyncFailed = true
                refreshSyncStatus()
            }
        }
    }

    private fun upsert(list: List<Transaction>, item: Transaction): List<Transaction> {
        val index = list.indexOfFirst { it.id == item.id }
        return if (index == -1) list + item else list.toMutableList().also { it[index] = item }
    }

    // ---------------- 流水 ----------------

    fun saveTransaction(tx: Transaction) = update { state ->
        // 支出金额被调小到低于已关联退款合计时，兜底取消超出的退款（还原为独立收入）
        val base = if (tx.type == "expense") RefundMerge.fitExpenseRefunds(state, tx.id, tx.amount) else state
        val dropped = if (tx.type == "expense") emptyList()
        else base.adjustments.filter { it.transactionId == tx.id }
        val adjustments = if (tx.type == "expense") base.adjustments
        else base.adjustments.filter { it.transactionId != tx.id }
        // 支出改成收入 / 转账：原关联退款还原为独立收入，避免原收入丢失
        val restored = dropped.filter { it.linkedTransaction != null }
        val restoredTxs = RefundMerge.restoreLinkedIncomes(base, restored)
        base.copy(
            transactions = upsert(base.transactions, tx) + restoredTxs,
            adjustments = adjustments,
        )
    }

    fun deleteTransaction(id: String) = update { state ->
        val removed = state.adjustments.filter { it.transactionId == id }
        // 删除合并后的支出时，关联退款的原收入还原为独立流水（删除本身仍可撤销）
        val restored = RefundMerge.restoreLinkedIncomes(state, removed)
        state.copy(
            transactions = state.transactions.filter { it.id != id } + restored,
            adjustments = state.adjustments.filter { it.transactionId != id },
        )
    }

    /** 删除并返回快照，供界面弹「撤销」；快照含关联的退款/报销记录 */
    fun deleteTransactionWithUndo(id: String): DeletedSnapshot? {
        val state = _data.value
        val tx = state.transactions.firstOrNull { it.id == id } ?: return null
        val adjustments = state.adjustments.filter { it.transactionId == id }
        deleteTransaction(id)
        return DeletedSnapshot(tx, adjustments)
    }

    /** 撤销删除：把流水和它的退款/报销记录原样放回（已存在的不会重复插入；还原出来的关联收入会收回） */
    fun restoreDeleted(snapshot: DeletedSnapshot) = update { state ->
        val tx = snapshot.transaction
        val restoredIds = snapshot.adjustments.mapNotNull { it.linkedTransaction?.id }.toSet()
        val base = state.transactions.filter { it.id !in restoredIds }
        val transactions = if (base.any { it.id == tx.id }) base else base + tx
        val adjustments = state.adjustments + snapshot.adjustments.filter { a -> state.adjustments.none { it.id == a.id } }
        state.copy(transactions = transactions, adjustments = adjustments)
    }

    // ---------------- 关联退款合并 ----------------

    /** 把一笔收入关联为某笔支出的退款并合并显示；成功返回 true */
    fun linkRefund(expenseId: String, incomeId: String): Boolean {
        val current = _data.value
        if (RefundMerge.link(current, expenseId, incomeId, System.currentTimeMillis()) == null) return false
        update { state -> RefundMerge.link(state, expenseId, incomeId, System.currentTimeMillis()) ?: state }
        return true
    }

    /** 取消支出上的关联退款（可指定单条 adjustmentId，不传则取消该支出全部），恢复成独立流水；成功返回 true */
    fun unlinkRefund(expenseId: String, adjustmentId: String? = null): Boolean {
        val current = _data.value
        if (RefundMerge.unlink(current, expenseId, adjustmentId) == null) return false
        update { state -> RefundMerge.unlink(state, expenseId, adjustmentId) ?: state }
        return true
    }

    fun isRefundPairIgnored(expenseId: String, incomeId: String): Boolean =
        "${expenseId}|${incomeId}" in prefs.ignoredRefundPairs

    /** 忽略一条疑似退款提示：记住这一对，以后不再重复提示 */
    fun ignoreRefundPair(expenseId: String, incomeId: String) {
        val next = prefs.ignoredRefundPairs + "${expenseId}|${incomeId}"
        prefs.ignoredRefundPairs = next
    }

    // ---------------- 账户 ----------------

    fun accountInUse(state: LedgerData, id: String): Boolean = isAccountInUse(state, id)

    fun saveAccount(account: Account) = update { state ->
        val list = state.accounts.toMutableList()
        val index = list.indexOfFirst { it.id == account.id }
        if (index == -1) list.add(account) else list[index] = account
        state.copy(accounts = list)
    }

    /** 返回 false 表示账户已被账单占用，不能删除 */
    fun deleteAccount(id: String): Boolean {
        if (accountInUse(_data.value, id)) return false
        update { state -> state.copy(accounts = state.accounts.filter { it.id != id }) }
        return true
    }

    /** 拖动排序：按传入 id 顺序重排账户，立即落盘 */
    fun reorderAccounts(orderedIds: List<String>) = update { state ->
        val byId = state.accounts.associateBy { it.id }
        val ordered = orderedIds.mapNotNull { byId[it] }
        val rest = state.accounts.filter { it.id !in orderedIds }
        state.copy(accounts = ordered + rest)
    }

    // ---------------- 分类 ----------------

    fun categoryInUse(state: LedgerData, id: String): Boolean =
        state.transactions.any { it.categoryId == id || it.splits?.any { s -> s.categoryId == id } == true } ||
            state.adjustments.any { it.linkedTransaction?.categoryId == id } ||
            state.recurring.any { it.categoryId == id } || state.subscriptions.any { it.ledgerCategoryId == id }

    fun saveCategory(category: Category) = update { state ->
        val list = state.categories.toMutableList()
        val index = list.indexOfFirst { it.id == category.id }
        if (index == -1) list.add(category) else list[index] = category
        state.copy(categories = list)
    }

    /** 拖动排序：只调整传入分类在原列表位置上的顺序（支出的位置仍归支出、收入仍归收入），立即落盘 */
    fun reorderCategories(orderedIds: List<String>) = update { state ->
        val byId = state.categories.associateBy { it.id }
        val queue = orderedIds.mapNotNull { byId[it] }.toMutableList()
        val set = orderedIds.toSet()
        val list = state.categories.map { cat -> if (cat.id in set) queue.removeFirstOrNull() ?: cat else cat }
        state.copy(categories = list)
    }

    fun deleteCategory(id: String): Boolean {
        if (categoryInUse(_data.value, id)) return false
        update { state ->
            state.copy(
                categories = state.categories.filter { it.id != id },
                budgets = state.budgets.filter { it.categoryId != id },
            )
        }
        return true
    }

    // ---------------- 预算 ----------------

    fun setBudgets(budgets: List<Budget>) = update { state ->
        val unique = LinkedHashMap<String, Budget>()
        for (budget in budgets) if (budget.categoryId.isNotBlank() && budget.amount > 0) unique[budget.categoryId] = budget
        state.copy(budgets = unique.values.toList())
    }

    fun setBudget(categoryId: String, amount: Long) = update { state ->
        val others = state.budgets.filter { it.categoryId != categoryId }
        state.copy(budgets = if (amount > 0) others + Budget(categoryId, amount) else others)
    }

    // ---------------- 定期账单 ----------------

    fun saveRecurring(rule: RecurringRule) = update { state ->
        val list = state.recurring.toMutableList()
        val index = list.indexOfFirst { it.id == rule.id }
        if (index == -1) list.add(rule) else list[index] = rule
        state.copy(recurring = list)
    }

    fun deleteRecurring(id: String) = update { state ->
        state.copy(recurring = state.recurring.filter { it.id != id })
    }

    fun toggleRecurring(id: String) = update { state ->
        state.copy(recurring = state.recurring.map { if (it.id == id) it.copy(active = !it.active) else it })
    }

    // ---------------- 订阅 ----------------

    fun saveSubscription(subscription: Subscription) = update { state ->
        val shouldLink = subscription.autoPost &&
            subscription.status == "auto" &&
            subscription.currency == "CNY" &&
            subscription.cycle != "once" &&
            subscription.accountId.isNotBlank() &&
            subscription.ledgerCategoryId.isNotBlank() &&
            !LedgerMath.subscriptionEndedByDate(subscription)
        val existing = state.recurring.find { it.subscriptionId == subscription.id }
        val others = state.recurring.filter { it.subscriptionId != subscription.id }
        val frequency = if (subscription.cycle == "once") "yearly" else subscription.cycle
        val recurring = when {
            existing != null -> others + existing.copy(
                name = subscription.name,
                amount = subscription.amount,
                categoryId = subscription.ledgerCategoryId,
                accountId = subscription.accountId,
                frequency = frequency,
                nextDate = LedgerMath.nextRenewalISO(subscription),
                anchorDate = subscription.startDate,
                note = "订阅自动记账",
                active = shouldLink,
                endDate = subscription.endDate,
            )
            shouldLink -> others + RecurringRule(
                id = Ids.new("rec"),
                name = subscription.name,
                type = "expense",
                amount = subscription.amount,
                categoryId = subscription.ledgerCategoryId,
                accountId = subscription.accountId,
                frequency = frequency,
                nextDate = LedgerMath.nextRenewalISO(subscription),
                anchorDate = subscription.startDate,
                note = "订阅自动记账",
                active = true,
                createdAt = System.currentTimeMillis(),
                subscriptionId = subscription.id,
                endDate = subscription.endDate,
            )
            else -> others
        }
        val subs = state.subscriptions.toMutableList()
        val index = subs.indexOfFirst { it.id == subscription.id }
        if (index == -1) subs.add(subscription) else subs[index] = subscription
        state.copy(subscriptions = subs, recurring = recurring)
    }

    fun deleteSubscription(id: String) = update { state ->
        state.copy(
            subscriptions = state.subscriptions.filter { it.id != id },
            recurring = state.recurring.filter { it.subscriptionId != id },
        )
    }

    // ---------------- 整库 ----------------

    fun replaceAll(data: LedgerData) {
        snapshotCurrent()
        update { _ -> data }
    }

    fun resetAll() {
        snapshotCurrent()
        update { _ -> createDefaultData() }
    }

    /** 把当前账本立即存一份本地历史备份（清空 / 覆盖 / 恢复前兜底，失败不影响主流程） */
    private fun snapshotCurrent() {
        val snapshot = _data.value
        val scope = ledgerScope
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { LedgerStore.snapshot(appContext, snapshot, scope) }
        }
    }

    /** 本地历史备份列表（从新到旧，最多 7 份） */
    fun localBackups(): List<LedgerStore.BackupInfo> =
        runCatching { LedgerStore.listBackups(appContext, ledgerScope) }.getOrDefault(emptyList())

    /** 恢复到某份本地历史备份；恢复前会先把当前账本存一份，返回 false 表示备份文件已损坏/不存在 */
    fun restoreLocalBackup(info: LedgerStore.BackupInfo): Boolean {
        val restored = LedgerStore.loadBackup(appContext, info.file) ?: return false
        snapshotCurrent()
        update { _ -> restored }
        return true
    }

    fun exportJson(): String = LedgerStore.encode(_data.value)

    fun importJson(raw: String): Boolean {
        val parsed = LedgerStore.decode(raw) ?: return false
        update { _ -> parsed }
        return true
    }

    // ---------------- 偏好 ----------------

    fun setThemePreference(value: String) {
        prefs.themePreference = value
        _themePreference.value = value
    }

    // ---- 个人资料：按账号作用域保存，退出登录只清界面展示，不删账号已保存的资料 ----

    private fun loadAccountProfile(scope: String) {
        if (scope.isBlank()) {
            showDefaultProfile()
            return
        }
        _profileName.value = prefs.loadProfileName(scope, DEFAULT_PROFILE_NAME)
        _profileAvatar.value = prefs.loadProfileAvatar(scope)
    }

    /** 游客 / 未登录 / 退出登录后的界面展示：恢复默认头像与默认名，不保留上一账号的昵称头像 */
    private fun showDefaultProfile() {
        _profileName.value = DEFAULT_PROFILE_NAME
        _profileAvatar.value = ""
    }

    private fun currentProfileScope(): String =
        if (_authState.value is AuthState.SignedIn) ledgerScope.ifBlank { activeUserId.orEmpty() } else ""

    fun setProfileName(name: String) {
        val scope = currentProfileScope()
        if (scope.isBlank()) return
        val trimmed = name.trim().take(12).ifBlank { DEFAULT_PROFILE_NAME }
        prefs.saveProfileName(scope, trimmed)
        _profileName.value = trimmed
    }

    fun setProfileAvatar(path: String?) {
        val scope = currentProfileScope()
        if (scope.isBlank()) return
        val clean = path?.trim().orEmpty()
        prefs.saveProfileAvatar(scope, clean)
        _profileAvatar.value = clean
    }

    // ---------------- 云端账号：注册 / 登录 / 忘记密码 / 离线使用 / 退出 ----------------

    /** 注册第一步：给邮箱发验证码（CloudBase usage=email，注册场景 target=ANY） */
    fun sendRegisterCode(
        email: String,
        onError: (String) -> Unit = {},
        onSuccess: (alreadyRegistered: Boolean) -> Unit = {},
    ) {
        if (_codeBusy.value) return
        val clean = AuthRules.normalizeEmail(email)
        AuthRules.validateEmail(clean)?.let { onError(it); return }
        _codeBusy.value = true
        viewModelScope.launch {
            try {
                val challenge = cloudAuth.apiOrThrow().sendVerificationCode(clean, usage = "email", target = "ANY")
                if (challenge.isRegistered == true) {
                    registerCode = null
                    onError(CloudAuthErrors.messageFor(AuthErrorKind.AlreadyRegistered))
                } else {
                    registerCode = PendingCode(clean, challenge.id)
                    onSuccess(false)
                }
            } catch (e: CloudAuthException) {
                onError(e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError("验证码发送失败，请检查网络后重试")
            } finally {
                _codeBusy.value = false
            }
        }
    }

    /** 注册：校验验证码后创建云端账号，并直接进入已登录状态 */
    fun register(
        email: String,
        code: String,
        password: String,
        confirm: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (_authBusy.value) return
        val clean = AuthRules.normalizeEmail(email)
        AuthRules.validateEmail(clean)?.let { onError(it); return }
        AuthRules.validateCode(code)?.let { onError(it); return }
        AuthRules.validatePassword(password)?.let { onError(it); return }
        AuthRules.validateConfirm(password, confirm)?.let { onError(it); return }
        val pending = registerCode
        if (pending == null || pending.email != clean) {
            onError("请先点击「获取验证码」，把收到的验证码填进来")
            return
        }
        _authBusy.value = true
        viewModelScope.launch {
            try {
                val api = cloudAuth.apiOrThrow()
                val token = api.verifyCode(pending.verificationId, code.trim())
                val tokens = api.signUp(clean, token, password)
                registerCode = null
                enterSignedIn(tokens, clean)
                onSuccess()
            } catch (e: CloudAuthException) {
                onError(e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError("注册失败，请检查网络后重试")
            } finally {
                _authBusy.value = false
            }
        }
    }

    /** 登录：邮箱 + 密码，错误分类给出说人话的提示（账号不存在 / 密码错误 / 网络失败分开） */
    fun login(
        email: String,
        password: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (_authBusy.value) return
        val clean = AuthRules.normalizeEmail(email)
        AuthRules.validateEmail(clean)?.let { onError(it); return }
        if (password.isEmpty()) {
            onError("请输入密码")
            return
        }
        _authBusy.value = true
        viewModelScope.launch {
            try {
                val tokens = cloudAuth.apiOrThrow().signIn(clean, password)
                enterSignedIn(tokens, clean)
                onSuccess()
            } catch (e: CloudAuthException) {
                onError(e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError("登录失败，请检查网络后重试")
            } finally {
                _authBusy.value = false
            }
        }
    }

    /** 忘记密码第一步：给已注册邮箱发找回验证码（CloudBase usage=recovery，target=USER） */
    fun sendResetCode(
        email: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (_codeBusy.value) return
        val clean = AuthRules.normalizeEmail(email)
        AuthRules.validateEmail(clean)?.let { onError(it); return }
        _codeBusy.value = true
        viewModelScope.launch {
            try {
                val challenge = cloudAuth.apiOrThrow().sendVerificationCode(clean, usage = "recovery", target = "USER")
                if (challenge.isRegistered == false) {
                    resetCode = null
                    onError(CloudAuthErrors.messageFor(AuthErrorKind.NotRegistered))
                } else {
                    resetCode = PendingCode(clean, challenge.id)
                    onSuccess()
                }
            } catch (e: CloudAuthException) {
                onError(e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError("验证码发送失败，请检查网络后重试")
            } finally {
                _codeBusy.value = false
            }
        }
    }

    /** 忘记密码第二步：验证码校验通过后重置密码，并用新密码自动登录 */
    fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
        confirm: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (_authBusy.value) return
        val clean = AuthRules.normalizeEmail(email)
        AuthRules.validateEmail(clean)?.let { onError(it); return }
        AuthRules.validateCode(code)?.let { onError(it); return }
        AuthRules.validatePassword(newPassword)?.let { onError(it); return }
        AuthRules.validateConfirm(newPassword, confirm)?.let { onError(it); return }
        val pending = resetCode
        if (pending == null || pending.email != clean) {
            onError("请先点击「获取验证码」，把收到的验证码填进来")
            return
        }
        _authBusy.value = true
        viewModelScope.launch {
            try {
                val api = cloudAuth.apiOrThrow()
                val token = api.verifyCode(pending.verificationId, code.trim())
                api.resetPassword(clean, token, newPassword)
                resetCode = null
                // 重置成功后自动用新密码登录；若登录这一步失败（如刚好断网），密码已经改好，提示回登录页
                val tokens = try {
                    api.signIn(clean, newPassword)
                } catch (e: CloudAuthException) {
                    onError("密码已重置成功，请返回登录页用新密码登录")
                    return@launch
                }
                enterSignedIn(tokens, clean)
                onSuccess()
            } catch (e: CloudAuthException) {
                onError(e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError("重置密码失败，请检查网络后重试")
            } finally {
                _authBusy.value = false
            }
        }
    }

    /** 不登录，离线使用：沿用本机访客账本（没有则新建默认账本），之后登录再合并 */
    fun continueOffline(onDone: () -> Unit = {}) {
        if (_authBusy.value) return
        _authBusy.value = true
        viewModelScope.launch {
            try {
                detachSync()
                activeUserId = null
                ledgerScope = ""
                ledgerLoaded = false
                ledgerFromStoredFile = false
                sessionStore.guestMode = true
                sessionStore.cloudPrompted = true
                _authMessage.value = null
                _cloudNotice.value = null
                // 游客状态只显示默认资料，不沿用上一账号的昵称头像
                showDefaultProfile()
                ensureLedgerLoaded()
                _authState.value = AuthState.Guest
                refreshSyncStatus()
            } finally {
                _authBusy.value = false
                onDone()
            }
        }
    }

    /**
     * 退出登录：只清掉本地登录令牌和界面上上一账号的个人资料展示，留在游客（离线）状态，不再跳整页登录页。
     * 当前账号独立的本地账本 ledger_<uid>.json、同步元数据、待传队列、按 uid 保存的昵称头像都保留
     * （重新登录同一账号即可恢复）；访客账本与账号账本互相隔离，退出后界面切回访客自己的账本，密码从来没有存在本地。
     */
    fun logout(onDone: () -> Unit = {}) {
        if (_authBusy.value) return
        _authBusy.value = true
        viewModelScope.launch {
            val scope = ledgerScope
            val store = syncStore
            val state = syncState
            try {
                syncJob?.cancel()
                syncDebounceJob?.cancel()
                syncInFlight = false
                syncAgain = false
                val accessToken = cloudAuth.currentSession()?.accessToken.orEmpty()
                if (accessToken.isNotBlank()) {
                    // 通知服务端撤销本次会话的 refresh_token；断网 / 失败不阻塞本地退出
                    cloudAuth.signOutRemote(accessToken)
                }
            } finally {
                cloudAuth.clearLocal()
                tokenWatchdog?.cancel()
                tokenWatchdog = null
                settleJob?.cancel()
                settleJob = null
                // 把防抖窗口内还没落盘的账本、离线待传队列先写到本机，绝不因为退出登录而丢账
                val snapshot = pendingSave
                pendingSave = null
                saveJob?.cancel()
                saveJob = null
                if (snapshot != null || state != null) {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            if (snapshot != null && scope.isNotBlank()) {
                                LedgerStore.save(appContext, snapshot, scope)
                                Reminders.scheduleNext(appContext, snapshot)
                            }
                            if (state != null) store?.save(state)
                        }
                    }
                }
                detachSync()
                activeUserId = null
                ledgerScope = ""
                ledgerLoaded = false
                ledgerFromStoredFile = false
                sessionStore.guestMode = true
                sessionStore.cloudPrompted = true
                offlineNotified = false
                registerCode = null
                resetCode = null
                // 界面上的个人资料展示立刻回到游客默认，账号已保存的昵称头像仍按 uid 留在本机
                showDefaultProfile()
                _recoveryNotice.value = null
                _cloudNotice.value = null
                _authMessage.value = null
                _data.value = LedgerData()
                _authState.value = AuthState.Guest
                // 切回访客账本（与原「先逛逛，离线使用」一致）：账号账本已在上方落盘，不会被删除或改动
                runCatching { ensureLedgerLoaded() }
                refreshSyncStatus()
                _authBusy.value = false
                onDone()
            }
        }
    }

    // ---------------- 账号安全：修改密码 / 注销账号 ----------------

    /** 请求令牌并在 401 时强制刷新重试一次；刷新失败抛 SessionExpired 由调用方处理 */
    private suspend fun <T> withFreshToken(block: suspend (String) -> T): T {
        val first = cloudAuth.freshAccessToken(force = false)
        return try {
            block(first)
        } catch (e: CloudAuthException) {
            if (e.kind != AuthErrorKind.SessionExpired) throw e
            val second = cloudAuth.freshAccessToken(force = true)
            block(second)
        }
    }

    /** 修改密码 / 注销账号前：给当前登录邮箱发一次性验证码（有效期 5 分钟） */
    fun sendAccountCode(onError: (String) -> Unit = {}, onSuccess: () -> Unit = {}) {
        if (_accountBusy.value) return
        if (_authState.value !is AuthState.SignedIn) {
            onError("请先登录")
            return
        }
        _accountBusy.value = true
        viewModelScope.launch {
            try {
                val api = cloudAuth.apiOrThrow()
                withFreshToken { token -> api.reauthenticate(token, "email_code") }
                onSuccess()
            } catch (e: CloudAuthException) {
                if (e.kind == AuthErrorKind.SessionExpired) expireSession()
                onError(e.message)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onError("验证码发送失败，请检查网络后重试")
            } finally {
                _accountBusy.value = false
            }
        }
    }

    /**
     * 修改密码：原密码 + 新密码 + 邮箱验证码（先调 sendAccountCode）。
     * 成功后旧密码立即失效，其他设备上的登录需要重新登录；本机保持登录。
     */
    fun changePassword(
        oldPassword: String,
        newPassword: String,
        confirm: String,
        verifyCode: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (_accountBusy.value) return
        if (_authState.value !is AuthState.SignedIn) {
            onError("请先登录")
            return
        }
        if (oldPassword.isEmpty()) {
            onError("请输入原密码")
            return
        }
        AuthRules.validatePassword(newPassword)?.let { onError(it); return }
        AuthRules.validateConfirm(newPassword, confirm)?.let { onError(it); return }
        if (newPassword == oldPassword) {
            onError("新密码不能和原密码相同")
            return
        }
        AuthRules.validateCode(verifyCode)?.let { onError(it); return }
        _accountBusy.value = true
        viewModelScope.launch {
            try {
                val api = cloudAuth.apiOrThrow()
                withFreshToken { token ->
                    api.changePassword(token, oldPassword, newPassword, confirm, verifyCode)
                }
                onSuccess()
            } catch (e: CloudAuthException) {
                if (e.kind == AuthErrorKind.SessionExpired) expireSession()
                onError(e.message)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onError("修改密码失败，请检查网络后重试")
            } finally {
                _accountBusy.value = false
            }
        }
    }

    /**
     * 注销账号（不可恢复）：
     * 1) 先删除云端账本数据（ledger_records 该账号全部行），成功后再删除云账号本身；
     * 2) 云端任一步失败都不删本地数据、不退出登录，提示稍后重试；
     * 3) 注销成功后按 keepLocalData 处理本机数据：保留（转入本机离线账本，可在离线使用时继续查看）或清除；
     * 4) 清掉本地令牌并回到登录页。
     */
    fun deleteAccount(
        verifyCode: String,
        keepLocalData: Boolean,
        onError: (String) -> Unit = {},
        onSuccess: (String) -> Unit = {},
    ) {
        if (_accountBusy.value) return
        if (_authState.value !is AuthState.SignedIn) {
            onError("当前未登录")
            return
        }
        AuthRules.validateCode(verifyCode)?.let { onError(it); return }
        _accountBusy.value = true
        viewModelScope.launch {
            val sync = syncApi
            try {
                val api = cloudAuth.apiOrThrow()
                withFreshToken { token ->
                    // 先清空云端账本行，再删账号；顺序反了就没有令牌可以删数据了
                    if (sync != null) sync.deleteAll(token)
                    api.deleteMe(token, verifyCode)
                }
            } catch (e: CloudAuthException) {
                if (e.kind == AuthErrorKind.SessionExpired) {
                    expireSession()
                    onError("登录已过期，请重新登录后再试；账号尚未注销")
                } else {
                    onError("注销未完成：${e.message}（云端数据尚未删除）")
                }
                _accountBusy.value = false
                return@launch
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onError("注销未完成，请检查网络后重试；云端数据尚未删除")
                _accountBusy.value = false
                return@launch
            }

            // 云端已删除：本地保留 / 清除按用户选择执行，任何本地小异常都不影响“已注销并退出”
            val scope = ledgerScope
            val store = syncStore
            val snapshot = pendingSave ?: _data.value
            val note = runCatching {
                withContext(Dispatchers.IO) {
                    if (keepLocalData) {
                        val existingGuest = LedgerStore.load(appContext, "")
                        val target = if (existingGuest != null &&
                            LedgerSyncCodec.snapshot(existingGuest).isNotEmpty()
                        ) {
                            CsvIo.merge(existingGuest, snapshot)
                        } else snapshot
                        LedgerStore.save(appContext, target, "")
                        Reminders.scheduleNext(appContext, target)
                    } else {
                        Reminders.scheduleNext(appContext, LedgerData())
                    }
                }
                if (keepLocalData) "本地账目已保留，可在离线使用时继续查看" else "本地账目已清除"
            }.getOrDefault(if (keepLocalData) "本地账目已保留" else "本地账目已清除")

            runCatching { finishAccountDeletion(scope, store, clearBeforeMergeBackups = !keepLocalData) }
            onSuccess(note)
            _accountBusy.value = false
        }
    }

    /** 注销成功后的本地收尾：清令牌、删账号专属账本/同步文件、回登录页（与退出登录一致，但账号已不存在） */
    private suspend fun finishAccountDeletion(
        scope: String,
        store: SyncStateStore?,
        clearBeforeMergeBackups: Boolean,
    ) {
        tokenWatchdog?.cancel()
        tokenWatchdog = null
        settleJob?.cancel()
        settleJob = null
        saveJob?.cancel()
        saveJob = null
        pendingSave = null
        detachSync()
        runCatching {
            withContext(Dispatchers.IO) {
                store?.delete()
                deleteAccountFiles(scope, clearBeforeMergeBackups)
            }
        }
        cloudAuth.clearLocal()
        activeUserId = null
        ledgerScope = ""
        ledgerLoaded = false
        ledgerFromStoredFile = false
        sessionStore.guestMode = false
        sessionStore.cloudPrompted = true
        offlineNotified = false
        registerCode = null
        resetCode = null
        lastSyncFailed = false
        showDefaultProfile()
        prefs.clearScopedProfile(scope)
        _data.value = LedgerData()
        _recoveryNotice.value = null
        _cloudNotice.value = null
        _authMessage.value = "账号已注销，云端数据已删除"
        _authState.value = AuthState.SignedOut
        refreshSyncStatus()
    }

    /** 删除某个账号在本机的专属账本文件（ledger_<uid>.json 及其备份 / 损坏副本） */
    private fun deleteAccountFiles(scope: String, clearBeforeMergeBackups: Boolean) {
        if (scope.isBlank()) return
        val dir = appContext.filesDir
        val base = "ledger_" + scope.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
        runCatching {
            listOf("$base.json", "$base.json.bak", "$base.json.tmp").forEach { File(dir, it).delete() }
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("$base.") && f.name.contains(".corrupt-")) f.delete()
            }
            if (clearBeforeMergeBackups) {
                dir.listFiles()?.forEach { f ->
                    if (f.name.startsWith("ledger.before-merge-")) f.delete()
                }
            }
        }
    }

    // ---------------- 同步异常手动处理 ----------------

    /** 以本地为准：本地有这条记录则重新排队上传覆盖云端；本地没有则排队删除云端这条 */
    fun resolveIssueKeepLocal(key: String) {
        if (_authState.value !is AuthState.SignedIn) return
        viewModelScope.launch {
            syncMutex.withLock {
                val st = syncState ?: return@withLock
                val next = LedgerSyncMerge.resolveIssueKeepLocal(_data.value, st, key, System.currentTimeMillis())
                    ?: return@withLock
                syncState = next
                persistSyncStateAsync()
            }
            refreshSyncStatus()
            requestSync()
        }
    }

    /** 该异常是否可以用云端版本处理（云端记录可解析，且本地之后没有更新的修改） */
    fun canUseCloudForIssue(key: String): Boolean {
        val st = syncState ?: return false
        val issue = st.issues[key] ?: return false
        val pending = st.outbox[key]
        if (pending != null && pending.updatedAt > issue.localUpdatedAt) return false
        return LedgerSyncMerge.resolveIssueUseCloud(_data.value, st, key) != null
    }

    /** 以云端为准：用云端版本覆盖本地这条记录（云端记录损坏或本地有更新修改时不可用，按钮不会出现） */
    fun resolveIssueUseCloud(key: String) {
        if (_authState.value !is AuthState.SignedIn) return
        viewModelScope.launch {
            syncMutex.withLock {
                val st = syncState ?: return@withLock
                val outcome = LedgerSyncMerge.resolveIssueUseCloud(_data.value, st, key) ?: return@withLock
                if (outcome.ledgerChanged) persistMergedLedger(outcome.ledger)
                syncState = outcome.state
                persistSyncStateAsync()
            }
            refreshSyncStatus()
            requestSync()
        }
    }

    /** 登录 / 注册 / 重置密码成功后统一入口：保存令牌、载入本机账本、首次合并云端账本、进入首页、启动同步与自动刷新 */
    private suspend fun enterSignedIn(tokens: TokenSet, email: String) {
        cloudAuth.saveTokens(tokens, email)
        offlineNotified = false
        sessionStore.guestMode = false
        sessionStore.cloudPrompted = true
        _authMessage.value = null
        _cloudNotice.value = null
        detachSync()
        val session = cloudAuth.currentSession()
        val uid = session?.let { sessionUserId(it) }?.takeIf { it.isNotBlank() }
            ?: tokens.userId.ifBlank { email }
        activeUserId = uid
        ledgerScope = uid
        // 切到该账号自己的昵称/头像（没有自定义过则用默认资料），绝不沿用上一个账号或游客的资料
        loadAccountProfile(uid)
        // 老版本 / 访客遗留的本地账本：合并前先自动备份 ledger.json，并转为该账号的独立账本
        prepareAccountScope(uid)
        attachSync(uid)
        ledgerLoaded = false
        ledgerFromStoredFile = false
        if (!initialized) initialized = true
        loadLedger(pendingLegacyJson, allowEmptyForCloud = true)
        // 先尝试首次合并（全新安装从云端恢复；本地已有账目则按 ID 合并并排队上传）
        var merged = false
        if (isNetworkAvailable()) {
            try {
                merged = initialCloudMergeIfNeeded(createDefaultsWhenBothEmpty = !ledgerFromStoredFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudAuthException) {
                if (e.kind == AuthErrorKind.SessionExpired) {
                    expireSession()
                    return
                }
                if (e.kind == AuthErrorKind.Network) notifyOffline() else lastSyncFailed = true
            } catch (_: Exception) {
                lastSyncFailed = true
            }
        } else {
            notifyOffline()
        }
        if (!merged && LedgerSyncCodec.snapshot(_data.value).isEmpty()) {
            // 首次合并暂时没成功且本地为空：先给默认账本保证能继续记账，等联网后补做首次合并
            val defaults = createDefaultData()
            _data.value = defaults
            val scope = ledgerScope
            runCatching {
                withContext(Dispatchers.IO) { LedgerStore.save(appContext, defaults, scope) }
            }
            ledgerFromStoredFile = true
        }
        val user = CloudUser(uid, email)
        _authState.value = AuthState.SignedIn(user)
        _hydrated.value = true
        startTokenWatchdog()
        refreshSyncStatus()
        if (isNetworkAvailable()) requestSync()
    }

    // ---------------- 退款与报销 ----------------

    fun saveAdjustment(adjustment: Adjustment) = update { state ->
        val existing = state.adjustments.find { it.id == adjustment.id }
        val linked = existing?.linkedTransaction ?: adjustment.linkedTransaction
        // 关联退款 adjustment 与嵌入的原收入保持一致，不允许单独改动金额 / 到账状态
        val base = if (linked != null) {
            adjustment.copy(
                amount = linked.amount,
                receivedAmount = linked.amount,
                status = "received",
                linkedTransaction = linked,
            )
        } else {
            // 兜底：同一支出上的退款/报销登记总额不得超过原支出金额
            val others = state.adjustments
                .filter { it.id != adjustment.id && it.transactionId == adjustment.transactionId }
                .sumOf { it.amount }
            val tx = state.transactions.firstOrNull { it.id == adjustment.transactionId }
            val maxAmount = if (tx != null && tx.type == "expense") {
                (tx.amount - others).coerceAtLeast(0L)
            } else adjustment.amount
            if (adjustment.amount > maxAmount) return@update state
            adjustment.copy(linkedTransaction = null)
        }
        val received = base.receivedAmount.coerceIn(0, base.amount)
        val status = when {
            linked != null -> "received"
            received <= 0 -> "pending"
            received >= base.amount -> "received"
            else -> "partial"
        }
        val next = base.copy(
            receivedAmount = received,
            status = status,
            createdAt = existing?.createdAt ?: base.createdAt.ifZeroNow(),
            updatedAt = System.currentTimeMillis(),
        )
        val list = state.adjustments.toMutableList()
        val index = list.indexOfFirst { it.id == next.id }
        if (index == -1) list.add(next) else list[index] = next
        state.copy(adjustments = list)
    }

    fun deleteAdjustment(id: String) = update { state ->
        val target = state.adjustments.firstOrNull { it.id == id }
        val linkedIncome = target?.linkedTransaction
        if (linkedIncome != null) {
            // 删除关联退款 = 取消关联：原收入还原为独立流水
            val restored = if (state.transactions.none { it.id == linkedIncome.id }) {
                state.transactions + linkedIncome
            } else state.transactions
            state.copy(
                transactions = restored,
                adjustments = state.adjustments.filter { it.id != id },
            )
        } else {
            state.copy(adjustments = state.adjustments.filter { it.id != id })
        }
    }

    private fun Long.ifZeroNow(): Long = if (this == 0L) System.currentTimeMillis() else this

    // ---------------- 导入与导出 ----------------

    fun exportCsv(): String = CsvIo.export(_data.value)

    /** 增强 CSV：在原字段后追加退款/报销标记、已退报销金额与净额 */
    fun exportDetailedCsv(): String = CsvIo.exportDetailed(_data.value)

    /** 月度汇总 CSV：每月收入、净支出、结余、笔数与已退报销金额 */
    fun exportMonthlyCsv(): String = CsvIo.exportMonthlySummary(_data.value)

    fun applyCsvImport(result: CsvIo.CsvImportResult) = update { state ->
        state.copy(
            transactions = state.transactions + result.transactions,
            accounts = state.accounts + result.newAccounts.filter { a -> state.accounts.none { it.id == a.id } },
            categories = state.categories + result.newCategories.filter { c -> state.categories.none { it.id == c.id } },
        )
    }

    fun applyBillImport(build: BillImport.Build) = update { state ->
        state.copy(
            transactions = state.transactions + build.transactions,
            accounts = state.accounts + build.newAccounts.filter { a -> state.accounts.none { it.id == a.id } },
            categories = state.categories + build.newCategories.filter { c -> state.categories.none { it.id == c.id } },
        )
    }

    fun mergeIncoming(incoming: LedgerData) {
        snapshotCurrent()
        update { state -> CsvIo.merge(state, incoming) }
    }

    // ---------------- 偏好：触感 / 通知 / 规则 / 体检 ----------------

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.hapticsEnabled = enabled
        _hapticsEnabled.value = enabled
    }

    fun setGlassEnabled(enabled: Boolean) {
        prefs.glassEnabled = enabled
        _glassEnabled.value = enabled
    }

    fun setDockCollapseEnabled(enabled: Boolean) {
        prefs.dockCollapseEnabled = enabled
        _dockCollapseEnabled.value = enabled
    }

    // ---------------- 月度对账记录 ----------------

    private val _reconciliationVersion = MutableStateFlow(0)
    val reconciliationVersion: StateFlow<Int> = _reconciliationVersion.asStateFlow()

    fun loadReconciliation(month: String): ReconciliationRecord = prefs.loadReconciliation(month)

    fun saveReconciliation(month: String, record: ReconciliationRecord) {
        prefs.saveReconciliation(month, record)
        _reconciliationVersion.value++
    }

    fun clearReconciliation(month: String) {
        prefs.clearReconciliation(month)
        _reconciliationVersion.value++
    }

    fun updateNotifyPrefs(next: NotifyPrefs) {
        val normalized = next.normalized()
        prefs.notifyPrefs = normalized
        _notifyPrefs.value = normalized
        Reminders.scheduleNext(appContext, _data.value)
    }

    fun saveBillRules(rules: List<BillRule>) {
        val normalized = BillImport.normalizeRules(rules)
        prefs.billRules = normalized
        _billRules.value = normalized
    }

    fun dismissDuplicateGroup(groupId: String) {
        val next = _dismissedDuplicates.value + groupId
        prefs.dismissedDuplicateGroups = next
        _dismissedDuplicates.value = next
    }

    // ---------------- AI 深度分析（委托给 AiManager） ----------------

    fun saveAiConfig(config: AiConfig) = ai.saveConfig(config)
    fun clearAiMessage() = ai.clearMessage()
    fun testAiConnection() = ai.testConnection()
    fun analyzeMonthWithAi(month: String) = ai.analyzeMonth(month)
    fun analyzeYearWithAi(year: Int) = ai.analyzeYear(year)
    fun clearAiAnalysis(key: String) = ai.clearAnalysis(key)

    private companion object {
        /** 连续记账时的写盘防抖窗口 */
        const val SAVE_DEBOUNCE_MS = 180L
        /** 本地变更后尽快上传的防抖窗口，合并连续操作避免请求风暴 */
        const val SYNC_DEBOUNCE_MS = 450L
    }
}
