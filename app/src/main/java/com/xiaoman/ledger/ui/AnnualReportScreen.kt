package com.xiaoman.ledger.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.domain.AiClient
import com.xiaoman.ledger.domain.AnnualReport
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.InsightEngine
import com.xiaoman.ledger.domain.LedgerMath
import com.xiaoman.ledger.domain.Money
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 年度报告卡片：绘制成 1080×1440 PNG 并通过系统分享 */
object AnnualShare {
    private const val W = 1080
    private const val H = 1440

    private fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = align
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }

    private fun wrap(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val lines = ArrayList<String>()
        var current = StringBuilder()
        for (ch in text) {
            if (ch == '\n') {
                lines.add(current.toString()); current = StringBuilder(); continue
            }
            val candidate = current.toString() + ch
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                lines.add(current.toString())
                current = StringBuilder().append(ch)
                if (lines.size >= maxLines) break
            } else {
                current.append(ch)
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    fun buildBitmap(report: AnnualReport): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(AColor.parseColor("#15160F"))
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(60, 200, 240, 74) }
        cv.drawCircle(1020f, 60f, 460f, glow)
        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(28, 221, 255, 114) }
        cv.drawCircle(40f, 1400f, 360f, glow2)

        var y = 110f
        cv.drawText("青账 · ${report.year} 年度报告", 80f, y, paint(38f, AColor.parseColor("#DDFF72"), true))
        y += 80f
        cv.drawText(report.keyword, 80f, y + 56f, paint(92f, AColor.WHITE, true))
        y += 110f
        val body = paint(34f, AColor.argb(225, 255, 255, 255))
        for (line in wrap(report.headline, body, W - 160f, 3)) {
            y += 52f
            cv.drawText(line, 80f, y, body)
        }
        y += 54f
        cv.drawLine(80f, y, W - 80f, y, Paint().apply { color = AColor.argb(40, 255, 255, 255); strokeWidth = 2f })
        y += 70f
        // 三个关键数字
        val labels = listOf("全年支出" to report.totals.expense, "全年收入" to report.totals.income, "全年结余" to report.totals.net)
        labels.forEachIndexed { i, (label, cents) ->
            val x = 80f + i * 320f
            cv.drawText(label, x, y, paint(28f, AColor.argb(170, 255, 255, 255)))
            cv.drawText(
                (if (cents < 0) "−¥" else "¥") + Money.formatCents(cents),
                x, y + 70f,
                paint(48f, if (i == 2) AColor.parseColor("#DDFF72") else AColor.WHITE, true),
            )
        }
        y += 140f
        cv.drawText(
            "结余率 ${report.savingsRate?.let { Money.percent(it) } ?: "—"}  ·  记账 ${report.recordDays} 天  ·  活跃 ${report.activeMonths} 个月",
            80f, y, paint(28f, AColor.argb(190, 255, 255, 255)),
        )
        y += 70f
        // 支出 TOP 分类
        if (report.topCategories.isNotEmpty()) {
            cv.drawText("支出 TOP 分类", 80f, y, paint(34f, AColor.parseColor("#DDFF72"), true))
            y += 46f
            val maxAmount = report.topCategories.maxOf { it.amount }.coerceAtLeast(1)
            report.topCategories.forEachIndexed { index, slice ->
                val label = "${index + 1}. ${slice.name}"
                cv.drawText(label, 80f, y + 28f, paint(32f, AColor.WHITE, true))
                cv.drawText("¥" + Money.formatCents(slice.amount), W - 80f, y + 28f, paint(32f, AColor.WHITE, true, Paint.Align.RIGHT))
                val barY = y + 46f
                cv.drawRoundRect(80f, barY, W - 80f, barY + 18f, 9f, 9f, Paint().apply { color = AColor.argb(30, 255, 255, 255) })
                val width = (W - 160f) * (slice.amount.toFloat() / maxAmount)
                cv.drawRoundRect(80f, barY, 80f + width, barY + 18f, 9f, 9f, Paint().apply { color = AColor.parseColor("#C8F04A") })
                y += 96f
            }
        }
        // 页脚
        cv.drawText("记录每一笔，心里有数。", 80f, H - 110f, paint(34f, AColor.WHITE, true))
        cv.drawText("青账 · 本地记账 · 数据只保存在你的手机里", 80f, H - 66f, paint(24f, AColor.argb(150, 255, 255, 255)))
        return bmp
    }

    /** 生成并分享分享图：绘制与写文件放到 IO 线程，调起系统分享回到调用线程 */
    suspend fun share(context: Context, report: AnnualReport): String? {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                val target = File(dir, "qingzhang-annual-${report.year}.png")
                target.outputStream().use { out -> buildBitmap(report).compress(Bitmap.CompressFormat.PNG, 100, out) }
                target
            }.getOrNull()
        } ?: return "生成分享图片失败"
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "分享年度报告"))
            null
        } catch (e: Throwable) {
            e.message ?: "分享失败"
        }
    }

    /** 保存分享图到系统相册（Pictures/青账）：返回 null 表示成功，否则为错误文案 */
    suspend fun saveToGallery(context: Context, report: AnnualReport): String? {
        return withContext(Dispatchers.IO) {
            try {
                val bitmap = buildBitmap(report)
                val resolver = context.contentResolver
                val fileName = "青账-年报-${report.year}.png"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/青账")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                        values,
                    ) ?: return@withContext "无法写入相册"
                    try {
                        val stream = resolver.openOutputStream(uri)
                        if (stream == null) {
                            runCatching { resolver.delete(uri, null, null) }
                            return@withContext "无法写入相册"
                        }
                        stream.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                        resolver.update(uri, done, null, null)
                    } catch (e: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw e
                    }
                    null
                } else {
                    @Suppress("DEPRECATION")
                    val saved = MediaStore.Images.Media.insertImage(resolver, bitmap, fileName, "青账报告")
                    if (saved == null) "无法写入相册" else null
                }
            } catch (e: SecurityException) {
                "没有相册写入权限"
            } catch (e: Throwable) {
                e.message ?: "保存到相册失败"
            }
        }
    }
}

@Composable
fun AnnualReportScreen(
    vm: LedgerViewModel,
    year: Int,
    onYearChange: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val c = Qz.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedback = LocalMotionFeedback.current
    val data by vm.data.collectAsStateWithLifecycle()
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val aiAnalyses by vm.aiAnalyses.collectAsStateWithLifecycle()
    val aiBusy by vm.aiBusy.collectAsStateWithLifecycle()
    val aiMessage by vm.aiMessage.collectAsStateWithLifecycle()
    val report = remember(data, year) { InsightEngine.annual(data, year) }
    val adjMap = remember(data.adjustments) { LedgerMath.groupAdjustments(data.adjustments) }
    val currentYear = Dates.todayISO().substring(0, 4).toInt()
    val cached = aiAnalyses["year-$year"]
    val maxMonth = report.months.maxOfOrNull { maxOf(it.second, it.third) }?.coerceAtLeast(1) ?: 1
    val aiReady = AiClient.isReady(aiConfig)

    var saving by remember { mutableStateOf(false) }
    val saveReport: () -> Unit = {
        if (report.hasData && !saving) {
            saving = true
            scope.launch {
                val err = AnnualShare.saveToGallery(context, report)
                saving = false
                if (err == null) feedback.success("已保存到相册 · Pictures/青账") else feedback.error("保存失败：$err")
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) saveReport() else toast(context, "需要存储权限才能保存到相册")
    }
    val onSaveImage: () -> Unit = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            saveReport()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        // 标题：年度总结 + 年份切换 + 关闭
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = QzSpacing.Page, end = 12.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("年度总结", color = c.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("$year 年 · 本地复盘", color = c.ink3, fontSize = 12.sp)
            }
            CircleIconButton(
                icon = Icons.Rounded.ChevronLeft,
                contentDescription = "上一年",
                onClick = { onYearChange(year - 1) },
                size = 34.dp,
                iconSize = 17.dp,
                bg = c.chipBg,
                border = true,
            )
            Text("$year 年", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
            CircleIconButton(
                icon = Icons.Rounded.ChevronRight,
                contentDescription = "下一年",
                onClick = { if (year < currentYear) onYearChange(year + 1) },
                size = 34.dp,
                iconSize = 17.dp,
                bg = c.chipBg,
                tint = if (year < currentYear) c.ink else c.ink3.copy(alpha = 0.35f),
                border = true,
            )
            Spacer(Modifier.width(6.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onBack,
                size = 36.dp,
                iconSize = 18.dp,
                bg = c.insetDeep,
            )
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
            Spacer(Modifier.height(6.dp))
            // 年度关键词封面
            val coverShape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 24.dp)
            val accent = if (c.dark) c.lime else c.limeDeep
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(coverShape)
                    .background(c.surface)
                    .then(
                        if (c.dark) Modifier
                        else Modifier
                            .drawBehind {
                                val w = size.width
                                val h = size.height
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colorStops = arrayOf(0f to Color(0x66C8F04A), 0.58f to Color.Transparent),
                                        center = Offset(w, -0.1f * h),
                                        radius = maxOf(w * 1.2f, h * 1.5f),
                                    ),
                                )
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colorStops = arrayOf(0f to Color(0x1FC8F04A), 0.55f to Color.Transparent),
                                        center = Offset(0f, 1.15f * h),
                                        radius = maxOf(w * 0.9f, h * 1.2f),
                                    ),
                                )
                            }
                            .border(1.dp, c.line, coverShape),
                    ),
            ) {
                // 右上同心圆环装饰（深色保持克制，不绘制）
                if (!c.dark) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 80.dp, y = (-110).dp).size(250.dp)
                            .border(1.dp, Color(0x33A8CC2E), CircleShape),
                    )
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 46.dp, y = (-76).dp).size(182.dp)
                            .border(1.dp, Color(0x21A8CC2E), CircleShape),
                    )
                }
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(c.limeSoft).padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text("年度关键词", color = c.limeDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.44.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        val asOf = if (year == currentYear) "进行中 · 截至 ${Dates.todayISO().substring(5, 7).toInt()}月" else "全年回顾"
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(c.surface2).padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(asOf, color = c.ink3, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(11.dp))
                    Text(report.keyword, color = c.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(report.headline, color = c.ink2, fontSize = 13.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CoverStatCell("支出", report.totals.expense, c.ink, Modifier.weight(1f))
                        CoverStatCell("收入", report.totals.income, c.income, Modifier.weight(1f))
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.surface2)
                                .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(14.dp)))
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text("结余率", color = c.ink3, fontSize = 10.5.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(report.savingsRate?.let { Money.percent(it) } ?: "—", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "${report.transactionCount} 笔流水 · ${report.activeMonths} 个月有记录 · 月均支出 ¥${Money.formatCents(report.totals.expense / report.elapsedMonths.coerceAtLeast(1))}",
                        color = c.ink3,
                        fontSize = 11.sp,
                    )

                    if (report.hasData) {
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(c.limeSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("AI 深度分析", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(if (aiReady) "已开启 · 可选，结果仅供参考" else "可选，自带 API Key", color = c.ink3, fontSize = 11.sp)
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(50)).background(c.limeSoft).padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(if (aiReady) "已开启" else "未开启", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "接入你自己的 AI 接口，在本地年度洞察之外获得进一步分析。点击后直接发送年度汇总；不包含流水明细、备注、账户名或头像。",
                            color = c.ink2,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (c.dark) c.lime else QzFixed.LimeInk)
                                .hapticClick(onClick = onOpenAiSettings),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val aiBtnFg = if (c.dark) c.limeInk else c.lime
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = aiBtnFg, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (aiReady) "调整 AI 配置" else "去配置 AI", color = aiBtnFg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            if (!report.hasData) {
                EmptyHint(emoji = "📅", title = "$year 年还没有流水", hint = "这一年的账单是空的，换一年看看，或去记下第一笔。")
            } else {
                val insightSeen = remember(report) { mutableSetOf<String>() }
                val numbersBlock: @Composable () -> Unit = {
                    // 全年数字
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Text("全年数字", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("截至 ${if (year == currentYear) "${Dates.todayISO().substring(5, 7).toInt()}月" else "12月"}", color = c.ink3, fontSize = 11.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberTileMoney("全年结余", report.totals.net, if (c.dark) c.lime else c.limeDeep, Modifier.weight(1f))
                        NumberTileMoney("月均支出", report.totals.expense / report.elapsedMonths.coerceAtLeast(1), c.ink, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberTileMoney("全年收入", report.totals.income, if (c.dark) c.lime else c.limeDeep, Modifier.weight(1f))
                        NumberTile("记账天数", "${report.recordDays} 天 · 最长连续 ${report.longestStreak} 天", c.ink, Modifier.weight(1f))
                    }
                }
                val monthsBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    SectionLabel("12 个月收支", top = sectionTop)
                    TitledCard(title = "每月支出与收入") {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            report.months.forEach { (m, income, expense) ->
                                val expenseH = (expense.toFloat() / maxMonth * 86).coerceAtLeast(if (expense > 0) 3f else 0f)
                                val incomeH = (income.toFloat() / maxMonth * 86).coerceAtLeast(if (income > 0) 3f else 0f)
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                    Row(Modifier.height(90.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Box(Modifier.width(8.dp).height(expenseH.dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (c.dark) Color(0xFFB7B4A9) else QzFixed.LimeInk))
                                        Box(Modifier.width(8.dp).height(incomeH.dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(c.limeStrong))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text("${m.substring(5, 7).toInt()}", color = c.ink3, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
                val topCatsBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    if (report.topCategories.isNotEmpty()) {
                        SectionLabel("支出 TOP ${report.topCategories.size}", top = sectionTop)
                        QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                            report.topCategories.forEachIndexed { index, slice ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MonogramBadge(label = slice.name, size = 38.dp, fontSize = 16)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(slice.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${Money.percent(slice.share)} 的支出" + (slice.change?.let { " · 较去年 ${if (it >= 0) "+" else "−"}${Money.percent(Math.abs(it))}" } ?: ""),
                                            color = c.ink3, fontSize = 11.sp,
                                        )
                                    }
                                    Text("¥" + Money.formatCents(slice.amount), color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                if (index != report.topCategories.lastIndex) MenuDivider()
                            }
                        }
                    }
                }
                val topIncomeBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    if (report.topIncome.isNotEmpty()) {
                        SectionLabel("收入 TOP ${report.topIncome.size}", top = sectionTop)
                        QzCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                            report.topIncome.forEachIndexed { index, slice ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MonogramBadge(label = slice.name, size = 38.dp, fontSize = 16)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(slice.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("占收入 ${Money.percent(slice.share)}", color = c.ink3, fontSize = 11.sp)
                                    }
                                    Text("¥" + Money.formatCents(slice.amount), color = c.income, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                if (index != report.topIncome.lastIndex) MenuDivider()
                            }
                        }
                    }
                }
                val highlightsBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    SectionLabel("年度之最", top = sectionTop)
                    QzCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                        report.busiestMonth?.let { (m, amount) ->
                            AnnualHighlight("最忙月份", "${Dates.monthShortLabel(m)} · 支出 ¥${Money.formatCents(amount)}")
                        }
                        report.busiestWeekday?.let { (label, _) ->
                            AnnualHighlight("最爱花钱的星期", label)
                        }
                        report.peakDay?.let { (date, amount) ->
                            AnnualHighlight("最高单日支出", "${Dates.shortDate(date)} · ¥${Money.formatCents(amount)}")
                        }
                        report.largestExpense?.let { tx ->
                            val net = LedgerMath.netAmount(tx, adjMap[tx.id].orEmpty())
                            AnnualHighlight("全年最大单笔", "¥${Money.formatCents(net)} · ${Dates.shortDate(tx.date)} · ${report.largestExpenseCategory ?: "未分类"}")
                        }
                        report.largestIncome?.let { tx ->
                            AnnualHighlight("全年最大收入", "¥${Money.formatCents(tx.amount)} · ${Dates.shortDate(tx.date)}")
                        }
                        AnnualHighlight("订阅每年支出", "约 ¥${Money.formatCents(report.yearlySubscriptions)}（每月 ¥${Money.formatCents(report.monthlySubscriptions)}）")
                    }
                }
                val insightsBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    SectionLabel("年度洞察", top = sectionTop)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        report.insights.forEachIndexed { idx, insight ->
                            StaggerIn(index = idx, seen = insightSeen, itemKey = "insight-$idx-${insight.title}") {
                                InsightRow(insight)
                            }
                        }
                    }
                }
                val aiBlock: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { sectionTop ->
                    SectionLabel("AI 年度分析", top = sectionTop)
                    AiAnalysisCard(
                        ready = aiReady,
                        busy = aiBusy,
                        message = aiMessage,
                        analysis = cached,
                        onRun = { vm.analyzeYearWithAi(year) },
                        onClear = { vm.clearAiAnalysis("year-$year") },
                        onOpenSettings = onOpenAiSettings,
                        runLabel = "生成年度 AI 分析",
                    )
                }
                // 手机端保持原竖排；平板宽屏分两栏铺开，压缩纵向长度
                if (!LocalWideLayout.current) {
                    numbersBlock()
                    monthsBlock(22.dp)
                    topCatsBlock(22.dp)
                    topIncomeBlock(22.dp)
                    highlightsBlock(22.dp)
                    insightsBlock(22.dp)
                    aiBlock(22.dp)
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            numbersBlock()
                            monthsBlock(12.dp)
                            highlightsBlock(22.dp)
                        }
                        Column(Modifier.weight(1f)) {
                            topCatsBlock(0.dp)
                            topIncomeBlock(22.dp)
                            insightsBlock(22.dp)
                            aiBlock(22.dp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // 底部操作栏：关闭 / 分享 / 保存图片
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .height(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.chipBg)
                    .border(1.dp, c.line, RoundedCornerShape(18.dp))
                    .hapticClick(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Text("关闭", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.chipBg)
                    .border(1.dp, c.line, RoundedCornerShape(18.dp))
                    .then(
                        if (report.hasData && !saving) Modifier.hapticClick {
                            scope.launch {
                                AnnualShare.share(context, report)?.let { feedback.error("分享失败：$it") }
                            }
                        } else Modifier,
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Share,
                    contentDescription = null,
                    tint = c.ink.copy(alpha = if (report.hasData) 1f else 0.4f),
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "分享",
                    color = c.ink.copy(alpha = if (report.hasData) 1f else 0.4f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (report.hasData) c.lime else c.lime.copy(alpha = 0.45f))
                    .then(
                        if (report.hasData && !saving) Modifier.hapticClick(onClick = onSaveImage) else Modifier,
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = null,
                    tint = c.limeInk.copy(alpha = if (report.hasData) 1f else 0.55f),
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (saving) "保存中…" else "保存图片",
                    color = c.limeInk.copy(alpha = if (report.hasData) 1f else 0.55f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun CoverStatCell(label: String, cents: Long, valueColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(c.surface2)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(14.dp)))
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(label, color = c.ink3, fontSize = 10.5.sp)
        Spacer(Modifier.height(4.dp))
        // 年度报告数字 count-up：格式保持 ¥、千分位与两位小数，动画结束后停在准确值
        AnimatedMoney(
            cents = cents,
            style = TextStyle(color = valueColor, fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
            symbol = true,
        )
    }
}

@Composable
private fun NumberTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    val shape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.surface)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), shape))
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(label, color = c.ink3, fontSize = 11.5.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, color = valueColor, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun NumberTileMoney(label: String, cents: Long, valueColor: Color, modifier: Modifier = Modifier) {
    val c = Qz.colors
    val shape = RoundedCornerShape(if (c.dark) QzSpacing.cardRadius else 20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.surface)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), shape))
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(label, color = c.ink3, fontSize = 11.5.sp)
        Spacer(Modifier.height(6.dp))
        AnimatedMoney(
            cents = cents,
            style = TextStyle(color = valueColor, fontSize = 18.sp, fontWeight = FontWeight.Bold),
            symbol = true,
        )
    }
}

@Composable
private fun AnnualStat(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = if (valueColor == Color.White) QzFixed.HeroMuted else Qz.colors.ink3, fontSize = 11.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AnnualHighlight(label: String, value: String) {
    val c = Qz.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = c.ink3, fontSize = 12.sp, modifier = Modifier.width(116.dp))
        Text(value, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    }
}
