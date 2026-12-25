package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.LedgerData
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class AiConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
)

@Serializable
data class AiAnalysis(
    val key: String = "",
    val summary: String = "",
    val observations: List<String> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val model: String = "",
    val generatedAt: Long = 0,
)

/** AI 深度分析（对应旧版 aiInsights.ts）：只上传聚合后的月/年统计，不包含备注与账户名 */
object AiClient {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private val SCHEME_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
    private val COMPLETIONS_RE = Regex("/chat/completions$", RegexOption.IGNORE_CASE)
    private val THINKING_MODEL_RE = Regex("deepseek-(flash|v4|chat|reasoner)", RegexOption.IGNORE_CASE)
    private val FENCE_HEAD_RE = Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE)
    private val FENCE_TAIL_RE = Regex("\\s*```$")
    private val LIST_BULLET_RE = Regex("^[\\s\\-–—•·*]+")
    private val LIST_NUMBER_RE = Regex("^\\d{1,2}[.、)）]\\s*")
    private val SUMMARY_SALVAGE_RE = Regex("\"summary\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    private const val MONTH_PROMPT = "你是青账的月度财务复盘助手。你只会收到月度聚合数据，不能编造数据，也不要索要账户名、备注或单笔流水。" +
        "请用简体中文给出克制、具体、可执行的复盘。只输出一个 JSON 对象，字段：summary（不超过120字的总述）、" +
        "observations（最多3条观察，数组）、suggestions（最多3条建议，数组）。金额单位是元。"

    private const val YEAR_PROMPT = "你是青账的年度财务复盘助手。你只会收到年度聚合数据，不能编造数据，也不要索要账户名、备注或单笔流水。" +
        "请用简体中文给出克制、具体、可执行的年度复盘。只输出一个 JSON 对象，字段：summary（不超过140字的总述）、" +
        "observations（最多3条观察，数组）、suggestions（最多3条建议，数组）。金额单位是元。"

    fun isReady(config: AiConfig): Boolean =
        config.enabled && config.baseUrl.isNotBlank() && config.model.isNotBlank() && config.apiKey.isNotBlank()

    fun endpoint(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        require(SCHEME_RE.containsMatchIn(trimmed)) { "接口地址必须以 http:// 或 https:// 开头" }
        return if (COMPLETIONS_RE.containsMatchIn(trimmed)) trimmed else "$trimmed/chat/completions"
    }

    private fun disableThinking(model: String): Boolean = THINKING_MODEL_RE.containsMatchIn(model.trim())

    private fun httpError(code: Int): String = when (code) {
        401, 403 -> "API Key 无效或没有权限（HTTP $code）"
        404 -> "接口地址或模型不存在（HTTP 404）"
        429 -> "请求过于频繁或额度不足（HTTP 429）"
        in 500..599 -> "AI 服务暂时不可用（HTTP $code）"
        else -> "AI 请求失败（HTTP $code）"
    }

    private fun postChat(config: AiConfig, system: String, user: String, maxTokens: Int): String {
        val url = URL(endpoint(config.baseUrl))
        val body = buildJsonObject {
            put("model", config.model.trim())
            put("temperature", 0.4)
            put("max_tokens", maxTokens)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
            if (disableThinking(config.model)) {
                put("thinking", buildJsonObject { put("type", "disabled") })
            }
        }.toString()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
            setRequestProperty("Accept", "application/json")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(httpError(code))
            val text = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val content = readContent(text)
            if (content.isBlank()) throw IllegalStateException("AI 没有返回内容，请重试")
            return content
        } catch (e: java.net.SocketTimeoutException) {
            throw IllegalStateException("AI 请求超时，请检查网络后重试")
        } catch (e: java.io.IOException) {
            throw IllegalStateException("无法连接接口：${e.message ?: "请检查网络与接口地址"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun readContent(text: String): String {
        val root = try { json.parseToJsonElement(text).jsonObject } catch (_: Throwable) { return text }
        val choices = root["choices"]?.jsonArray ?: return ""
        val message = choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject ?: return ""
        return message["content"]?.jsonPrimitive?.content ?: ""
    }

    private fun stripFence(content: String): String = content.trim()
        .replace(FENCE_HEAD_RE, "")
        .replace(FENCE_TAIL_RE, "").trim()

    private fun cleanList(list: List<String>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (raw in list) {
            val item = raw.replace(LIST_BULLET_RE, "").replace(LIST_NUMBER_RE, "").trim().take(120)
            if (item.isNotEmpty() && seen.add(item)) out.add(item)
            if (out.size >= 3) break
        }
        return out
    }

    fun parseAnalysis(content: String, key: String, model: String): AiAnalysis {
        val trimmed = stripFence(content)
        if (trimmed.isEmpty()) throw IllegalStateException("AI 返回内容为空，请重试")
        try {
            val obj = json.parseToJsonElement(trimmed).jsonObject
            val summary = obj["summary"]?.jsonPrimitive?.content?.trim() ?: ""
            if (summary.isNotEmpty()) {
                val observations = obj["observations"]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() } ?: emptyList()
                val suggestions = obj["suggestions"]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() } ?: emptyList()
                return AiAnalysis(key, summary.take(500), cleanList(observations), cleanList(suggestions), model, System.currentTimeMillis())
            }
        } catch (_: Throwable) {
            // 不是 JSON：如果看起来是 JSON 片段则视为格式不完整，否则当纯文本摘要处理
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[") || trimmed.contains("\"summary\"")) {
            // 尝试抢救被截断的 summary 字符串
            val match = SUMMARY_SALVAGE_RE.find(trimmed)
            if (match != null) {
                val summary = match.groupValues[1].replace("\\n", " ").take(500)
                return AiAnalysis(key, summary, emptyList(), emptyList(), model, System.currentTimeMillis())
            }
            throw IllegalStateException("AI 返回格式不完整，请重新分析")
        }
        return AiAnalysis(key, trimmed.take(500), emptyList(), emptyList(), model, System.currentTimeMillis())
    }

    fun testConnection(config: AiConfig) {
        if (!isReady(config)) throw IllegalStateException("请先填写并开启 AI 配置")
        postChat(config, system = "你是连接测试助手，只回复 OK。", user = "ping", maxTokens = 12)
    }

    private fun yuan(cents: Long): Double = cents / 100.0
    private fun sharePercent(share: Float): Double = (share * 1000).toInt() / 10.0

    fun analyzeMonth(config: AiConfig, report: MonthlyReport, data: LedgerData): AiAnalysis {
        if (!isReady(config)) throw IllegalStateException("请先在「AI 深度分析」中开启并填写配置")
        val payload = buildJsonObject {
            put("month", report.monthLabel)
            put("period", if (report.isCurrent) "本月进行中（截至 ${report.elapsedDays} 日）" else "月度回顾")
            put("incomeYuan", yuan(report.totals.income))
            put("expenseYuan", yuan(report.totals.expense))
            put("netYuan", yuan(report.totals.net))
            report.savingsRate?.let { put("savingsRatePercent", (it * 1000).toInt() / 10.0) }
            put("transactionCount", report.transactionCount)
            put("days", buildJsonObject { put("elapsedDays", report.elapsedDays); put("totalDays", report.totalDays) })
            put("dailyAverageExpenseYuan", yuan(Math.round(report.totals.expense.toDouble() / Math.max(1, report.elapsedDays))))
            put("previousPeriod", buildJsonObject {
                put("label", report.comparisonLabel)
                put("expenseYuan", yuan(report.comparisonTotals.expense))
                if (report.comparisonTotals.expense > 0) {
                    put("changePercent", ((report.totals.expense - report.comparisonTotals.expense) * 1000.0 / report.comparisonTotals.expense).let { Math.round(it * 10) / 10.0 })
                }
            })
            if (report.budget.hasTotal) {
                put("budget", buildJsonObject {
                    put("totalYuan", yuan(report.budget.totalBudget))
                    put("spentYuan", yuan(report.budget.spentTotal))
                    put("remainingYuan", yuan(report.budget.remaining))
                    put("usedPercent", Math.round(report.budget.ratio * 1000) / 10.0)
                })
            }
            put("topCategories", buildJsonArray {
                report.topCategories.forEach { slice ->
                    add(buildJsonObject {
                        put("name", slice.name)
                        put("amountYuan", yuan(slice.amount))
                        put("sharePercent", sharePercent(slice.share))
                        put("previousAmountYuan", yuan(slice.previousAmount))
                        slice.change?.let { put("changePercent", Math.round(it * 1000) / 10.0) }
                    })
                }
            })
            put("fixedSubscriptionsMonthlyYuan", yuan(report.monthlySubscriptions))
            put("pendingAdjustmentsYuan", yuan(report.pendingAdjustments))
            put("signals", buildJsonArray { report.insights.forEach { add(JsonPrimitive("${it.title}：${it.detail}")) } })
            put("localSummary", buildJsonObject { put("keyword", report.keyword); put("headline", report.headline) })
            put("privacy", "仅包含月度聚合数据；不包含账户名、备注、头像或单笔流水明细")
        }.toString()
        val content = postChat(config, MONTH_PROMPT, "请分析以下青账月度汇总数据：\n$payload", 1600)
        return parseAnalysis(content, report.month, config.model.trim())
    }

    fun analyzeYear(config: AiConfig, report: AnnualReport): AiAnalysis {
        if (!isReady(config)) throw IllegalStateException("请先在「AI 深度分析」中开启并填写配置")
        val payload = buildJsonObject {
            put("year", "${report.year}")
            put("period", if (report.isCurrent) "年度进行中（截至 ${report.elapsedMonths} 月）" else "年度回顾")
            put("incomeYuan", yuan(report.totals.income))
            put("expenseYuan", yuan(report.totals.expense))
            put("netYuan", yuan(report.totals.net))
            report.savingsRate?.let { put("savingsRatePercent", (it * 1000).toInt() / 10.0) }
            put("transactionCount", report.transactionCount)
            put("activeMonths", report.activeMonths)
            put("recordDays", report.recordDays)
            put("longestStreak", report.longestStreak)
            put("monthlyAverageExpenseYuan", yuan(report.totals.expense / Math.max(1, report.elapsedMonths)))
            put("previousYear", buildJsonObject {
                put("label", "${report.year - 1} 年")
                put("expenseYuan", yuan(report.previousTotals.expense))
                if (report.previousTotals.expense > 0) {
                    put("changePercent", ((report.totals.expense - report.previousTotals.expense) * 1000.0 / report.previousTotals.expense).let { Math.round(it * 10) / 10.0 })
                }
            })
            report.busiestMonth?.let { (m, expense) ->
                put("busiestMonth", buildJsonObject {
                    put("label", Dates.monthShortLabel(m))
                    put("expenseYuan", yuan(expense))
                    put("sharePercent", Math.round(expense * 1000.0 / Math.max(1, report.totals.expense)) / 10.0)
                })
            }
            report.busiestWeekday?.let { (label, amount) ->
                put("busiestWeekday", buildJsonObject {
                    put("label", label)
                    put("sharePercent", Math.round(amount * 1000.0 / Math.max(1, report.totals.expense)) / 10.0)
                })
            }
            report.largestExpense?.let {
                put("largestExpenseYuan", yuan(LedgerMath.netAmount(it, emptyList())))
            }
            put("topCategories", buildJsonArray {
                report.topCategories.forEach { slice ->
                    add(buildJsonObject {
                        put("name", slice.name)
                        put("amountYuan", yuan(slice.amount))
                        put("sharePercent", sharePercent(slice.share))
                        put("previousAmountYuan", yuan(slice.previousAmount))
                        slice.change?.let { put("changePercent", Math.round(it * 1000) / 10.0) }
                    })
                }
            })
            put("topIncomeCategories", buildJsonArray {
                report.topIncome.forEach { slice ->
                    add(buildJsonObject {
                        put("name", slice.name); put("amountYuan", yuan(slice.amount)); put("sharePercent", sharePercent(slice.share))
                    })
                }
            })
            put("fixedSubscriptionsMonthlyYuan", yuan(report.monthlySubscriptions))
            put("fixedSubscriptionsYearlyYuan", yuan(report.yearlySubscriptions))
            put("pendingAdjustmentsYuan", yuan(report.pendingAdjustments))
            put("signals", buildJsonArray { report.insights.forEach { add(JsonPrimitive("${it.title}：${it.detail}")) } })
            put("localSummary", buildJsonObject { put("keyword", report.keyword); put("headline", report.headline) })
            put("privacy", "仅包含年度聚合数据；不包含账户名、备注、头像或单笔流水明细")
        }.toString()
        val content = postChat(config, YEAR_PROMPT, "请分析以下青账年度汇总数据：\n$payload", 1800)
        return parseAnalysis(content, "year-${report.year}", config.model.trim())
    }
}
