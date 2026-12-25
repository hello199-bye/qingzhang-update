package com.xiaoman.ledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.xiaoman.ledger.R

/**
 * 空状态插图图标：把 EmptyHint 里原先的 emoji 换成和分类图标一致的线条矢量图
 * （Lucide 线性图标，MIT 协议，res/drawable/ic_empty_*.xml）。未知 emoji 仍回退显示 emoji 文本。
 */
object EmptyHintIcons {
    private val map: Map<String, Int> = mapOf(
        "🧾" to R.drawable.ic_cat_receipt_text,
        "🗂️" to R.drawable.ic_empty_folder,
        "📅" to R.drawable.ic_empty_calendar_days,
        "✅" to R.drawable.ic_empty_circle_check,
        "📭" to R.drawable.ic_empty_inbox,
        "🍃" to R.drawable.ic_empty_leaf,
        "👛" to R.drawable.ic_empty_wallet,
        "🎯" to R.drawable.ic_empty_target,
        "🔁" to R.drawable.ic_empty_repeat,
        "🌱" to R.drawable.ic_empty_sprout,
    )

    @Composable
    fun iconFor(emoji: String): ImageVector? {
        val res = map[emoji.trim()] ?: return null
        return ImageVector.vectorResource(res)
    }
}
