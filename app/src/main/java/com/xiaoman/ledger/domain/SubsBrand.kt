package com.xiaoman.ledger.domain

/** 订阅卡片品牌配色（对应旧版 subscriptionBrands.ts）：深色渐变 + 强调色 */
data class CardPalette(val from: String, val to: String, val accent: String)

object SubsBrand {
    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[\\s·・._\\-—–()（）\\[\\]【】]"), "")

    private val BRANDS: List<Pair<List<String>, CardPalette>> = listOf(
        listOf("网易云音乐", "netease", "cloudmusic") to CardPalette("#26090F", "#A9152B", "#FF4D5E"),
        listOf("腾讯视频", "tencentvideo") to CardPalette("#4A1A0A", "#D95E12", "#FF8A3D"),
        listOf("爱奇艺", "iqiyi") to CardPalette("#071C10", "#0D5F31", "#2ED573"),
        listOf("优酷", "youku") to CardPalette("#07182B", "#1B579E", "#38BDF8"),
        listOf("芒果tv", "芒果") to CardPalette("#281206", "#B23E0B", "#FF9F1C"),
        listOf("哔哩哔哩", "bilibili", "b站") to CardPalette("#0E192C", "#2A5A8C", "#FB7299"),
        listOf("抖音", "douyin") to CardPalette("#0D0914", "#321337", "#FE2C55"),
        listOf("小红书", "xiaohongshu") to CardPalette("#28070F", "#AA162A", "#FF2442"),
        listOf("微博", "weibo") to CardPalette("#281604", "#B23E0B", "#FF8200"),
        listOf("知乎", "zhihu") to CardPalette("#071A33", "#0B5BA8", "#4D9BFF"),
        listOf("微信读书") to CardPalette("#0A1A32", "#2157C4", "#60A5FA"),
        listOf("百度网盘", "百度") to CardPalette("#0A1C31", "#1B64C7", "#60A5FA"),
        listOf("qq音乐", "qqmusic") to CardPalette("#071D12", "#0E6B37", "#31C27C"),
        listOf("apple music", "applemusic") to CardPalette("#280717", "#B01652", "#FF5C8A"),
        listOf("icloud", "apple one", "apple tv") to CardPalette("#071934", "#2157C4", "#7BA8FF"),
        listOf("netflix", "奈飞") to CardPalette("#0A0A0C", "#36090D", "#E50914"),
        listOf("spotify") to CardPalette("#051A10", "#0C5730", "#1DB954"),
        listOf("youtube", "油管") to CardPalette("#190708", "#720C11", "#FF0033"),
        listOf("notion") to CardPalette("#111111", "#363632", "#E8E4D8"),
        listOf("chatgpt", "openai") to CardPalette("#091A15", "#0D5344", "#10A37F"),
        listOf("claude", "anthropic") to CardPalette("#26180F", "#704A2B", "#D97757"),
        listOf("keep") to CardPalette("#0A192D", "#1A57A0", "#22D3EE"),
        listOf("迅雷") to CardPalette("#07182B", "#1B579E", "#38BDF8"),
        listOf("喜马拉雅") to CardPalette("#261106", "#A84A0B", "#FF8A3D"),
        listOf("得到") to CardPalette("#261005", "#A84B08", "#F59E0B"),
    )

    private val KEY_PALETTES: Map<String, CardPalette> = mapOf(
        "grad-red-orange" to CardPalette("#33100F", "#7A2A16", "#FF7043"),
        "grad-blue-indigo" to CardPalette("#0B1830", "#17376B", "#6D8DFF"),
        "grad-green-cyan" to CardPalette("#0B1E17", "#1F4A46", "#5EEAD4"),
        "grad-pink-purple" to CardPalette("#2A0F22", "#5A1E52", "#F472B6"),
        "grad-cyan-blue" to CardPalette("#0B2226", "#14505A", "#67E8F9"),
        "blue" to CardPalette("#0B1830", "#17376B", "#6D8DFF"),
        "purple" to CardPalette("#160D30", "#3B1B6B", "#B18CFF"),
        "red" to CardPalette("#2B0C11", "#651B24", "#FF6B7A"),
        "orange" to CardPalette("#2A1608", "#6E3214", "#FF9A4D"),
        "green" to CardPalette("#0B1E15", "#1E4A30", "#5EEAD4"),
        "cyan" to CardPalette("#0A2024", "#15505A", "#67E8F9"),
    )

    private val FALLBACKS = listOf(
        CardPalette("#2A0E12", "#5E1A22", "#FF6B7A"),
        CardPalette("#0B1830", "#17376B", "#6D8DFF"),
        CardPalette("#1A1C1E", "#34383C", "#E8E4D8"),
        CardPalette("#141414", "#2B2B2B", "#DDFF72"),
    )

    private fun shade(hex: String, factor: Double): String {
        val cleaned = hex.removePrefix("#")
        if (!Regex("^[0-9a-fA-F]{6}$").matches(cleaned)) return "#171815"
        val value = cleaned.toInt(16)
        val r = (((value shr 16) and 255) * factor).toInt().coerceIn(0, 255)
        val g = (((value shr 8) and 255) * factor).toInt().coerceIn(0, 255)
        val b = ((value and 255) * factor).toInt().coerceIn(0, 255)
        return "#%02X%02X%02X".format(r, g, b)
    }

    fun brandPalette(name: String): CardPalette? {
        val value = normalize(name)
        if (value.isEmpty()) return null
        for ((keys, palette) in BRANDS) {
            if (keys.any { value.contains(normalize(it)) }) return palette
        }
        return null
    }

    fun palette(name: String, colorKey: String?, colorHex: String, index: Int = 0): CardPalette {
        brandPalette(name)?.let { return it }
        if (colorKey != null && colorKey != "auto") KEY_PALETTES[colorKey]?.let { return it }
        if (Regex("^#[0-9a-fA-F]{6}$").matches(colorHex)) {
            return CardPalette(shade(colorHex, 0.22), shade(colorHex, 0.48), colorHex)
        }
        return FALLBACKS[((index % FALLBACKS.size) + FALLBACKS.size) % FALLBACKS.size]
    }
}
