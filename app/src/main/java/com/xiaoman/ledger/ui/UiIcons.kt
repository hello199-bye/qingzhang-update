package com.xiaoman.ledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.xiaoman.ledger.R

/**
 * 其它页面里零散的 emoji 图标 → 统一换成线条矢量图标（与分类图标同一套 Lucide 风格）。
 */
object UiIcons {
    /** 洞察语气图标：positive 嫩芽 / warning 警示三角 / 其它 灯泡 */
    @Composable
    fun insightTone(tone: String): ImageVector = when (tone) {
        "positive" -> ImageVector.vectorResource(R.drawable.ic_empty_sprout)
        "warning" -> ImageVector.vectorResource(R.drawable.ic_ui_alert)
        else -> ImageVector.vectorResource(R.drawable.ic_cat_lightbulb)
    }

    /** AI 卡片头的机器人图标 */
    @Composable
    fun bot(): ImageVector = ImageVector.vectorResource(R.drawable.ic_ui_bot)

    /** 账户类型图标：聊天（微信）/ 扫码（支付宝）/ 纸币（现金）/ 银行（储蓄卡）/ 信用卡 / 钱包（其他） */
    @Composable
    fun accountKind(kind: String): ImageVector = when (kind) {
        "wechat" -> ImageVector.vectorResource(R.drawable.ic_acc_wechat)
        "alipay" -> ImageVector.vectorResource(R.drawable.ic_acc_alipay)
        "cash" -> ImageVector.vectorResource(R.drawable.ic_acc_cash)
        "debit" -> ImageVector.vectorResource(R.drawable.ic_cat_landmark)
        "credit" -> ImageVector.vectorResource(R.drawable.ic_cat_credit_card)
        else -> ImageVector.vectorResource(R.drawable.ic_empty_wallet)
    }
}
