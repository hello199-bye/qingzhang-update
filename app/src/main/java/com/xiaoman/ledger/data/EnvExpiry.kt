package com.xiaoman.ledger.data

import com.xiaoman.ledger.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 云开发免费体验版到期提醒信息 */
data class EnvExpiryInfo(
    val expireAt: Long,
    /** 距到期天数（向上取整；已过期时为 0） */
    val daysLeft: Int,
    val remind: Boolean,
    val expired: Boolean,
    /** 例如 2027-06-25 */
    val dateText: String,
    val renewMonths: Int,
) {
    /** 说人话的提醒文案：写明本地数据不受影响 */
    val summary: String
        get() = if (expired) {
            "云开发体验版已于 $dateText 到期。请到腾讯云开发控制台确认并手动续费 $renewMonths 个月，" +
                "避免环境销毁导致云端同步数据丢失；本机账目不受影响。"
        } else {
            "云开发体验版将于 $dateText 到期（还有 $daysLeft 天）。到期前请到腾讯云开发控制台手动续费 $renewMonths 个月，" +
                "避免环境销毁导致云端同步数据丢失；本机账目不受影响。"
        }
}

/**
 * 免费环境到期提醒：CloudBase 体验版不会自动续费，到期前一个月内需要手动续费 6 个月。
 * 到期时间来自 BuildConfig.CLOUDBASE_ENV_EXPIRE_AT（构建时可配置），不联网也能计算。
 */
object EnvExpiry {
    const val REMIND_DAYS = 30
    const val RENEW_MONTHS = 6
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun info(
        raw: String = BuildConfig.CLOUDBASE_ENV_EXPIRE_AT,
        now: Long = System.currentTimeMillis(),
    ): EnvExpiryInfo? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val expireAt = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(trimmed)?.time
        }.getOrNull() ?: runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(trimmed)?.time
        }.getOrNull() ?: return null
        val diff = expireAt - now
        val expired = diff <= 0L
        val daysLeft = if (expired) 0 else ((diff + DAY_MS - 1) / DAY_MS).toInt()
        val dateText = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(expireAt))
        return EnvExpiryInfo(
            expireAt = expireAt,
            daysLeft = daysLeft,
            remind = expired || daysLeft <= REMIND_DAYS,
            expired = expired,
            dateText = dateText,
            renewMonths = RENEW_MONTHS,
        )
    }
}
