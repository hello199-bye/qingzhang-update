package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.domain.AiConfig

/** AI 深度分析配置：默认关闭，需要用户自己填 OpenAI 兼容接口与 API Key */
@Composable
fun AiSettingsScreen(vm: LedgerViewModel, onBack: () -> Unit) {
    val c = Qz.colors
    val context = LocalContext.current
    val stored by vm.aiConfig.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val message by vm.aiMessage.collectAsStateWithLifecycle()
    var enabled by remember { mutableStateOf(stored.enabled) }
    var baseUrl by remember { mutableStateOf(stored.baseUrl) }
    var model by remember { mutableStateOf(stored.model) }
    var apiKey by remember { mutableStateOf(stored.apiKey) }
    var preset by remember {
        mutableStateOf(
            when {
                stored.baseUrl.contains("deepseek") -> "deepseek"
                stored.baseUrl.contains("openai") -> "openai"
                stored.baseUrl.isNotBlank() -> "custom"
                else -> "deepseek"
            },
        )
    }

    fun currentConfig() = AiConfig(enabled = enabled, baseUrl = baseUrl, model = model, apiKey = apiKey)

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
    ) {
        BackHeader("AI 深度分析", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
            QzCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用 AI 分析", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("可选功能，默认关闭；只在你点「生成」时联网", color = c.ink3, fontSize = 11.sp)
                    }
                    QzSwitch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "AI 只会收到月度/年度的聚合统计（收支合计、分类占比、预算使用等），不会发送账户名、备注、头像或单笔流水明细。API Key 仅保存在本机，请自行妥善保管。",
                color = c.ink3, fontSize = 11.sp, lineHeight = 17.sp,
            )

            SectionLabel("服务商")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("DeepSeek", selected = preset == "deepseek", onClick = {
                    preset = "deepseek"
                    if (baseUrl.isBlank() || baseUrl.contains("deepseek") || baseUrl.contains("openai")) {
                        baseUrl = "https://api.deepseek.com/v1"
                        model = "deepseek-chat"
                    }
                }, modifier = Modifier.weight(1f))
                SelectChip("OpenAI", selected = preset == "openai", onClick = {
                    preset = "openai"
                    if (baseUrl.isBlank() || baseUrl.contains("deepseek") || baseUrl.contains("openai")) {
                        baseUrl = "https://api.openai.com/v1"
                        model = "gpt-4o-mini"
                    }
                }, modifier = Modifier.weight(1f))
                SelectChip("自定义", selected = preset == "custom", onClick = { preset = "custom" }, modifier = Modifier.weight(1f))
            }

            SectionLabel("接口配置")
            Text("接口地址（OpenAI 兼容，如 https://api.deepseek.com/v1）", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            QzTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it.take(120) },
                placeholder = "https://api.deepseek.com/v1",
                modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Text("模型名称", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            QzTextField(
                value = model,
                onValueChange = { model = it.take(60) },
                placeholder = "deepseek-chat / gpt-4o-mini",
                modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Text("API Key", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            QzTextField(
                value = apiKey,
                onValueChange = { apiKey = it.take(200) },
                placeholder = "sk-…",
                modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
            )

            val aiMsg = message
            if (!aiMsg.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(aiMsg, color = c.ink2, fontSize = 12.sp, lineHeight = 18.sp)
            }

            Spacer(Modifier.height(18.dp))
            LimePillButton(
                text = "保存配置",
                onClick = {
                    vm.clearAiMessage()
                    vm.saveAiConfig(currentConfig())
                    toast(context, "AI 配置已保存")
                },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp,
                fontSize = 14,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (c.dark) c.inset else c.surface2)
                        .hapticClick {
                            if (busy) return@hapticClick
                            vm.clearAiMessage()
                            vm.saveAiConfig(currentConfig())
                            vm.testAiConnection()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (busy) "测试中…" else "保存并测试连接", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "接口地址必须以 http:// 或 https:// 开头；如果请求失败，请检查地址、模型名与 API Key 是否正确、账户是否有余额。",
                color = c.ink3, fontSize = 11.sp, lineHeight = 17.sp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
