package com.xiaoman.ledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xiaoman.ledger.BuildConfig
import com.xiaoman.ledger.domain.AppUpdater
import com.xiaoman.ledger.domain.UpdateInfo
import kotlinx.coroutines.Job
import java.io.File

/**
 * 更新下载状态：持有在 AppRoot 里（不随弹窗销毁），
 * 所以关掉弹窗下载继续；再次打开展示进度 / 已完成 / 失败状态。
 */
@Stable
class UpdateDownloadSlot {
    var info by mutableStateOf<UpdateInfo?>(null)
    var downloading by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var file by mutableStateOf<File?>(null)
    var error by mutableStateOf("")
    internal var job: Job? = null
}

/**
 * 检查更新结果的轻量提示弹窗：原地展示新版本信息，可直接下载 / 安装。
 * 底部只保留「稍后再说」，不再提供更新源设置与跳转 Release 页。
 */
@Composable
fun UpdatePromptDialog(
    info: UpdateInfo,
    download: UpdateDownloadSlot,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Qz.colors
    val context = LocalContext.current
    var installError by remember { mutableStateOf("") }
    val canInstall = remember { mutableStateOf(AppUpdater.canInstall(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // 从系统设置页返回时重新判定「安装未知应用」权限
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) canInstall.value = AppUpdater.canInstall(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun doInstall(file: File) {
        installError = ""
        if (!AppUpdater.canInstall(context)) {
            canInstall.value = false
            installError = "需要开启「安装未知应用」权限后才能更新，已为你打开系统设置"
            runCatching { context.startActivity(AppUpdater.manageInstallIntent(context)) }
            return
        }
        runCatching { context.startActivity(AppUpdater.installIntent(context, file)) }
    }

    val shownError = installError.ifBlank { download.error }
    val notes = remember(info) { AppUpdater.plainNotes(info.notes) }

    RegisterSheetBackdrop()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).wrapContentHeight()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Qz.sheetBg)
                    .padding(20.dp),
            ) {
                // 头部图标 + 标题
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(c.tileBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = c.tileInk, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("发现新版本", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("当前 ${BuildConfig.VERSION_NAME}", color = c.ink3, fontSize = 11.5.sp)
                    }
                    Text(
                        info.tag,
                        color = c.limeDeep,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (notes.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        notes,
                        color = c.ink2,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                    )
                }

                if (info.sizeBytes > 0) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        buildString {
                            append("安装包 ${formatSize(info.sizeBytes)}")
                            if (info.publishedAt.length >= 10) append("  ·  ${info.publishedAt.take(10)}")
                        },
                        color = c.ink3,
                        fontSize = 11.5.sp,
                    )
                }

                AnimatedVisibility(visible = shownError.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        Text(shownError, color = c.danger, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }

                Spacer(Modifier.height(18.dp))
                // 进度平滑跟随 + 状态按钮形变（下载中 → 安装更新 / 重新下载）
                val smoothProgress by animateFloatAsState(
                    targetValue = download.progress,
                    animationSpec = tween(240, easing = QzMotion.EaseStandard),
                    label = "update-progress",
                )
                val phase = when {
                    download.downloading -> 0
                    download.file != null -> 1
                    else -> 2
                }
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = QzMotion.EaseEmphasized)) + slideInVertically(tween(260, easing = QzMotion.EaseEmphasized)) { it / 6 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 6 })
                    },
                    label = "update-phase",
                ) { ph -> when (ph) {
                    0 -> Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = c.limeDeep, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("正在下载… ${(smoothProgress * 100).toInt()}%", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { smoothProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = c.limeStrong,
                            trackColor = c.segBg,
                            strokeCap = StrokeCap.Round,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "下载在后台进行，关掉弹窗也不会中断；可以随时取消。",
                            color = c.ink3,
                            fontSize = 11.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        InkPillButton(
                            text = "取消下载",
                            onClick = {
                                installError = ""
                                onCancelDownload()
                            },
                            height = 42.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    1 -> Column {
                        LimePillButton(
                            text = "安装更新",
                            onClick = { download.file?.let(::doInstall) },
                            modifier = Modifier.fillMaxWidth().pressInPop(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (canInstall.value) "安装包已下载，点按后由系统安装器完成安装" else "当前未开启安装未知应用权限，点按可前往设置开启",
                            color = c.ink3,
                            fontSize = 11.sp,
                        )
                    }
                    else -> {
                        LimePillButton(
                            text = if (download.error.isNotBlank()) "重新下载" else "下载更新",
                            onClick = {
                                installError = ""
                                onDownload()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } }

                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = onDismiss) {
                        Text("稍后再说", color = c.ink2, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(java.util.Locale.CHINA, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
