package com.xiaoman.ledger.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 账本损坏保护：覆盖前留上一版 .bak；主文件损坏时另存坏文件（不覆盖）、优先从 .bak 恢复。
 * 用临时目录直接测 saveIn / loadIn，不依赖 Android Context。
 */
class LedgerStoreTest {
    private fun tempDir(): File = java.nio.file.Files.createTempDirectory("qz-ledger-test").toFile()

    @Test
    fun loadIn_missingReturnsMissing() {
        val dir = tempDir()
        try {
            val r = LedgerStore.loadIn(dir)
            assertTrue(r is LedgerStore.LoadResult.Missing)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun saveIn_roundTrip() {
        val dir = tempDir()
        try {
            val data = createDefaultData()
            LedgerStore.saveIn(dir, data)
            val loaded = LedgerStore.loadIn(dir)
            assertTrue(loaded is LedgerStore.LoadResult.Ok)
            assertEquals(LedgerStore.encode(data), LedgerStore.encode((loaded as LedgerStore.LoadResult.Ok).data))
            assertFalse(File(dir, "ledger.json.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun saveIn_keepsPreviousVersionAsBackup() {
        val dir = tempDir()
        try {
            val first = createDefaultData().copy(budgets = listOf(Budget("cat_food", 888_00L)))
            val second = createDefaultData().copy(budgets = listOf(Budget("cat_food", 999_00L)))
            LedgerStore.saveIn(dir, first)
            LedgerStore.saveIn(dir, second)
            val bak = File(dir, "ledger.json.bak")
            assertTrue(bak.exists())
            val bakData = LedgerStore.decode(bak.readText())
            assertNotNull(bakData)
            assertEquals(888_00L, bakData!!.budgets.first().amount)
            val ok = LedgerStore.loadIn(dir) as LedgerStore.LoadResult.Ok
            assertEquals(999_00L, ok.data.budgets.first().amount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptMain_isPreservedAndRecoveredFromBackup() {
        val dir = tempDir()
        try {
            val good = createDefaultData().copy(budgets = listOf(Budget("cat_food", 123_00L)))
            LedgerStore.saveIn(dir, good)
            LedgerStore.saveIn(dir, createDefaultData()) // 触发把上一版轮换为 .bak
            // 模拟主文件损坏（截断 / 乱码）
            File(dir, "ledger.json").writeText("{\"transactions\": [broken")

            val loaded = LedgerStore.loadIn(dir)
            assertTrue(loaded is LedgerStore.LoadResult.Recovered)
            val recovered = loaded as LedgerStore.LoadResult.Recovered
            assertEquals(123_00L, recovered.data.budgets.first().amount)
            assertTrue(recovered.corruptFile.startsWith("ledger.corrupt-"))
            // 坏文件被另存保留，没有被直接覆盖
            val corrupt = File(dir, recovered.corruptFile)
            assertTrue(corrupt.exists())
            assertEquals("{\"transactions\": [broken", corrupt.readText())
            // 主文件已被移走（等待调用方写入恢复后的数据）
            assertFalse(File(dir, "ledger.json").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptMain_withoutBackup_isPreservedAndReported() {
        val dir = tempDir()
        try {
            File(dir, "ledger.json").writeText("not a json at all")
            val loaded = LedgerStore.loadIn(dir)
            assertTrue(loaded is LedgerStore.LoadResult.Corrupt)
            val corrupt = loaded as LedgerStore.LoadResult.Corrupt
            assertTrue(corrupt.corruptFile.startsWith("ledger.corrupt-"))
            assertEquals("not a json at all", File(dir, corrupt.corruptFile).readText())
            assertFalse(File(dir, "ledger.json").exists())
            // 兼容旧调用：没有可用数据时返回 null
            assertTrue(LedgerStore.loadIn(dir) is LedgerStore.LoadResult.Missing)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptMain_withCorruptBackup_reportsCorrupt() {
        val dir = tempDir()
        try {
            File(dir, "ledger.json").writeText("{broken")
            File(dir, "ledger.json.bak").writeText("{also broken")
            val loaded = LedgerStore.loadIn(dir)
            assertTrue(loaded is LedgerStore.LoadResult.Corrupt)
            assertTrue(File(dir, "ledger.json.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
    @Test
    fun saveIn_keepsPeriodicHistoryThrottledToEvery30Minutes() {
        val dir = tempDir()
        try {
            val t0 = 1_800_000_000_000L
            fun dataWith(amount: Long) = createDefaultData().copy(budgets = listOf(Budget("cat_food", amount)))
            LedgerStore.saveIn(dir, dataWith(100L), now = t0)
            // 第一次保存没有上一版，不产生历史备份
            val hd = File(dir, "backups")
            assertEquals(0, hd.listFiles()?.size ?: 0)
            // 30 分钟内再次保存：上一版留一份历史
            LedgerStore.saveIn(dir, dataWith(200L), now = t0 + 60_000L)
            assertEquals(1, hd.listFiles()?.size ?: 0)
            // 距上一份不到 30 分钟：不再新增
            LedgerStore.saveIn(dir, dataWith(300L), now = t0 + 120_000L)
            assertEquals(1, hd.listFiles()?.size ?: 0)
            // 超过 30 分钟：再留一份
            LedgerStore.saveIn(dir, dataWith(400L), now = t0 + 31 * 60_000L)
            val files = hd.listFiles()!!.sortedBy { it.name }
            assertEquals(2, files.size)
            // 历史保存的是各自保存前的上一版
            assertEquals(100L, LedgerStore.decode(files[0].readText())!!.budgets.first().amount)
            assertEquals(300L, LedgerStore.decode(files[1].readText())!!.budgets.first().amount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun historySnapshots_keepAtMostSevenNewest() {
        val dir = tempDir()
        try {
            val t0 = 1_800_000_000_000L
            for (i in 0 until 9) {
                val raw = LedgerStore.encode(createDefaultData().copy(budgets = listOf(Budget("cat_food", (i + 1) * 100L))))
                LedgerStore.snapshotIn(dir, raw, "", t0 + i * 60_000L)
            }
            val files = File(dir, "backups").listFiles { f -> f.name.startsWith("ledger.history-") && f.name.endsWith(".json") }!!
                .sortedBy { it.name }
            assertEquals(7, files.size)
            assertEquals(300L, LedgerStore.decode(files.first().readText())!!.budgets.first().amount)
            assertEquals(900L, LedgerStore.decode(files.last().readText())!!.budgets.first().amount)
        } finally {
            dir.deleteRecursively()
        }
    }
}
