package com.xiaoman.ledger.data

import com.xiaoman.ledger.domain.AiAnalysis
import com.xiaoman.ledger.domain.AiClient
import com.xiaoman.ledger.domain.AiConfig
import com.xiaoman.ledger.domain.InsightEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AI 深度分析的状态与任务编排（从 LedgerViewModel 拆出，账本本身不感知 AI）：
 * - 配置与月/年分析结果缓存在 AppPrefs；
 * - 同一次只允许一个 AI 任务，结果最多保留最近 12 份。
 */
class AiManager(
    private val prefs: AppPrefs,
    private val scope: CoroutineScope,
    private val ledger: () -> LedgerData,
) {
    private val _config = MutableStateFlow(prefs.aiConfig)
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    private val _analyses = MutableStateFlow(prefs.aiAnalyses)
    val analyses: StateFlow<Map<String, AiAnalysis>> = _analyses.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun saveConfig(config: AiConfig) {
        val next = config.copy(baseUrl = config.baseUrl.trim(), model = config.model.trim(), apiKey = config.apiKey.trim())
        prefs.aiConfig = next
        _config.value = next
    }

    fun clearMessage() {
        _message.value = null
    }

    fun testConnection() {
        if (_busy.value) return
        runTask(config.value, failMessage = "连接失败") { config ->
            AiClient.testConnection(config)
            "连接成功，可以开始 AI 分析"
        }
    }

    fun analyzeMonth(month: String) {
        if (_busy.value) return
        runTask(config.value, failMessage = "AI 分析失败，请重试", storeKey = month) { config ->
            val snapshot = ledger()
            AiClient.analyzeMonth(config, InsightEngine.monthly(snapshot, month), snapshot)
        }
    }

    fun analyzeYear(year: Int) {
        if (_busy.value) return
        val key = "year-$year"
        runTask(config.value, failMessage = "AI 分析失败，请重试", storeKey = key) { config ->
            AiClient.analyzeYear(config, InsightEngine.annual(ledger(), year))
        }
    }

    fun clearAnalysis(key: String) {
        updateAnalyses(_analyses.value - key)
    }

    private fun runTask(
        config: AiConfig,
        failMessage: String,
        storeKey: String? = null,
        block: suspend (AiConfig) -> Any,
    ) {
        scope.launch {
            _busy.value = true
            _message.value = null
            try {
                val result = withContext(Dispatchers.IO) { block(config) }
                when (result) {
                    is AiAnalysis -> if (storeKey != null) updateAnalyses(_analyses.value + (storeKey to result))
                    is String -> _message.value = result
                }
            } catch (e: Throwable) {
                _message.value = e.message ?: failMessage
            } finally {
                _busy.value = false
            }
        }
    }

    private fun updateAnalyses(next: Map<String, AiAnalysis>) {
        val pruned = prune(next)
        prefs.aiAnalyses = pruned
        _analyses.value = pruned
    }

    private fun prune(map: Map<String, AiAnalysis>): Map<String, AiAnalysis> {
        if (map.size <= MAX_CACHED) return map
        return map.entries.sortedByDescending { it.value.generatedAt }.take(MAX_CACHED).associate { it.key to it.value }
    }

    private companion object {
        const val MAX_CACHED = 12
    }
}
