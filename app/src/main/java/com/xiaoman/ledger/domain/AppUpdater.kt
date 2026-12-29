package com.xiaoman.ledger.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

/**
 * 应用内更新（不租用服务器）：把 APK 传到 GitHub Releases，青账直接读取公开 Releases API 检查版本。
 * 更新源可配置（owner/repo 或完整 GitHub 地址），保存在本机，不上传任何账本数据。
 */
@Serializable
data class GhAsset(
    val name: String = "",
    val browser_download_url: String = "",
    val size: Long = 0,
    val content_type: String = "",
)

@Serializable
data class GhRelease(
    val tag_name: String = "",
    val name: String = "",
    val body: String = "",
    val html_url: String = "",
    val published_at: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

/** 整理后的可展示更新信息（同时用于本机缓存到偏好设置） */
@Serializable
data class UpdateInfo(
    val tag: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkUrl: String,
    val apkName: String,
    val sizeBytes: Long,
    val publishedAt: String,
    val remoteCode: Int,
)

sealed interface CheckResult {
    data class NewVersion(val info: UpdateInfo) : CheckResult
    data object UpToDate : CheckResult
    data class Failure(val message: String) : CheckResult
}

object AppUpdater {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val REPO_RE = Regex("^(?:https?://(?:www\\.)?github\\.com/)?([\\w.-]+)/([\\w.-]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE)
    private val VERSION_CODE_RE = Regex("^v?(\\d+)$", RegexOption.IGNORE_CASE)

    /** 自动检查更新的最小间隔：24 小时，避免每次打开都联网 */
    const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** 把用户输入（owner/repo 或 GitHub 仓库网址）规范化为 owner/repo；不合法返回 null */
    fun normalizeRepo(input: String): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val m = REPO_RE.matchEntire(trimmed) ?: return null
        val owner = m.groupValues[1]
        val repo = m.groupValues[2].removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank()) return null
        return "$owner/$repo"
    }

    fun apiUrl(repo: String): String = "https://api.github.com/repos/$repo/releases?per_page=20"

    /** 从 tag / 名称里解析可比较的版本号。纯数字 tag（如 268 / v268）优先当作 versionCode */
    fun parseVersionCode(tag: String): Int? {
        val t = tag.trim()
        val m = VERSION_CODE_RE.matchEntire(t) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    /** 解析 a.b.c 形式的版本号三段，用于 tag 不是纯数字时（如 2.8.24-native）比较 */
    fun parseVersionTriple(text: String): IntArray? {
        val nums = Regex("\\d+").findAll(text).map { it.value.toIntOrNull() ?: 0 }.take(3).toList()
        return if (nums.size >= 3) intArrayOf(nums[0], nums[1], nums[2]) else null
    }

    /** 远端是否比本机更新 */
    fun isNewer(tag: String, title: String, currentCode: Int, currentName: String): Boolean {
        parseVersionCode(tag)?.let { return it > currentCode }
        val remote = parseVersionTriple(tag) ?: parseVersionTriple(title) ?: return false
        val current = parseVersionTriple(currentName) ?: return false
        for (i in 0..2) if (remote[i] != current[i]) return remote[i] > current[i]
        return false
    }

    /** 比较两个 Release 的版本高低：纯数字 tag 优先，其次 a.b.c 三段版本号，最后按发布时间 */
    fun compareReleases(a: GhRelease, b: GhRelease): Int {
        val ca = parseVersionCode(a.tag_name)
        val cb = parseVersionCode(b.tag_name)
        if (ca != null && cb != null) return ca.compareTo(cb)
        val ta = parseVersionTriple(a.tag_name) ?: parseVersionTriple(a.name)
        val tb = parseVersionTriple(b.tag_name) ?: parseVersionTriple(b.name)
        if (ta != null && tb != null) {
            for (i in 0..2) if (ta[i] != tb[i]) return ta[i].compareTo(tb[i])
        }
        return a.published_at.compareTo(b.published_at)
    }

    /**
     * 从 Release 列表里挑出最新的正式版本。
     * 不用 /releases/latest：GitHub 的 latest 标记偶尔会指向旧版本（比如旧 Release 被重新编辑发布），
     * 逐个比较版本号才能保证 330 发布后一定能被检测到，而不是停在 329。
     */
    fun pickLatestRelease(releases: List<GhRelease>): GhRelease? {
        val candidates = releases.filter { !it.draft && it.tag_name.isNotBlank() }
        if (candidates.isEmpty()) return null
        val stable = candidates.filter { !it.prerelease }
        val pool = if (stable.isNotEmpty()) stable else candidates
        return pool.reduce { best, next -> if (compareReleases(next, best) > 0) next else best }
    }

    /** 从 release 的资产里挑出 APK */
    fun pickApk(release: GhRelease): GhAsset? = release.assets.firstOrNull {
        it.content_type.contains("package-archive", true) || it.name.endsWith(".apk", true)
    } ?: release.assets.firstOrNull { it.name.endsWith(".apk", true) }

    /**
     * 把 GitHub Release 的更新说明（简单 Markdown）清理成适合纯文本展示的样式：
     * 去掉标题井号 / 列表符号 / 加粗 / 行内代码 / 链接语法，只留可读文字。
     */
    fun plainNotes(markdown: String): String {
        if (markdown.isBlank()) return ""
        val out = ArrayList<String>()
        for (rawLine in markdown.replace("\r\n", "\n").split('\n')) {
            var line = rawLine.trim()
            if (line.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                continue
            }
            // 分隔线整行丢弃
            if (Regex("^([-*_])\\1{2,}$").matches(line)) continue
            // 标题：去掉行首 # 号
            line = line.replace(Regex("^#{1,6}\\s+"), "")
            // 引用块
            line = line.replace(Regex("^>\\s?"), "")
            // 无序列表改为圆点，有序列表保留
            line = line.replace(Regex("^[-*+]\\s+"), "· ")
            // 图片 / 链接：[文字](地址) → 文字
            line = line.replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)")) { it.groupValues[1] }
            // 加粗 / 斜体 / 删除线 / 行内代码标记
            line = line.replace("**", "").replace("__", "").replace("~~", "")
            line = line.replace(Regex("`([^`]*)`"), "$1")
            line = line.replace(Regex("(?<![\\w*])\\*([^*\\n]+)\\*(?![\\w*])"), "$1")
            out.add(line)
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
        return out.joinToString("\n")
    }

    private fun updateDir(context: Context): File =
        File(context.cacheDir, "update").apply { if (!exists()) mkdirs() }

    /** 同一版本使用稳定的缓存文件名，关掉再打开可直接复用已下载的安装包 */
    fun cacheFileName(info: UpdateInfo): String {
        val safeTag = info.tag.trim().map { ch ->
            if (ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_') ch else '_'
        }.joinToString("").take(24).ifBlank { "latest" }
        val size = if (info.sizeBytes > 0) info.sizeBytes else 0L
        return "qz-$safeTag-$size.apk"
    }

    /** 是否是结构完整的 APK：ZIP 头 + 内含 AndroidManifest.xml */
    fun isApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return try {
            val header = ByteArray(2)
            FileInputStream(file).use { it.read(header) }
            if (!(header[0] == 0x50.toByte() && header[1] == 0x4B.toByte())) return false
            ZipFile(file).use { zip -> zip.getEntry("AndroidManifest.xml") != null }
        } catch (_: Throwable) {
            false
        }
    }

    /** 已下载完成的缓存安装包；大小或结构对不上时视为无效，返回 null */
    fun cachedApk(context: Context, info: UpdateInfo): File? {
        val file = File(updateDir(context), cacheFileName(info))
        if (!file.exists() || file.length() <= 0L) return null
        if (info.sizeBytes > 0 && file.length() != info.sizeBytes) return null
        if (!isApkFile(file)) return null
        return file
    }


    /** 检查更新；必须在 IO 协程中调用，本函数内部已切 IO */
    suspend fun check(repoInput: String, currentCode: Int, currentName: String): CheckResult = withContext(Dispatchers.IO) {
        val repo = normalizeRepo(repoInput)
            ?: return@withContext CheckResult.Failure("更新源格式不对，请填写 owner/repo，例如 owner/qingzhang")
        var conn: HttpURLConnection? = null
        try {
            conn = URL(apiUrl(repo)).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                // GitHub API 强制要求 User-Agent，否则 403
                setRequestProperty("User-Agent", "QingZhang-Android")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            when (val code = conn.responseCode) {
                200 -> Unit
                403 -> return@withContext CheckResult.Failure("访问 GitHub 受限（HTTP 403），可能是请求太频繁或网络受限，请稍后再试")
                404 -> return@withContext CheckResult.Failure("找不到仓库 $repo 或该仓库暂无 Release，请检查更新源是否正确、仓库是否公开")
                else -> return@withContext CheckResult.Failure("检查更新失败（HTTP $code）")
            }
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val releases = json.decodeFromString<List<GhRelease>>(raw)
            val release = pickLatestRelease(releases)
                ?: return@withContext CheckResult.Failure("该仓库还没有可用的 Release")
            // 先判断版本：已是最新时无需关心有没有 APK 附件
            if (!isNewer(release.tag_name, release.name, currentCode, currentName)) {
                return@withContext CheckResult.UpToDate
            }
            val apk = pickApk(release)
                ?: return@withContext CheckResult.Failure("发现新版本，但最新 Release 里没有 APK 附件，请先在 GitHub 上传 APK")
            val info = UpdateInfo(
                tag = release.tag_name,
                title = release.name.ifBlank { release.tag_name },
                notes = release.body,
                htmlUrl = release.html_url,
                apkUrl = apk.browser_download_url,
                apkName = apk.name,
                sizeBytes = apk.size,
                publishedAt = release.published_at,
                remoteCode = parseVersionCode(release.tag_name) ?: -1,
            )
            CheckResult.NewVersion(info)
        } catch (e: java.net.SocketTimeoutException) {
            CheckResult.Failure("网络不畅，连接 GitHub 超时；请检查网络或稍后再试")
        } catch (e: java.io.IOException) {
            val detail = e.message ?: ""
            val dnsOrConnect = detail.contains("resolve", true) || detail.contains("connect", true) ||
                detail.contains("network", true) || detail.contains("timeout", true) || detail.isBlank()
            if (dnsOrConnect) CheckResult.Failure("网络不畅，暂时连不上 GitHub；请检查网络或稍后再试")
            else CheckResult.Failure("网络异常：$detail")
        } catch (e: Exception) {
            CheckResult.Failure("解析更新信息失败：${e.message ?: "未知错误"}")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 下载 APK 到应用私有缓存目录，onProgress 回调 0f..1f（已切回主线程）。
     * - 已下载且校验通过的安装包直接复用缓存
     * - 校验 Content-Length / 期望大小 / APK 结构，避免半截文件被当成成功
     * - 协程取消时立即断开连接并清理未完成的临时文件
     */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File {
        cachedApk(context, info)?.let {
            withContext(Dispatchers.Main) { onProgress(1f) }
            return it
        }
        val dir = updateDir(context)
        return withContext(Dispatchers.IO) {
            val target = File(dir, cacheFileName(info))
            val part = File(dir, "${target.name}.part")
            // 清理其他版本的残留文件（保留本次目标与临时文件）
            dir.listFiles()?.forEach { f ->
                if (f != target && f != part) runCatching { f.delete() }
            }
            var activeConn: HttpURLConnection? = null
            // 取消下载时断开阻塞中的连接，让读取立刻返回
            val cancelHook = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { activeConn?.disconnect() }
            }
            try {
                ensureActive()
                val c = URL(info.apkUrl).openConnection() as HttpURLConnection
                activeConn = c
                c.apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "QingZhang-Android")
                    instanceFollowRedirects = true
                }
                val code = c.responseCode
                if (code !in 200..299) throw IOException("下载失败（HTTP $code）")
                val total = c.contentLength.toLong()
                var downloaded = 0L
                var lastPct = -1
                c.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (total > 0) {
                                val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    val fraction = pct / 100f
                                    withContext(Dispatchers.Main) { onProgress(fraction) }
                                }
                            }
                        }
                    }
                }
                ensureActive()
                if (downloaded <= 0L) throw IOException("下载的文件为空")
                if (total > 0 && downloaded != total) throw IOException("下载不完整，请重试")
                if (info.sizeBytes > 0 && downloaded != info.sizeBytes) {
                    throw IOException("安装包大小与说明不符，请稍后重试")
                }
                if (!isApkFile(part)) throw IOException("下载的文件不是有效的安装包，请重试")
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                withContext(Dispatchers.Main) { onProgress(1f) }
                target
            } catch (e: CancellationException) {
                runCatching { part.delete() }
                throw e
            } catch (e: java.net.SocketTimeoutException) {
                runCatching { part.delete() }
                throw IOException("网络不畅，下载超时；请检查网络或稍后再试", e)
            } catch (e: java.io.IOException) {
                runCatching { part.delete() }
                val detail = e.message ?: ""
                val dnsOrConnect = detail.contains("resolve", true) || detail.contains("connect", true) ||
                    detail.contains("network", true) || detail.isBlank()
                throw IOException(
                    if (dnsOrConnect) "网络不畅，暂时连不上下载源；请检查网络或稍后再试" else detail,
                    e,
                )
            } catch (e: Exception) {
                runCatching { part.delete() }
                throw IOException(e.message ?: "网络异常", e)
            } finally {
                cancelHook?.dispose()
                activeConn?.disconnect()
            }
        }
    }

    /** 系统是否允许安装未知来源应用（Android 8+ 需用户授权） */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun installIntent(context: Context, file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** 跳转系统设置页开启「安装未知应用」权限 */
    fun manageInstallIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
