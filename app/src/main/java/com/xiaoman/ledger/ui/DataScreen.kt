package com.xiaoman.ledger.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerStore
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.domain.BillImport
import com.xiaoman.ledger.domain.BillRule
import com.xiaoman.ledger.domain.CsvIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.Money
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 官方账单 CSV 可能是 UTF-8（带 BOM）也可能是 GBK：先按 UTF-8 严格解码，失败回退 GBK */
private fun decodeSmart(bytes: ByteArray): String {
    return try {
        val decoder = Charsets.UTF_8.newDecoder()
        decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (_: Throwable) {
        try {
            String(bytes, java.nio.charset.Charset.forName("GBK"))
        } catch (_: Throwable) {
            String(bytes, Charsets.UTF_8)
        }
    }
}

private sealed interface DataPreview {
    data class Csv(val result: CsvIo.CsvImportResult) : DataPreview
    data class Bill(
        val parsed: BillImport.ParseResult,
        val build: BillImport.Build,
        val rules: List<BillRule>,
        val baseTime: Long,
    ) : DataPreview
    data class Backup(val incoming: LedgerData) : DataPreview
}

@Composable
fun DataScreen(vm: LedgerViewModel, onBack: () -> Unit, inSheet: Boolean = false) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    val context = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val billRules by vm.billRules.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<DataPreview?>(null) }
    var showRules by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var refundCandidates by remember { mutableStateOf<List<BillImport.RefundCandidate>>(emptyList()) }
    var restoreTarget by remember { mutableStateOf<LedgerStore.BackupInfo?>(null) }
    val backups by produceState(initialValue = emptyList<LedgerStore.BackupInfo>(), vm, data) {
        value = withContext(Dispatchers.IO) {
            runCatching { vm.localBackups() }.getOrDefault(emptyList())
        }
    }
    val scope = rememberCoroutineScope()
    val feedback = LocalMotionFeedback.current

    fun readText(uri: Uri): String? = try {
        context.contentResolver.openInputStream(uri)?.use { decodeSmart(it.readBytes()) }
    } catch (_: Throwable) {
        null
    }

    fun readBytes(uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Throwable) {
        null
    }

    fun exportTo(uri: Uri, payload: () -> String, successMessage: String) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                val error = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(payload().toByteArray(Charsets.UTF_8)) }
                    }.exceptionOrNull()
                }
                if (error == null) feedback.success(successMessage) else feedback.error("导出失败：${error.message ?: "未知错误"}")
            } finally {
                busy = false
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportTo(uri, vm::exportCsv, "CSV 账单已导出")
    }
    val exportDetailedLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportTo(uri, vm::exportDetailedCsv, "增强 CSV 已导出")
    }
    val exportMonthlyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportTo(uri, vm::exportMonthlyCsv, "月度汇总已导出")
    }
    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportTo(uri, vm::exportJson, "备份已导出")
    }
    // 账单解析、CSV 解析与 JSON 解码都可能涉及大文件，全部放到 IO 线程，主线程只更新状态与弹预览
    fun runImport(block: suspend () -> Pair<DataPreview?, String?>) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                val (result, error) = withContext(Dispatchers.IO) { block() }
                if (result != null) preview = result else feedback.error(error ?: "导入失败")
            } finally {
                busy = false
            }
        }
    }

    val csvImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = data
        runImport {
            val raw = readText(uri) ?: return@runImport null to "读取文件失败"
            val result = CsvIo.import(raw, snapshot)
            if (result.transactions.isEmpty() && result.errors.isNotEmpty()) null to result.errors.first()
            else DataPreview.Csv(result) to null
        }
    }
    val billImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = data
        val rules = billRules
        runImport {
            try {
                val bytes = readBytes(uri) ?: return@runImport null to "读取文件失败"
                // XLSX 是 ZIP 容器（以 PK 开头）；其余按 CSV 解码（自动兼容 UTF-8 与 GBK）
                val isXlsx = bytes.size > 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
                val rows = if (isXlsx) BillImport.readXlsxRows(bytes) else CsvIo.parseRows(decodeSmart(bytes))
                val parsed = BillImport.parseRows(rows)
                    ?: return@runImport null to "无法识别为微信或支付宝账单，请确认导出的是官方账单 CSV / XLSX"
                if (parsed.rows.isEmpty()) return@runImport null to "账单里没有可导入的收支记录"
                val baseTime = System.currentTimeMillis()
                DataPreview.Bill(parsed, BillImport.build(parsed, snapshot, rules, baseTime), rules, baseTime) to null
            } catch (e: Throwable) {
                null to "解析账单失败：${e.message ?: "文件格式不支持"}"
            }
        }
    }
    val jsonImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runImport {
            val raw = readText(uri) ?: return@runImport null to "读取文件失败"
            val incoming = LedgerStore.decode(raw) ?: return@runImport null to "导入失败：不是有效的青账备份文件"
            DataPreview.Backup(incoming) to null
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        if (inSheet) Modifier.fillMaxSize().navigationBarsPadding()
        else Modifier.fillMaxSize().qzAmbient().statusBarsPadding().navigationBarsPadding(),
    ) {
        if (inSheet) {
            SheetCloseHeader(
                title = "数据与备份",
                subtitle = "在本机导入导出；备份不含登录令牌和密码",
                onClose = onBack,
            )
        } else {
            BackHeader("数据与备份", onBack)
        }
        WideFixedScrollPane(
            modifier = Modifier.weight(1f).padding(horizontal = QzSpacing.pageHorizontal),
            fixedWeight = 0.82f,
            scrollWeight = 1.18f,
            fixed = {
            // 隐私说明
            val privacyShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else if (wide) QzSpacing.CardRadius else 24.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(privacyShape)
                    .background(c.surface)
                    .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), privacyShape))
                    .padding(horizontal = QzSpacing.CardPadding, vertical = if (wide) QzSpacing.CardPadding else 15.dp),
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(c.tileBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = c.tileInk, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("数据只属于你", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "账目默认保存在这台手机的 App 私有目录里。没登录或离线使用时不会上传；登录云端账号后，账目会同步到你自己的腾讯云开发空间。若开启「AI 深度分析」，只会在你点击 AI 分析时发送月度聚合摘要，不发送流水明细。更换设备前，记得先导出备份。",
                        color = c.ink3,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            },
            scroll = {
            SectionLabel("导出")
            QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                DataActionRow(
                    icon = Icons.Rounded.TableChart,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "导出账单 CSV",
                    subtitle = "Excel 可直接打开，包含日期、类型、分类、金额与备注",
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportCsvLauncher.launch("青账账单-$stamp.csv")
                    },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.Rounded.TableChart,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "导出增强 CSV（含退款净额）",
                    subtitle = "在原字段后追加退款报销标记、已退金额与净额，适合对账分析",
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportDetailedLauncher.launch("青账明细-$stamp.csv")
                    },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.Rounded.TableChart,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "导出月度汇总 CSV",
                    subtitle = "按月份汇总收入、净支出、结余、笔数与已退报销金额",
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportMonthlyLauncher.launch("青账月度汇总-$stamp.csv")
                    },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.Rounded.FileUpload,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "备份全部数据 JSON",
                    subtitle = "含账户、分类、预算、订阅、定期账单、退款报销与导入规则，可完整恢复",
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportJsonLauncher.launch("青账备份-$stamp.json")
                    },
                )
            }

            SectionLabel("导入")
            QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                DataActionRow(
                    icon = Icons.Rounded.FileDownload,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "导入微信 / 支付宝账单",
                    subtitle = "本地解析 · 按交易单号去重 · 自动分类",
                    onClick = { billImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "text/plain", "*/*")) },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.Rounded.FileUpload,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "导入通用 CSV 账单",
                    subtitle = "至少需要「日期、类型、金额」三列表头",
                    onClick = { csvImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "恢复 JSON 备份",
                    subtitle = "可合并导入，或用备份完全覆盖当前数据",
                    onClick = { jsonImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                )
                MenuDivider()
                DataActionRow(
                    icon = Icons.AutoMirrored.Rounded.Rule,
                    iconBg = c.tileBg,
                    tint = c.tileInk,
                    title = "账单分类规则",
                    subtitle = "${billRules.size} 条规则 · 导入账单时按关键词匹配分类",
                    onClick = { showRules = true },
                )
            }

            SectionLabel("本地自动备份")
            QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                if (backups.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(
                            horizontal = if (wide) QzSpacing.CardPadding else 14.dp,
                            vertical = 12.dp,
                        ),
                    ) {
                        Text("暂无历史备份", color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "编辑后约每 30 分钟自动保留一份，清空 / 覆盖 / 恢复前也会先存一份，最多保留 7 份；仅保存在本机。",
                            color = c.ink3, fontSize = 11.5.sp, lineHeight = 16.sp,
                        )
                    }
                } else {
                    backups.forEachIndexed { index, item ->
                        if (index > 0) MenuDivider()
                        DataActionRow(
                            icon = Icons.Rounded.History,
                            iconBg = c.tileBg,
                            tint = c.tileInk,
                            title = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(item.savedAt)),
                            subtitle = "流水 ${item.transactions} 笔 · 账户 ${item.accounts} 个 · 退款/报销 ${item.adjustments} 条 · 点击恢复",
                            onClick = { restoreTarget = item },
                        )
                    }
                }
            }
            if (backups.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "编辑后约每 30 分钟自动保留一份，清空 / 覆盖 / 恢复前也会先存一份，最多保留 7 份；仅保存在本机。",
                    color = c.ink3, fontSize = 11.sp, lineHeight = 17.sp,
                )
            }

            SectionLabel("危险操作")
            QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                DataActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    iconBg = c.tileBg,
                    tint = c.danger,
                    title = "清空所有数据",
                    subtitle = "删除全部流水、账户、分类、订阅与预算，恢复初始状态",
                    onClick = { confirmReset = true },
                )
            }
            Spacer(Modifier.height(if (wide) QzSpacing.CardGap else 18.dp))
            Text(
                "备份文件只包含账本数据，不含登录令牌、密码或账号、设备信息。",
                color = c.ink3, fontSize = 11.sp, lineHeight = 17.sp,
            )
            Spacer(Modifier.height(if (wide) QzSpacing.SectionGap else 24.dp))
            },
        )
    }
        if (busy) {
            Box(
                Modifier.fillMaxSize().background(Color(0x55000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(c.surface).padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("正在解析文件…", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("大账单可能需要几秒钟", color = c.ink3, fontSize = 11.sp)
                    Spacer(Modifier.height(12.dp))
                    // 确定进度的不确定态进度条 + 轻微呼吸的骨架行（不再只有文字）
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.width(200.dp).height(4.dp).clip(RoundedCornerShape(50)),
                        color = c.limeDeep,
                        trackColor = c.line,
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SkeletonBlock(Modifier.size(30.dp), corner = 9.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(9.dp), corner = 6.dp)
                                SkeletonBlock(Modifier.fillMaxWidth(0.45f).height(8.dp), corner = 6.dp)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SkeletonBlock(Modifier.size(30.dp), corner = 9.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(9.dp), corner = 6.dp)
                                SkeletonBlock(Modifier.fillMaxWidth(0.4f).height(8.dp), corner = 6.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRules) {
        BillRulesDialog(
            initial = billRules,
            onDismiss = { showRules = false },
            onSave = { rules ->
                vm.saveBillRules(rules)
                showRules = false
                feedback.success("分类规则已保存")
            },
        )
    }

    val currentPreview = preview
    if (currentPreview != null) {
        DataPreviewDialog(
            preview = currentPreview,
            data = data,
            onDismiss = { preview = null },
            onApplyCsv = { result ->
                vm.applyCsvImport(result)
                preview = null
                feedback.success("已导入 ${result.transactions.size} 笔流水")
            },
            onApplyBill = { build ->
                vm.applyBillImport(build)
                preview = null
                refundCandidates = build.suspectedRefunds.filterNot { vm.isRefundPairIgnored(it.expenseId, it.incomeId) }
                feedback.success("已导入 ${build.transactions.size} 笔流水，跳过 ${build.duplicates} 笔重复")
            },
            onReplaceBackup = { incoming ->
                vm.replaceAll(incoming)
                preview = null
                feedback.success("已按备份覆盖恢复")
            },
            onMergeBackup = { incoming ->
                vm.mergeIncoming(incoming)
                preview = null
                feedback.success("已合并备份中的新记录")
            },
        )
    }

    if (refundCandidates.isNotEmpty()) {
        RefundSuggestionDialog(
            candidates = refundCandidates,
            data = data,
            onMerge = { cand ->
                refundCandidates = refundCandidates.filterNot { it.key == cand.key }
                if (vm.linkRefund(cand.expenseId, cand.incomeId)) feedback.success("已合并为一笔净额")
                else feedback.error("这对流水状态已变化，无法合并")
            },
            onMergeAll = {
                val targets = refundCandidates
                val failed = targets.filterNot { cand -> vm.linkRefund(cand.expenseId, cand.incomeId) }
                refundCandidates = failed
                if (failed.isEmpty()) {
                    feedback.success("已全部合并 ${targets.size} 笔为净额")
                } else {
                    feedback.error("已合并 ${targets.size - failed.size} 笔，${failed.size} 笔状态已变化未合并")
                }
            },
            onIgnore = { cand ->
                vm.ignoreRefundPair(cand.expenseId, cand.incomeId)
                refundCandidates = refundCandidates.filterNot { it.key == cand.key }
            },
            onDismiss = { refundCandidates = emptyList() },
        )
    }

    restoreTarget?.let { target ->
        ConfirmDialog(
            title = "恢复本地备份？",
            message = "将把账本恢复到 ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(target.savedAt))} 的版本（流水 ${target.transactions} 笔 · 账户 ${target.accounts} 个）。恢复前会把当前账本也存一份到本地备份，后续可再切回。",
            confirmText = "恢复",
            onConfirm = {
                restoreTarget = null
                if (vm.restoreLocalBackup(target)) feedback.success("已恢复到所选备份")
                else feedback.error("该备份已损坏或不存在")
            },
            onDismiss = { restoreTarget = null },
        )
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "清空全部账本数据？",
            message = "所有流水、账户、分类、预算和订阅都会被删除，且无法恢复。建议先导出备份。",
            confirmText = "清空",
            onConfirm = {
                confirmReset = false
                vm.resetAll()
                feedback.success("账本已清空")
            },
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun DataPreviewDialog(
    preview: DataPreview,
    data: LedgerData,
    onDismiss: () -> Unit,
    onApplyCsv: (CsvIo.CsvImportResult) -> Unit,
    onApplyBill: (BillImport.Build) -> Unit,
    onReplaceBackup: (LedgerData) -> Unit,
    onMergeBackup: (LedgerData) -> Unit,
) {
    val c = Qz.colors
    if (preview is DataPreview.Bill) {
        BillImportPreviewDialog(preview = preview, data = data, onDismiss = onDismiss, onApply = onApplyBill)
        return
    }
    val title: String
    val confirmText: String
    val confirmEnabled: Boolean
    val lines: List<String>
    val warnings: List<String>
    val onConfirm: () -> Unit
    var backup: LedgerData? = null

    when (preview) {
        is DataPreview.Csv -> {
            val r = preview.result
            title = "CSV 导入预览"
            confirmText = "确认导入 ${r.transactions.size} 笔"
            confirmEnabled = r.transactions.isNotEmpty()
            lines = listOf(
                "共 ${r.totalRows} 行数据，可导入 ${r.transactions.size} 笔",
                "跳过 ${r.skipped} 行",
                "将新增账户 ${r.newAccounts.size} 个、分类 ${r.newCategories.size} 个",
            )
            warnings = r.errors
            onConfirm = { onApplyCsv(r) }
        }
        is DataPreview.Bill -> {
            val p = preview.parsed
            val b = preview.build
            title = if (p.source == "wechat") "微信账单导入预览" else "支付宝账单导入预览"
            confirmText = "确认导入 ${b.transactions.size} 笔"
            confirmEnabled = b.transactions.isNotEmpty()
            lines = listOf(
                "日期范围：${p.dateFrom ?: "—"} 至 ${p.dateTo ?: "—"}",
                "可导入 ${b.transactions.size} 笔，重复跳过 ${b.duplicates} 笔",
                "跳过 ${b.skipped} 行（非收支 ${p.nonFlow} · 已关闭 ${p.closed} · 无效 ${p.invalid}）",
                "将新增分类 ${b.newCategories.size} 个" + (if (b.newAccounts.isNotEmpty()) "、账户「${b.newAccounts.first().name}」" else ""),
            )
            warnings = p.errors
            onConfirm = { onApplyBill(b) }
        }
        is DataPreview.Backup -> {
            val incoming = preview.incoming
            backup = incoming
            title = "备份文件预览"
            confirmText = "覆盖恢复"
            confirmEnabled = true
            lines = listOf(
                "流水 ${incoming.transactions.size} 笔 · 账户 ${incoming.accounts.size} 个 · 分类 ${incoming.categories.size} 个",
                "订阅 ${incoming.subscriptions.size} 个 · 定期账单 ${incoming.recurring.size} 条 · 退款/报销 ${incoming.adjustments.size} 条",
                "覆盖恢复：用备份完全替换当前账本",
            )
            warnings = emptyList()
            onConfirm = { onReplaceBackup(incoming) }
        }
    }

    FormDialog(
        title = title,
        onDismiss = onDismiss,
        confirmText = confirmText,
        confirmEnabled = confirmEnabled,
        onConfirm = onConfirm,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
        lines.forEachIndexed { index, line ->
            StaggerItem(index) {
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text("·", color = c.limeDeep, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
                    Text(line, color = c.ink, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
        if (preview is DataPreview.Bill && (preview as DataPreview.Bill).build.categoryCounts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("分类汇总", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            (preview as DataPreview.Bill).build.categoryCounts.take(8).forEach { (name, count) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, color = c.ink2, fontSize = 12.sp)
                    Text("$count 笔", color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (warnings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("解析提示", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            warnings.forEach { w -> Text(w, color = c.danger, fontSize = 11.sp, lineHeight = 16.sp) }
        }
        }
        if (backup != null) {
            TextButton(onClick = { backup?.let(onMergeBackup) }, contentPadding = PaddingValues(0.dp)) {
                Text("改为合并导入（保留当前账本，只补充备份里的新记录）", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillImportPreviewDialog(
    preview: DataPreview.Bill,
    data: LedgerData,
    onDismiss: () -> Unit,
    onApply: (BillImport.Build) -> Unit,
) {
    val c = Qz.colors
    val parsed = preview.parsed
    var accountChoice by remember { mutableStateOf("auto") }
    val build = remember(preview, accountChoice, data.accounts) {
        if (accountChoice == "auto") preview.build
        else BillImport.build(parsed, data, preview.rules, preview.baseTime, accountChoice)
    }
    val sourceLabel = if (parsed.source == "wechat") "微信" else "支付宝"
    val defaultAccountName = sourceLabel
    val hasDefaultAccount = data.accounts.any { it.name.trim() == defaultAccountName }
    val offerNew = hasDefaultAccount

    FormDialog(
        title = "导入${sourceLabel}账单",
        onDismiss = onDismiss,
        confirmText = "确认导入 ${build.transactions.size} 笔",
        confirmEnabled = build.transactions.isNotEmpty(),
        blackConfirm = true,
        onConfirm = { onApply(build) },
    ) {
        // 内容交给 FormDialog 统一滚动：不再嵌套 scroll，避免 FlowRow 高度测量异常导致文字与胶囊叠放
        Column(Modifier.fillMaxWidth()) {
            // 来源概览（错峰淡入上浮）
            StaggerItem(0) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(c.inset)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(if (parsed.source == "wechat") Color(0xFF07C160) else Color(0xFF1677FF)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (parsed.source == "wechat") "微" else "支", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("识别为${sourceLabel}账单", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        val range = "${parsed.dateFrom ?: "—"} ~ ${parsed.dateTo ?: "—"}"
                        val methods = if (parsed.paymentMethods.isNotEmpty()) " · ${parsed.paymentMethods.take(2).joinToString("/")}" else ""
                        Text(range + methods, color = c.ink3, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            // 四格统计：数字变化平滑滚动（切换账户重建时合并/跳过数量过渡）
            StaggerItem(1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillStatTile("账单行", parsed.totalRows, Modifier.weight(1f))
                    BillStatTile("可导入", build.transactions.size, Modifier.weight(1f))
                    BillStatTile("重复", build.duplicates, Modifier.weight(1f))
                    BillStatTile("跳过", build.skipped, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))

            // 记入账户选择：说明文字单独成行放在胶囊上方，胶囊按可用宽度自动换行
            StaggerItem(2) {
                Column(Modifier.fillMaxWidth()) {
                    Text("记入账户", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (parsed.source == "wechat") "零钱、银行卡等支付方式统一记入此账户" else "余额、花呗等支付方式统一记入此账户",
                        color = c.ink3, fontSize = 11.sp, lineHeight = 16.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        data.accounts.forEach { account ->
                            SelectChip(
                                text = account.name,
                                selected = accountChoice == account.id,
                                onClick = { accountChoice = account.id },
                            )
                        }
                        if (offerNew) {
                            SelectChip(
                                text = "新建「$defaultAccountName」账户",
                                selected = accountChoice == "new",
                                onClick = { accountChoice = "new" },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // 自动分类结果：标题说明独立成行，分类标签完整显示、自动换行
            StaggerItem(3) {
                Column(Modifier.fillMaxWidth()) {
                    Text("自动分类", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text("${preview.rules.size} 条关键词规则 · 导入前可调整", color = c.ink3, fontSize = 11.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    if (build.categoryCounts.isNotEmpty()) {
                        val allCategories = data.categories + build.newCategories
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            build.categoryCounts.forEach { (name, count) ->
                                val category = allCategories.find { it.name == name }
                                val dot = parseHexColor(category?.color ?: "#94A3B8", c.limeStrong)
                                Row(
                                    Modifier.clip(RoundedCornerShape(50))
                                        .background(c.inset)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (c.dark) adaptiveSliceColor(category?.color ?: "#94A3B8", true, c.limeStrong) else dot))
                                    Spacer(Modifier.width(5.dp))
                                    Text(name, color = c.ink, fontSize = 11.5.sp)
                                    Spacer(Modifier.width(5.dp))
                                    Text("$count", color = c.ink, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Text("没有可导入的分类结果", color = c.ink3, fontSize = 12.sp)
                    }
                }
            }
            // 重复项标记：出现时缩放淡入，切换账户导致重复数归零时平滑收起
            AnimatedVisibility(
                visible = build.duplicates > 0,
                enter = fadeIn(tween(200)) + scaleIn(QzMotion.SpringFollow, initialScale = 0.92f) + slideInVertically(tween(240, easing = QzMotion.EaseEmphasized)) { it / 3 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(180, easing = QzMotion.EaseStandard)) { it / 3 },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(18.dp).clip(CircleShape).background(c.limeSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✓", color = c.limeDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("已按交易单号跳过 ${build.duplicates} 笔重复流水，不会重复记账。", color = c.ink2, fontSize = 11.5.sp, lineHeight = 17.sp)
                    }
                }
            }
            if (parsed.errors.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("解析提示", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                parsed.errors.take(5).forEach { w -> Text("· $w", color = c.danger, fontSize = 11.sp, lineHeight = 16.sp) }
            }
        }
    }
}

@Composable
private fun BillStatTile(label: String, value: Int, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(c.inset)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (fadeIn(tween(160)) + slideInVertically(tween(200, easing = QzMotion.EaseEmphasized)) { it / 2 }) togetherWith
                    (fadeOut(tween(120)) + slideOutVertically(tween(140)) { -it / 2 })
            },
            label = "bill-stat-$label",
        ) { v ->
            Text("$v", color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, color = c.ink3, fontSize = 10.5.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillRulesDialog(
    initial: List<BillRule>,
    onDismiss: () -> Unit,
    onSave: (List<BillRule>) -> Unit,
) {
    val c = Qz.colors
    var rules by remember { mutableStateOf(initial) }
    var draftKeywords by remember { mutableStateOf(initial.associate { it.id to it.keywords.joinToString("、") }) }

    FormDialog(
        title = "账单分类规则",
        onDismiss = onDismiss,
        confirmText = "保存",
        confirmEnabled = true,
        onConfirm = {
            val next = rules.map { rule ->
                rule.copy(
                    keywords = (draftKeywords[rule.id] ?: "").split("、", ",", "，", " ").map { it.trim() }.filter { it.isNotEmpty() },
                )
            }.filter { it.category.isNotBlank() && it.keywords.isNotEmpty() }
            onSave(next)
        },
    ) {
        Text("导入账单时按关键词匹配分类，多个关键词用「、」分隔。", color = c.ink2, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().height(260.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rules.forEachIndexed { index, rule ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.inset).padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(if (rule.type == "expense") c.limeSoft else c.insetDeep).padding(horizontal = 8.dp, vertical = 3.dp),
                        ) { Text(if (rule.type == "expense") "支出" else "收入", color = c.ink2, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(8.dp))
                        Text("→ ${rule.category}", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        CircleIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除规则",
                            onClick = { rules = rules.toMutableList().also { it.removeAt(index) } },
                            size = 28.dp,
                            iconSize = 15.dp,
                            bg = Color.Transparent,
                            tint = c.ink3,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    QzTextField(
                        value = draftKeywords[rule.id] ?: "",
                        onValueChange = { draftKeywords = draftKeywords + (rule.id to it.take(200)) },
                        placeholder = "关键词，用、分隔",
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 40.dp,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = c.ink),
                        containerColor = if (c.dark) c.surface2 else null,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "＋ 添加规则",
                color = c.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (c.dark) c.inset else c.surface2)
                    .hapticClick {
                        val id = "rule-" + System.currentTimeMillis()
                        rules = rules + BillRule(id, "expense", listOf("关键词"), "其他")
                        draftKeywords = draftKeywords + (id to "关键词")
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                "恢复默认",
                color = c.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.hapticClick {
                    rules = BillImport.DEFAULT_RULES
                    draftKeywords = BillImport.DEFAULT_RULES.associate { it.id to it.keywords.joinToString("、") }
                }.padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun DataStat(label: String, value: Int, modifier: Modifier = Modifier) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    Column(modifier) {
        Text("$value", color = c.ink, fontSize = if (wide) 18.sp else 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = c.ink3, fontSize = 12.sp)
    }
}

@Composable
private fun DataActionRow(
    icon: ImageVector,
    iconBg: Color,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    val wide = LocalWideLayout.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClick(onClick = onClick)
            .padding(
                horizontal = if (wide) QzSpacing.CardPadding else 14.dp,
                vertical = if (wide) 10.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (wide) 36.dp else 40.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (wide) 18.dp else 19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (tint == c.danger) c.danger else c.ink,
                fontSize = if (wide) 14.sp else 14.5.sp,
                lineHeight = if (wide) 20.sp else TextUnit.Unspecified,
                fontWeight = FontWeight.SemiBold,
            )
            Text(subtitle, color = c.ink3, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
    }
}
