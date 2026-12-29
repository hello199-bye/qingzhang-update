package com.xiaoman.ledger.ui

import com.xiaoman.ledger.R

import com.koaidev.backdrop.Backdrop

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 与主题无关的固定品牌色：浅色 / 深色两套调色板中取值完全相同。
 * 供 composable 与普通函数（解析分类色、可读性判断等）共用，避免散落的字面量各自漂移。
 */
object QzFixed {
    /** 黑底/深色块上的前景色（统一苹果风后为纯白；不再使用荧光黄绿） */
    val Lime = Color(0xFFFFFFFF)
    /** 深墨色：浅色选中底、图标墨色、正文强调 */
    val LimeInk = Color(0xFF1C1C1E)
    /** 强强调（光标、选中描边、进度）：浅色为黑，深色为白 */
    val LimeStrong = Color(0xFF1C1C1E)
    /** 白卡主卡上的次要文字灰 */
    val HeroMuted = Color(0xFF8E8E93)
}

/**
 * 统一设计规范 token（4/8 步进，手机与平板共用同一套密度）：
 * - 页面左右边距 16、卡片间距 12、区块间距 16、卡内边距 16（大卡可到 20）
 * - 卡片圆角 18（小组件 12 / 胶囊 50）
 * - 主控件高 44、输入框 46、所有可点区域 ≥ 48（无障碍触控下限）
 */
object QzSpacing {
    /** 列表底部留白：手机端给浮动 Dock 让位，平板端 Dock 在左侧，只需小留白 */
    val DockListBottom: Dp
        @Composable get() = if (LocalWideLayout.current) 24.dp else 132.dp

    val Page = 16.dp
    val CardGap = 12.dp
    val CardPadding = 16.dp
    val SectionGap = 16.dp
    val Tight = 8.dp
    val Micro = 4.dp
    val CardRadius = 18.dp
    val SmallCardRadius = 12.dp
    val ControlHeight = 44.dp
    val FieldHeight = 46.dp
    val MinTouch = 48.dp

    val pageHorizontal: Dp
        @Composable get() = Page

    val cardRadius: Dp
        @Composable get() = if (LocalQzColors.current.dark) 28.dp else CardRadius

    val sectionTop: Dp
        @Composable get() = SectionGap

    val controlHeight: Dp
        @Composable get() = ControlHeight

    val fieldHeight: Dp
        @Composable get() = FieldHeight
}

data class QzColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    val lime: Color,
    val limeStrong: Color,
    val limeSoft: Color,
    val limeDeep: Color,
    val income: Color,
    val danger: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroInk: Color,
    val heroMuted: Color,
    val dockBg: Color,
    val chipBg: Color,
    val limeInk: Color,
    val sheet: Color,
    /** 分段控件凹槽底：不透明，保证在柔光背景与吸顶遮罩上都清晰可见 */
    val segBg: Color,
    /** 不透明的白底（按钮 / 日期条），避免半透明白叠在柔光上时隐时现 */
    val solid: Color,
    /** 图标圆底板 / 浅色高亮块：浅色浅荧光，深色深荧光 */
    val tileBg: Color,
    /** 图标底板上的图形色 */
    val tileInk: Color,
    /** 内嵌浅色块（输入框 / 提示块 / 条目底），深色下为 surface2 */
    val inset: Color,
    /** 比 inset 略深一档的内嵌块 */
    val insetDeep: Color,
    /** 提醒 / 警示浅底 */
    val warnSoft: Color,
)

val LightQz = QzColors(
    dark = false,
    bg = Color(0xFFF2F2F7),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF2F2F7),
    ink = Color(0xFF1C1C1E),
    ink2 = Color(0xFF6E6E73),
    ink3 = Color(0xFF8E8E93),
    line = Color(0xFFE5E5EA),
    lime = QzFixed.LimeStrong,
    limeStrong = QzFixed.LimeStrong,
    limeSoft = Color(0xFFF2F2F7),
    limeDeep = Color(0xFF007AFF),
    income = Color(0xFF248A3D),
    danger = Color(0xFFE0352B),
    heroStart = Color(0xFFFFFFFF),
    heroEnd = Color(0xFFFFFFFF),
    heroInk = Color(0xFF1C1C1E),
    heroMuted = QzFixed.HeroMuted,
    dockBg = Color(0xFFFFFFFF),
    chipBg = Color(0xFFFFFFFF),
    limeInk = QzFixed.LimeInk,
    sheet = Color(0xFFFFFFFF),
    segBg = Color(0xFFE9E9EE),
    solid = Color(0xFFFFFFFF),
    tileBg = Color(0xFFF2F2F7),
    tileInk = Color(0xFF1C1C1E),
    inset = Color(0xFFF2F2F7),
    insetDeep = Color(0xFFE9E9EE),
    warnSoft = Color(0xFFFFF4E5),
)

/** 深色（iOS 风格）：页面纯黑、卡片深灰 #1C1C1E 大圆角、内嵌小块纯黑，主文字白、辅助文字 #98989F；强调色为白，去掉荧光黄绿 */
val DarkQz = QzColors(
    dark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surface2 = Color(0xFF000000),
    ink = Color(0xFFFFFFFF),
    ink2 = Color(0xFF98989F),
    ink3 = Color(0xFF98989F),
    line = Color(0xFF2C2C2E),
    lime = Color(0xFFFFFFFF),
    limeStrong = Color(0xFFFFFFFF),
    limeSoft = Color(0xFF2C2C2E),
    limeDeep = Color(0xFF0A84FF),
    income = Color(0xFF30D158),
    danger = Color(0xFFFF453A),
    heroStart = Color(0xFF1C1C1E),
    heroEnd = Color(0xFF1C1C1E),
    heroInk = Color(0xFFFFFFFF),
    heroMuted = Color(0xFF98989F),
    dockBg = Color(0xFF1C1C1E),
    chipBg = Color(0xFF1C1C1E),
    limeInk = Color(0xFF1C1C1E),
    sheet = Color(0xFF1C1C1E),
    segBg = Color(0xFF2C2C2E),
    solid = Color(0xFF1C1C1E),
    tileBg = Color(0xFF2C2C2E),
    tileInk = Color(0xFFFFFFFF),
    inset = Color(0xFF2C2C2E),
    insetDeep = Color(0xFF3A3A3C),
    warnSoft = Color(0xFF2B2419),
)

val LocalQzColors = staticCompositionLocalOf { LightQz }

object Qz {
    val colors: QzColors
        @Composable get() = LocalQzColors.current

    /** 页面底色（与 qzAmbient 的底色一致）：浅色手机与平板均为白色偏浅灰纯色，深色同 bg；供吸顶遮罩等贴底色使用 */
    val pageBg: Color
        @Composable get() {
            val c = LocalQzColors.current
            return if (!c.dark) WideLightBg else c.bg
        }

    /** 弹层窗口底色：浅色手机与平板均为白色偏浅灰纯色；深色与页面底一致，为纯黑 */
    val sheetBg: Color
        @Composable get() {
            val c = LocalQzColors.current
            return if (!c.dark) WideLightBg else c.bg
        }
}

/** 原版数字与拉丁字符使用 Manrope（中文仍走系统字体回退） */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

private val AppTypography = Typography(
    bodyLarge = TextStyle(fontFamily = Manrope, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Manrope, fontSize = 12.sp, lineHeight = 18.sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontFamily = Manrope, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontFamily = Manrope, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    labelLarge = TextStyle(fontFamily = Manrope, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Manrope, fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = Manrope, fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun QingZhangTheme(themePreference: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themePreference) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val palette = if (dark) DarkQz else LightQz
    // ColorScheme 与主题无关的数据每次重组都会新建，按 dark 记忆避免账本变更时重复分配
    val scheme = remember(dark) {
        if (dark) {
            darkColorScheme(
                primary = palette.lime,
                onPrimary = palette.limeInk,
                secondary = palette.lime,
                onSecondary = palette.limeInk,
                background = palette.bg,
                onBackground = palette.ink,
                surface = palette.surface,
                onSurface = palette.ink,
                surfaceVariant = palette.surface2,
                onSurfaceVariant = palette.ink2,
                outline = palette.line,
                error = palette.danger,
            )
        } else {
            lightColorScheme(
                primary = palette.ink,
                onPrimary = Color.White,
                secondary = palette.ink,
                onSecondary = Color.White,
                background = palette.bg,
                onBackground = palette.ink,
                surface = palette.surface,
                onSurface = palette.ink,
                surfaceVariant = palette.surface2,
                onSurfaceVariant = palette.ink2,
                outline = palette.line,
                error = palette.danger,
            )
        }
    }
    CompositionLocalProvider(LocalQzColors provides palette) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography) {
            Box(Modifier.fillMaxSize().background(palette.bg)) {
                Box(Modifier.matchParentSize().qzAmbient(palette))
                content()
            }
        }
    }
}

/**
 * 全局底色：浅色（手机与平板）为白色偏浅灰纯色底；深色为纯黑底，不铺光晕。
 */
fun Modifier.qzAmbient(c: QzColors): Modifier = drawBehind {
    drawRect(c.bg)
}

/** 浅色页面底：苹果风浅灰纯色（手机与平板统一） */
val WideLightBg = Color(0xFFF2F2F7)

@Composable
fun Modifier.qzAmbient(): Modifier = qzAmbient(Qz.colors)

@Composable
fun Modifier.heroCard(shape: RoundedCornerShape = RoundedCornerShape(QzSpacing.cardRadius)): Modifier {
    val c = Qz.colors
    val brush = Brush.linearGradient(listOf(c.heroStart, c.heroEnd))
    return this.clip(shape).background(brush)
}

/** 宽屏（平板）布局标记：由 AppRoot 根据可用宽度提供 */
val LocalWideLayout = staticCompositionLocalOf { false }

/** 根布局可用宽度（dp）：弹层在 Dialog 独立窗口内仍需读取根容器宽度来判定居中 */
val LocalWindowWidth = staticCompositionLocalOf { 360.dp }

/** 液态玻璃开关：关闭时 Dock/Card 用实色，禁用透镜 */
val LocalGlassEnabled = staticCompositionLocalOf { true }

/** 滑动收起任务栏开关：关闭后手机端底部胶囊不随页面下滑收起 */
val LocalDockCollapseEnabled = staticCompositionLocalOf { true }

/** 玻璃采样源：AppRoot 录制的页底柔光层，卡片/悬浮控件用它做与底部任务栏同款的模糊 + 折射 */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 动效缓动：数值与原版 CSS 曲线逐一对齐，替换通用的 FastOutSlowIn，
 * 让卡片入场 / 数字滚动 / 页面切换 / Sheet 弹出带回收弹手感。
 * - springBack：cubic-bezier(0.34, 1.56, 0.64, 1)，强回弹（弹窗、图标）
 * - springSoft：cubic-bezier(0.34, 1.45, 0.55, 1)，中回弹（卡片入场）
 * - springLight：cubic-bezier(0.3, 1.16, 0.6, 1)，轻回弹（图表生长）
 * - expoOut：cubic-bezier(0.22, 1, 0.36, 1)，无回弹的快速收尾（位移、数字）
 */
object QzEasing {
    val SpringBack = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
    val SpringSoft = CubicBezierEasing(0.34f, 1.45f, 0.55f, 1f)
    val SpringLight = CubicBezierEasing(0.3f, 1.16f, 0.6f, 1f)
    /** 原版页面切换 / Sheet / 列表入场：cubic-bezier(0.22, 1, 0.36, 1) */
    val ExpoOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    /** 原版 useCountUp 的 1-(1-t)^3 */
    val CountUp = EaseOutCubic
}
