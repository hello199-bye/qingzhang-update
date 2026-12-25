package com.xiaoman.ledger.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 同步状态小提示（显示在「我的」页账号卡片里，不弹大卡片、不打断记账）。
 * 已同步 / 同步中 / 离线待同步 + 待传条数；另有上次同步时间与需要手动处理的异常条数。
 */
data class SyncStatus(
    val signedIn: Boolean = false,
    val syncing: Boolean = false,
    val pending: Int = 0,
    val offline: Boolean = false,
    val synced: Boolean = false,
    val failed: Boolean = false,
    val lastSyncedAt: Long = 0L,
    val issues: Int = 0,
) {
    val label: String
        get() = when {
            !signedIn -> ""
            syncing && pending > 0 -> "同步中… 待传 $pending 条"
            syncing -> "同步中…"
            issues > 0 -> "云端有 $issues 条异常 · 本地已保留"
            offline && pending > 0 -> "离线 · 待同步 $pending 条"
            offline -> "离线 · 恢复网络后自动同步"
            pending > 0 -> "待同步 $pending 条"
            failed -> "同步失败 · 稍后自动重试"
            synced -> "已同步"
            else -> "等待同步"
        }
}

/** 上次同步时间的小字展示：尚未同步 / 今天 HH:mm / 昨天 HH:mm / M月d日 HH:mm / yyyy年M月d日 HH:mm */
object SyncTime {
    fun relative(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return "尚未同步"
        val calNow = Calendar.getInstance().apply { timeInMillis = now }
        val calTs = Calendar.getInstance().apply { timeInMillis = ts }
        val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
        val sameYear = calNow.get(Calendar.YEAR) == calTs.get(Calendar.YEAR)
        val sameDay = sameYear && calNow.get(Calendar.DAY_OF_YEAR) == calTs.get(Calendar.DAY_OF_YEAR)
        if (sameDay) return "今天 $hm"
        val yesterday = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -1)
        }
        if (yesterday.get(Calendar.YEAR) == calTs.get(Calendar.YEAR) &&
            yesterday.get(Calendar.DAY_OF_YEAR) == calTs.get(Calendar.DAY_OF_YEAR)
        ) return "昨天 $hm"
        val md = "${calTs.get(Calendar.MONTH) + 1}月${calTs.get(Calendar.DAY_OF_MONTH)}日"
        return if (sameYear) "$md $hm" else "${calTs.get(Calendar.YEAR)}年$md $hm"
    }
}

/**
 * 无法自动处理的同步异常（持久化在 sync 文件里，客户端重启后仍会提示）。
 * - cloud_corrupt：云端记录的 data 无法解析 / 类型未知，不能应用到本地。
 * - conflict：同一 updated_at 但内容不同，不能判断哪边更新，需用户手动选择。
 * 出现异常时本地账本原样保留；不会自动用坏数据覆盖本地，也不会自动把本地数据覆盖到云端。
 */
@Serializable
data class SyncIssue(
    val key: String,
    val kind: String,
    val recordId: String,
    val type: String,
    val detectedAt: Long,
    val cloudUpdatedAt: Long = 0L,
    val cloudDeleted: Boolean = false,
    val cloudData: JsonObject? = null,
    val localUpdatedAt: Long = 0L,
    val detail: String = "",
) {
    companion object {
        const val TYPE_CLOUD_CORRUPT = "cloud_corrupt"
        const val TYPE_CONFLICT = "conflict"
    }
}

@Serializable
data class SyncRecordMeta(
    val updatedAt: Long,
    val deleted: Boolean = false,
)

/** 一条待上传的本地变更（outbox）：整条数据的值快照，删除时 data 为空，deleted=true 为软删除墓碑 */
@Serializable
data class SyncOp(
    val kind: String,
    val recordId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val data: JsonObject? = null,
)

@Serializable
data class SyncState(
    val userId: String = "",
    /** 已知最新版本：key = "kind:recordId"，包含已删除墓碑，用于 updated_at 冲突比较与防复活 */
    val records: Map<String, SyncRecordMeta> = emptyMap(),
    /** 待上传队列：同一条记录只保留最新一次变更 */
    val outbox: Map<String, SyncOp> = emptyMap(),
    /** 云端增量游标：已拉取到的最大 (updated_at, record_id) */
    val cursorUpdatedAt: Long = 0L,
    val cursorRecordId: String = "",
    /** 是否已完成首次登录合并 */
    val mergedOnce: Boolean = false,
    val lastSyncedAt: Long = 0L,
    /** 无法自动处理的云端损坏 / 冲突：同一 key 只保留一条，需用户手动处理 */
    val issues: Map<String, SyncIssue> = emptyMap(),
) {
    val pendingCount: Int get() = outbox.size
}

/** 本地一次变更（未带时间戳，由同步层分配） */
data class LocalChange(
    val kind: String,
    val recordId: String,
    val deleted: Boolean,
    val data: JsonObject? = null,
)

/** 云端一条记录 */
data class CloudRecord(
    val kind: String,
    val recordId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val data: JsonObject? = null,
)

data class MergeOutcome(
    val ledger: LedgerData,
    val state: SyncState,
    val ledgerChanged: Boolean,
    val stateChanged: Boolean,
)

/**
 * 账本 <-> 云端记录编解码：
 * 本地 ledger.json 结构保持不变，每条记录带上 kind / 唯一 id / updated_at / deleted 作为云端一条，
 * data 里是原模型的完整 JSON。
 */
object LedgerSyncCodec {
    const val KIND_TRANSACTION = "transaction"
    const val KIND_ACCOUNT = "account"
    const val KIND_CATEGORY = "category"
    const val KIND_BUDGET = "budget"
    const val KIND_RECURRING = "recurring"
    const val KIND_ADJUSTMENT = "adjustment"
    const val KIND_SUBSCRIPTION = "subscription"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    }

    fun key(kind: String, recordId: String): String = "$kind:$recordId"

    fun encodeTransaction(item: Transaction): JsonObject =
        json.encodeToJsonElement(Transaction.serializer(), item).jsonObject

    fun encodeAccount(item: Account): JsonObject =
        json.encodeToJsonElement(Account.serializer(), item).jsonObject

    fun encodeCategory(item: Category): JsonObject =
        json.encodeToJsonElement(Category.serializer(), item).jsonObject

    fun encodeBudget(item: Budget): JsonObject =
        json.encodeToJsonElement(Budget.serializer(), item).jsonObject

    fun encodeRecurring(item: RecurringRule): JsonObject =
        json.encodeToJsonElement(RecurringRule.serializer(), item).jsonObject

    fun encodeAdjustment(item: Adjustment): JsonObject =
        json.encodeToJsonElement(Adjustment.serializer(), item).jsonObject

    fun encodeSubscription(item: Subscription): JsonObject =
        json.encodeToJsonElement(Subscription.serializer(), item).jsonObject

    /** 当前本地账本所有记录的完整快照（key -> data） */
    fun snapshot(data: LedgerData): LinkedHashMap<String, JsonObject> {
        val out = LinkedHashMap<String, JsonObject>()
        data.transactions.forEach { if (it.id.isNotBlank()) out[key(KIND_TRANSACTION, it.id)] = encodeTransaction(it) }
        data.accounts.forEach { if (it.id.isNotBlank()) out[key(KIND_ACCOUNT, it.id)] = encodeAccount(it) }
        data.categories.forEach { if (it.id.isNotBlank()) out[key(KIND_CATEGORY, it.id)] = encodeCategory(it) }
        data.budgets.forEach { if (it.categoryId.isNotBlank() && it.amount > 0) out[key(KIND_BUDGET, it.categoryId)] = encodeBudget(it) }
        data.recurring.forEach { if (it.id.isNotBlank()) out[key(KIND_RECURRING, it.id)] = encodeRecurring(it) }
        data.adjustments.forEach { if (it.id.isNotBlank()) out[key(KIND_ADJUSTMENT, it.id)] = encodeAdjustment(it) }
        data.subscriptions.forEach { if (it.id.isNotBlank()) out[key(KIND_SUBSCRIPTION, it.id)] = encodeSubscription(it) }
        return out
    }

    /** 只取本地某条记录的当前内容；本地不存在（或预算已为 0 视为删除）返回 null */
    fun snapshotRecord(data: LedgerData, kind: String, recordId: String): JsonObject? = when (kind) {
        KIND_TRANSACTION -> data.transactions.firstOrNull { it.id == recordId }?.let { encodeTransaction(it) }
        KIND_ACCOUNT -> data.accounts.firstOrNull { it.id == recordId }?.let { encodeAccount(it) }
        KIND_CATEGORY -> data.categories.firstOrNull { it.id == recordId }?.let { encodeCategory(it) }
        KIND_BUDGET -> data.budgets.firstOrNull { it.categoryId == recordId && it.amount > 0 }?.let { encodeBudget(it) }
        KIND_RECURRING -> data.recurring.firstOrNull { it.id == recordId }?.let { encodeRecurring(it) }
        KIND_ADJUSTMENT -> data.adjustments.firstOrNull { it.id == recordId }?.let { encodeAdjustment(it) }
        KIND_SUBSCRIPTION -> data.subscriptions.firstOrNull { it.id == recordId }?.let { encodeSubscription(it) }
        else -> null
    }

    /** 对比相邻两版账本，只对真正新增 / 修改 / 删除的记录编码，避免每次记账编码整本账 */
    fun diff(old: LedgerData, new: LedgerData): List<LocalChange> {
        val changes = ArrayList<LocalChange>()
        diffList(
            KIND_TRANSACTION, old.transactions, new.transactions,
            { it.id }, { encodeTransaction(it) }, changes,
        )
        diffList(
            KIND_ACCOUNT, old.accounts, new.accounts,
            { it.id }, { encodeAccount(it) }, changes,
        )
        diffList(
            KIND_CATEGORY, old.categories, new.categories,
            { it.id }, { encodeCategory(it) }, changes,
        )
        diffList(
            KIND_BUDGET,
            old.budgets.filter { it.categoryId.isNotBlank() && it.amount > 0 },
            new.budgets.filter { it.categoryId.isNotBlank() && it.amount > 0 },
            { it.categoryId }, { encodeBudget(it) }, changes,
        )
        diffList(
            KIND_RECURRING, old.recurring, new.recurring,
            { it.id }, { encodeRecurring(it) }, changes,
        )
        diffList(
            KIND_ADJUSTMENT, old.adjustments, new.adjustments,
            { it.id }, { encodeAdjustment(it) }, changes,
        )
        diffList(
            KIND_SUBSCRIPTION, old.subscriptions, new.subscriptions,
            { it.id }, { encodeSubscription(it) }, changes,
        )
        return changes
    }

    private inline fun <T> diffList(
        kind: String,
        oldList: List<T>,
        newList: List<T>,
        id: (T) -> String,
        encode: (T) -> JsonObject,
        out: MutableList<LocalChange>,
    ) {
        val oldById = LinkedHashMap<String, T>()
        oldList.forEach { item -> id(item).takeIf { it.isNotBlank() }?.let { oldById[it] = item } }
        val newById = LinkedHashMap<String, T>()
        newList.forEach { item -> id(item).takeIf { it.isNotBlank() }?.let { newById[it] = item } }
        for ((rid, item) in newById) {
            val prev = oldById[rid]
            if (prev == null || prev != item) {
                out.add(LocalChange(kind, rid, deleted = false, data = encode(item)))
            }
        }
        for (rid in oldById.keys) {
            if (rid !in newById) out.add(LocalChange(kind, rid, deleted = true, data = null))
        }
    }

    private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TRANSACTION_TYPES = setOf("expense", "income", "transfer")

    // 模型字段几乎都有默认值：只做反序列化会把 {} 读成一条空记录并覆盖本地，必须再校验业务必填项
    private fun validTransaction(t: Transaction): Boolean =
        t.type in TRANSACTION_TYPES && t.amount > 0 && DATE_RE.matches(t.date)

    /** 把一条云端记录应用到本地账本；删除 = 从本地列表移除（墓碑保留在同步元数据与云端，防止复活） */
    fun applyCloudRecord(data: LedgerData, record: CloudRecord): LedgerData? {
        if (record.kind.isBlank() || record.recordId.isBlank()) return null
        if (record.deleted) return removeRecord(data, record.kind, record.recordId)
        val obj = record.data ?: return null
        return when (record.kind) {
            KIND_TRANSACTION -> decodeValid(Transaction.serializer(), obj, ::validTransaction)?.let { item ->
                data.copy(transactions = upsertById(data.transactions, item.copy(id = record.recordId)) { it.id })
            }
            KIND_ACCOUNT -> decodeValid(Account.serializer(), obj) { it.name.isNotBlank() }?.let { item ->
                data.copy(accounts = upsertById(data.accounts, item.copy(id = record.recordId)) { it.id })
            }
            KIND_CATEGORY -> decodeValid(Category.serializer(), obj) { it.name.isNotBlank() && it.type in setOf("expense", "income") }?.let { item ->
                data.copy(categories = upsertById(data.categories, item.copy(id = record.recordId)) { it.id })
            }
            KIND_BUDGET -> decodeValid(Budget.serializer(), obj) { it.amount > 0 }?.let { item ->
                data.copy(budgets = upsertById(data.budgets, item.copy(categoryId = record.recordId)) { it.categoryId })
            }
            KIND_RECURRING -> decodeValid(RecurringRule.serializer(), obj) { it.name.isNotBlank() && it.amount > 0 }?.let { item ->
                data.copy(recurring = upsertById(data.recurring, item.copy(id = record.recordId)) { it.id })
            }
            KIND_ADJUSTMENT -> decodeValid(Adjustment.serializer(), obj) { it.transactionId.isNotBlank() && it.amount > 0 }?.let { item ->
                data.copy(adjustments = upsertById(data.adjustments, item.copy(id = record.recordId)) { it.id })
            }
            KIND_SUBSCRIPTION -> decodeValid(Subscription.serializer(), obj) { it.name.isNotBlank() && it.amount > 0 }?.let { item ->
                data.copy(subscriptions = upsertById(data.subscriptions, item.copy(id = record.recordId)) { it.id })
            }
            else -> null
        }
    }

    private inline fun <T> decodeValid(
        serializer: kotlinx.serialization.KSerializer<T>,
        obj: JsonObject,
        valid: (T) -> Boolean,
    ): T? = decode(serializer, obj)?.takeIf(valid)

    fun removeRecord(data: LedgerData, kind: String, recordId: String): LedgerData? = when (kind) {
        KIND_TRANSACTION -> data.copy(transactions = data.transactions.filter { it.id != recordId })
        KIND_ACCOUNT -> data.copy(accounts = data.accounts.filter { it.id != recordId })
        KIND_CATEGORY -> data.copy(categories = data.categories.filter { it.id != recordId })
        KIND_BUDGET -> data.copy(budgets = data.budgets.filter { it.categoryId != recordId })
        KIND_RECURRING -> data.copy(recurring = data.recurring.filter { it.id != recordId })
        KIND_ADJUSTMENT -> data.copy(adjustments = data.adjustments.filter { it.id != recordId })
        KIND_SUBSCRIPTION -> data.copy(subscriptions = data.subscriptions.filter { it.id != recordId })
        else -> null
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, obj: JsonObject): T? =
        runCatching { json.decodeFromJsonElement(serializer, obj) }.getOrNull()

    private inline fun <T> upsertById(list: List<T>, item: T, id: (T) -> String): List<T> {
        val target = id(item)
        val index = list.indexOfFirst { id(it) == target }
        return if (index < 0) list + item else list.toMutableList().also { it[index] = item }
    }
}

/**
 * 同步合并的纯逻辑（方便单测）：
 * - updated_at 较新的版本胜出；墓碑（deleted=true）同样参与比较，旧版本不能让已删除记录复活。
 * - 首次登录合并：云端与本地按 ID 去重合并，本地独有的全量排队上传，云端独有的下载；
 *   同 ID 的旧本地数据（没有同步时间戳）采用云端版本。
 */
object LedgerSyncMerge {

    /** 为一次本地变更分配逻辑时间戳：取当前时间、游标、已知记录里最大的 updated_at 再 +1 */
    fun nextStamp(state: SyncState, now: Long, bump: Long = 0L): Long {
        var max = maxOf(now, state.cursorUpdatedAt)
        for (meta in state.records.values) if (meta.updatedAt > max) max = meta.updatedAt
        return max + 1L + bump
    }

    /** 本地一次 update 产生的多条变更统一入队：同一条记录只留最新 op，records 记录最新版本 */
    fun enqueueLocalChanges(state: SyncState, changes: List<LocalChange>, now: Long): SyncState {
        if (changes.isEmpty()) return state
        val records = state.records.toMutableMap()
        val outbox = state.outbox.toMutableMap()
        var stamp = nextStamp(state, now)
        for (change in changes) {
            if (change.recordId.isBlank()) continue
            val stampValue = stamp++
            val key = LedgerSyncCodec.key(change.kind, change.recordId)
            records[key] = SyncRecordMeta(stampValue, change.deleted)
            outbox[key] = SyncOp(
                kind = change.kind,
                recordId = change.recordId,
                updatedAt = stampValue,
                deleted = change.deleted,
                data = if (change.deleted) null else change.data,
            )
        }
        return state.copy(records = records, outbox = outbox)
    }

    /** 首次登录合并：云端记录 + 本地账本 -> 合并结果、同步元数据与待上传队列 */
    fun initialMerge(ledger: LedgerData, state: SyncState, cloud: List<CloudRecord>, now: Long): MergeOutcome {
        val localSnaps = LedgerSyncCodec.snapshot(ledger)
        val cloudByKey = LinkedHashMap<String, CloudRecord>()
        var cursorAt = 0L
        var cursorId = ""
        for (cr in cloud) {
            if (cr.kind.isBlank() || cr.recordId.isBlank()) continue
            val key = LedgerSyncCodec.key(cr.kind, cr.recordId)
            if (cr.updatedAt > cursorAt || (cr.updatedAt == cursorAt && cr.recordId > cursorId)) {
                cursorAt = cr.updatedAt
                cursorId = cr.recordId
            }
            val existing = cloudByKey[key]
            // 同一 key 云端理论上唯一；若分页期间出现两条取更新时间较新的
            if (existing == null || cr.updatedAt >= existing.updatedAt) cloudByKey[key] = cr
        }

        var data = ledger
        val records = state.records.toMutableMap()
        val outbox = state.outbox.toMutableMap()
        val issues = state.issues.toMutableMap()

        // 1) 云端已有的记录：本地旧数据没有时间戳，按 ID 去重时采用云端版本（含删除墓碑，防止复活）。
        //    云端记录损坏 / 无法解析时不覆盖本地、不记入已知版本，登记异常等待人工处理。
        var maxCloudTs = cursorAt
        for ((key, cr) in cloudByKey) {
            val applied = LedgerSyncCodec.applyCloudRecord(data, cr)
            if (applied == null) {
                val issue = SyncIssue(
                    key = key,
                    kind = cr.kind,
                    recordId = cr.recordId,
                    type = SyncIssue.TYPE_CLOUD_CORRUPT,
                    detectedAt = now,
                    cloudUpdatedAt = cr.updatedAt,
                    cloudDeleted = cr.deleted,
                    cloudData = cr.data,
                    detail = "云端记录无法解析或类型无法识别",
                )
                val existing = issues[key]
                if (existing == null || existing.cloudUpdatedAt != issue.cloudUpdatedAt || existing.type != issue.type) {
                    issues[key] = issue
                }
            } else {
                if (applied != data) data = applied
                records[key] = SyncRecordMeta(cr.updatedAt, cr.deleted)
                outbox.remove(key)
                issues.remove(key)
            }
            if (cr.updatedAt > maxCloudTs) maxCloudTs = cr.updatedAt
        }

        // 2) 本地独有的记录：全量排队上传（分配比云端更新的逻辑时间戳）
        var stamp = maxOf(now, maxCloudTs, cursorAt) + 1L
        for (meta in records.values) if (meta.updatedAt >= stamp) stamp = meta.updatedAt + 1L
        for ((key, snap) in localSnaps) {
            if (cloudByKey.containsKey(key)) continue
            val parsed = parseKey(key) ?: continue
            if (records.containsKey(key) && outbox.containsKey(key)) continue
            val stampValue = stamp++
            val (kind, rid) = parsed
            records[key] = SyncRecordMeta(stampValue, deleted = false)
            outbox[key] = SyncOp(kind = kind, recordId = rid, updatedAt = stampValue, deleted = false, data = snap)
        }

        // 3) 清理掉本地账本里已经不存在、且没有云端墓碑的旧记录元数据（保持 records 与本地/云端一致）
        val keysInLedger = localSnaps.keys + cloudByKey.keys
        // 墓碑需要保留在 records 中，因此只移除从未存在过且不在账本/云端的无效项；此处不做激进清理

        val nextState = state.copy(
            records = records,
            outbox = outbox,
            cursorUpdatedAt = cursorAt,
            cursorRecordId = cursorId,
            mergedOnce = true,
            issues = issues,
        )
        val ledgerChanged = data != ledger
        val stateChanged = nextState != state
        return MergeOutcome(data, nextState, ledgerChanged, stateChanged)
    }

    /**
     * 增量同步合并：只处理云端拉回来的记录。
     * 若本地有更新的待上传变更（outbox.updatedAt > 云端），保留本地；
     * 若云端较新，覆盖本地并丢弃本地过期的待上传条目；相等则一致时清掉 outbox，不一致保留本地待传。
     */
    fun mergeIncremental(
        ledger: LedgerData,
        state: SyncState,
        cloud: List<CloudRecord>,
        now: Long = System.currentTimeMillis(),
    ): MergeOutcome {
        var data = ledger
        val records = state.records.toMutableMap()
        val outbox = state.outbox.toMutableMap()
        val issues = state.issues.toMutableMap()
        var cursorAt = state.cursorUpdatedAt
        var cursorId = state.cursorRecordId
        var ledgerChanged = false
        var stateChanged = false

        fun flagIssue(
            key: String,
            cr: CloudRecord,
            type: String,
            localOp: SyncOp?,
            localMeta: SyncRecordMeta?,
            detail: String,
        ) {
            val localAt = localOp?.updatedAt ?: localMeta?.updatedAt ?: 0L
            val prev = issues[key]
            if (prev != null && prev.type == type && prev.cloudUpdatedAt == cr.updatedAt &&
                prev.cloudDeleted == cr.deleted && prev.localUpdatedAt == localAt
            ) return
            issues[key] = SyncIssue(
                key = key,
                kind = cr.kind,
                recordId = cr.recordId,
                type = type,
                detectedAt = now,
                cloudUpdatedAt = cr.updatedAt,
                cloudDeleted = cr.deleted,
                cloudData = cr.data,
                localUpdatedAt = localAt,
                detail = detail,
            )
            stateChanged = true
        }

        for (cr in cloud) {
            if (cr.kind.isBlank() || cr.recordId.isBlank()) continue
            val key = LedgerSyncCodec.key(cr.kind, cr.recordId)
            val localMeta = records[key]
            val localOp = outbox[key]

            when {
                // 本地还有比云端更新的待上传修改：保留本地，稍后上传覆盖云端（属正常本地领先，不登记异常）
                localOp != null && localOp.updatedAt > cr.updatedAt -> Unit

                // 时间戳相同：内容完全一致（或同为墓碑）说明云端就是本地这次变更，清掉队列；
                // 内容不同则无法判断哪边对，保留本地、不覆盖云端，登记冲突等用户处理
                localOp != null && localOp.updatedAt == cr.updatedAt -> {
                    val same = localOp.deleted == cr.deleted &&
                        (localOp.deleted || localOp.data == cr.data)
                    if (same) {
                        outbox.remove(key)
                        val nextMeta = SyncRecordMeta(cr.updatedAt, cr.deleted)
                        if (localMeta != nextMeta) records[key] = nextMeta
                        issues.remove(key)
                        stateChanged = true
                    } else {
                        flagIssue(key, cr, SyncIssue.TYPE_CONFLICT, localOp, localMeta, "同一时间戳下本地与云端内容不同")
                    }
                }

                // 本地已知版本比云端新：以本地为准；旧异常若被更新的云端版本取代则清掉
                localMeta != null && localMeta.updatedAt > cr.updatedAt -> {
                    val prev = issues[key]
                    if (prev != null && prev.cloudUpdatedAt <= cr.updatedAt) issues.remove(key)
                }

                else -> {
                    // 云端更新（或本地没有该记录）：应用云端版本
                    val applied = if (cr.deleted) {
                        LedgerSyncCodec.removeRecord(data, cr.kind, cr.recordId)
                    } else {
                        LedgerSyncCodec.applyCloudRecord(data, cr)
                    }
                    val sameVersion = localMeta != null && localMeta.updatedAt == cr.updatedAt
                    if (applied == null) {
                        // 数据无法解析 / 类型未知：不覆盖本地，也不提升版本，登记异常等待手动处理
                        flagIssue(key, cr, SyncIssue.TYPE_CLOUD_CORRUPT, localOp, localMeta, "云端记录无法解析或类型无法识别")
                    } else if (sameVersion && applied != data) {
                        // 同一版本号但内容对不上：不能静默覆盖本地，登记冲突
                        flagIssue(key, cr, SyncIssue.TYPE_CONFLICT, localOp, localMeta, "同一时间戳下本地与云端内容不同")
                    } else {
                        if (applied != data) {
                            data = applied
                            ledgerChanged = true
                        }
                        records[key] = SyncRecordMeta(cr.updatedAt, cr.deleted)
                        val removed = outbox.remove(key)
                        val prevIssue = issues.remove(key)
                        if (removed != null || prevIssue != null || localMeta != records[key]) stateChanged = true
                        stateChanged = true
                    }
                }
            }

            // 游标推进：无论本地是否采纳，都已看到这条云端版本
            if (cr.updatedAt > cursorAt || (cr.updatedAt == cursorAt && cr.recordId > cursorId)) {
                cursorAt = cr.updatedAt
                cursorId = cr.recordId
                stateChanged = true
            }
        }

        val nextState = state.copy(
            records = records,
            outbox = outbox,
            cursorUpdatedAt = cursorAt,
            cursorRecordId = cursorId,
            issues = issues,
        )
        return MergeOutcome(data, nextState, ledgerChanged, stateChanged)
    }

    /**
     * 手动处理异常：以本地为准。
     * 本地还有这条记录 -> 用全新的时间戳重新排队上传，覆盖云端；
     * 本地没有（或已删除）-> 排队一条删除墓碑，把云端这条清掉。
     */
    fun resolveIssueKeepLocal(ledger: LedgerData, state: SyncState, key: String, now: Long): SyncState? {
        val issue = state.issues[key] ?: return null
        val snap = LedgerSyncCodec.snapshotRecord(ledger, issue.kind, issue.recordId)
        val stamp = maxOf(nextStamp(state, now), issue.cloudUpdatedAt + 1L, (state.outbox[key]?.updatedAt ?: 0L) + 1L)
        val deleted = snap == null
        val records = state.records.toMutableMap()
        val outbox = state.outbox.toMutableMap()
        val issues = state.issues.toMutableMap()
        records[key] = SyncRecordMeta(stamp, deleted)
        outbox[key] = SyncOp(kind = issue.kind, recordId = issue.recordId, updatedAt = stamp, deleted = deleted, data = snap)
        issues.remove(key)
        return state.copy(records = records, outbox = outbox, issues = issues)
    }

    /**
     * 手动处理异常：以云端为准。
     * 只有云端记录可以正常解析（非损坏）时才能采用，否则返回 null，界面不提供该选项。
     */
    fun resolveIssueUseCloud(ledger: LedgerData, state: SyncState, key: String): MergeOutcome? {
        val issue = state.issues[key] ?: return null
        // 本地在这之后又改过这条记录：采用云端会丢掉更新的本地修改，不允许一键采用云端
        val pending = state.outbox[key]
        if (pending != null && pending.updatedAt > issue.localUpdatedAt) return null
        val cr = CloudRecord(
            kind = issue.kind,
            recordId = issue.recordId,
            updatedAt = issue.cloudUpdatedAt,
            deleted = issue.cloudDeleted,
            data = issue.cloudData,
        )
        val applied = if (cr.deleted) {
            LedgerSyncCodec.removeRecord(ledger, cr.kind, cr.recordId)
        } else {
            LedgerSyncCodec.applyCloudRecord(ledger, cr)
        } ?: return null
        val records = state.records.toMutableMap()
        val outbox = state.outbox.toMutableMap()
        val issues = state.issues.toMutableMap()
        records[key] = SyncRecordMeta(cr.updatedAt, cr.deleted)
        outbox.remove(key)
        issues.remove(key)
        val next = state.copy(records = records, outbox = outbox, issues = issues)
        return MergeOutcome(applied, next, applied != ledger, true)
    }

    fun parseKey(key: String): Pair<String, String>? {
        val idx = key.indexOf(':')
        if (idx <= 0 || idx >= key.length - 1) return null
        return key.substring(0, idx) to key.substring(idx + 1)
    }
}

/** 同步元数据持久化：每个账号一个 `ledger_sync_<userId>.json`，离线队列与墓碑都落盘 */
class SyncStateStore(context: Context, private val userId: String) {
    private val dir: File = context.applicationContext.filesDir
    private val file: File = File(dir, "ledger_sync_${safe(userId)}.json")
    private val tmp: File = File(dir, "ledger_sync_${safe(userId)}.json.tmp")

    fun load(): SyncState? = runCatching {
        if (!file.exists()) return null
        LedgerSyncCodec.json.decodeFromString(SyncState.serializer(), file.readText(Charsets.UTF_8))
    }.getOrNull()?.takeIf { it.userId == userId }

    fun save(state: SyncState) {
        runCatching {
            val raw = LedgerSyncCodec.json.encodeToString(SyncState.serializer(), state)
            tmp.writeText(raw, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(raw, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun exists(): Boolean = file.exists()

    /** 注销账号并清除本地数据时，一并删掉该账号的同步元数据与待传队列文件 */
    fun delete() {
        runCatching { file.delete(); tmp.delete() }
    }

    private fun safe(id: String): String = id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)
}

class SyncHttpException(
    val status: Int,
    val code: String,
    val detail: String,
    val authExpired: Boolean = false,
) : Exception(detail.ifBlank { "HTTP $status" })

/**
 * 腾讯云开发 PostgreSQL Data API（PostgREST）账本同步客户端。
 * 端点：`https://{envId}.api.tcloudbasegateway.com/v1/rdb/rest/ledger_records`
 * 全部走 HTTPS，Bearer 为用户 access_token，由数据库 RLS 按 auth.uid() 隔离每个用户的数据。
 */
class CloudSyncApi(
    private val baseUrl: String,
    private val userId: String,
    private val transport: HttpTransport = HttpsTransport(),
) {
    init {
        require(baseUrl.startsWith("https://")) { "CloudBase baseUrl 必须使用 HTTPS" }
    }

    private val tableUrl: String = "$baseUrl/v1/rdb/rest/ledger_records"

    suspend fun pull(
        accessToken: String,
        afterUpdatedAt: Long,
        afterRecordId: String,
        limit: Int = PAGE_SIZE,
    ): List<CloudRecord> {
        val params = ArrayList<Pair<String, String>>()
        params.add("select" to "kind,record_id,updated_at,deleted,data")
        params.add("user_id" to "eq.$userId")
        if (afterUpdatedAt > 0L) {
            params.add(
                "or" to "(updated_at.gt.$afterUpdatedAt,and(updated_at.eq.$afterUpdatedAt,record_id.gt.$afterRecordId))",
            )
        }
        params.add("order" to "updated_at.asc,record_id.asc")
        params.add("limit" to limit.toString())
        val query = params.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        val result = transport.request(
            method = "GET",
            url = "$tableUrl?$query",
            headers = mapOf(
                "Authorization" to "Bearer $accessToken",
                "Accept" to "application/json",
            ),
            body = null,
        )
        if (result.code !in 200..299) throw httpError(result)
        return parseRecords(result.body)
    }

    suspend fun push(accessToken: String, ops: List<SyncOp>) {
        if (ops.isEmpty()) return
        val body = buildJsonArray {
            ops.forEach { op ->
                add(
                    buildJsonObject {
                        put("doc_id", docId(op.kind, op.recordId))
                        put("user_id", userId)
                        put("kind", op.kind)
                        put("record_id", op.recordId)
                        put("updated_at", op.updatedAt)
                        put("deleted", op.deleted)
                        put("data", op.data ?: JsonObject(emptyMap()))
                    },
                )
            }
        }.toString()
        val result = transport.request(
            method = "POST",
            url = "$tableUrl?on_conflict=doc_id",
            headers = mapOf(
                "Authorization" to "Bearer $accessToken",
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Prefer" to "resolution=merge-duplicates,return=minimal",
            ),
            body = body,
        )
        if (result.code !in 200..299) throw httpError(result)
    }

    /**
     * 注销账号时清空当前用户在云端的全部账本记录（RLS 只允许删自己的行）。
     * 返回受影响行数（服务端未返回时为 -1）。
     */
    suspend fun deleteAll(accessToken: String): Int {
        val result = transport.request(
            method = "DELETE",
            url = "$tableUrl?user_id=eq.${enc(userId)}",
            headers = mapOf(
                "Authorization" to "Bearer $accessToken",
                "Accept" to "application/json",
                "Prefer" to "return=representation",
            ),
            body = null,
        )
        if (result.code !in 200..299) throw httpError(result)
        val arr = runCatching { LedgerSyncCodec.json.parseToJsonElement(result.body) }.getOrNull() as? JsonArray
        return arr?.size ?: -1
    }

    fun docId(kind: String, recordId: String): String = "$userId:$kind:$recordId"

    private fun parseRecords(raw: String): List<CloudRecord> {
        if (raw.isBlank()) return emptyList()
        val root = runCatching { LedgerSyncCodec.json.parseToJsonElement(raw) }.getOrNull() as? JsonArray
            ?: throw SyncHttpException(500, "BAD_RESPONSE", "云端返回的数据格式异常")
        val out = ArrayList<CloudRecord>(root.size)
        for (el in root) {
            val obj = el as? JsonObject ?: continue
            val kind = obj.str("kind").orEmpty()
            val rid = obj.str("record_id").orEmpty()
            if (kind.isBlank() || rid.isBlank()) continue
            val updated = obj.long("updated_at") ?: continue
            val deleted = obj.bool("deleted") ?: false
            val data = obj["data"] as? JsonObject
            out.add(CloudRecord(kind = kind, recordId = rid, updatedAt = updated, deleted = deleted, data = data))
        }
        return out
    }

    private fun httpError(result: HttpResult): SyncHttpException {
        val parsed = runCatching {
            LedgerSyncCodec.json.parseToJsonElement(result.body).jsonObject
        }.getOrNull()
        val code = parsed?.str("code") ?: parsed?.str("error") ?: ""
        val detail = parsed?.str("message") ?: parsed?.str("msg") ?: parsed?.str("error_description") ?: ""
        val raw = "$code $detail".lowercase()
        val authExpired = result.code == 401 ||
            code.equals("PGRST301", true) || code.equals("PGRST302", true) || code.equals("PGRST303", true) ||
            (raw.contains("jwt") && (raw.contains("expired") || raw.contains("invalid"))) ||
            raw.contains("invalid_token") || raw.contains("token_expired")
        return SyncHttpException(result.code, code, detail, authExpired)
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        const val PAGE_SIZE = 200
        const val PUSH_BATCH = 50
    }
}

private fun JsonObject.str(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.long(name: String): Long? {
    val el = this[name] ?: return null
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
}

private fun JsonObject.bool(name: String): Boolean? =
    (this[name] as? JsonPrimitive)?.booleanOrNull
