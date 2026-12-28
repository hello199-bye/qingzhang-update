package com.xiaoman.ledger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xiaoman.ledger.data.SyncIssue
import com.xiaoman.ledger.data.SyncStatus
import com.xiaoman.ledger.data.SyncTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

private fun decodeAvatarBitmap(context: Context, uri: Uri, maxSide: Int = 1080): Bitmap? {
    return runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (max(w, h) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}

/** 方形头像裁剪：自动居中铺满方框，可拖动 + 缩放 */
@Composable
fun AvatarCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onCropped: (Bitmap) -> Unit,
) {
    val c = Qz.colors
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val viewportPx = with(density) { 260.dp.toPx() }
    val motion = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val haptic = rememberQzHaptic()
    val springSpec = if (motion) QzMotion.SpringGentle else snap<Float>()

    fun maxPanFor(z: Float): Float = (viewportPx / 2f) * (z.coerceIn(1f, 3f) - 1f)
    fun clampPan(value: Offset, z: Float = zoom): Offset {
        val m = maxPanFor(z)
        return Offset(value.x.coerceIn(-m, m), value.y.coerceIn(-m, m))
    }
    // 超出合法范围时按 0.30 阻力跟手，松手后用弹簧回到合法区间（物理回弹）
    fun rubber(v: Float, limit: Float): Float =
        if (kotlin.math.abs(v) <= limit) v else kotlin.math.sign(v) * (limit + (kotlin.math.abs(v) - limit) * 0.30f)
    fun rebound() {
        val targetZoom = zoom.coerceIn(1f, 3f)
        val targetPan = clampPan(pan, targetZoom)
        if (!motion) {
            zoom = targetZoom
            pan = targetPan
            return
        }
        scope.launch { animate(zoom, targetZoom, animationSpec = springSpec) { v, _ -> zoom = v } }
        scope.launch { animate(pan.x, targetPan.x, animationSpec = springSpec) { v, _ -> pan = Offset(v, pan.y) } }
        scope.launch { animate(pan.y, targetPan.y, animationSpec = springSpec) { v, _ -> pan = Offset(pan.x, v) } }
    }

    // 预测性返回：向下拖动跟手位移缩小，松手按进度决定关闭或回弹
    var backPx by remember { mutableFloatStateOf(0f) }
    val backMax = with(density) { 220.dp.toPx() }
    PredictiveBackHandler(enabled = true) { events ->
        var committed = false
        try {
            events.collect { ev -> backPx = ev.progress.coerceIn(0f, 1f) * backMax }
            committed = true
        } finally {
            if (committed) {
                backPx = 0f
                onDismiss()
            } else {
                scope.launch {
                    val s: androidx.compose.animation.core.AnimationSpec<Float> = springSpec
                    animate(backPx, 0f, animationSpec = s) { v, _ -> backPx = v }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - 0.55f * (backPx / backMax).coerceIn(0f, 1f) }
                .background(Color(0x99000000)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        translationY = backPx
                        val s = 1f - 0.05f * (backPx / backMax).coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Qz.sheetBg)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("裁剪头像", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("拖动图片调整位置，双指缩放或滑动下方滑块", color = c.ink3, fontSize = 12.sp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .size(260.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .border(2.dp, c.limeStrong.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var multiTouched = false
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } > 1) multiTouched = true
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    if (zoomChange != 1f || panChange != Offset.Zero) {
                                        val rawZ = zoom * zoomChange
                                        val nz = when {
                                            rawZ < 1f -> 1f - (1f - rawZ) * 0.30f
                                            rawZ > 3f -> 3f + (rawZ - 3f) * 0.30f
                                            else -> rawZ
                                        }
                                        zoom = nz.coerceIn(0.82f, 3.6f)
                                        val limit = maxPanFor(zoom)
                                        val np = pan + panChange
                                        pan = Offset(rubber(np.x, limit), rubber(np.y, limit))
                                    }
                                } while (event.changes.any { it.pressed })
                                if (multiTouched) haptic(QzHaptic.Tick)
                                rebound()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "头像裁剪预览",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Slider(
                    value = zoom.coerceIn(1f, 3f),
                    onValueChange = {
                        zoom = it
                        pan = clampPan(pan, it)
                    },
                    valueRange = 1f..3f,
                    colors = SliderDefaults.colors(
                        thumbColor = c.limeStrong,
                        activeTrackColor = c.limeStrong,
                        inactiveTrackColor = c.line,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (c.dark) c.inset else c.surface2)
                            .hapticClick(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(50))
                            .background(c.lime)
                            .hapticClick {
                                val w = bitmap.width.toFloat()
                                val h = bitmap.height.toFloat()
                                val displayScale = max(viewportPx / w, viewportPx / h)
                                val totalScale = displayScale * zoom
                                val side = min(viewportPx / totalScale, min(w, h))
                                val cx = (w / 2f - pan.x / totalScale).coerceIn(side / 2f, w - side / 2f)
                                val cy = (h / 2f - pan.y / totalScale).coerceIn(side / 2f, h - side / 2f)
                                val out = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
                                val cv = Canvas(out)
                                val src = Rect(
                                    (cx - side / 2f).toInt().coerceAtLeast(0),
                                    (cy - side / 2f).toInt().coerceAtLeast(0),
                                    (cx + side / 2f).toInt().coerceAtMost(bitmap.width),
                                    (cy + side / 2f).toInt().coerceAtMost(bitmap.height),
                                )
                                cv.drawBitmap(bitmap, src, Rect(0, 0, 256, 256), Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
                                onCropped(out)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("使用头像", color = if (c.dark) c.limeInk else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** 编辑资料：头像（上传 / 裁剪 / 恢复默认）+ 名字 + 签名 + 邮箱与同步状态（只读） */
@Composable
fun ProfileEditDialog(
    currentName: String,
    currentAvatar: String,
    email: String? = null,
    syncStatus: SyncStatus = SyncStatus(),
    syncIssues: List<SyncIssue> = emptyList(),
    onOpenSyncIssues: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    RegisterSheetBackdrop()
    val c = Qz.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(currentName) }
    var avatar by remember { mutableStateOf(currentAvatar) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val statusColor = when {
        syncStatus.syncing -> c.ink2
        syncStatus.offline || syncStatus.pending > 0 -> Color(0xFFE6A23C)
        syncStatus.failed -> Color(0xFFE6A23C)
        syncStatus.issues > 0 -> Color(0xFFE6A23C)
        syncStatus.synced -> Color(0xFF34B27B)
        else -> c.ink3
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bmp = withContext(Dispatchers.IO) { decodeAvatarBitmap(context, uri) }
            busy = false
            if (bmp != null) cropSource = bmp else toast(context, "读取图片失败，请换一张")
        }
    }

    FormDialog(
        title = "个人资料",
        onDismiss = onDismiss,
        confirmText = if (busy) "处理中…" else "保存资料",
        confirmEnabled = name.trim().isNotEmpty() && !busy,
        onConfirm = { onSave(name.trim().take(12), avatar.ifBlank { null }) },
    ) {
        Text("头像与名字只保存在本机；邮箱与同步状态来自云端账号", color = c.ink3, fontSize = 11.5.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.BottomEnd) {
                ProfileAvatar(name = name, avatarPath = avatar.ifBlank { null }, size = 76.dp, fontSize = 28)
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.lime)
                        .border(2.dp, Qz.sheetBg, CircleShape)
                        .hapticClick { picker.launch("image/*") },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("＋", color = if (c.dark) c.limeInk else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.limeSoft)
                        .hapticClick { picker.launch("image/*") }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(if (avatar.isBlank()) "上传头像" else "更换头像", color = c.limeDeep, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                if (avatar.isNotBlank()) {
                    Text(
                        "恢复默认头像",
                        color = c.ink3,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .hapticClick { avatar = "" }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                Text("从相册选择 · 自动裁成方形", color = c.ink3, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("名称", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("${name.length}/12", color = c.ink3, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        QzTextField(
            value = name,
            onValueChange = { name = it.take(12) },
            placeholder = "怎么称呼你",
            modifier = Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(16.dp))
        Text("签名", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (c.dark) c.insetDeep else Color(0x66FFFFFF))
                .border(1.dp, c.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text("记录每一笔，心里有数。", color = c.ink, fontSize = 13.5.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text("云端账号", color = c.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (c.dark) c.insetDeep else Color(0x66FFFFFF))
                .border(1.dp, c.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("邮箱", color = c.ink3, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                Text(
                    email ?: "未登录 · 账目仅保存在本机",
                    color = if (email == null) c.ink3 else c.ink,
                    fontSize = 13.sp,
                    fontWeight = if (email == null) FontWeight.Normal else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.6f)))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("同步状态", color = c.ink3, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    if (email != null) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                        Spacer(Modifier.width(6.dp))
                    }
                    val statusText = if (email == null) {
                        "未登录 · 不同步"
                    } else {
                        val statusLabel = syncStatus.label.ifBlank { "等待同步" }
                        val lastSync = SyncTime.relative(syncStatus.lastSyncedAt)
                        buildString {
                            append(statusLabel)
                            if (lastSync != "尚未同步") {
                                append("  ·  ")
                                append(if (statusLabel == "已同步") lastSync else "上次同步 $lastSync")
                            }
                        }
                    }
                    Text(
                        statusText,
                        color = c.ink2,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val issueCount = maxOf(syncStatus.issues, syncIssues.size)
            if (issueCount > 0) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (c.dark) c.insetDeep else Color(0xFFFFF3E0))
                        .hapticClick(onClick = onOpenSyncIssues)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = Color(0xFFB25E09),
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "云端有 $issueCount 条异常，本地数据已保留 · 点这里处理 ›",
                        color = if (c.dark) Color(0xFFFFC46B) else Color(0xFF8A4B06),
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val source = cropSource
    if (source != null) {
        AvatarCropDialog(
            bitmap = source,
            onDismiss = { cropSource = null },
            onCropped = { cropped ->
                cropSource = null
                scope.launch {
                    busy = true
                    val path = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File(context.filesDir, "avatar").apply { mkdirs() }
                            val file = File(dir, "avatar_${System.currentTimeMillis()}.png")
                            file.outputStream().use { out -> cropped.compress(Bitmap.CompressFormat.PNG, 100, out) }
                            file.absolutePath
                        }.getOrNull()
                    }
                    busy = false
                    if (path != null) {
                        avatar = path
                        toast(context, "头像已更新")
                    } else {
                        toast(context, "头像保存失败，请重试")
                    }
                }
            },
        )
    }
}
