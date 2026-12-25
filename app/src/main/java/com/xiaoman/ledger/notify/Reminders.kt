package com.xiaoman.ledger.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.xiaoman.ledger.MainActivity
import com.xiaoman.ledger.R
import com.xiaoman.ledger.data.AppPrefs
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerStore
import com.xiaoman.ledger.domain.NotifyPlan
import com.xiaoman.ledger.domain.PlannedNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 本地提醒调度：每次只挂最近的一条 Alarm，触发后再重新规划下一条（对应旧版本地通知） */
object Reminders {
    const val ACTION_FIRE = "com.xiaoman.ledger.action.REMINDER"
    private const val CHANNEL_BILLS = "qingzhang-bills"
    private const val CHANNEL_MONTHLY = "qingzhang-monthly"
    private const val CHANNEL_DAILY = "qingzhang-daily"
    private const val PREFS = "qingzhang_reminders"
    private const val KEY_LAST_ID = "last_request_code"

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(CHANNEL_BILLS, "账单提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "订阅续费与定期账单到期提醒"
            },
            NotificationChannel(CHANNEL_MONTHLY, "月度回顾", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "每月初的月度摘要与对账提醒"
            },
            NotificationChannel(CHANNEL_DAILY, "每日记账", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "当天还没有记账时的温和提醒"
            },
        )
        manager.createNotificationChannels(channels)
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun pendingIntent(context: Context, requestCode: Int, planned: PlannedNotification?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra("title", planned?.title)
            putExtra("body", planned?.body)
            putExtra("kind", planned?.kind)
            putExtra("notif_id", requestCode)
            data = android.net.Uri.parse("qingzhang://reminder/$requestCode")
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelLast(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastId = sp.getInt(KEY_LAST_ID, -1)
        if (lastId == -1) return
        val pi = pendingIntent(context, lastId, null)
        alarmManager(context)?.cancel(pi)
        pi.cancel()
        sp.edit().remove(KEY_LAST_ID).apply()
    }

    fun cancel(context: Context) {
        cancelLast(context)
    }

    /** 按当前账本与通知偏好重新规划下一条提醒；无权限或未开启时只取消旧闹钟 */
    fun scheduleNext(context: Context, data: LedgerData? = null) {
        val app = context.applicationContext
        ensureChannels(app)
        cancelLast(app)
        val prefs = AppPrefs(app).notifyPrefs
        if (!prefs.enabled || !canNotify(app)) return
        val ledger = data ?: LedgerStore.load(app) ?: return
        val next = NotifyPlan.build(ledger, prefs).firstOrNull() ?: return
        val pi = pendingIntent(app, next.id, next)
        val am = alarmManager(app) ?: return
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atMillis, pi)
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_LAST_ID, next.id).apply()
        } catch (_: Throwable) {
            // 部分系统限制后台精确闹钟时静默失败，下次打开 App 会再尝试
        }
    }

    fun show(context: Context, id: Int, title: String, body: String, kind: String) {
        val app = context.applicationContext
        ensureChannels(app)
        if (!canNotify(app)) return
        val channel = when (kind) {
            "daily" -> CHANNEL_DAILY
            "monthly" -> CHANNEL_MONTHLY
            else -> CHANNEL_BILLS
        }
        val open = PendingIntent.getActivity(
            app,
            0,
            Intent(app, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_stat_qing)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(app).notify(id, notification)
        } catch (_: SecurityException) {
            // 权限被撤回时忽略
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: return
        val body = intent.getStringExtra("body") ?: ""
        val kind = intent.getStringExtra("kind") ?: "daily"
        val id = intent.getIntExtra("notif_id", 1)
        val app = context.applicationContext
        // 提醒触发后要读整本账本再规划下一条：放到 IO 线程，避免在主线程里做大文件解析导致 ANR
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Reminders.show(app, id, title, body, kind)
                Reminders.scheduleNext(app)
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        // 开机/更新后重新规划提醒同样要读账本文件，走 IO 线程
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Reminders.scheduleNext(app)
            } finally {
                pending.finish()
            }
        }
    }
}
