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
}
