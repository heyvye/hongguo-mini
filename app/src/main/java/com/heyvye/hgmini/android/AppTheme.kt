package com.heyvye.hgmini

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toDrawable

/** User-selectable interface styles. The key is what is persisted, so never rename an existing key. */
enum class AppThemeStyle(val key: String, val label: String, val summary: String) {
    WARM("warm", "暖白精修", "温暖留白的经典布局：推荐位、继续观看横滑和三列封面，适合日常找剧。"),
    IMMERSIVE("immersive", "沉浸暗场", "竖屏沉浸布局：首页上下滑动刷剧，发现看榜单，片单页接着看。"),
    CARDS("cards", "内容卡片", "切换真人剧、漫剧和推荐频道，用双列卡片浏览剧集。");

    companion object {
        fun fromKey(key: String?): AppThemeStyle = entries.firstOrNull { it.key == key } ?: IMMERSIVE
    }
}

/** Whether the interface is light or dark, independent of the layout. */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"), LIGHT("light", "浅色"), DARK("dark", "深色");

    companion object {
        /** The old switch meant following the system. Null means nothing was chosen yet. */
        fun stored(savedKey: String?, legacyFollowsSystem: Boolean): ThemeMode? =
            entries.firstOrNull { it.key == savedKey } ?: if (legacyFollowsSystem) SYSTEM else null
    }
}

/** Brand accent color; green is the default and follows lvguo-core's palette. */
enum class ThemeAccent(val key: String, val label: String) {
    GREEN("green", "绿色"), RED("red", "红色");

    companion object {
        fun resolve(savedKey: String?): ThemeAccent = entries.firstOrNull { it.key == savedKey } ?: GREEN
    }
}

/** The mode in effect: without an explicit choice, follow the system light/dark setting. */
internal fun ThemeMode?.orDefaultFor(style: AppThemeStyle): ThemeMode = this ?: ThemeMode.SYSTEM

internal fun resolveDark(mode: ThemeMode?, style: AppThemeStyle, systemDark: Boolean): Boolean = when (mode.orDefaultFor(style)) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Preference keys in the "hongguo_local" store. Never rename: they are persisted on users' devices. */
internal object ThemePreferences {
    const val FILE = "hongguo_local"
    const val STYLE = "theme_style"
    /** The 0.7.13 switch 深色模式时自动切换; read only to carry its choice over to [MODE]. */
    const val DARK_FOLLOWS_SYSTEM = "theme_dark_follows_system"
    /** 跟随系统, 浅色 or 深色; absent until the user picks one, so each layout keeps its natural look. */
    const val MODE = "theme_mode"
    /** Brand accent color: green by default, red preserves the original warm look. */
    const val ACCENT = "theme_color"
    /** Set once the user has answered the first-launch theme picker (0.7.3+). */
    const val ONBOARDING_DONE = "theme_onboarding_done"
    /** Which picker the user answered. 0.7.4 gave each theme its own layout, so 0.7.3 answers are asked again once. */
    const val ONBOARDING_VERSION = "theme_onboarding_version"
    const val CURRENT_ONBOARDING_VERSION = 2
    /** 底栏样式; absent until the user picks one, so the device default can still apply. */
    const val NAV_BAR_STYLE = "nav_bar_style"
    const val PLAYBACK_SPEED_STYLE = "playback_speed_style"
    /** The first channel in the order opens when the bottom library tab is tapped. */
    const val LIBRARY_TAB_ORDER = "library_tab_order"
    /** 分类筛选页使用精选题材还是精细主题/设定/背景。 */
    const val BROWSE_CONTENT_MODE = "browse_content_mode"
    /** 刷剧顶部下拉选择：体裁与播放单。 */
    const val BINGE_GENRE = "binge_genre"
    const val BINGE_PLAYLIST = "binge_playlist"
}

internal val AppTab.isLibrary get() = this in LibraryTabOrder.DEFAULT.tabs
internal val AppTab.channelLabel: String get() = when (this) {
    AppTab.OVERVIEW -> "概览"
    AppTab.FOLLOWING -> "追更"
    AppTab.FAVORITES -> "收藏"
    AppTab.HISTORY -> "历史"
    else -> error("Not a library channel: $this")
}

data class LibraryTabOrder(val tabs: List<AppTab>) {
    init { require(tabs.size == CHANNELS.size && tabs.toSet() == CHANNELS.toSet()) }
    val key: String get() = tabs.joinToString(",") { it.name.lowercase() }
    val defaultTab: AppTab get() = tabs.first()

    fun indexOf(tab: AppTab): Int = tabs.indexOf(tab).takeIf { it >= 0 } ?: 0

    fun tabAt(index: Int): AppTab = tabs[index.coerceIn(0, tabs.lastIndex)]

    fun moved(from: Int, to: Int): LibraryTabOrder {
        if (from !in tabs.indices || to !in tabs.indices || from == to) return this
        return LibraryTabOrder(tabs.toMutableList().apply { add(to, removeAt(from)) })
    }

    companion object {
        private val CHANNELS = listOf(AppTab.OVERVIEW, AppTab.FOLLOWING, AppTab.FAVORITES, AppTab.HISTORY)
        val DEFAULT = LibraryTabOrder(CHANNELS)

        fun fromKey(key: String?): LibraryTabOrder {
            // Keep an explicitly chosen legacy default. New installs start on the overview.
            val channels = when (key) {
                null -> return DEFAULT
                "favorites_first" -> listOf(AppTab.FAVORITES, AppTab.HISTORY, AppTab.OVERVIEW, AppTab.FOLLOWING)
                "history_first" -> listOf(AppTab.HISTORY, AppTab.FAVORITES, AppTab.OVERVIEW, AppTab.FOLLOWING)
                else -> key.split(',').map { part -> CHANNELS.firstOrNull { it.name.lowercase() == part } ?: return DEFAULT }
            }
            return if (channels.size == CHANNELS.size && channels.containsAll(CHANNELS)) LibraryTabOrder(channels) else DEFAULT
        }
    }
}

/** Bottom bar look, chosen in 我的 › 设置. */
enum class NavBarStyle(val key: String, val label: String) {
    CLASSIC("classic", "经典"),
    GLASS("glass", "液态玻璃");

    companion object {
        /** A saved choice wins; otherwise new installs start with the liquid-glass capsule on every device. */
        fun resolve(savedKey: String?): NavBarStyle =
            entries.firstOrNull { it.key == savedKey } ?: GLASS
    }
}

enum class PlaybackSpeedStyle(val key: String, val label: String) {
    GLASS("glass", "悬浮玻璃卡"),
    RULER("ruler", "滚动刻度尺"),
    SIDE("side", "单手竖滑");

    companion object {
        fun fromKey(key: String?): PlaybackSpeedStyle = entries.firstOrNull { it.key == key } ?: GLASS
    }
}

/** Every color the screens read. Screens use the named accessors below instead of literal colors. */
@Immutable
internal data class HongguoPalette(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentBorder: Color,
    val softAccent: Color,
    val ink: Color,
    val muted: Color,
    val canvas: Color,
    val cream: Color,
    val line: Color,
    val card: Color,
    val navMuted: Color,
    val navDivider: Color,
    val noticeBackground: Color,
    val noticeText: Color,
    val accountCardStart: Color,
    val accountCardEnd: Color,
    val accountCardBorder: Color,
    val accountCardGlow: Color,
    val accountHeroStart: Color,
    val accountHeroEnd: Color,
    val accountHeroGlow: Color,
    val statusOk: Color,
    val statusOkSoft: Color,
    val statusWarn: Color,
    val statusWarnSoft: Color,
    val statusBlue: Color,
    val statusBlueSoft: Color,
    // Dark-surface / player accent tokens. Defaults preserve the original red look.
    val playerAccent: Color = Color(0xFFFF976B),
    val playerAccentDeep: Color = Color(0xFFD4522F),
    val playerAccentInk: Color = Color(0xFF241913),
    val playerAccentGlow: Color = Color(0xFFFF8659),
    val playerCoral: Color = Color(0xFFFF805F),
    val sheetAccent: Color = Color(0xFFF08058),
    val sheetAccentDeep: Color = Color(0xFFD4522F),
    val drawerAccent: Color = Color(0xFFF3AD97),
    val highlightOnDark: Color = Color(0xFFFFCEB6),
    val accentCardDark: Color = Color(0xFF2B1814),
    val accentSurfaceStart: Color = Color(0xFF89452F),
    val accentSurfaceMid: Color = Color(0xFF44251F),
    val accentSurfaceEnd: Color = Color(0xFF281E20),
)

internal val WarmPalette = HongguoPalette(
    isDark = false,
    accent = Color(0xFFC94426), onAccent = Color.White,
    accentText = Color(0xFFB84428), accentBorder = Color(0xFFE6B6A5), softAccent = Color(0xFFFFEADF),
    ink = Color(0xFF292421), muted = Color(0xFF6B625C),
    canvas = Color(0xFFFCF8F4), cream = Color(0xFFF5EDE5), line = Color(0xFFE5DCD5), card = Color.White,
    navMuted = Color(0xFF827970), navDivider = Color(0xFFEAE3DD),
    noticeBackground = Color(0xFFFFEFE7), noticeText = Color(0xFF96492F),
    accountCardStart = Color(0xFFFFFFFF), accountCardEnd = Color(0xFFFAF2EA),
    accountCardBorder = Color(0xFFE9DDD3), accountCardGlow = Color(0x17C94426),
    accountHeroStart = Color(0xFFB9371E), accountHeroEnd = Color(0xFF8D2616), accountHeroGlow = Color(0x47FFD6B2),
    statusOk = Color(0xFF1E8E5A), statusOkSoft = Color(0xFFE6F6EE),
    statusWarn = Color(0xFFC77700), statusWarnSoft = Color(0xFFFFF4E0),
    statusBlue = Color(0xFF2F6FD6), statusBlueSoft = Color(0xFFEAF1FD),
)

internal val WarmDarkPalette = HongguoPalette(
    isDark = true,
    accent = Color(0xFFC94426), onAccent = Color.White,
    accentText = Color(0xFFFF9B7A), accentBorder = Color(0xFF7A4030), softAccent = Color(0xFF3A241C),
    ink = Color(0xFFF5EEE8), muted = Color(0xFFB8ACA3),
    canvas = Color(0xFF1A1512), cream = Color(0xFF2C2520), line = Color(0xFF3A322C), card = Color(0xFF241E1A),
    navMuted = Color(0xFF9C9087), navDivider = Color(0xFF2C2520),
    noticeBackground = Color(0xFF33221B), noticeText = Color(0xFFFFB8A0),
    accountCardStart = Color(0xFF2B231E), accountCardEnd = Color(0xFF221C18),
    accountCardBorder = Color(0xFF3F342D), accountCardGlow = Color(0x1CFF9B7A),
    accountHeroStart = Color(0xFF5B2317), accountHeroEnd = Color(0xFF331712), accountHeroGlow = Color(0x3DFF9B7A),
    statusOk = Color(0xFF4FD18B), statusOkSoft = Color(0xFF1B3326),
    statusWarn = Color(0xFFF6B94E), statusWarnSoft = Color(0xFF362A16),
    statusBlue = Color(0xFF74A8FF), statusBlueSoft = Color(0xFF1C293D),
)

internal val ImmersiveLightPalette = HongguoPalette(
    isDark = false,
    accent = Color(0xFFD63A24), onAccent = Color.White,
    accentText = Color(0xFFB8301C), accentBorder = Color(0xFFF0B5A8), softAccent = Color(0xFFFDE9E4),
    ink = Color(0xFF17171B), muted = Color(0xFF62626C),
    canvas = Color(0xFFF6F6F8), cream = Color(0xFFE9E9ED), line = Color(0xFFDFDFE5), card = Color.White,
    navMuted = Color(0xFF6E6E78), navDivider = Color(0xFFE4E4E9),
    noticeBackground = Color(0xFFFDEDE9), noticeText = Color(0xFF9A2E1E),
    accountCardStart = Color(0xFFFFFFFF), accountCardEnd = Color(0xFFF4F4F8),
    accountCardBorder = Color(0xFFE2E2E9), accountCardGlow = Color(0x14D63A24),
    accountHeroStart = Color(0xFFB82F1B), accountHeroEnd = Color(0xFF7A1D12), accountHeroGlow = Color(0x42FFCDB4),
    statusOk = Color(0xFF1E8E5A), statusOkSoft = Color(0xFFE6F6EE),
    statusWarn = Color(0xFFC77700), statusWarnSoft = Color(0xFFFFF4E0),
    statusBlue = Color(0xFF2F6FD6), statusBlueSoft = Color(0xFFEAF1FD),
)

internal val CardsDarkPalette = HongguoPalette(
    isDark = true,
    accent = Color(0xFFD42E24), onAccent = Color.White,
    accentText = Color(0xFFFF8A80), accentBorder = Color(0xFF7A2E28), softAccent = Color(0xFF3A1C1A),
    ink = Color(0xFFF2F3F5), muted = Color(0xFFA5A9B1),
    canvas = Color(0xFF0F1012), cream = Color(0xFF23252A), line = Color(0xFF2C2F35), card = Color(0xFF1A1B1F),
    navMuted = Color(0xFF8F939B), navDivider = Color(0xFF23252A),
    noticeBackground = Color(0xFF2C1A18), noticeText = Color(0xFFFFB4AB),
    accountCardStart = Color(0xFF212329), accountCardEnd = Color(0xFF18191E),
    accountCardBorder = Color(0xFF30333B), accountCardGlow = Color(0x21D42E24),
    accountHeroStart = Color(0xFF541A18), accountHeroEnd = Color(0xFF211214), accountHeroGlow = Color(0x3DFF8A80),
    statusOk = Color(0xFF4FD18B), statusOkSoft = Color(0xFF183124),
    statusWarn = Color(0xFFF6B94E), statusWarnSoft = Color(0xFF332714),
    statusBlue = Color(0xFF76A9FF), statusBlueSoft = Color(0xFF1B273B),
)

internal val ImmersivePalette = HongguoPalette(
    isDark = true,
    accent = Color(0xFFD63A24), onAccent = Color.White,
    accentText = Color(0xFFFF8B74), accentBorder = Color(0xFF7A3426), softAccent = Color(0xFF3A1E19),
    ink = Color(0xFFF5F5F7), muted = Color(0xFFA3A3AD),
    canvas = Color(0xFF0E0E11), cream = Color(0xFF26262D), line = Color(0xFF2E2E35), card = Color(0xFF1A1A1F),
    navMuted = Color(0xFF8E8E98), navDivider = Color(0xFF26262D),
    noticeBackground = Color(0xFF2A1A16), noticeText = Color(0xFFFFB4A2),
    accountCardStart = Color(0xFF212128), accountCardEnd = Color(0xFF17171C),
    accountCardBorder = Color(0xFF31313A), accountCardGlow = Color(0x24D63A24),
    accountHeroStart = Color(0xFF541D15), accountHeroEnd = Color(0xFF221213), accountHeroGlow = Color(0x3DFF8B74),
    statusOk = Color(0xFF4FD18B), statusOkSoft = Color(0xFF173024),
    statusWarn = Color(0xFFF6B94E), statusWarnSoft = Color(0xFF332714),
    statusBlue = Color(0xFF76A9FF), statusBlueSoft = Color(0xFF1A263C),
)

internal val CardsPalette = HongguoPalette(
    isDark = false,
    accent = Color(0xFFD42E24), onAccent = Color.White,
    accentText = Color(0xFFB8261D), accentBorder = Color(0xFFF0B3AE), softAccent = Color(0xFFFDE8E6),
    ink = Color(0xFF17181B), muted = Color(0xFF5F646C),
    canvas = Color(0xFFF3F4F6), cream = Color(0xFFE9EBEE), line = Color(0xFFE1E4E8), card = Color.White,
    navMuted = Color(0xFF666B73), navDivider = Color(0xFFE6E8EB),
    noticeBackground = Color(0xFFFDEDEB), noticeText = Color(0xFF9A2A21),
    accountCardStart = Color(0xFFFFFFFF), accountCardEnd = Color(0xFFF5F6F8),
    accountCardBorder = Color(0xFFE0E3E8), accountCardGlow = Color(0x12D42E24),
    accountHeroStart = Color(0xFFB6261D), accountHeroEnd = Color(0xFF7E1A15), accountHeroGlow = Color(0x42FFC8C0),
    statusOk = Color(0xFF1E8E5A), statusOkSoft = Color(0xFFE6F6EE),
    statusWarn = Color(0xFFC77700), statusWarnSoft = Color(0xFFFFF4E0),
    statusBlue = Color(0xFF2F6FD6), statusBlueSoft = Color(0xFFEAF1FD),
)

internal fun AppThemeStyle.palette(
    dark: Boolean = this == AppThemeStyle.IMMERSIVE,
    accent: ThemeAccent = ThemeAccent.GREEN,
): HongguoPalette {
    val base = when (this) {
        AppThemeStyle.WARM -> if (dark) WarmDarkPalette else WarmPalette
        AppThemeStyle.IMMERSIVE -> if (dark) ImmersivePalette else ImmersiveLightPalette
        AppThemeStyle.CARDS -> if (dark) CardsDarkPalette else CardsPalette
    }
    return if (accent == ThemeAccent.RED) base else base.withGreenAccent(dark)
}

/** Green tokens follow lvguo-core: #2DB35A light / #C6ED92 dark primary, with matching dark-surface accents. */
private fun HongguoPalette.withGreenAccent(dark: Boolean): HongguoPalette = copy(
    accent = if (dark) Color(0xFFC6ED92) else Color(0xFF2DB35A),
    onAccent = if (dark) Color(0xFF14200B) else Color.White,
    accentText = if (dark) Color(0xFFC6ED92) else Color(0xFF1C9A47),
    accentBorder = if (dark) Color(0xFF4D6B3A) else Color(0xFFA6DFB8),
    softAccent = if (dark) Color(0xFF1E2C16) else Color(0xFFE1F4E8),
    noticeBackground = if (dark) Color(0xFF1F2D18) else Color(0xFFE6F5EB),
    noticeText = if (dark) Color(0xFFC6ED92) else Color(0xFF1C7A3D),
    accountCardGlow = if (dark) Color(0x24C6ED92) else Color(0x142DB35A),
    accountHeroStart = if (dark) Color(0xFF294A1E) else Color(0xFF1F8F47),
    accountHeroEnd = if (dark) Color(0xFF121C0F) else Color(0xFF155B30),
    accountHeroGlow = if (dark) Color(0x3DC6ED92) else Color(0x42C6ED92),
    playerAccent = Color(0xFFC6ED92),
    playerAccentDeep = Color(0xFF9CBF6D),
    playerAccentInk = Color(0xFF14200B),
    playerAccentGlow = Color(0xFFC6ED92),
    playerCoral = Color(0xFFC6ED92),
    sheetAccent = Color(0xFFC6ED92),
    sheetAccentDeep = Color(0xFF9CBF6D),
    drawerAccent = Color(0xFFC6ED92),
    highlightOnDark = Color(0xFFC6ED92),
    accentCardDark = Color(0xFF172519),
    accentSurfaceStart = Color(0xFF2A4A2A),
    accentSurfaceMid = Color(0xFF1E3220),
    accentSurfaceEnd = Color(0xFF171F1A),
)

internal val LocalHongguoPalette = staticCompositionLocalOf { WarmPalette }

// Named colors used across the screens. They follow the active theme.
internal val Orange: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accent
internal val OnOrange: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.onAccent
/** Accent for text and icons: the brand red on light themes, a lighter red on dark so small text stays readable. */
internal val AccentInk: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.let { if (it.isDark) it.accentText else it.accent }
internal val AccentText: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accentText
internal val AccentBorder: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accentBorder
internal val Ink: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.ink
internal val Muted: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.muted
internal val Canvas: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.canvas
internal val Cream: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.cream
internal val Line: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.line
internal val SoftOrange: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.softAccent
internal val CardSurface: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.card
internal val NavMuted: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.navMuted
internal val NavDivider: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.navDivider
internal val NoticeBackground: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.noticeBackground
internal val NoticeText: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.noticeText
internal val AccountCardStart: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountCardStart
internal val AccountCardEnd: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountCardEnd
internal val AccountCardBorder: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountCardBorder
internal val AccountCardGlow: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountCardGlow
internal val AccountHeroStart: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountHeroStart
internal val AccountHeroEnd: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountHeroEnd
internal val AccountHeroGlow: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.accountHeroGlow
internal val StatusOk: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusOk
internal val StatusOkSoft: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusOkSoft
internal val StatusWarn: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusWarn
internal val StatusWarnSoft: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusWarnSoft
internal val StatusBlue: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusBlue
internal val StatusBlueSoft: Color @Composable @ReadOnlyComposable get() = LocalHongguoPalette.current.statusBlueSoft

private val LightNavigationScrim = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkNavigationScrim = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Window background plus system-bar styles for [palette]. Going through enableEdgeToEdge keeps icons, the
 * API 26-28 navigation-bar scrim and the API 29+ contrast handling consistent with the theme, not the system mode.
 */
internal fun ComponentActivity.applyThemeWindow(palette: HongguoPalette, statusBarOverPicture: Boolean = false) {
    window.setBackgroundDrawable(palette.canvas.toArgb().toDrawable())
    val transparent = android.graphics.Color.TRANSPARENT
    enableEdgeToEdge(
        statusBarStyle = if (palette.isDark || statusBarOverPicture) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
        navigationBarStyle = if (palette.isDark) SystemBarStyle.dark(DarkNavigationScrim)
            else SystemBarStyle.light(LightNavigationScrim, DarkNavigationScrim),
    )
}

/**
 * Native Android type and shared surfaces across content, forms and system dialogs.
 * [applyToWindow] is false for nested previews, and while the player owns the system bars. Turning it back on
 * re-applies the theme after the player restores its saved bar state, which may predate a rotation.
 */
@Composable
internal fun HongguoTheme(style: AppThemeStyle = AppThemeStyle.WARM, dark: Boolean = style == AppThemeStyle.IMMERSIVE,
                          accent: ThemeAccent = ThemeAccent.GREEN,
                          windowDark: Boolean = dark, statusBarOverPicture: Boolean = false, applyToWindow: Boolean = true,
                          content: @Composable () -> Unit) {
    val palette = style.palette(dark, accent)
    val windowPalette = style.palette(windowDark, accent)
    val view = LocalView.current
    if (applyToWindow && !view.isInEditMode) {
        LaunchedEffect(windowPalette, statusBarOverPicture) { (view.context as? ComponentActivity)?.applyThemeWindow(windowPalette, statusBarOverPicture) }
    }
    CompositionLocalProvider(LocalHongguoPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.colorScheme(),
            typography = Typography(
                headlineSmall = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                titleLarge = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
                titleMedium = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                titleSmall = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
                bodyLarge = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
                bodyMedium = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp),
                bodySmall = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 19.sp),
                labelLarge = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                labelMedium = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                labelSmall = nativeStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp),
            ),
            shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp)),
            content = content,
        )
    }
}

private fun HongguoPalette.colorScheme(): ColorScheme = if (isDark) darkColorScheme(
    primary = accent, onPrimary = onAccent,
    primaryContainer = softAccent, onPrimaryContainer = accentText,
    secondary = accent, onSecondary = onAccent,
    secondaryContainer = softAccent, onSecondaryContainer = accentText,
    background = canvas, onBackground = ink,
    surface = canvas, onSurface = ink, onSurfaceVariant = muted,
    surfaceVariant = cream, outline = line, outlineVariant = line,
    surfaceContainer = card, surfaceContainerLow = canvas,
    surfaceContainerHigh = card, surfaceContainerHighest = cream,
    surfaceTint = Color.Transparent,
) else lightColorScheme(
    primary = accent, onPrimary = onAccent,
    primaryContainer = softAccent, onPrimaryContainer = accent,
    secondary = accent, onSecondary = onAccent,
    secondaryContainer = softAccent, onSecondaryContainer = accent,
    background = canvas, onBackground = ink,
    surface = canvas, onSurface = ink, onSurfaceVariant = muted,
    surfaceVariant = cream, outline = line, outlineVariant = line,
    surfaceContainer = card, surfaceContainerLow = canvas,
    surfaceContainerHigh = card, surfaceContainerHighest = cream,
    surfaceTint = Color.Transparent,
)

private fun nativeStyle(fontFamily: FontFamily, fontSize: TextUnit, lineHeight: TextUnit,
                        fontWeight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = fontFamily, fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

/**
 * Selection for tab-like text (feed, genre, library and range tabs). The default ripple drew a white or grey box
 * behind the label for a moment after each tap; these labels show their state with colour and an underline instead,
 * so a press only dims them briefly.
 */
internal fun Modifier.quietSelectable(selected: Boolean, role: Role = Role.Tab, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val dim by animateFloatAsState(if (pressed) .55f else 1f, tween(if (pressed) 60 else 160), label = "tab_press")
    this.selectable(selected = selected, interactionSource = source, indication = null, role = role, onClick = onClick)
        .graphicsLayer { alpha = dim }
}
