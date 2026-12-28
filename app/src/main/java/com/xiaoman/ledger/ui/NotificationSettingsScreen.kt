package com.xiaoman.ledger.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.xiaoman.ledger.domain.NotifyPrefs
import com.xiaoman.ledger.notify.Reminders
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager

/** 消息通知设置：每日记账、账单提醒、月度回顾，全部在本机生成 */
@Composable
fun NotificationSettingsScreen(vm: LedgerViewModel, onBack: () -> Unit) {
    val c = Qz.colors
    val context = LocalContext.current
    val stored by vm.notifyPrefs.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf(stored) }
    var pickTime by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(stored) { draft = stored }

    fun update(next: NotifyPrefs) {
        draft = next
        vm.updateNotifyPrefs(next)
    }

    var hasPermission by remember { mutableStateOf(Reminders.canNotify(context)) }
    // 从系统设置返回时刷新实际通知权限 / 系统开关状态
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasPermission = Reminders.canNotify(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = Reminders.canNotify(context)
        if (granted) update(draft.copy(enabled = true)) else toast(context, "没有通知权限，请在系统设置中允许青账发送通知")
    }

    fun toggleEnabled(enabled: Boolean) {
        if (!enabled) {
            update(draft.copy(enabled = false))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!hasPermission) {
            // 权限已授予但系统里关掉了应用通知：直接跳到系统通知设置
            toast(context, "请在系统设置中允许青账发送通知")
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        } else {
            update(draft.copy(enabled = true))
        }
    }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
    ) {
        BackHeader("消息通知", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = QzSpacing.Page)) {
            QzCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("开启提醒", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("所有提醒都在本机生成，不联网、不上传", color = c.ink3, fontSize = 11.sp)
                    }
                    QzSwitch(checked = draft.enabled && hasPermission, onCheckedChange = { toggleEnabled(it) })
                }
                if (!hasPermission) {
                    Text(
                        "系统通知权限未开启：打开开关授权，或在系统设置里允许青账发送通知",
                        color = c.danger, fontSize = 11.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "系统省电策略可能会把提醒延迟几分钟送达；重新打开青账或重启手机后会自动重新安排。",
                color = c.ink3, fontSize = 11.sp, lineHeight = 17.sp,
            )

            SectionLabel("提醒类型")
            Column(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(c.surface).padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                NotifyToggleRow("每日记账提醒", "当天还没有记账时，在设定时间提醒一次", draft.daily) {
                    update(draft.copy(daily = it))
                }
                NotifyToggleRow("账单提醒", "定期账单到期前、订阅开启提醒后到期前提醒", draft.bills) {
                    update(draft.copy(bills = it))
                }
                NotifyToggleRow("月度回顾", "每月 1 日提醒查看上月摘要与对账", draft.monthly) {
                    update(draft.copy(monthly = it))
                }
            }

            SectionLabel("提醒时间")
            Column(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(c.surface).padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text("定期账单提前天数", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    StepButton("−") { update(draft.copy(billLeadDays = (draft.billLeadDays - 1).coerceIn(0, 30))) }
                    Text("${draft.billLeadDays} 天", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp))
                    StepButton("＋") { update(draft.copy(billLeadDays = (draft.billLeadDays + 1).coerceIn(0, 30))) }
                }
                TimeRow("定期账单提醒时间", draft.billTime) { pickTime = "bill" }
                TimeRow("每日记账提醒时间", draft.dailyTime) { pickTime = "daily" }
                TimeRow("月度回顾提醒时间", draft.monthlyTime) { pickTime = "monthly" }
            }

            SectionLabel("测试")
            LimePillButton(
                text = "发送一条测试通知",
                onClick = {
                    if (!Reminders.canNotify(context)) {
                        toast(context, "请先允许通知权限")
                    } else {
                        Reminders.show(context, 9999, "青账提醒测试", "通知工作正常，记账提醒会像这样出现。", "daily")
                        toast(context, "已发送测试通知")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp,
                fontSize = 14,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    val picker = pickTime
    if (picker != null) {
        val initial = when (picker) {
            "bill" -> draft.billTime
            "monthly" -> draft.monthlyTime
            else -> draft.dailyTime
        }
        QzTimePickerDialog(
            initial = initial,
            onDismiss = { pickTime = null },
            onSelect = { value ->
                pickTime = null
                update(
                    when (picker) {
                        "bill" -> draft.copy(billTime = value)
                        "monthly" -> draft.copy(monthlyTime = value)
                        else -> draft.copy(dailyTime = value)
                    },
                )
            },
        )
    }
}

@Composable
private fun NotifyToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = c.ink3, fontSize = 11.sp)
        }
        QzSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeRow(label: String, value: String, onClick: () -> Unit) {
    val c = Qz.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).hapticClick(onClick = onClick).padding(vertical = 10.dp),
    ) {
        Text(label, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, color = c.limeDeep, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
