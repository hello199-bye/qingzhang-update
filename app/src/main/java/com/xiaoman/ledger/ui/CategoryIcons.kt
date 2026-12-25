package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoman.ledger.R

/**
 * 分类图标库：把分类数据里的 emoji 映射为一套简洁的黑线矢量图标
 * （Lucide 线性图标，MIT 协议，已转为 res/drawable/ic_cat_*.xml 的 VectorDrawable）。
 * 旧数据里的 emoji 字段保持不变，所以覆盖安装、导入旧账本都不受影响。
 */
object CategoryIcons {
    private val map: Map<String, Int> = mapOf(
        // 10 个默认支出分类
        "🍜" to R.drawable.ic_cat_utensils,
        "🚇" to R.drawable.ic_cat_train_front,
        "🛍️" to R.drawable.ic_cat_shopping_bag,
        "🏠" to R.drawable.ic_cat_house,
        "🎬" to R.drawable.ic_cat_clapperboard,
        "💊" to R.drawable.ic_cat_pill,
        "📚" to R.drawable.ic_cat_book_open,
        "📱" to R.drawable.ic_cat_smartphone,
        "🎁" to R.drawable.ic_cat_gift,
        "🧾" to R.drawable.ic_cat_receipt_text,
        // 旧版图标选择器里的扩展项
        "☕" to R.drawable.ic_cat_coffee,
        "🍺" to R.drawable.ic_cat_beer,
        "✈️" to R.drawable.ic_cat_plane,
        "🐱" to R.drawable.ic_cat_cat,
        "👕" to R.drawable.ic_cat_shirt,
        "💡" to R.drawable.ic_cat_lightbulb,
        "💼" to R.drawable.ic_cat_briefcase,
        "💰" to R.drawable.ic_cat_piggy_bank,
        "📈" to R.drawable.ic_cat_trending_up,
        "🧧" to R.drawable.ic_cat_mail,
        // 6 个默认收入分类里原先不在选择器里的两项
        "🎉" to R.drawable.ic_cat_party_popper,
        "🧑‍💻" to R.drawable.ic_cat_laptop,
        // 新增的常用分类图标
        "🎮" to R.drawable.ic_cat_gamepad_2,
        "🎵" to R.drawable.ic_cat_music,
        "🏋️" to R.drawable.ic_cat_dumbbell,
        "🚗" to R.drawable.ic_cat_car,
        "🏥" to R.drawable.ic_cat_hospital,
        "🎓" to R.drawable.ic_cat_graduation_cap,
        "⚡" to R.drawable.ic_cat_zap,
        "🛒" to R.drawable.ic_cat_shopping_cart,
        "🍔" to R.drawable.ic_cat_hamburger,
        "🎨" to R.drawable.ic_cat_palette,
        "💳" to R.drawable.ic_cat_credit_card,
        "🏦" to R.drawable.ic_cat_landmark,
    )

    /** 找不到对应矢量图标时返回 null，由 [CategoryGlyph] 退回首字徽章 */
    @Composable
    fun iconFor(emoji: String): ImageVector? {
        val res = map[emoji.trim()] ?: return null
        return ImageVector.vectorResource(res)
    }
}

/**
 * 分类图标徽章：白底圆角方块 + 炭黑线条图标（简洁的单色线条风格）。
 * - 普通态：白底 + 1dp 浅描边 + 柔和投影，图标统一 #20211F 黑色线条
 * - 选中态（选择图标时）：墨色 1.5dp 描边 + 浅色底
 * - 图标库里没有的 emoji（自定义旧数据）：退回名称首字
 */
@Composable
fun CategoryGlyph(
    emoji: String,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    selected: Boolean = false,
) {
    val c = Qz.colors
    val ink = if (c.dark) Color(0xFFF2F2F7) else QzFixed.LimeInk
    val shape = RoundedCornerShape(size * 0.3f)
    val tileBg = if (c.dark) Color(0xFF2C2C2E) else Color.White
    val bg = if (selected) (if (c.dark) Color(0xFF3A3A3C) else Color(0xFFEEF0F3)) else tileBg
    val icon = CategoryIcons.iconFor(emoji)
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (selected) 0.dp else 1.5.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x1420211F),
                spotColor = Color(0x3D20211F),
            )
            .clip(shape)
            .background(bg)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) (if (c.dark) QzFixed.Lime else ink) else ink.copy(alpha = if (c.dark) 0.12f else 0.08f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(size * 0.54f),
            )
        } else {
            Text(
                name.trim().take(1).ifEmpty { "·" },
                color = ink,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
