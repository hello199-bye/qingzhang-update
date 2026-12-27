package com.xiaoman.ledger.ui

import androidx.compose.ui.graphics.Color

/**
 * 空状态与搜索专用的苹果风配色（仅作用于这两处，不改其它页面的主题）：
 * 浅灰底 #F2F2F7、纯白卡、黑灰文字、小面积柔和系统色图标、黑色选中胶囊，不使用荧光黄绿。
 */
internal object AppleStyle {
    val PageBg = Color(0xFFF2F2F7)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF1C1C1E)
    val Title = Color(0xFF3A3A3C)
    val Ink2 = Color(0xFF8E8E93)
    val FieldFill = Color(0xFFE9E9EE)
    val Line = Color(0xFFE5E5EA)
    val Blue = Color(0xFF007AFF)

    private val DarkCard = Color(0xFF1C1C1E)
    private val DarkFill = Color(0xFF2C2C2E)
    private val DarkInk = Color(0xFFFFFFFF)
    private val DarkTitle = Color(0xFFD1D1D6)
    private val DarkInk2 = Color(0xFF98989F)
    private val DarkBlue = Color(0xFF0A84FF)
    private val DarkLine = Color(0xFF38383A)

    /** 柔和系统色：浅底 + 同色系图标色，只占图标小块面积 */
    private val SoftTints = listOf(
        Color(0xFFE8F2FF) to Color(0xFF2B7AC4), // 系统蓝
        Color(0xFFE7F6EC) to Color(0xFF338A5B), // 系统绿
        Color(0xFFFFF1E4) to Color(0xFFC97A32), // 系统橙
        Color(0xFFF0EBFF) to Color(0xFF7462B8), // 系统紫
        Color(0xFFFFEBEE) to Color(0xFFC95660), // 系统红
    )
    private val DarkSoftTints = listOf(
        Color(0xFF1E3352) to Color(0xFF6CB6FF),
        Color(0xFF1D3A2C) to Color(0xFF6BD098),
        Color(0xFF44301D) to Color(0xFFF0AE6D),
        Color(0xFF31284A) to Color(0xFFB7A6F5),
        Color(0xFF45242B) to Color(0xFFFF9AA4),
    )

    fun card(dark: Boolean) = if (dark) DarkCard else Card
    fun ink(dark: Boolean) = if (dark) DarkInk else Ink
    fun title(dark: Boolean) = if (dark) DarkTitle else Title
    fun ink2(dark: Boolean) = if (dark) DarkInk2 else Ink2
    fun field(dark: Boolean) = if (dark) DarkFill else FieldFill
    fun line(dark: Boolean) = if (dark) DarkLine else Line
    fun pillBg(dark: Boolean) = if (dark) DarkInk else Ink
    fun pillFg(dark: Boolean) = if (dark) Ink else Color.White
    fun highlight(dark: Boolean) = if (dark) DarkBlue else Blue

    fun softTint(index: Int, dark: Boolean): Pair<Color, Color> {
        val palette = if (dark) DarkSoftTints else SoftTints
        return palette[Math.floorMod(index, palette.size)]
    }
}
