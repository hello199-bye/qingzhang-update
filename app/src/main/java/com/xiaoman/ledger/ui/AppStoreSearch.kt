package com.xiaoman.ledger.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AppIconResult(val id: Long, val name: String, val iconUrl: String, val seller: String)

/** App Store 图标搜索（iTunes Search API，与旧版 appStoreIcons.ts 一致） */
object AppStoreSearch {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun search(query: String): List<AppIconResult> = withContext(Dispatchers.IO) {
        val term = URLEncoder.encode(query.trim(), "UTF-8")
        val url = URL("https://itunes.apple.com/search?term=$term&country=cn&entity=software&media=software&limit=12")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("App Store 搜索失败（HTTP $code）")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(text)
        } catch (e: java.net.SocketTimeoutException) {
            throw IllegalStateException("搜索超时，请检查网络后重试")
        } catch (e: java.io.IOException) {
            throw IllegalStateException("无法连接 App Store：${e.message ?: "请检查网络"}")
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String): List<AppIconResult> {
        return try {
            val root = json.parseToJsonElement(text).jsonObject
            val results = root["results"]?.jsonArray ?: return emptyList()
            val seen = HashSet<Long>()
            val out = ArrayList<AppIconResult>()
            for (item in results) {
                val obj = item.jsonObject
                val id = obj["trackId"]?.jsonPrimitive?.content?.toLongOrNull() ?: continue
                val name = obj["trackName"]?.jsonPrimitive?.content?.trim() ?: continue
                val artwork = obj["artworkUrl100"]?.jsonPrimitive?.content ?: continue
                if (name.isEmpty() || !seen.add(id)) continue
                out.add(
                    AppIconResult(
                        id = id,
                        name = name.take(40),
                        iconUrl = artwork.replace("100x100bb", "200x200bb"),
                        seller = obj["sellerName"]?.jsonPrimitive?.content?.trim()?.take(30) ?: "",
                    ),
                )
                if (out.size >= 12) break
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
