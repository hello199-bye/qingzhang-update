package com.xiaoman.ledger.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTest {

    private fun ledgerWithTx(id: String, amount: Long, note: String = "") = createDefaultData().copy(
        transactions = listOf(
            Transaction(
                id = id,
                type = "expense",
                amount = amount,
                date = "2026-12-25",
                categoryId = "cat_food",
                accountId = "acc_cash",
                note = note,
                createdAt = 1000L,
            ),
        ),
    )

    @Test
    fun diff_detectsAddUpdateDeleteAcrossAllKinds() {
        val old = createDefaultData()
        val new = old.copy(
            transactions = listOf(
                Transaction(id = "tx_1", type = "expense", amount = 1200, date = "2026-12-25", categoryId = "cat_food", accountId = "acc_cash"),
            ),
            accounts = old.accounts.map { if (it.id == "acc_cash") it.copy(name = "零钱") else it },
            categories = old.categories.filter { it.id != "cat_misc" },
            budgets = listOf(Budget("cat_food", 50000)),
            subscriptions = listOf(Subscription(id = "sub_1", name = "视频会员", amount = 2500)),
            recurring = listOf(RecurringRule(id = "rec_1", name = "房租", amount = 300000, categoryId = "cat_home", nextDate = "2027-01-01")),
            adjustments = listOf(Adjustment(id = "adj_1", transactionId = "tx_1", amount = 500)),
        )
        val changes = LedgerSyncCodec.diff(old, new)
        val keys = changes.map { it.kind to it.recordId }.toSet()
        assertTrue(("transaction" to "tx_1") in keys)
        assertTrue(("account" to "acc_cash") in keys)
        assertTrue(("category" to "cat_misc") in keys)
        assertTrue(("budget" to "cat_food") in keys)
        assertTrue(("subscription" to "sub_1") in keys)
        assertTrue(("recurring" to "rec_1") in keys)
        assertTrue(("adjustment" to "adj_1") in keys)
        assertEquals(true, changes.first { it.kind == "category" && it.recordId == "cat_misc" }.deleted)
        assertEquals(false, changes.first { it.kind == "transaction" && it.recordId == "tx_1" }.deleted)
        // 未改动的分类不应出现
        assertFalse(keys.any { it == ("category" to "cat_food") })
    }

    @Test
    fun enqueueLocalChanges_keepsLatestPerRecordAndMonotonicTimestamps() {
        val state = SyncState(userId = "u1")
        val changes = listOf(
            LocalChange("transaction", "tx_1", false, buildJsonObject { put("id", "tx_1"); put("amount", 100) }),
            LocalChange("transaction", "tx_1", false, buildJsonObject { put("id", "tx_1"); put("amount", 200) }),
            LocalChange("transaction", "tx_2", true, null),
        )
        val next = LedgerSyncMerge.enqueueLocalChanges(state, changes, now = 5000L)
        assertEquals(2, next.outbox.size)
        val first = next.outbox[LedgerSyncCodec.key("transaction", "tx_1")]!!
        assertEquals(200L, first.data!!["amount"]!!.jsonPrimitive.long)
        val second = next.outbox[LedgerSyncCodec.key("transaction", "tx_2")]!!
        assertTrue(second.deleted)
        assertNull(second.data)
        assertTrue(second.updatedAt > first.updatedAt)
        assertTrue(next.records[LedgerSyncCodec.key("transaction", "tx_2")]!!.deleted)
    }

    @Test
    fun initialMerge_cloudEmpty_uploadsAllLocal() {
        val local = ledgerWithTx("tx_local", 888)
        val outcome = LedgerSyncMerge.initialMerge(local, SyncState(userId = "u1"), emptyList(), now = 10_000L)
        assertTrue(outcome.state.mergedOnce)
        assertEquals(local, outcome.ledger)
        val outbox = outcome.state.outbox
        assertTrue(outbox.containsKey(LedgerSyncCodec.key("transaction", "tx_local")))
        // 本地默认账户 / 分类也全部入队
        assertTrue(outbox.containsKey(LedgerSyncCodec.key("account", "acc_wechat")))
        assertTrue(outbox.containsKey(LedgerSyncCodec.key("category", "cat_food")))
        assertTrue(outbox.values.all { it.updatedAt >= 10_001L })
    }

    @Test
    fun initialMerge_localEmpty_downloadsCloud() {
        val cloud = listOf(
            CloudRecord(
                "transaction", "tx_cloud", 2000L, false,
                LedgerSyncCodec.encodeTransaction(
                    Transaction(id = "tx_cloud", amount = 3500, date = "2026-12-24", categoryId = "cat_food", accountId = "acc_cash"),
                ),
            ),
            CloudRecord("account", "acc_wechat", 1500L, false, LedgerSyncCodec.encodeAccount(Account("acc_wechat", "微信", "wechat"))),
        )
        val outcome = LedgerSyncMerge.initialMerge(LedgerData(), SyncState(userId = "u1"), cloud, now = 10_000L)
        assertTrue(outcome.state.mergedOnce)
        assertEquals(1, outcome.ledger.transactions.size)
        assertEquals(3500L, outcome.ledger.transactions.first().amount)
        assertEquals("tx_cloud", outcome.ledger.transactions.first().id)
        assertEquals(listOf("acc_wechat"), outcome.ledger.accounts.map { it.id })
        assertTrue(outcome.state.outbox.isEmpty())
        assertEquals(2000L, outcome.state.cursorUpdatedAt)
        assertEquals("tx_cloud", outcome.state.cursorRecordId)
    }

    @Test
    fun initialMerge_bothSides_dedupesByIdAndKeepsBothUniqueRecords() {
        // 本地：默认分类 + 本地流水 tx_local；云端：同 ID 分类已改名（云端版本应保留）+ 云端流水 tx_cloud
        val local = ledgerWithTx("tx_local", 888)
        val cloud = listOf(
            CloudRecord(
                "transaction", "tx_cloud", 2000L, false,
                LedgerSyncCodec.encodeTransaction(
                    Transaction(id = "tx_cloud", amount = 3500, date = "2026-12-24", categoryId = "cat_food", accountId = "acc_cash"),
                ),
            ),
            CloudRecord("category", "cat_food", 3000L, false, LedgerSyncCodec.encodeCategory(Category("cat_food", "美食", "🍜", "expense", "#F97316"))),
            CloudRecord("category", "cat_misc", 3000L, true, null),
        )
        val outcome = LedgerSyncMerge.initialMerge(local, SyncState(userId = "u1"), cloud, now = 10_000L)
        val txIds = outcome.ledger.transactions.map { it.id }.toSet()
        assertEquals(setOf("tx_local", "tx_cloud"), txIds)
        // 同 ID 分类采用云端版本，且不进入上传队列
        assertEquals("美食", outcome.ledger.categories.first { it.id == "cat_food" }.name)
        assertFalse(outcome.state.outbox.containsKey(LedgerSyncCodec.key("category", "cat_food")))
        // 云端墓碑让本地同 ID 分类消失，不会复活上传
        assertNull(outcome.ledger.categories.firstOrNull { it.id == "cat_misc" })
        assertFalse(outcome.state.outbox.containsKey(LedgerSyncCodec.key("category", "cat_misc")))
        assertTrue(outcome.state.records[LedgerSyncCodec.key("category", "cat_misc")]!!.deleted)
        // 本地独有流水上传
        assertTrue(outcome.state.outbox.containsKey(LedgerSyncCodec.key("transaction", "tx_local")))
        // 云端独有流水不再上传
        assertFalse(outcome.state.outbox.containsKey(LedgerSyncCodec.key("transaction", "tx_cloud")))
    }

    @Test
    fun incrementalMerge_cloudNewerWins_localNewerKeepsPending() {
        val base = LedgerSyncMerge.initialMerge(ledgerWithTx("tx_1", 100), SyncState(userId = "u1"), emptyList(), now = 1000L)
        val state = base.state
        val txKey = LedgerSyncCodec.key("transaction", "tx_1")
        val localMeta = state.records[txKey]!!

        // 云端更新（updatedAt 更大）-> 覆盖本地
        val cloudNewer = CloudRecord(
            "transaction", "tx_1", localMeta.updatedAt + 100, false,
            LedgerSyncCodec.encodeTransaction(Transaction(id = "tx_1", amount = 555, date = "2026-12-25", categoryId = "cat_food", accountId = "acc_cash")),
        )
        val r1 = LedgerSyncMerge.mergeIncremental(base.ledger, state, listOf(cloudNewer))
        assertEquals(555L, r1.ledger.transactions.first().amount)
        assertFalse(r1.state.outbox.containsKey(txKey))
        assertEquals(localMeta.updatedAt + 100, r1.state.records[txKey]!!.updatedAt)

        // 本地又有待传且比云端新 -> 保留本地
        val localOp = SyncOp("transaction", "tx_1", localMeta.updatedAt + 500, false, LedgerSyncCodec.encodeTransaction(base.ledger.transactions.first()))
        val pendingState = state.copy(outbox = state.outbox + (txKey to localOp))
        val cloudOlder = cloudNewer.copy(updatedAt = localMeta.updatedAt + 300)
        val r2 = LedgerSyncMerge.mergeIncremental(base.ledger, pendingState, listOf(cloudOlder))
        assertEquals(100L, r2.ledger.transactions.first().amount)
        assertEquals(localOp.updatedAt, r2.state.outbox[txKey]!!.updatedAt)
    }

    @Test
    fun incrementalMerge_tombstoneRemovesAndOldVersionCannotResurrect() {
        val base = LedgerSyncMerge.initialMerge(ledgerWithTx("tx_1", 100), SyncState(userId = "u1"), emptyList(), now = 1000L)
        val state = base.state
        val txKey = LedgerSyncCodec.key("transaction", "tx_1")
        val deletedAt = state.records[txKey]!!.updatedAt + 1000
        val tombstone = CloudRecord("transaction", "tx_1", deletedAt, true, null)
        val r1 = LedgerSyncMerge.mergeIncremental(base.ledger, state, listOf(tombstone))
        assertTrue(r1.ledger.transactions.isEmpty())
        assertTrue(r1.state.records[txKey]!!.deleted)
        assertEquals(deletedAt, r1.state.records[txKey]!!.updatedAt)

        // 另一台设备晚到的旧版本（updatedAt 更小）不能把已删除记录复活
        val stale = CloudRecord(
            "transaction", "tx_1", deletedAt - 500, false,
            LedgerSyncCodec.encodeTransaction(Transaction(id = "tx_1", amount = 100, date = "2026-12-25", categoryId = "cat_food", accountId = "acc_cash")),
        )
        val r2 = LedgerSyncMerge.mergeIncremental(r1.ledger, r1.state, listOf(stale))
        assertTrue(r2.ledger.transactions.isEmpty())
        assertFalse(r2.ledgerChanged)
    }

    @Test
    fun incrementalMerge_equalPendingSameContentClearsOutbox() {
        val local = ledgerWithTx("tx_1", 100)
        val cloud = LedgerSyncCodec.snapshot(local).map { (key, data) ->
            val idx = key.indexOf(':')
            CloudRecord(key.substring(0, idx), key.substring(idx + 1), 5000L, false, data)
        }
        val base = LedgerSyncMerge.initialMerge(LedgerData(), SyncState(userId = "u1"), cloud, now = 5000L)
        val txKey = LedgerSyncCodec.key("transaction", "tx_1")
        val op = SyncOp("transaction", "tx_1", 6000L, false, LedgerSyncCodec.encodeTransaction(local.transactions.first()))
        val state = base.state.copy(outbox = base.state.outbox + (txKey to op))
        val same = CloudRecord("transaction", "tx_1", 6000L, false, op.data)
        val r = LedgerSyncMerge.mergeIncremental(base.ledger, state, listOf(same))
        assertFalse(r.state.outbox.containsKey(txKey))
    }

    @Test
    fun statusLabels_coverSyncedSyncingOfflinePending() {
        assertEquals("已同步", SyncStatus(signedIn = true, synced = true).label)
        assertEquals("同步中…", SyncStatus(signedIn = true, syncing = true).label)
        assertEquals("同步中… 待传 2 条", SyncStatus(signedIn = true, syncing = true, pending = 2).label)
        assertEquals("离线 · 待同步 3 条", SyncStatus(signedIn = true, offline = true, pending = 3).label)
        assertEquals("待同步 1 条", SyncStatus(signedIn = true, pending = 1).label)
        assertEquals("", SyncStatus(signedIn = false).label)
    }

    @Test
    fun api_pullBuildsHttpsKeysetQueryAndParsesRecords() = runBlocking {
        var capturedUrl = ""
        var capturedHeaders: Map<String, String> = emptyMap()
        val transport = object : HttpTransport {
            override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
                capturedUrl = url
                capturedHeaders = headers
                return HttpResult(
                    200,
                    """[{"kind":"transaction","record_id":"tx_1","updated_at":1766678000000,"deleted":false,"data":{"id":"tx_1","amount":1200}},{"kind":"budget","record_id":"cat_food","updated_at":1766678000001,"deleted":true,"data":{}}]""",
                )
            }
        }
        val api = CloudSyncApi("https://env.example.com", "1001", transport)
        val rows = api.pull("tok", afterUpdatedAt = 123L, afterRecordId = "tx_0")
        assertEquals(2, rows.size)
        assertEquals("transaction", rows[0].kind)
        assertEquals("tx_1", rows[0].recordId)
        assertEquals(1766678000000L, rows[0].updatedAt)
        assertFalse(rows[0].deleted)
        assertTrue(rows[1].deleted)
        assertTrue(capturedUrl.startsWith("https://env.example.com/v1/rdb/rest/ledger_records?"))
        assertTrue(capturedUrl.contains("user_id=eq.1001"))
        assertTrue(capturedUrl.contains("updated_at.gt.123"))
        assertTrue(capturedUrl.contains("updated_at.eq.123"))
        assertTrue(capturedUrl.contains("record_id.gt.tx_0"))
        assertEquals("Bearer tok", capturedHeaders["Authorization"])
    }

    @Test
    fun api_pushUpsertsWithUserIdAndSoftDeleteFields() = runBlocking {
        var body = ""
        var headers: Map<String, String> = emptyMap()
        var url = ""
        val transport = object : HttpTransport {
            override suspend fun request(method: String, u: String, h: Map<String, String>, b: String?): HttpResult {
                assertEquals("POST", method)
                url = u
                headers = h
                body = b.orEmpty()
                return HttpResult(201, "")
            }
        }
        val api = CloudSyncApi("https://env.example.com", "1001", transport)
        api.push(
            "tok",
            listOf(
                SyncOp("transaction", "tx_1", 555L, false, buildJsonObject { put("id", "tx_1"); put("amount", 1200) }),
                SyncOp("transaction", "tx_2", 556L, true, null),
            ),
        )
        assertTrue(url.startsWith("https://env.example.com/v1/rdb/rest/ledger_records?on_conflict=doc_id"))
        assertEquals("resolution=merge-duplicates,return=minimal", headers["Prefer"])
        assertTrue(headers["Authorization"] == "Bearer tok")
        val arr = LedgerSyncCodec.json.parseToJsonElement(body) as kotlinx.serialization.json.JsonArray
        assertEquals(2, arr.size)
        val first = arr[0].jsonObject
        assertEquals("1001:transaction:tx_1", first["doc_id"]!!.jsonPrimitive.content)
        assertEquals("1001", first["user_id"]!!.jsonPrimitive.content)
        assertEquals("transaction", first["kind"]!!.jsonPrimitive.content)
        assertEquals("tx_1", first["record_id"]!!.jsonPrimitive.content)
        assertEquals(555L, first["updated_at"]!!.jsonPrimitive.long)
        assertFalse(first["deleted"]!!.jsonPrimitive.boolean)
        assertEquals(1200L, first["data"]!!.jsonObject["amount"]!!.jsonPrimitive.long)
        val second = arr[1].jsonObject
        assertTrue(second["deleted"]!!.jsonPrimitive.boolean)
        assertEquals(JsonObject(emptyMap()), second["data"])
    }

    @Test
    fun api_http401IsAuthExpired_butRls403IsNot() = runBlocking {
        val api401 = CloudSyncApi(
            "https://env.example.com", "1001",
            object : HttpTransport {
                override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult =
                    HttpResult(401, """{"code":"PGRST301","message":"JWT expired"}""")
            },
        )
        val e1 = runCatching { api401.pull("tok", 0, "") }.exceptionOrNull()
        assertTrue(e1 is SyncHttpException && e1.authExpired)

        val api403 = CloudSyncApi(
            "https://env.example.com", "1001",
            object : HttpTransport {
                override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult =
                    HttpResult(403, """{"code":"DATABASE_42501","message":"new row violates row-level security policy"}""")
            },
        )
        val e2 = runCatching { api403.push("tok", listOf(SyncOp("transaction", "tx_1", 1L, false, buildJsonObject { }))) }.exceptionOrNull()
        assertTrue(e2 is SyncHttpException && !e2.authExpired)
        assertEquals(403, (e2 as SyncHttpException).status)
    }

    @Test
    fun api_deleteAllDeletesOwnRowsOnly() = runBlocking {
        var capturedMethod = ""
        var capturedUrl = ""
        var capturedAuth = ""
        val transport = object : HttpTransport {
            override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
                capturedMethod = method
                capturedUrl = url
                capturedAuth = headers["Authorization"].orEmpty()
                return HttpResult(200, """[{"doc_id":"1001:transaction:tx_1"}]""")
            }
        }
        val api = CloudSyncApi("https://env.example.com", "1001", transport)
        val n = api.deleteAll("tok")
        assertEquals(1, n)
        assertEquals("DELETE", capturedMethod)
        assertEquals("https://env.example.com/v1/rdb/rest/ledger_records?user_id=eq.1001", capturedUrl)
        assertEquals("Bearer tok", capturedAuth)
    }

    @Test
    fun initialMerge_cloudCorrupt_keepsLocalAndRegistersIssue() {
        val local = ledgerWithTx("tx_1", 100)
        val cloud = listOf(
            CloudRecord("transaction", "tx_1", 5000L, false, buildJsonObject { put("broken", true) }),
            CloudRecord("mystery", "x_1", 5001L, false, buildJsonObject { put("a", 1) }),
        )
        val out = LedgerSyncMerge.initialMerge(local, SyncState(userId = "u1"), cloud, now = 10_000L)
        // 云端坏记录不覆盖本地，也不进入上传队列
        assertEquals(local, out.ledger)
        val key = LedgerSyncCodec.key("transaction", "tx_1")
        val issue = out.state.issues[key]
        assertNotNull(issue)
        assertEquals(SyncIssue.TYPE_CLOUD_CORRUPT, issue!!.type)
        assertEquals(5000L, issue.cloudUpdatedAt)
        assertFalse(out.state.outbox.containsKey(key))
        assertNotNull(out.state.issues[LedgerSyncCodec.key("mystery", "x_1")])
        // 同一坏版本重复合并不会刷新提示时间
        val again = LedgerSyncMerge.initialMerge(local, out.state.copy(mergedOnce = false), cloud, now = 20_000L)
        assertEquals(10_000L, again.state.issues[key]!!.detectedAt)
    }

    @Test
    fun incrementalMerge_sameTimestampDifferentContent_registersConflictAndKeepsLocal() {
        val base = LedgerSyncMerge.initialMerge(ledgerWithTx("tx_1", 100), SyncState(userId = "u1"), emptyList(), now = 1000L)
        val state = base.state
        val key = LedgerSyncCodec.key("transaction", "tx_1")
        val stamp = state.outbox[key]!!.updatedAt
        val cloudData = LedgerSyncCodec.encodeTransaction(
            Transaction(id = "tx_1", amount = 999, date = "2026-12-25", categoryId = "cat_food", accountId = "acc_cash"),
        )
        val out = LedgerSyncMerge.mergeIncremental(
            base.ledger, state, listOf(CloudRecord("transaction", "tx_1", stamp, false, cloudData)), now = 2000L,
        )
        // 同时间戳内容不同：不静默覆盖本地，保留 outbox，登记冲突
        assertEquals(100L, out.ledger.transactions.first().amount)
        val issue = out.state.issues[key]!!
        assertEquals(SyncIssue.TYPE_CONFLICT, issue.type)
        assertEquals(stamp, issue.localUpdatedAt)
        assertTrue(out.state.outbox.containsKey(key))

        // 手动选择以云端为准：采用云端内容、清掉冲突和待传
        val used = LedgerSyncMerge.resolveIssueUseCloud(out.ledger, out.state, key)
        assertNotNull(used)
        assertEquals(999L, used!!.ledger.transactions.first().amount)
        assertFalse(used.state.issues.containsKey(key))
        assertFalse(used.state.outbox.containsKey(key))
        assertEquals(stamp, used.state.records[key]!!.updatedAt)
    }

    @Test
    fun resolveIssueKeepLocal_reuploadsLocalOrDeletesCloudRecord() {
        val local = ledgerWithTx("tx_1", 100)
        val bad = listOf(
            CloudRecord("transaction", "tx_1", 5000L, false, buildJsonObject { put("bad", 1) }),
            CloudRecord("mystery", "x_1", 5001L, false, buildJsonObject { }),
        )
        val merged = LedgerSyncMerge.initialMerge(local, SyncState(userId = "u1"), bad, now = 10_000L)
        val key = LedgerSyncCodec.key("transaction", "tx_1")
        // 云端损坏不可解析：不允许“采用云端”
        assertNull(LedgerSyncMerge.resolveIssueUseCloud(merged.ledger, merged.state, key))
        val kept = LedgerSyncMerge.resolveIssueKeepLocal(merged.ledger, merged.state, key, now = 20_000L)!!
        assertFalse(kept.issues.containsKey(key))
        val op = kept.outbox[key]!!
        assertFalse(op.deleted)
        assertTrue(op.updatedAt > 5000L)
        assertEquals(100L, op.data!!["amount"]!!.jsonPrimitive.long)
        // 本地没有对应记录：以本地为准 = 排队删除云端那条
        val key2 = LedgerSyncCodec.key("mystery", "x_1")
        val kept2 = LedgerSyncMerge.resolveIssueKeepLocal(merged.ledger, merged.state, key2, now = 20_000L)!!
        assertFalse(kept2.issues.containsKey(key2))
        assertTrue(kept2.outbox[key2]!!.deleted)
        // 本地之后又改过这条（待传时间更新）：不允许一键采用云端，避免丢掉本地新修改
        val newerOp = SyncOp("transaction", "tx_1", 30_000L, false, LedgerSyncCodec.encodeTransaction(local.transactions.first()))
        val stateWithNewer = merged.state.copy(outbox = merged.state.outbox + (key to newerOp))
        assertNull(LedgerSyncMerge.resolveIssueUseCloud(merged.ledger, stateWithNewer, key))
    }

    @Test
    fun envExpiry_remindsWithin30DaysAndSaysLocalDataIsSafe() {
        val raw = "2027-06-25 23:59:59"
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        val expire = fmt.parse(raw)!!.time
        val day = 24L * 3600 * 1000
        val early = EnvExpiry.info(raw, expire - 60 * day)!!
        assertFalse(early.remind)
        val near = EnvExpiry.info(raw, expire - 10 * day)!!
        assertTrue(near.remind)
        assertFalse(near.expired)
        assertEquals(10, near.daysLeft)
        assertEquals(6, near.renewMonths)
        assertTrue(near.summary.contains("手动续费 6 个月"))
        assertTrue(near.summary.contains("本机账目不受影响"))
        val expired = EnvExpiry.info(raw, expire + day)!!
        assertTrue(expired.expired && expired.remind)
        assertTrue(expired.summary.contains("到期"))
    }
}
