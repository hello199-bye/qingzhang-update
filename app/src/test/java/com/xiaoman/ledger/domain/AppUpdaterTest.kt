package com.xiaoman.ledger.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 应用内更新：仓库地址规范化、版本比较、APK 附件挑选等纯逻辑 */
class AppUpdaterTest {
    @Test
    fun normalizeRepo_acceptsOwnerSlashRepo() {
        assertEquals("zhangsan/qingzhang", AppUpdater.normalizeRepo("zhangsan/qingzhang"))
        assertEquals("zhangsan/qingzhang", AppUpdater.normalizeRepo("  zhangsan/qingzhang  "))
    }

    @Test
    fun normalizeRepo_acceptsGithubUrl() {
        assertEquals("zhangsan/qingzhang", AppUpdater.normalizeRepo("https://github.com/zhangsan/qingzhang"))
        assertEquals("zhangsan/qingzhang", AppUpdater.normalizeRepo("https://github.com/zhangsan/qingzhang.git/"))
        assertEquals("zhangsan/qingzhang", AppUpdater.normalizeRepo("http://www.github.com/zhangsan/qingzhang"))
    }

    @Test
    fun normalizeRepo_rejectsInvalid() {
        assertNull(AppUpdater.normalizeRepo(""))
        assertNull(AppUpdater.normalizeRepo("qingzhang"))
        assertNull(AppUpdater.normalizeRepo("http://example.com/foo/bar"))
        assertNull(AppUpdater.normalizeRepo("a/b/c"))
    }

    @Test
    fun parseVersionCode_handlesPlainAndVPrefix() {
        assertEquals(268, AppUpdater.parseVersionCode("268"))
        assertEquals(268, AppUpdater.parseVersionCode("v268"))
        assertEquals(268, AppUpdater.parseVersionCode("V268"))
        assertNull(AppUpdater.parseVersionCode("2.8.24-native"))
        assertNull(AppUpdater.parseVersionCode("release-268"))
    }

    @Test
    fun parseVersionTriple_handlesDottedVersion() {
        assertArrayEqualsCompat(intArrayOf(2, 8, 24), AppUpdater.parseVersionTriple("2.8.24-native"))
        assertArrayEqualsCompat(intArrayOf(2, 8, 23), AppUpdater.parseVersionTriple("v2.8.23"))
        assertNull(AppUpdater.parseVersionTriple("abc"))
    }

    @Test
    fun isNewer_numericTag() {
        assertTrue(AppUpdater.isNewer("268", "青账 2.8.24", 267, "2.8.23-native"))
        assertFalse(AppUpdater.isNewer("267", "青账 2.8.23", 267, "2.8.23-native"))
        assertFalse(AppUpdater.isNewer("266", "青账 2.8.22", 267, "2.8.23-native"))
    }

    @Test
    fun isNewer_dottedTagFallback() {
        assertTrue(AppUpdater.isNewer("2.8.24-native", "青账", 267, "2.8.23-native"))
        assertTrue(AppUpdater.isNewer("2.9.0", "release", 267, "2.8.23-native"))
        assertFalse(AppUpdater.isNewer("2.8.22", "release", 267, "2.8.23-native"))
        assertFalse(AppUpdater.isNewer("2.8.23", "release", 267, "2.8.23-native"))
    }

    @Test
    fun pickLatestRelease_choosesHighestVersionEvenWhenListOrderIsOldFirst() {
        val r329 = GhRelease(tag_name = "329", name = "青账 2.8.85-native (v329)", published_at = "2026-12-29T10:07:03Z")
        val r330 = GhRelease(tag_name = "330", name = "青账 2.8.86-native (v330)", published_at = "2026-12-29T10:29:24Z")
        assertEquals("330", AppUpdater.pickLatestRelease(listOf(r329, r330))?.tag_name)
        assertEquals("330", AppUpdater.pickLatestRelease(listOf(r330, r329))?.tag_name)
        assertEquals("330", AppUpdater.pickLatestRelease(listOf(r330, GhRelease(tag_name = "331", draft = true)))?.tag_name)
        assertEquals("330", AppUpdater.pickLatestRelease(listOf(r330, GhRelease(tag_name = "331", prerelease = true)))?.tag_name)
        assertNull(AppUpdater.pickLatestRelease(emptyList()))
        assertNull(AppUpdater.pickLatestRelease(listOf(GhRelease(tag_name = "332", draft = true))))
    }

    @Test
    fun pickLatestRelease_comparesDottedTagsFallback() {
        val a = GhRelease(tag_name = "2.8.85-native", published_at = "")
        val b = GhRelease(tag_name = "2.8.86-native", published_at = "")
        assertEquals("2.8.86-native", AppUpdater.pickLatestRelease(listOf(a, b))?.tag_name)
    }

    @Test
    fun pickApk_prefersPackageArchive() {
        val release = GhRelease(
            assets = listOf(
                GhAsset("source.zip", "https://x/source.zip", 100, "application/zip"),
                GhAsset("qingzhang-v268.apk", "https://x/app.apk", 1024, "application/vnd.android.package-archive"),
            ),
        )
        assertEquals("https://x/app.apk", AppUpdater.pickApk(release)?.browser_download_url)
    }

    @Test
    fun pickApk_fallsBackToApkSuffix() {
        val release = GhRelease(
            assets = listOf(
                GhAsset("notes.txt", "https://x/notes.txt", 10, "text/plain"),
                GhAsset("app.apk", "https://x/fallback.apk", 1024, ""),
            ),
        )
        assertEquals("https://x/fallback.apk", AppUpdater.pickApk(release)?.browser_download_url)
    }

    @Test
    fun pickApk_returnsNullWhenNoApk() {
        val release = GhRelease(assets = listOf(GhAsset("a.zip", "https://x/a.zip", 10, "application/zip")))
        assertNull(AppUpdater.pickApk(release))
    }

    @Test
    fun plainNotes_stripsMarkdownSyntax() {
        val raw = """
            ## 本次更新
            - **修复**了账本损坏问题
            - 新增 `自动检查更新`
            1. 支持 [查看详情](https://example.com)
            ---
            > 小提示：修复了一些问题
        """.trimIndent()
        val plain = AppUpdater.plainNotes(raw)
        assertEquals(
            listOf(
                "本次更新",
                "· 修复了账本损坏问题",
                "· 新增 自动检查更新",
                "1. 支持 查看详情",
                "小提示：修复了一些问题",
            ),
            plain.split('\n').filter { it.isNotEmpty() },
        )
    }

    @Test
    fun plainNotes_handlesBlankAndPlainText() {
        assertEquals("", AppUpdater.plainNotes(""))
        assertEquals("只有一行文字", AppUpdater.plainNotes("只有一行文字"))
    }

    @Test
    fun cacheFileName_isStableAndSafe() {
        val info = UpdateInfo(
            tag = "v271/beta",
            title = "t",
            notes = "",
            htmlUrl = "",
            apkUrl = "https://x/app.apk",
            apkName = "app.apk",
            sizeBytes = 2048,
            publishedAt = "",
            remoteCode = 271,
        )
        val name = AppUpdater.cacheFileName(info)
        assertEquals("qz-v271_beta-2048.apk", name)
        assertFalse(name.contains('/'))
        assertEquals(name, AppUpdater.cacheFileName(info.copy()))
    }

    @Test
    fun isApkFile_checksZipAndManifestEntry() {
        val dir = java.nio.file.Files.createTempDirectory("qz-apk-test").toFile()
        try {
            val good = java.io.File(dir, "good.apk")
            java.util.zip.ZipOutputStream(good.outputStream()).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("AndroidManifest.xml"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
            }
            assertTrue(AppUpdater.isApkFile(good))

            val zipWithoutManifest = java.io.File(dir, "other.zip")
            java.util.zip.ZipOutputStream(zipWithoutManifest.outputStream()).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("readme.txt"))
                zip.write("hi".toByteArray())
                zip.closeEntry()
            }
            assertFalse(AppUpdater.isApkFile(zipWithoutManifest))

            val text = java.io.File(dir, "fake.apk").apply { writeText("not a zip") }
            assertFalse(AppUpdater.isApkFile(text))
            assertFalse(AppUpdater.isApkFile(java.io.File(dir, "missing.apk")))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun assertArrayEqualsCompat(expected: IntArray, actual: IntArray?) {
        assertTrue("expected ${expected.toList()}, got ${actual?.toList()}", actual != null && expected.contentEquals(actual))
    }
}
