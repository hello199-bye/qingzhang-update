package com.xiaoman.ledger.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.domain.Dates
import com.xiaoman.ledger.domain.InsightEngine
import com.xiaoman.ledger.domain.Money
import com.xiaoman.ledger.domain.MonthlyReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 月报分享卡（1080×1440）：照原版 monthlyCard 在 Canvas 上重绘 */
object MonthlyShare {
    const val W = 1080
    const val H = 1440

    private const val CREAM = 0xFFF7F4EC.toInt()
    private const val INK = 0xFF20211F.toInt()
    private const val LIME = 0xFFDDFF72.toInt()
    private const val MUTED = 0xFF68655C.toInt()
    private const val LINE = 0xFFE6E0D3.toInt()

    private fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = align
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

    private fun rrect(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, paint: Paint) {
        val path = Path().apply { addRoundRect(RectF(l, t, r, b), rad, rad, Path.Direction.CW) }
        cv.drawPath(path, paint)
    }

    private fun fitSize(p: Paint, text: String, maxWidth: Float, size: Float, minSize: Float = 18f): Float {
        var cur = size
        while (cur > minSize) {
            p.textSize = cur
            if (p.measureText(text) <= maxWidth) break
            cur -= 1.5f
        }
        return cur
    }

    private fun wrap(text: String, p: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val out = ArrayList<String>()
        var cur = StringBuilder()
        for (ch in text) {
            if (ch == '\n') {
                out.add(cur.toString()); cur = StringBuilder(); if (out.size >= maxLines) return out; continue
            }
            if (p.measureText(cur.toString() + ch) > maxWidth && cur.isNotEmpty()) {
                out.add(cur.toString()); cur = StringBuilder().append(ch)
                if (out.size >= maxLines) return out
            } else cur.append(ch)
        }
        if (out.size < maxLines && cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    private fun pct(v: Float): String {
        val p = v * 100f
        return if (p > 0f && p < 1f) "<1%" else "${p.roundToInt()}%"
    }

    private fun formatMultiple(v: Float): String =
        if (v >= 10f) (v + 0.5f).toInt().toString() else String.format(Locale.US, "%.1f", v)

    fun buildBitmap(data: LedgerData, report: MonthlyReport): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        drawBackground(cv)
        drawBrand(cv, report)
        drawHero(cv, report)
        drawCategories(cv, data, report)
        drawInsightStrip(cv, report)
        drawFooter(cv, report)
        return bmp
    }

    private fun drawBackground(cv: Canvas) {
        cv.drawColor(CREAM)
        // 右上青柠柔光
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(960f, 20f, 780f, intArrayOf(withAlpha(LIME, 0.62f), withAlpha(LIME, 0.18f), withAlpha(LIME, 0f)), floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
        }
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), glow)
        // 左下暗角
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(30f, 1440f, 680f, intArrayOf(withAlpha(INK, 0.09f), withAlpha(INK, 0f)), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), shade)
        // 点阵纹理
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(INK, 0.04f) }
        var y = 34f
        while (y < H) {
            var x = 34f
            while (x < W) {
                cv.drawCircle(x, y, 1.2f, dot)
                x += 36f
            }
            y += 36f
        }
    }

    private fun drawBrand(cv: Canvas, report: MonthlyReport) {
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }
        cv.drawCircle(108f, 104f, 35f, circle)
        cv.drawText("青", 108f, 106f, paint(28f, LIME, true, Paint.Align.CENTER).apply { textAlign = Paint.Align.CENTER })
        cv.drawText("青账", 158f, 100f, paint(30f, INK, true))
        cv.drawText("月度小报 · MONTHLY NOTE", 158f, 130f, paint(17f, MUTED))

        val parts = report.month.split("-")
        val year = parts.getOrElse(0) { "" }
        val month = parts.getOrElse(1) { "" }
        val pillW = 178f
        val pillX = W - 72f - pillW
        rrect(cv, pillX, 76f, pillX + pillW, 122f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK })
        cv.drawText("$year.$month", pillX + pillW / 2f, 106f, paint(21f, CREAM, true, Paint.Align.CENTER))
        cv.drawText(
            if (report.isCurrent) "进行中 · 截至 ${report.elapsedDays} 日" else "月度回顾",
            W - 72f, 148f, paint(15f, MUTED, false, Paint.Align.RIGHT),
        )
    }

    private fun drawHero(cv: Canvas, report: MonthlyReport) {
        val x = 64f
        val y = 190f
        val w = W - 128f
        val h = 460f
        val surface = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(x, y, x + w, y + h, 0xFF2D2E28.toInt(), 0xFF171815.toInt(), Shader.TileMode.CLAMP)
        }
        rrect(cv, x, y, x + w, y + h, 40f, surface)

        cv.save()
        val clip = Path().apply { addRoundRect(RectF(x, y, x + w, y + h), 40f, 40f, Path.Direction.CW) }
        cv.clipPath(clip)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                x + w - 60f, y + 20f, 430f,
                intArrayOf(withAlpha(LIME, 0.2f), withAlpha(LIME, 0.05f), withAlpha(LIME, 0f)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
            )
        }
        cv.drawRect(x, y, x + w, y + h, glow)
        // 大月份水印
        val monthNo = report.month.split("-").getOrNull(1)?.toIntOrNull()?.toString() ?: ""
        cv.drawText(monthNo, x + w - 26f, y + h - 44f, paint(230f, withAlpha(LIME, 0.055f), true, Paint.Align.RIGHT))
        // 同心细环
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.5f; color = withAlpha(LIME, 0.09f)
        }
        cv.drawCircle(x + w - 36f, y + 30f, 155f, ring)
        cv.drawCircle(x + w - 36f, y + 30f, 218f, ring)
        cv.restore()

        // 较上月胶囊
        if (report.hasData && report.comparisonTotals.expense > 0) {
            val change = (report.totals.expense - report.comparisonTotals.expense).toFloat() / report.comparisonTotals.expense
            if (change.isFinite() && abs(change) >= 0.01f) {
                val down = change < 0
                val pillW = 196f
                val px = x + w - 40f - pillW
                val py = y + 32f
                rrect(cv, px, py, px + pillW, py + 40f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(CREAM, 0.08f) })
                cv.drawText(if (report.isCurrent) "较上月同期" else "较上月", px + 16f, py + 26f, paint(13f, withAlpha(CREAM, 0.56f)))
                val value = if (down) "↓ ${pct(abs(change))}" else if (change >= 3f) "↑ ${formatMultiple(1f + change)} 倍" else "↑ ${pct(change)}"
                cv.drawText(value, px + pillW - 16f, py + 27f, paint(17f, if (down) LIME else 0xFFF3BE77.toInt(), true, Paint.Align.RIGHT))
            }
        }

        cv.drawText("本月关键词", x + 42f, y + 58f, paint(17f, LIME, true))
        val keywordPaint = paint(56f, LIME, true)
        keywordPaint.textSize = fitSize(keywordPaint, report.keyword, w - 340f, 56f, 38f)
        cv.drawText(report.keyword, x + 40f, y + 122f, keywordPaint)

        val headPaint = paint(21f, withAlpha(CREAM, 0.72f))
        wrap(report.headline, headPaint, w - 380f, 2).forEachIndexed { i, line ->
            cv.drawText(line, x + 42f, y + 164f + i * 31f, headPaint)
        }
        cv.drawText(
            "${report.monthLabel} · ${report.transactionCount} 笔流水 · 本机生成",
            x + 42f, y + 300f, paint(15f, withAlpha(CREAM, 0.42f)),
        )
        val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(CREAM, 0.1f); strokeWidth = 1.5f }
        cv.drawLine(x + 42f, y + 326f, x + w - 42f, y + 326f, divider)

        val metrics = listOf(
            "支出" to "¥" + Money.formatCents(report.totals.expense),
            "收入" to "¥" + Money.formatCents(report.totals.income),
            "结余率" to (report.savingsRate?.let { pct(it) } ?: "—"),
        )
        val colW = (w - 84f) / 3f
        metrics.forEachIndexed { index, (label, value) ->
            val left = x + 42f + index * colW
            if (index > 0) {
                cv.drawLine(left - 18f, y + 350f, left - 18f, y + 430f, divider)
            }
            cv.drawText(label, left, y + 370f, paint(15f, withAlpha(CREAM, 0.45f)))
            val vp = paint(34f, CREAM, true)
            vp.textSize = fitSize(vp, value, colW - 36f, 34f, 22f)
            cv.drawText(value, left, y + 418f, vp)
        }
    }

    private fun drawCategories(cv: Canvas, data: LedgerData, report: MonthlyReport) {
        val x = 64f
        val y = 684f
        val w = W - 128f
        val h = 416f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(0xFFFFFDF7.toInt(), 0.82f) }
        rrect(cv, x, y, x + w, y + h, 36f, bg)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = LINE }
        cv.drawPath(Path().apply { addRoundRect(RectF(x, y, x + w, y + h), 36f, 36f, Path.Direction.CW) }, stroke)

        cv.drawText("钱都花在哪了", x + 38f, y + 54f, paint(27f, INK, true))
        cv.drawText("TOP 3", x + w - 38f, y + 52f, paint(16f, MUTED, true, Paint.Align.RIGHT))

        if (!report.hasData || report.topCategories.isEmpty()) {
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = withAlpha(INK, 0.07f) }
            cv.drawCircle(x + w - 190f, y + 220f, 112f, ring)
            cv.drawCircle(x + w - 190f, y + 220f, 158f, ring)
            cv.drawCircle(x + w - 190f, y + 220f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(LIME, 0.5f) })
            cv.drawText("这个月还没有流水", x + 38f, y + 86f, paint(15f, MUTED))
            cv.drawText("记下第一笔，月底再回来看看。", x + 38f, y + 198f, paint(28f, INK))
            cv.drawText("你的每一笔，都会在这里变成清楚的生活轮廓。", x + 38f, y + 238f, paint(18f, MUTED))
            return
        }

        cv.drawText(
            "共 ¥${Money.formatCents(report.totals.expense)} · ${report.transactionCount} 笔流水",
            x + 38f, y + 84f, paint(15f, MUTED),
        )

        val scale = 1f
        // 彩色占比条（不裁切缩略图）
        val trackX = x + 38f
        val trackW = w - 76f
        val total = report.totals.expense.coerceAtLeast(1L)
        rrect(cv, trackX, y + 102f, trackX + trackW, y + 114f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(INK, 0.07f) })
        cv.save()
        cv.clipRect(trackX, y + 102f, trackX + trackW, y + 114f)
        var cursor = trackX
        val palette = listOf(0xFFF97316.toInt(), 0xFF3B82F6.toInt(), 0xFF8B5CF6.toInt(), 0xFF10B981.toInt())
        report.topCategories.forEachIndexed { i, slice ->
            val color = data.categories.find { it.id == slice.categoryId }?.color?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: palette[i % palette.size]
            val segment = maxOf(4f, trackW * (slice.amount.toFloat() / total).coerceAtMost(1f))
            cv.drawRect(cursor, y + 102f, cursor + segment, y + 114f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            cursor += segment
        }
        cv.restore()

        report.topCategories.take(3).forEachIndexed { index, slice ->
            val rowY = y + 152f + index * 84f
            val color = data.categories.find { it.id == slice.categoryId }?.color?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: palette[index % palette.size]
            cv.drawCircle(x + 62f, rowY + 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = withAlpha(color, 0.17f) })
            cv.drawText(slice.emoji.ifBlank { "•" }, x + 62f, rowY + 24f, paint(25f, INK).apply { textAlign = Paint.Align.CENTER; textSize = 22f * scale })

            val namePaint = paint(24f, INK, true)
            namePaint.textSize = fitSize(namePaint, slice.name, 330f, 24f)
            cv.drawText(slice.name, x + 104f, rowY + 30f, namePaint)
            rrect(cv, x + 104f, rowY + 42f, x + 504f, rowY + 48f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = withAlpha(INK, 0.07f) })
            if (slice.share > 0f) {
                val barW = maxOf(10f, 400f * slice.share.coerceAtMost(1f))
                rrect(cv, x + 104f, rowY + 42f, x + 104f + barW, rowY + 48f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            }
            val amount = "¥" + Money.formatCents(slice.amount)
            val amountPaint = paint(22f, INK, true, Paint.Align.RIGHT)
            amountPaint.textSize = fitSize(amountPaint, amount, 230f, 22f)
            cv.drawText(amount, x + w - 38f, rowY + 28f, amountPaint)
            cv.drawText("占 ${pct(slice.share)}", x + w - 38f, rowY + 54f, paint(16f, MUTED, false, Paint.Align.RIGHT))
        }
    }

    private fun drawInsightStrip(cv: Canvas, report: MonthlyReport) {
        val x = 64f
        val y = 1130f
        val w = W - 128f
        val h = 166f
        val insight = report.insights.firstOrNull()
        rrect(cv, x, y, x + w, y + h, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIME })

        cv.save()
        cv.clipPath(Path().apply { addRoundRect(RectF(x, y, x + w, y + h), 32f, 32f, Path.Direction.CW) })
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f; color = withAlpha(INK, 0.07f) }
        cv.drawCircle(x + w - 28f, y + 20f, 118f, ring)
        cv.drawCircle(x + w - 28f, y + 20f, 166f, ring)
        cv.restore()

        cv.drawText("本月记住", x + 32f, y + 34f, paint(15f, withAlpha(INK, 0.55f), true))
        val metricText = insight?.metric
        var metricW = 0f
        if (!metricText.isNullOrBlank()) {
            val mp = paint(15f, LIME, true)
            metricW = maxOf(72f, mp.measureText(metricText) + 28f)
            rrect(cv, x + w - 32f - metricW, y + 20f, x + w - 32f, y + 52f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(INK, 0.9f) })
            cv.drawText(metricText, x + w - 32f - metricW / 2f, y + 41f, paint(14f, LIME, true, Paint.Align.CENTER))
        }
        val title = insight?.title ?: "把每一天记下来"
        val tp = paint(24f, INK, true)
        tp.textSize = fitSize(tp, title, w - 64f - metricW - 18f, 24f)
        cv.drawText(title, x + 32f, y + 70f, tp)
        val detail = insight?.detail ?: "每一笔都记下来了，日子就有了清楚的轮廓。"
        val dpaint = paint(16f, withAlpha(INK, 0.64f))
        wrap(detail, dpaint, w - 64f, 2).forEachIndexed { i, line ->
            cv.drawText(line, x + 32f, y + 102f + i * 24f, dpaint)
        }
    }

    private fun drawFooter(cv: Canvas, report: MonthlyReport) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(INK, 0.12f); strokeWidth = 1f }
        cv.drawLine(64f, 1334f, W - 64f, 1334f, line)
        cv.drawText("青账 · 把日子记得清楚一点", 64f, 1372f, paint(16f, MUTED))
        cv.drawText("${report.monthLabel} · 只保存在本机", W - 64f, 1372f, paint(16f, MUTED, false, Paint.Align.RIGHT))
    }

    /** 保存到系统相册（Android 10+ 走 MediaStore，低版本落应用图片目录） */
    fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/青账")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法创建相册文件")
            resolver.openOutputStream(uri)?.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                ?: throw IllegalStateException("无法写入相册")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "相册"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val file = File(dir, fileName)
            file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            "应用图片目录"
        }
    }

    suspend fun share(context: Context, bitmap: Bitmap, month: String): String? {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                val target = File(dir, "qingzhang-monthly-$month.png")
                target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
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
            context.startActivity(Intent.createChooser(intent, "分享月报"))
            null
        } catch (e: Throwable) {
            e.message ?: "分享失败"
        }
    }
}

@Composable
fun MonthlyShareSheet(
    data: LedgerData,
    month: String,
    onDismiss: () -> Unit,
) {
    val c = Qz.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedback = LocalMotionFeedback.current
    var saving by remember { mutableStateOf(false) }
    val report = remember(data, month) { InsightEngine.monthly(data, month) }
    val bitmap by produceState<Bitmap?>(initialValue = null, data, month) {
        value = withContext(Dispatchers.IO) {
            runCatching { MonthlyShare.buildBitmap(data, report) }.getOrNull()
        }
    }
    QzPageSheet(onDismiss = onDismiss, maxHeightFraction = 0.92f) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            SheetHeader(
                title = "月报分享卡",
                subtitle = "${Dates.monthLabel(month)} · 本机生成",
                onClose = onDismiss,
                showGrabber = false,
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (c.dark) c.surface else Color(0xFFEDE7DA)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "月报分享卡预览",
                            modifier = Modifier.fillMaxWidth().aspectRatio(1080f / 1440f).clip(RoundedCornerShape(18.dp)).padding(10.dp),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        // 生成中：骨架屏占位（呼吸效果）+ 提示，不再只有一行文字
                        Column(
                            Modifier.fillMaxWidth().aspectRatio(1080f / 1440f).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(12.dp), corner = 6.dp)
                            SkeletonBlock(Modifier.fillMaxWidth(0.75f).height(22.dp), corner = 8.dp)
                            SkeletonBlock(Modifier.fillMaxWidth().height(120.dp), corner = 16.dp)
                            Spacer(Modifier.weight(1f))
                            Text("正在生成月报…", color = c.ink3, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "图片只在本机生成，不会上传账目。保存后可以发给家人或留作月度记录。",
                    color = c.ink3,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (c.dark) c.inset else c.surface2)
                        .hapticClick(onClick = onDismiss)
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                ) {
                    Text("关闭", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (c.dark) c.inset else c.surface2)
                        .then(if (bitmap != null) Modifier.hapticClick {
                            val bmp = bitmap ?: return@hapticClick
                            scope.launch {
                                MonthlyShare.share(context, bmp, month)?.let { feedback.error("分享失败：$it") }
                            }
                        } else Modifier)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Share, contentDescription = null, tint = if (bitmap != null) c.ink else c.ink3, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享", color = if (bitmap != null) c.ink else c.ink3, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                LimePillButton(
                    text = if (saving) "保存中…" else "保存图片",
                    onClick = {
                        val bmp = bitmap ?: return@LimePillButton
                        if (saving) return@LimePillButton
                        saving = true
                        scope.launch {
                            val location = withContext(Dispatchers.IO) {
                                runCatching { MonthlyShare.saveToGallery(context, bmp, "青账-月报-$month.png") }
                            }
                            saving = false
                            location.onSuccess { feedback.success("已保存到$it") }
                                .onFailure { feedback.error("保存失败，请重试") }
                        }
                    },
                    enabled = bitmap != null && !saving,
                    modifier = Modifier.weight(1f),
                    height = 46.dp,
                    fontSize = 15,
                )
            }
        }
    }
}
