package com.xiaoman.ledger.data

import android.content.Context
import com.xiaoman.ledger.BuildConfig
import com.xiaoman.ledger.domain.AiAnalysis
import com.xiaoman.ledger.domain.AiConfig
import com.xiaoman.ledger.domain.BillImport
import com.xiaoman.ledger.domain.BillRule
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.NotifyPrefs
import com.xiaoman.ledger.domain.UpdateInfo
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object LedgerStore {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        isLenient = true
    }

    private const val FILE_BASE = "ledger"
    private const val CORRUPT_PREFIX = "corrupt-"
    private const val MAX_CORRUPT_KEEP = 3
    private const val HISTORY_DIR = "backups"
    const val MAX_HISTORY_KEEP = 7
    private const val HISTORY_MIN_INTERVAL_MS = 30 * 60 * 1000L

    /** 存储作用域：空串 = 本机账本；账号 id = 该账号独立的账本文件（ledger_<id>.json） */
    private fun baseName(scope: String): String {
        val clean = scope.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
        return if (clean.isEmpty()) FILE_BASE else "${FILE_BASE}_$clean"
    }

    private fun corruptPrefix(scope: String): String = "${baseName(scope)}.$CORRUPT_PREFIX"

    /** 一份本地历史备份的概要（列表展示与恢复用） */
    data class BackupInfo(
        val file: java.io.File,
        val savedAt: Long,
        val transactions: Int,
        val accounts: Int,
        val adjustments: Int,
        val sizeBytes: Long,
    )

    /** 读取账本的详细结果：区分"没有文件 / 正常 / 从备份恢复 / 彻底损坏" */
    sealed interface LoadResult {
        /** 还没有账本文件（首次安装） */
        data object Missing : LoadResult
        /** 正常读取 */
        data class Ok(val data: LedgerData) : LoadResult
        /** 主文件损坏，已保留坏文件并从上一版 .bak 恢复；corruptFile 为另存的坏文件名 */
        data class Recovered(val data: LedgerData, val corruptFile: String) : LoadResult
        /** 主文件损坏且没有可用备份；corruptFile 为另存的坏文件名（保留失败时为空串） */
        data class Corrupt(val corruptFile: String) : LoadResult
    }

    fun encode(data: LedgerData): String = json.encodeToString(LedgerData.serializer(), data)

    fun decode(raw: String): LedgerData? = try {
        normalizeLedger(json.decodeFromString(LedgerData.serializer(), raw))
    } catch (_: Throwable) {
        null
    }

    private fun ledgerFile(context: Context, scope: String) = java.io.File(context.filesDir, baseName(scope) + ".json")
    private fun backupFile(context: Context, scope: String) = java.io.File(context.filesDir, baseName(scope) + ".json.bak")

    fun exists(context: Context, scope: String = ""): Boolean = ledgerFile(context, scope).exists()

    /**
     * 读取账本（带损坏保护）：
     * - 主文件正常 → [LoadResult.Ok]
     * - 主文件损坏 → 先把坏文件另存为 `ledger.corrupt-<时间>.json`（不覆盖、不丢弃），
     *   再尝试从上一版 `ledger.json.bak` 恢复
     * - 主文件不存在 → [LoadResult.Missing]
     */
    fun loadDetailed(context: Context, scope: String = ""): LoadResult = loadIn(context.filesDir, scope)

    /** 兼容旧调用：读取失败（文件缺失，或损坏且没有可用备份）返回 null，不抛异常 */
    fun load(context: Context, scope: String = ""): LedgerData? = when (val r = loadIn(context.filesDir, scope)) {
        is LoadResult.Ok -> r.data
        is LoadResult.Recovered -> r.data
        else -> null
    }

    /**
     * 原子写：先写临时文件再改名，避免写到一半被杀进程导致账本损坏。
     * 覆盖前把上一份看起来完整的账本轮换为 `.bak`，作为损坏时的恢复底。
     */
    fun save(context: Context, data: LedgerData, scope: String = "", now: Long = System.currentTimeMillis()) =
        saveIn(context.filesDir, data, scope, now)

    /** 立即把当前数据存成一份历史备份（清空 / 覆盖 / 手动恢复前调用），超过上限自动清理最旧的 */
    fun snapshot(context: Context, data: LedgerData, scope: String = "") =
        snapshotIn(context.filesDir, encode(data), scope, System.currentTimeMillis())

    /** 当前作用域的本地历史备份（从新到旧），损坏读不出的文件自动跳过 */
    fun listBackups(context: Context, scope: String = ""): List<BackupInfo> =
        historyFiles(context.filesDir, scope).mapNotNull { f ->
            val data = runCatching { decode(f.readText(Charsets.UTF_8)) }.getOrNull() ?: return@mapNotNull null
            BackupInfo(
                file = f,
                savedAt = historyTime(f) ?: f.lastModified(),
                transactions = data.transactions.size,
                accounts = data.accounts.size,
                adjustments = data.adjustments.size,
                sizeBytes = f.length(),
            )
        }.sortedByDescending { it.savedAt }

    /** 读取某一份本地历史备份；文件已丢失或内容损坏返回 null */
    fun loadBackup(context: Context, file: java.io.File): LedgerData? =
        runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()

    private fun historyPrefix(scope: String): String = baseName(scope) + ".history-"

    private fun historyFiles(dir: java.io.File, scope: String): List<java.io.File> {
        val prefix = historyPrefix(scope)
        return java.io.File(dir, HISTORY_DIR).listFiles { f ->
            f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".json")
        }?.sortedByDescending { it.name } ?: emptyList()
    }

    private fun pruneHistory(dir: java.io.File, scope: String) {
        historyFiles(dir, scope).drop(MAX_HISTORY_KEEP).forEach { runCatching { it.delete() } }
    }

    private fun historyTime(file: java.io.File): Long? {
        val name = file.nameWithoutExtension
        val idx = name.lastIndexOf(".history-")
        if (idx < 0) return null
        val stamp = name.substring(idx + ".history-".length).take(19)
        return runCatching {
            java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", java.util.Locale.US).parse(stamp)?.time
        }.getOrNull()
    }

    internal fun snapshotIn(dir: java.io.File, raw: String, scope: String, now: Long) {
        if (!looksLikeJson(raw)) return
        runCatching {
            val hd = java.io.File(dir, HISTORY_DIR)
            if (!hd.exists() && !hd.mkdirs()) return
            val base = baseName(scope)
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", java.util.Locale.US).format(java.util.Date(now))
            var target = java.io.File(hd, "$base.history-$stamp.json")
            var n = 1
            while (target.exists()) {
                target = java.io.File(hd, "$base.history-$stamp-$n.json")
                n++
            }
            val tmp = java.io.File(hd, "$base.history.tmp")
            tmp.writeText(raw, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(raw, Charsets.UTF_8)
                tmp.delete()
            }
            pruneHistory(dir, scope)
        }
    }

    /** 损坏时留存的坏账本文件（按时间从新到旧），最多保留 [MAX_CORRUPT_KEEP] 份 */
    fun corruptBackups(context: Context, scope: String = ""): List<java.io.File> {
        val prefix = corruptPrefix(scope)
        return context.filesDir.listFiles { f -> f.isFile && f.name.startsWith(prefix) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    /**
     * 把「本机账本」迁移成一个新注册账号的独立账本（仅当账号账本还不存在时）：
     * 先复制主账本（经 .tmp 改名保证完整），再带走备份，最后删掉原账本文件，
     * 避免同一份数据同时留在「本机账本」里造成两份不一致。
     */
    fun adoptLocalLedger(context: Context, targetScope: String): Boolean =
        adoptLocalLedgerIn(context.filesDir, targetScope)

    internal fun adoptLocalLedgerIn(dir: java.io.File, targetScope: String): Boolean {
        if (targetScope.isBlank()) return false
        val srcBase = baseName("")
        val dstBase = baseName(targetScope)
        if (srcBase == dstBase) return false
        val srcMain = java.io.File(dir, "$srcBase.json")
        val dstMain = java.io.File(dir, "$dstBase.json")
        if (!srcMain.exists() || dstMain.exists()) return false
        return runCatching {
            val tmp = java.io.File(dir, "$dstBase.json.tmp")
            srcMain.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(dstMain)) {
                tmp.delete()
                false
            } else {
                val srcBak = java.io.File(dir, "$srcBase.json.bak")
                if (srcBak.exists()) srcBak.copyTo(java.io.File(dir, "$dstBase.json.bak"), overwrite = true)
                listOf("$srcBase.json", "$srcBase.json.bak", "$srcBase.json.tmp", "$srcBase.json.bak.tmp")
                    .forEach { java.io.File(dir, it).delete() }
                true
            }
        }.getOrDefault(false)
    }

    internal fun saveIn(dir: java.io.File, data: LedgerData, scope: String = "", now: Long = System.currentTimeMillis()) {
        val raw = encode(data)
        val base = baseName(scope)
        val file = java.io.File(dir, "$base.json")
        val bak = java.io.File(dir, "$base.json.bak")
        val tmp = java.io.File(dir, "$base.json.tmp")
        tmp.writeText(raw, Charsets.UTF_8)
        // 只把看起来是完整 JSON 的上一版轮换为备份，避免把明显残缺的内容写进 .bak
        if (file.exists()) {
            val previous = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            if (previous != null && looksLikeJson(previous)) {
                // 多版本本地备份：距上一份历史快照超过 30 分钟才留一份，最多保留 7 份
                val newest = historyFiles(dir, scope).firstOrNull()
                val newestAt = newest?.let { historyTime(it) ?: it.lastModified() } ?: 0L
                if (newest == null || now - newestAt >= HISTORY_MIN_INTERVAL_MS) {
                    snapshotIn(dir, previous, scope, now)
                }
                runCatching {
                    val bakTmp = java.io.File(dir, "$base.json.bak.tmp")
                    bakTmp.writeText(previous, Charsets.UTF_8)
                    if (!bakTmp.renameTo(bak)) {
                        bak.writeText(previous, Charsets.UTF_8)
                        bakTmp.delete()
                    }
                }
            }
        }
        if (!tmp.renameTo(file)) {
            file.writeText(raw, Charsets.UTF_8)
            tmp.delete()
        }
    }

    internal fun loadIn(dir: java.io.File, scope: String = ""): LoadResult {
        val base = baseName(scope)
        val file = java.io.File(dir, "$base.json")
        val bak = java.io.File(dir, "$base.json.bak")
        if (!file.exists()) return LoadResult.Missing
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        if (raw != null) decode(raw)?.let { return LoadResult.Ok(it) }
        // 主文件损坏：先保留坏文件（改名另存），绝不直接覆盖
        val prefix = corruptPrefix(scope)
        val corruptName = keepCorruptCopy(dir, file, prefix)
        val bakData = runCatching {
            if (bak.exists()) decode(bak.readText(Charsets.UTF_8)) else null
        }.getOrNull()
        return if (bakData != null) LoadResult.Recovered(bakData, corruptName) else LoadResult.Corrupt(corruptName)
    }

    private fun looksLikeJson(raw: String): Boolean {
        val t = raw.trim()
        return t.length >= 2 && t.startsWith("{") && t.endsWith("}")
    }

    /** 把损坏的主文件另存为 `<base>.corrupt-<时间>.json`，成功后移除原文件；返回新文件名（失败为空串） */
    private fun keepCorruptCopy(dir: java.io.File, file: java.io.File, prefix: String): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        var target = java.io.File(dir, "$prefix$stamp.json")
        var n = 1
        while (target.exists()) {
            target = java.io.File(dir, "$prefix$stamp-$n.json")
            n++
        }
        val moved = runCatching { file.renameTo(target) }.getOrDefault(false)
        if (!moved) {
            val copied = runCatching { file.copyTo(target, overwrite = true) }.isSuccess
            if (!copied) return ""
            runCatching { file.delete() }
        }
        pruneCorruptCopies(dir, prefix)
        return target.name
    }

    private fun pruneCorruptCopies(dir: java.io.File, prefix: String) {
        val copies = dir.listFiles { f -> f.isFile && f.name.startsWith(prefix) }
            ?.sortedByDescending { it.lastModified() } ?: return
        copies.drop(MAX_CORRUPT_KEEP).forEach { runCatching { it.delete() } }
    }

    fun normalizeLedger(input: LedgerData): LedgerData {
        val accounts = input.accounts.filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .ifEmpty { createDefaultData().accounts }
        val categories = input.categories.filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .ifEmpty { createDefaultData().categories }
        val accountIds = accounts.map { it.id }.toSet()
        val categoryIds = categories.map { it.id }.toSet()
        val defaultAccount = accounts.first().id

        fun validTx(tx: Transaction): Boolean =
            Dates.isValidISO(tx.date) && tx.amount > 0 &&
                (tx.type == "expense" || tx.type == "income" || tx.type == "transfer")
        fun normalizeTx(tx: Transaction): Transaction = tx.copy(
            categoryId = tx.categoryId?.takeIf { it in categoryIds },
            accountId = tx.accountId.takeIf { it in accountIds } ?: defaultAccount,
            toAccountId = tx.toAccountId?.takeIf { it in accountIds },
            splits = tx.splits?.filter { it.categoryId in categoryIds && it.amount > 0 }
                ?.takeIf { it.isNotEmpty() },
        )

        val transactions = input.transactions.filter(::validTx).map(::normalizeTx)
        val knownTxIds = transactions.mapTo(HashSet()) { it.id }

        // 退款/报销记录：关联退款（linkedTransaction 非空）额外校验父支出与嵌入的收入流水；
        // 父支出已不存在时把原收入还原回流水列表，避免数据丢失
        val adjustments = ArrayList<Adjustment>()
        val restoredIncomes = ArrayList<Transaction>()
        val linkedIncomeIds = HashSet<String>()
        for (raw in input.adjustments) {
            if (raw.transactionId.isBlank() || raw.amount <= 0) continue
            val income = raw.linkedTransaction
            if (income != null) {
                if (!validTx(income) || income.type != "income") continue
                val parent = transactions.firstOrNull { it.id == raw.transactionId && it.type == "expense" }
                if (parent == null) {
                    if (income.id.isNotBlank() && income.id !in knownTxIds) {
                        restoredIncomes.add(normalizeTx(income))
                        knownTxIds.add(income.id)
                    }
                    continue
                }
                // 同一支出允许分次关联多笔退款；同一笔收入只能被关联一次
                if (income.id.isNotBlank() && !linkedIncomeIds.add(income.id)) continue
                val normalizedIncome = normalizeTx(income)
                adjustments.add(
                    raw.copy(
                        amount = normalizedIncome.amount,
                        receivedAmount = normalizedIncome.amount,
                        status = "received",
                        linkedTransaction = normalizedIncome,
                    ),
                )
            } else {
                adjustments.add(raw)
            }
        }
        val subscriptions = input.subscriptions
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .map { sub ->
                sub.copy(
                    color = normalizeColor(sub.colorKey, sub.color),
                    currency = sub.currency.takeIf { it in setOf("CNY", "USD", "HKD", "JPY") } ?: "CNY",
                    cycle = sub.cycle.takeIf { it in setOf("weekly", "monthly", "quarterly", "yearly", "once") } ?: "monthly",
                    status = sub.status.takeIf { it in setOf("auto", "paused", "ended") } ?: "auto",
                    startDate = sub.startDate.takeIf { Dates.isValidISO(it) } ?: todayFallback(),
                )
            }

        val recurring = input.recurring.filter { it.id.isNotBlank() && it.amount > 0 && Dates.isValidISO(it.nextDate) }
            .map { rule ->
                rule.copy(
                    anchorDate = rule.anchorDate.takeIf { Dates.isValidISO(it) } ?: rule.nextDate,
                    accountId = rule.accountId.takeIf { it in accountIds } ?: defaultAccount,
                )
            }

        return LedgerData(
            version = 1,
            transactions = transactions + restoredIncomes,
            accounts = accounts,
            categories = categories,
            budgets = input.budgets.filter { it.categoryId.isNotBlank() && it.amount > 0 },
            recurring = recurring,
            adjustments = adjustments,
            subscriptions = subscriptions,
        )
    }

    private fun normalizeColor(colorKey: String?, fallback: String): String {
        val key = colorKey ?: return if (fallback.isNotBlank()) fallback else "#4A8FF9"
        return COLOR_KEY_HEX[key] ?: fallback.ifBlank { "#4A8FF9" }
    }

    private fun todayFallback(): String {
        val cal = java.util.Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

    val COLOR_KEY_HEX: Map<String, String> = mapOf(
        "auto" to "#4A8FF9",
        "blue" to "#A9D6FF",
        "purple" to "#D9C8FF",
        "red" to "#FFC2B8",
        "orange" to "#FFD5A6",
        "green" to "#C9F0B8",
        "cyan" to "#B8ECF2",
        "grad-red-orange" to "#FFBE98",
        "grad-blue-indigo" to "#AEC4FF",
        "grad-green-cyan" to "#B5EFD9",
        "grad-pink-purple" to "#F3BFE6",
        "grad-cyan-blue" to "#A9E0F5",
    )
}

class AppPrefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("qingzhang_prefs", Context.MODE_PRIVATE)
    /** AI API Key 等敏感凭证单独加密存到 qingzhang_secure（已排除系统备份） */
    private val secure = SecurePrefs(context)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

    var themePreference: String
        get() = sp.getString("theme", "system") ?: "system"
        set(value) = sp.edit().putString("theme", value).apply()

    // ---- 按账号作用域保存的资料：本机账本用空串，登录后按账号 id 各自独立 ----
    // 旧版曾把昵称/头像存在不带后缀的 profile_name / profile_avatar（所有账号共用，退出登录后会串号）；
    // 现在只读写带账号后缀的键，旧键仅在升级时迁移给当时已登录的账号，不再用于游客展示。

    private fun scopedKey(base: String, scope: String): String =
        if (scope.isBlank()) base else "${base}_$scope"

    fun loadProfileName(scope: String, fallback: String): String =
        sp.getString(scopedKey("profile_name", scope), null)?.takeIf { it.isNotBlank() } ?: fallback

    fun saveProfileName(scope: String, value: String) {
        sp.edit().putString(scopedKey("profile_name", scope), value).apply()
    }

    fun loadProfileAvatar(scope: String): String =
        sp.getString(scopedKey("profile_avatar", scope), "") ?: ""

    fun saveProfileAvatar(scope: String, value: String) {
        sp.edit().putString(scopedKey("profile_avatar", scope), value).apply()
    }

    /** 把旧版未分账号的资料迁移给升级时已登录的账号；迁移后删除旧键，其他账号/游客不会读到 */
    fun migrateLegacyProfileTo(scope: String) {
        if (scope.isBlank()) return
        val legacyName = sp.getString("profile_name", null)
        val legacyAvatar = sp.getString("profile_avatar", null)
        if (legacyName != null || legacyAvatar != null) {
            val editor = sp.edit()
            if (!hasScopedProfile(scope)) {
                if (legacyName != null) editor.putString(scopedKey("profile_name", scope), legacyName)
                if (legacyAvatar != null) editor.putString(scopedKey("profile_avatar", scope), legacyAvatar)
            }
            editor.remove("profile_name").remove("profile_avatar").apply()
        }
    }

    fun hasScopedProfile(scope: String): Boolean =
        scope.isNotBlank() &&
            (sp.contains(scopedKey("profile_name", scope)) || sp.contains(scopedKey("profile_avatar", scope)))

    /** 注销账号时清掉该账号在本机保存的昵称/头像 */
    fun clearScopedProfile(scope: String) {
        if (scope.isBlank()) return
        sp.edit()
            .remove(scopedKey("profile_name", scope))
            .remove(scopedKey("profile_avatar", scope))
            .apply()
    }

    var legacyMigrationDone: Boolean
        get() = sp.getBoolean("legacy_migration_done", false)
        set(value) = sp.edit().putBoolean("legacy_migration_done", value).apply()

    var hapticsEnabled: Boolean
        get() = sp.getBoolean("haptics_enabled", true)
        set(value) = sp.edit().putBoolean("haptics_enabled", value).apply()

    /** 液态玻璃开关：关闭后卡片/Dock 恢复经典实色表面 */
    var glassEnabled: Boolean
        get() = sp.getBoolean("glass_enabled", true)
        set(value) = sp.edit().putBoolean("glass_enabled", value).apply()

    /** 滑动收起任务栏开关：关闭后手机底部任务栏不再随列表下滑缩成圆形胶囊 */
    var dockCollapseEnabled: Boolean
        get() = sp.getBoolean("dock_collapse_enabled", true)
        set(value) = sp.edit().putBoolean("dock_collapse_enabled", value).apply()

    /** 上一次记账用过的分类（按收支类型分别记住）与账户，下次打开记一笔时默认选中 */
    fun lastCategoryId(type: String): String = sp.getString("last_category_$type", "") ?: ""

    fun setLastCategoryId(type: String, id: String) {
        if (id.isNotBlank()) sp.edit().putString("last_category_$type", id).apply()
    }

    var lastAccountId: String
        get() = sp.getString("last_account_id", "") ?: ""
        set(value) {
            if (value.isNotBlank()) sp.edit().putString("last_account_id", value).apply()
        }

    /** 月度对账记录（key 为 YYYY-MM），对齐原版 qingzhang:reconciliations */
    fun loadReconciliation(month: String): ReconciliationRecord = try {
        val raw = sp.getString("reconciliations", null)
        if (raw.isNullOrBlank()) ReconciliationRecord()
        else {
            val store = json.decodeFromString<Map<String, ReconciliationRecord>>(raw)
            store[month] ?: ReconciliationRecord()
        }
    } catch (_: Throwable) {
        ReconciliationRecord()
    }

    fun saveReconciliation(month: String, record: ReconciliationRecord) {
        val store = try {
            val raw = sp.getString("reconciliations", null)
            if (raw.isNullOrBlank()) mutableMapOf<String, ReconciliationRecord>()
            else json.decodeFromString<Map<String, ReconciliationRecord>>(raw).toMutableMap()
        } catch (_: Throwable) {
            mutableMapOf()
        }
        store[month] = record.copy(checked = record.checked.distinct())
        sp.edit().putString(
            "reconciliations",
            json.encodeToString<Map<String, ReconciliationRecord>>(store.toMap()),
        ).apply()
    }

    fun clearReconciliation(month: String) {
        val store = try {
            val raw = sp.getString("reconciliations", null)
            if (raw.isNullOrBlank()) return
            json.decodeFromString<Map<String, ReconciliationRecord>>(raw).toMutableMap()
        } catch (_: Throwable) {
            return
        }
        if (store.remove(month) == null) return
        sp.edit().putString(
            "reconciliations",
            json.encodeToString<Map<String, ReconciliationRecord>>(store.toMap()),
        ).apply()
    }

    var notifyPrefs: NotifyPrefs
        get() = try {
            val raw = sp.getString("notify_prefs", null)
            if (raw.isNullOrBlank()) NotifyPrefs() else json.decodeFromString(NotifyPrefs.serializer(), raw).normalized()
        } catch (_: Throwable) {
            NotifyPrefs()
        }
        set(value) = sp.edit().putString("notify_prefs", json.encodeToString(NotifyPrefs.serializer(), value.normalized())).apply()

    var billRules: List<BillRule>
        get() = try {
            val raw = sp.getString("bill_rules", null)
            if (raw.isNullOrBlank()) BillImport.DEFAULT_RULES
            else BillImport.normalizeRules(json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(BillRule.serializer()), raw))
        } catch (_: Throwable) {
            BillImport.DEFAULT_RULES
        }
        set(value) = sp.edit().putString(
            "bill_rules",
            json.encodeToString(kotlinx.serialization.builtins.ListSerializer(BillRule.serializer()), BillImport.normalizeRules(value)),
        ).apply()

    var aiConfig: AiConfig
        get() {
            val stored = try {
                val raw = sp.getString("ai_config", null)
                if (raw.isNullOrBlank()) AiConfig() else json.decodeFromString(AiConfig.serializer(), raw)
            } catch (_: Throwable) {
                AiConfig()
            }
            val securedKey = secure.getString(SECURE_KEY_AI).orEmpty()
            if (securedKey.isNotEmpty()) return stored.copy(apiKey = securedKey)
            if (stored.apiKey.isNotBlank()) {
                // 旧版本把 API Key 明文存在 qingzhang_prefs：迁移进加密存储并清除明文
                secure.putString(SECURE_KEY_AI, stored.apiKey)
                val cleaned = stored.copy(apiKey = "")
                sp.edit().putString("ai_config", json.encodeToString(AiConfig.serializer(), cleaned)).apply()
                return stored
            }
            return stored.copy(apiKey = "")
        }
        set(value) {
            // apiKey 不落普通偏好，只加密存到 secure prefs
            sp.edit().putString("ai_config", json.encodeToString(AiConfig.serializer(), value.copy(apiKey = ""))).apply()
            secure.putString(SECURE_KEY_AI, value.apiKey)
        }

    private companion object {
        const val SECURE_KEY_AI = "ai_api_key"
    }

    /** 最近搜索（最多 5 条，新记录置顶去重），仅属于搜索功能自身的本机历史 */
    var recentSearches: List<String>
        get() = try {
            val raw = sp.getString("recent_searches", null)
            if (raw.isNullOrBlank()) emptyList()
            else json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(String.serializer()), raw)
                .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(5)
        } catch (_: Throwable) {
            emptyList()
        }
        set(value) {
            val cleaned = value.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(5)
            sp.edit().putString(
                "recent_searches",
                json.encodeToString(kotlinx.serialization.builtins.ListSerializer(String.serializer()), cleaned),
            ).apply()
        }

    var aiAnalyses: Map<String, AiAnalysis>
        get() = try {
            val raw = sp.getString("ai_analyses", null)
            if (raw.isNullOrBlank()) emptyMap()
            else json.decodeFromString(
                kotlinx.serialization.builtins.MapSerializer(String.serializer(), AiAnalysis.serializer()),
                raw,
            )
        } catch (_: Throwable) {
            emptyMap()
        }
        set(value) = sp.edit().putString(
            "ai_analyses",
            json.encodeToString(
                kotlinx.serialization.builtins.MapSerializer(String.serializer(), AiAnalysis.serializer()),
                value,
            ),
        ).apply()

    var dismissedDuplicateGroups: Set<String>
        get() = sp.getStringSet("dup_dismissed", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("dup_dismissed", value).apply()

    /** 已忽略的「疑似退款」配对（expenseId|incomeId），忽略后不再重复提示 */
    var ignoredRefundPairs: Set<String>
        get() = sp.getStringSet("refund_ignored_pairs", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("refund_ignored_pairs", value).apply()

    /** 应用内更新源：GitHub 仓库 owner/repo（公开 Releases），只存本机。未设置时用打包时内置的仓库 */
    var updateRepo: String
        get() = sp.getString("update_repo", null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.UPDATE_REPO
        set(value) = sp.edit().putString("update_repo", value.trim()).apply()

    /** 最近一次检查更新的时间（毫秒），用于自动检查的每日频控 */
    var lastUpdateCheckAt: Long
        get() = sp.getLong("update_last_check_at", 0L)
        set(value) = sp.edit().putLong("update_last_check_at", value).apply()

    /** 上次检查发现的新版本信息（本机缓存），用于「我的」入口直接提示，不必每次联网 */
    var availableUpdate: UpdateInfo?
        get() = try {
            val raw = sp.getString("update_available", null)
            if (raw.isNullOrBlank()) null else json.decodeFromString(UpdateInfo.serializer(), raw)
        } catch (_: Throwable) {
            null
        }
        set(value) {
            if (value == null) sp.edit().remove("update_available").apply()
            else sp.edit().putString("update_available", json.encodeToString(UpdateInfo.serializer(), value)).apply()
        }
}
